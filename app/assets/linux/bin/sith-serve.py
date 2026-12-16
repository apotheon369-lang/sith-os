"""sith-serve: lets the Sith Panels app ask Linux to run a few safe adb actions.
Listens on 127.0.0.1 only and needs a token the app got from Linux over adb.
Actions: freeze (pm disable-user), thaw (pm enable), remove (pm uninstall -k --user 0: the APK stays on the
system partition) and restore (cmd package install-existing). Every action can be undone; a journal is kept."""
import glob, json, os, re, secrets, shlex, shutil, signal, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PORT = int(os.environ.get("SITH_PORT", "7717"))
APP = "com.sith.panels"
MUSIC = "com.sith.music"
RIP_RE = re.compile(r"https?://(www\.|m\.|music\.)?(youtube\.com|youtu\.be|soundcloud\.com)/\S+")
CONF = os.path.expanduser("~/.config/sith")
TOKEN_FILE = os.path.join(CONF, "token")
JOURNAL = os.path.join(CONF, "journal.log")
FORGE = os.path.join(CONF, "forge.json")
DEFAULT_FORGE = [
    {"id": "shot", "name": "Screenshot", "glyph": "◎", "cmd": "sith-bridge shot"},
    {"id": "rec", "name": "Record 30s", "glyph": "●", "cmd": "sith-bridge rec 30"},
    {"id": "revan", "name": "Revan", "glyph": "⚡", "cmd": "sith-revan start"},
    {"id": "notes", "name": "Back up notes", "glyph": "▣", "cmd": "sith-bridge backup-notes"},
    {"id": "git", "name": "Push to GitHub", "glyph": "⇪", "cmd": "sith-bridge sync"},
    {"id": "report", "name": "Phone report", "glyph": "≋", "cmd": "sith-bridge report"},
    {"id": "build", "name": "Rebuild Panels", "glyph": "⚒", "cmd": "cd ~/sith-panels && ./build.sh && sith-bridge install dist/SITH-PANELS.apk"},
    {"id": "update", "name": "Update Linux", "glyph": "↻", "cmd": "apt-get update && apt-get upgrade -y"},
]
JOBS, JOBS_LOCK = {}, threading.Lock()
PKG_RE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$")
# never touch these, whatever the app asks
NEVER = {APP, MUSIC, "com.sith.sanctum", "dev.omalauncher", "dev.redline.keyboard", "com.sith.os",
         "android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.shell",
         "com.google.android.webview", "com.android.webview", "com.google.android.permissioncontroller",
         "com.google.android.packageinstaller", "com.android.providers.settings", "com.google.android.networkstack",
         "com.samsung.android.dialer", "com.sec.android.app.launcher", "com.vzw.apnlib", "com.android.carrierconfig",
         "com.google.android.euicc", "com.sec.android.inputmethod", "com.samsung.android.honeyboard"}

R, N = "\033[38;5;197m", "\033[0m"
def say(*a): print(f"{R}◆{N}", *a, flush=True)


def notify(title, text):
    """a phone notification when omalauncher is there; never a reason to stop"""
    try: subprocess.run(["omalauncher", "notify", title, text], capture_output=True, timeout=15)
    except (OSError, subprocess.SubprocessError): pass


def token():
    os.makedirs(CONF, exist_ok=True)
    if not os.path.exists(TOKEN_FILE):
        with open(TOKEN_FILE, "w") as f: f.write(secrets.token_hex(24))
        os.chmod(TOKEN_FILE, 0o600)
    return open(TOKEN_FILE).read().strip()


def adb(*args, timeout=60):
    try:
        p = subprocess.run(["adb", *args], capture_output=True, text=True, timeout=timeout)
        return p.returncode, (p.stdout + p.stderr).strip()
    except Exception as e:
        return 1, str(e)


def device():
    _, out = adb("devices", timeout=8)
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device": return parts[0]
    return None


def protected():
    """the user's current defaults: freezing them would break the phone"""
    keep = set()
    roles = ["android.app.role.HOME", "android.app.role.SMS", "android.app.role.DIALER", "android.app.role.BROWSER"]
    _, out = adb("shell", "; ".join(f"cmd role get-role-holders {r}" for r in roles) + "; settings get secure default_input_method", timeout=15)
    for line in out.splitlines():
        line = line.strip()
        if "/" in line: line = line.split("/")[0]
        for p in line.split(";"):
            if PKG_RE.match(p.strip()): keep.add(p.strip())
    return keep


def pkgs():
    _, allp = adb("shell", "pm list packages", timeout=20)
    _, dis = adb("shell", "pm list packages -d", timeout=20)
    _, every = adb("shell", "pm list packages -u", timeout=20)
    clean = lambda s: sorted(l.replace("package:", "").strip() for l in s.splitlines() if l.startswith("package:"))
    inst = clean(allp)
    removed = sorted(set(clean(every)) - set(inst))
    return {"installed": inst, "frozen": clean(dis), "removed": removed, "protected": sorted(protected() | NEVER)}


def act(kind, names):
    names = [n for n in names if isinstance(n, str) and PKG_RE.match(n)][:80]
    keep = protected() | NEVER if kind in ("freeze", "remove") else set()
    results = {}
    for n in names:
        if n in keep:
            results[n] = "protected: it's one of your default apps or part of the system"
            continue
        cmd = {"freeze": f"pm disable-user --user 0 {n}", "thaw": f"pm enable {n}",
               "remove": f"pm uninstall -k --user 0 {n}", "restore": f"cmd package install-existing {n}"}[kind]
        code, out = adb("shell", cmd, timeout=30)
        ok = {"freeze": "disabled-user" in out, "thaw": "enabled" in out and "Exception" not in out,
              "remove": out.strip().endswith("Success"), "restore": "installed for user" in out}[kind]
        results[n] = "ok" if ok else (out.splitlines()[-1] if out else "failed")
        with open(JOURNAL, "a") as f:
            f.write(f"{time.strftime('%Y-%m-%d %H:%M:%S')}\t{kind}\t{n}\t{results[n]}\n")
        say(f"{kind} {n}: {results[n]}")
    return results


def forge_load():
    try:
        b = json.load(open(FORGE))
        if isinstance(b, list): return with_ids(b)
    except Exception:
        pass
    return DEFAULT_FORGE


def with_ids(buttons):
    """hand-written buttons may have only a name and a cmd: give those a steady id made from the name"""
    good = [dict(b) for b in buttons if isinstance(b, dict) and str(b.get("cmd", "")).strip()]
    used = {b["id"] for b in good if isinstance(b.get("id"), str) and b["id"]}
    for b in good:
        b["name"] = str(b.get("name") or "Button")
        if isinstance(b.get("id"), str) and b["id"]: continue
        base = re.sub(r"[^a-z0-9]+", "-", b["name"].lower()).strip("-")[:20] or "button"
        n, i = base, 2
        while n in used: n, i = f"{base}-{i}", i + 1
        b["id"] = n; used.add(n)
    return good


def forge_save(buttons):
    clean = []
    for b in buttons[:40]:
        if not isinstance(b, dict) or not str(b.get("cmd", "")).strip(): continue
        clean.append({"id": re.sub(r"[^a-z0-9-]", "", str(b.get("id") or secrets.token_hex(3)).lower())[:24] or secrets.token_hex(3),
                      "name": str(b.get("name", "Button"))[:28], "glyph": str(b.get("glyph", "◆"))[:2], "cmd": str(b["cmd"])[:2000]})
    os.makedirs(CONF, exist_ok=True)
    json.dump(clean, open(FORGE, "w"), indent=1, ensure_ascii=False)
    return clean


def start_job(name, cmd, timeout=900, kind="forge"):
    jid = secrets.token_hex(4)
    job = {"id": jid, "name": name, "state": "running", "out": "", "code": None, "t0": time.time(), "kind": kind}
    with JOBS_LOCK:
        JOBS[jid] = job
        for k in sorted(JOBS, key=lambda k: JOBS[k]["t0"])[:-20]: JOBS.pop(k, None)
    say(f"forge: {name}")
    def go():
        try:
            p = subprocess.Popen(["bash", "-lc", cmd], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                 start_new_session=True, cwd=os.path.expanduser("~"), env={**os.environ, "TERM": "dumb", "NO_COLOR": "1"})
            def kill():  # the whole group, so nothing the job started lives on
                try: os.killpg(p.pid, signal.SIGKILL)
                except ProcessLookupError: pass
            killer = threading.Timer(timeout, kill); killer.daemon = True; killer.start()
            for line in p.stdout:
                line = re.sub(r"\x1b\[[0-9;?]*[A-Za-z]", "", line)
                job["out"] = (job["out"] + line)[-65536:]
            p.wait(); killer.cancel()
            job["code"] = p.returncode
            job["state"] = "done" if p.returncode == 0 else "failed"
        except Exception as e:
            job["out"] += f"\n{e}"; job["state"] = "failed"
        if kind == "rip":
            saved = re.findall(r"◆ saved (.+)", job["out"])
            title = os.path.basename(saved[-1]).rsplit(".", 1)[0] if saved else name
            notify("Sith Music: " + ("ripped" if job["state"] == "done" else "rip failed"), title if saved else job["out"].strip()[-120:])
        elif time.time() - job["t0"] > 15:
            notify(f"Forge: {name} {job['state']}", job["out"].strip()[-120:])
    threading.Thread(target=go, daemon=True).start()
    return jid


def rip(text, folder=None):
    """download the audio of the first YouTube/SoundCloud link in text as MP3 (sith-rip)"""
    m = re.search(r"https?://\S+", str(text or ""))
    if not m: return None
    url = m.group(0)
    folder = re.sub(r"[^\w .()&+-/]", "", str(folder or "Documents/Music")).replace("..", "").strip("/ ")[:120] or "Documents/Music"
    say(f"rip: {url} -> {folder}")
    if not shutil.which("sith-rip"):
        return start_job(url, "echo \"sith-rip isn't installed in this Linux, so links can't be turned into MP3s\"; exit 127", kind="rip")
    return start_job(url, "sith-rip " + shlex.quote(url) + " " + shlex.quote(folder), timeout=1800, kind="rip")


def share_watch():
    """a YouTube/SoundCloud link shared to Linux (~/Downloads/shared-*.txt) gets ripped too"""
    seen = set(glob.glob(os.path.expanduser("~/Downloads/shared-*.txt")))
    while True:
        time.sleep(2)
        for f in sorted(set(glob.glob(os.path.expanduser("~/Downloads/shared-*.txt"))) - seen):
            seen.add(f)
            try: m = RIP_RE.search(open(f, errors="ignore").read())
            except Exception: m = None
            if m: rip(m.group(0))


class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def reply(self, code, obj):
        b = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def authed(self):
        if self.headers.get("X-Sith") != TOKEN:
            self.reply(403, {"error": "bad token: run sith-bridge serve again so the app gets the new key"})
            return False
        return True

    def do_GET(self):
        if self.path == "/alive": return self.reply(200, {"server": True, "adb": bool(device())})
        if not self.authed(): return
        if self.path == "/ping": return self.reply(200, {"ok": True, "device": device()})
        if self.path == "/forge": return self.reply(200, {"buttons": forge_load()})
        if self.path.startswith("/job/"):
            j = JOBS.get(self.path[5:])
            if not j: return self.reply(404, {"error": "no such job"})
            return self.reply(200, {k: j[k] for k in ("id", "name", "state", "out", "code")})
        if self.path == "/rips":
            rips = sorted((j for j in JOBS.values() if j.get("kind") == "rip"), key=lambda j: -j["t0"])
            return self.reply(200, {"rips": [{"id": j["id"], "name": j["name"], "state": j["state"],
                                              "line": (j["out"].strip().splitlines() or [""])[-1][-160:]} for j in rips]})
        if self.path == "/pkgs":
            if not device(): return self.reply(503, {"error": "adb is down: arm DEBUG"})
            return self.reply(200, pkgs())
        self.reply(404, {"error": "unknown"})

    def do_POST(self):
        if not self.authed(): return
        try:
            body = json.loads(self.rfile.read(int(self.headers.get("Content-Length", "0") or 0)) or b"{}")
        except Exception:
            return self.reply(400, {"error": "bad json"})
        if self.path == "/forge":
            return self.reply(200, {"buttons": forge_save(body.get("buttons", []))})
        if self.path == "/run":
            if body.get("ask"):
                q = str(body["ask"])[:4000]
                return self.reply(200, {"job": start_job("Claude", "claude -p " + shlex.quote(q), timeout=600)})
            b = next((b for b in forge_load() if b["id"] == body.get("id")), None)
            if not b: return self.reply(404, {"error": "no such button"})
            return self.reply(200, {"job": start_job(b["name"], b["cmd"])})
        if self.path == "/rip":
            return self.reply(200, {"job": rip(body.get("url", ""), body.get("folder"))})
        if self.path in ("/freeze", "/thaw", "/remove", "/restore"):
            if not device(): return self.reply(503, {"error": "adb is down: arm DEBUG"})
            return self.reply(200, {"results": act(self.path[1:], body.get("pkgs", []))})
        self.reply(404, {"error": "unknown"})


def push_token(app=APP):
    code, out = adb("shell", "am", "broadcast", "-n", f"{app}/.BridgeReceiver", "-a", f"{app}.TOKEN",
                    "--es", "token", TOKEN, "--ei", "port", str(PORT), timeout=15)
    if app == MUSIC: return "result=77" in out  # the music app answers 77, so an absent app isn't "keyed"
    return "result=0" in out or "Broadcast completed" in out


def keeper(connect_cmd):
    """reconnect adb whenever it drops; hand the app its key on every (re)connect"""
    was = None
    music_keyed, music_try = False, 0
    me = os.path.abspath(__file__)
    born = os.path.getmtime(me)
    while True:
        # Claude updated the server: restart in place, same window
        try:
            if os.path.getmtime(me) != born:
                say("server updated, restarting…")
                srv.server_close()
                os.execv(sys.executable, [sys.executable, "-I", me, *sys.argv[1:]])
        except Exception:
            pass
        d = device()
        if not d:
            try: subprocess.run(connect_cmd, capture_output=True, timeout=120)
            except (OSError, subprocess.SubprocessError) as e: say(f"couldn't connect, trying again: {e}")
            d = device()
        if d and d != was:
            say(f"bridge up: {d}")
            say("app keyed" if push_token() else "couldn't reach the app (is Sith Panels installed?)")
            music_keyed = False
            notify("Sith bridge online", "Purge and Linux powers are live")
        if d and not music_keyed and time.time() - music_try > 30:
            music_try = time.time()
            music_keyed = push_token(MUSIC)
            if music_keyed: say("Sith Music keyed: share a video to it to rip MP3s")
        if not d and was: say("bridge down: arm DEBUG on the phone and I'll reconnect")
        was = d
        time.sleep(5)


if __name__ == "__main__":
    TOKEN = token()
    try:
        srv = ThreadingHTTPServer(("127.0.0.1", PORT), H)
    except OSError:
        say("the bridge server is already running (another window has it). Nothing to do.")
        sys.exit(0)
    say(f"Sith bridge server on 127.0.0.1:{PORT}. Keep this window open. Ctrl+C stops.")
    threading.Thread(target=share_watch, daemon=True).start()
    threading.Thread(target=keeper, args=(sys.argv[1:] or ["sith-bridge", "connect"],), daemon=True).start()
    try: srv.serve_forever()
    except KeyboardInterrupt: say("server stopped")
