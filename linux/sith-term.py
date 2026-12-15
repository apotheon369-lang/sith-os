#!/usr/bin/env python3
"""Sith OS local terminal bridge.

Listens on 127.0.0.1:7718 only, authenticates each client with a mutual
HMAC-SHA256 challenge-response using the 48-hex token in
~/.config/sith/term-token (mode 0600), and spawns one PTY per connection.
"""

import errno
import fcntl
import hashlib
import hmac
import json
import os
import pty
import secrets
import select
import shutil
import signal
import socket
import struct
import termios
import threading
import time

HOST = "127.0.0.1"
PORT = 7718
TOKEN_PATH = os.path.expanduser("~/.config/sith/term-token")
MAX_FRAME = 1024 * 1024  # 1 MiB
HANDSHAKE_TIMEOUT = 5.0
OPEN_TIMEOUT = 10.0
MAX_LINE = 256

TYPE_DATA = 0
TYPE_RESIZE = 1
TYPE_OPEN = 2
TYPE_EXIT = 3

HEX_CHARS = frozenset("0123456789abcdefABCDEF")

_active_lock = threading.Lock()
_active_pids = set()
_shutdown = threading.Event()


def is_hex(s, length):
    return len(s) == length and all(c in HEX_CHARS for c in s)


def ensure_token():
    """Load the 48-hex token from TOKEN_PATH, creating it (mode 0600) if absent."""
    parent = os.path.dirname(TOKEN_PATH)
    os.makedirs(parent, mode=0o700, exist_ok=True)
    try:
        os.chmod(parent, 0o700)
    except OSError:
        pass

    if os.path.exists(TOKEN_PATH):
        try:
            with open(TOKEN_PATH, "r", encoding="utf-8") as f:
                tok = f.read().strip()
            if tok:
                try:
                    os.chmod(TOKEN_PATH, 0o600)
                except OSError:
                    pass
                return tok
        except OSError:
            pass

    tok = secrets.token_hex(24)  # 48 hex characters
    flags = os.O_WRONLY | os.O_CREAT | os.O_TRUNC
    fd = os.open(TOKEN_PATH, flags, 0o600)
    try:
        os.fchmod(fd, 0o600)
        os.write(fd, (tok + "\n").encode("ascii"))
    finally:
        os.close(fd)
    return tok


def load_token(fallback):
    """Read current token from disk (allowing live updates), or return fallback."""
    try:
        with open(TOKEN_PATH, "r", encoding="utf-8") as f:
            tok = f.read().strip()
        if tok:
            return tok
    except OSError:
        pass
    return fallback


def hmac_hex(token, msg):
    return hmac.new(
        token.encode("utf-8"),
        msg.encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()


def recv_line(conn, deadline, max_len=MAX_LINE):
    """Read a single newline-terminated ASCII line without over-reading."""
    buf = bytearray()
    while len(buf) < max_len:
        rem = deadline - time.monotonic()
        if rem <= 0:
            return None
        conn.settimeout(rem)
        ch = conn.recv(1)
        if not ch:
            return None
        if ch == b"\n":
            return buf.decode("ascii", errors="strict").rstrip("\r")
        buf.extend(ch)
    return None


def recv_exact(conn, n):
    buf = bytearray()
    while len(buf) < n:
        chunk = conn.recv(n - len(buf))
        if not chunk:
            return None
        buf.extend(chunk)
    return bytes(buf)


def pack_frame(ftype, payload):
    return struct.pack(">BI", ftype, len(payload)) + payload


def set_winsize(fd, cols, rows):
    cols = max(1, min(int(cols), 500))
    rows = max(1, min(int(rows), 500))
    try:
        fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack("HHHH", rows, cols, 0, 0))
    except OSError:
        pass


def kill_group(pid):
    """Terminate a child session/process group cleanly, escalating to SIGKILL."""
    if pid <= 0:
        return
    for sig in (signal.SIGHUP, signal.SIGTERM):
        try:
            os.killpg(pid, sig)
        except ProcessLookupError:
            return
        except OSError:
            pass
    deadline = time.monotonic() + 0.35
    while time.monotonic() < deadline:
        try:
            wpid, _ = os.waitpid(pid, os.WNOHANG)
            if wpid == pid:
                return
        except ChildProcessError:
            return
        except OSError:
            return
        time.sleep(0.02)
    try:
        os.killpg(pid, signal.SIGKILL)
    except (ProcessLookupError, OSError):
        pass
    try:
        os.waitpid(pid, 0)
    except (ChildProcessError, OSError):
        pass


def spawn_pty(command, cols, rows, close_fds):
    """Fork a new session with its own controlling PTY and exec bash."""
    master_fd, slave_fd = pty.openpty()
    set_winsize(slave_fd, cols, rows)

    bash = shutil.which("bash") or "/bin/bash"
    cmd = (command or "").strip()
    if cmd:
        argv = [bash, "-c", 'bash -lc "$1"; exec bash -li', "--", cmd]
    else:
        argv = [bash, "-l"]

    env = os.environ.copy()
    # A shell of its own, whoever started the server
    for k in [k for k in env if k.startswith(("CLAUDE", "AI_AGENT")) or k in ("NO_COLOR", "TMUX", "TMUX_PANE")]:
        env.pop(k)
    env["TERM"] = "xterm-256color"
    env["COLORTERM"] = "truecolor"
    home = env.get("HOME") or os.path.expanduser("~")
    chdir_home = home if (home and os.path.isdir(home)) else None

    pid = os.fork()
    if pid == 0:
        # Child process: never return into the server.
        try:
            os.close(master_fd)
            for fd in close_fds:
                try:
                    os.close(fd)
                except OSError:
                    pass

            os.setsid()
            try:
                fcntl.ioctl(slave_fd, termios.TIOCSCTTY, 0)
            except OSError:
                try:
                    tty_name = os.ttyname(slave_fd)
                    tfd = os.open(tty_name, os.O_RDWR)
                    os.close(tfd)
                except OSError:
                    pass

            os.dup2(slave_fd, 0)
            os.dup2(slave_fd, 1)
            os.dup2(slave_fd, 2)
            if slave_fd > 2:
                os.close(slave_fd)

            for sig in (signal.SIGPIPE, signal.SIGINT, signal.SIGTERM, signal.SIGHUP, signal.SIGCHLD):
                try:
                    signal.signal(sig, signal.SIG_DFL)
                except OSError:
                    pass

            if chdir_home:
                try:
                    os.chdir(chdir_home)
                except OSError:
                    pass

            os.execve(bash, argv, env)
        except BaseException:
            os._exit(127)

    # Parent process
    os.close(slave_fd)
    return pid, master_fd


def handshake(conn, token):
    """Mutual HMAC-SHA256 challenge-response handshake."""
    deadline = time.monotonic() + HANDSHAKE_TIMEOUT
    conn.settimeout(HANDSHAKE_TIMEOUT)
    server_nonce = secrets.token_hex(16)  # 32 hex chars
    conn.sendall((server_nonce + "\n").encode("ascii"))

    line = recv_line(conn, deadline)
    if not line:
        return False
    parts = line.split(" ")
    if len(parts) != 2:
        return False
    client_nonce, client_mac = parts
    if not is_hex(client_nonce, 32) or not is_hex(client_mac, 64):
        return False

    expected_client = hmac_hex(token, "c" + server_nonce + client_nonce)
    if not hmac.compare_digest(client_mac.lower(), expected_client):
        return False

    server_mac = hmac_hex(token, "s" + client_nonce + server_nonce)
    conn.sendall((server_mac + "\n").encode("ascii"))
    return True


def read_open_frame(conn):
    """Read the initial type-2 OPEN frame and return (command, cols, rows)."""
    conn.settimeout(OPEN_TIMEOUT)
    hdr = recv_exact(conn, 5)
    if not hdr:
        return None
    ftype, length = struct.unpack(">BI", hdr)
    if ftype != TYPE_OPEN or length > MAX_FRAME:
        return None
    payload = recv_exact(conn, length) if length else b"{}"
    if payload is None:
        return None
    try:
        obj = json.loads(payload.decode("utf-8"))
        if not isinstance(obj, dict):
            return None
        command = obj.get("command", "")
        if not isinstance(command, str):
            command = ""
        cols = int(obj.get("cols", 80))
        rows = int(obj.get("rows", 24))
    except (ValueError, TypeError, UnicodeDecodeError):
        return None
    cols = max(1, min(cols, 500))
    rows = max(1, min(rows, 500))
    return command, cols, rows


def decode_status(status):
    if os.WIFEXITED(status):
        return os.WEXITSTATUS(status)
    if os.WIFSIGNALED(status):
        return 128 + os.WTERMSIG(status)
    return 1


def handle_client(conn, server_fd, fallback_token):
    pid = -1
    master_fd = -1
    reaped = False
    try:
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        token = load_token(fallback_token)
        if not handshake(conn, token):
            return

        opened = read_open_frame(conn)
        if opened is None:
            return
        command, cols, rows = opened

        pid, master_fd = spawn_pty(command, cols, rows, (conn.fileno(), server_fd))
        with _active_lock:
            _active_pids.add(pid)

        conn.setblocking(False)
        os.set_blocking(master_fd, False)

        sock_in = bytearray()
        sock_out = bytearray()
        pty_out = bytearray()
        pty_eof = False
        exit_sent = False
        exit_deadline = 0.0
        exit_code = 0

        while not _shutdown.is_set():
            rlist = []
            wlist = []

            if not pty_eof and len(sock_out) < 2 * MAX_FRAME:
                rlist.append(master_fd)
            if len(pty_out) < 256 * 1024:
                rlist.append(conn)
            if sock_out:
                wlist.append(conn)
            if pty_out and not pty_eof:
                wlist.append(master_fd)

            if pty_eof and exit_sent and (not sock_out or time.monotonic() >= exit_deadline):
                break

            try:
                readable, writable, _ = select.select(rlist, wlist, [], 0.25)
            except (InterruptedError, OSError, ValueError):
                break

            if master_fd in readable:
                try:
                    chunk = os.read(master_fd, 16384)
                    if not chunk:
                        pty_eof = True
                    else:
                        sock_out.extend(pack_frame(TYPE_DATA, chunk))
                except BlockingIOError:
                    pass
                except OSError as e:
                    if e.errno in (errno.EIO, errno.EBADF):
                        pty_eof = True
                    else:
                        pty_eof = True

            if conn in readable:
                try:
                    chunk = conn.recv(16384)
                    if not chunk:
                        break
                    sock_in.extend(chunk)
                except BlockingIOError:
                    pass
                except OSError:
                    break

                # Parse complete frames from client
                bad_frame = False
                while len(sock_in) >= 5:
                    ftype, length = struct.unpack_from(">BI", sock_in, 0)
                    if length > MAX_FRAME:
                        bad_frame = True
                        break
                    if len(sock_in) < 5 + length:
                        break
                    payload = bytes(sock_in[5:5 + length])
                    del sock_in[:5 + length]

                    if ftype == TYPE_DATA:
                        if not pty_eof and payload:
                            pty_out.extend(payload)
                    elif ftype == TYPE_RESIZE:
                        if len(payload) == 4 and not pty_eof:
                            c, r = struct.unpack(">HH", payload)
                            set_winsize(master_fd, c, r)
                    elif ftype == TYPE_OPEN:
                        # Ignore duplicate OPEN frames.
                        pass
                    else:
                        bad_frame = True
                        break
                if bad_frame:
                    break

            if master_fd in writable and pty_out and not pty_eof:
                try:
                    n = os.write(master_fd, pty_out)
                    if n > 0:
                        del pty_out[:n]
                except BlockingIOError:
                    pass
                except OSError:
                    pty_eof = True

            if pty_eof and not exit_sent:
                if not reaped:
                    try:
                        wpid, status = os.waitpid(pid, os.WNOHANG)
                        if wpid == pid:
                            reaped = True
                            exit_code = decode_status(status)
                        else:
                            # Give the child a moment to exit after closing slave tty.
                            for _ in range(20):
                                time.sleep(0.01)
                                wpid, status = os.waitpid(pid, os.WNOHANG)
                                if wpid == pid:
                                    reaped = True
                                    exit_code = decode_status(status)
                                    break
                            if not reaped:
                                kill_group(pid)
                                reaped = True
                                exit_code = 128 + signal.SIGHUP
                    except ChildProcessError:
                        reaped = True
                        exit_code = 0
                sock_out.extend(pack_frame(TYPE_EXIT, struct.pack(">i", exit_code)))
                exit_sent = True
                exit_deadline = time.monotonic() + 2.0

            if conn in writable and sock_out:
                try:
                    n = conn.send(sock_out)
                    if n > 0:
                        del sock_out[:n]
                except BlockingIOError:
                    pass
                except OSError:
                    break
    except (OSError, UnicodeError):
        pass
    finally:
        if master_fd >= 0:
            try:
                os.close(master_fd)
            except OSError:
                pass
        if pid > 0:
            with _active_lock:
                _active_pids.discard(pid)
            if not reaped:
                kill_group(pid)
        try:
            conn.close()
        except OSError:
            pass


def main():
    token = ensure_token()

    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((HOST, PORT))
    srv.listen(32)
    srv.settimeout(0.5)

    def on_signal(signum, _frame):
        _shutdown.set()

    signal.signal(signal.SIGINT, on_signal)
    signal.signal(signal.SIGTERM, on_signal)

    try:
        while not _shutdown.is_set():
            try:
                conn, _addr = srv.accept()
            except socket.timeout:
                continue
            except OSError:
                if _shutdown.is_set():
                    break
                continue
            t = threading.Thread(
                target=handle_client,
                args=(conn, srv.fileno(), token),
                daemon=True,
            )
            t.start()
    finally:
        try:
            srv.close()
        except OSError:
            pass
        with _active_lock:
            pids = list(_active_pids)
        for pid in pids:
            kill_group(pid)


if __name__ == "__main__":
    main()
