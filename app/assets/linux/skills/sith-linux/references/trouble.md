# Sith Linux: symptom, cause, fix

Work down: read the whole message, find it below, test the cause before applying the fix, change one thing at a time.

| Symptom | Likely cause | Check | Fix |
|---|---|---|---|
| `Temporary failure in name resolution` | No internet, or a VPN that hides DNS | `cat /etc/resolv.conf`; `curl -sS https://1.1.1.1 -o /dev/null && echo net ok` | Reconnect. If only names fail: `echo nameserver 8.8.8.8 > /etc/resolv.conf` |
| `TLS handshake timeout`, `408`, stalls | Weak mobile connection | `curl -o /dev/null -w '%{time_appconnect}\n' -sS https://github.com` several times | Retry; resume downloads with `curl -C -`; wait for Wi-Fi |
| `certificate is not yet valid` | Phone clock wrong | `date` | Set the time in Android |
| `dpkg was interrupted` | Setup cut off | | `dpkg --configure -a; apt-get -f install -y` |
| `Could not get lock /var/lib/dpkg/lock` | apt in another tab | `pgrep -a apt` | Wait for it. Remove nothing while it runs |
| `externally-managed-environment` | pip outside a venv | | `python3 -m venv ~/venv/x && ~/venv/x/bin/pip install …` |
| `Exec format error` | Program for another chip | `file PROGRAM`, `uname -m` | Get the `arm64`/`aarch64` build |
| `No such file or directory` for a file that exists | Missing loader: musl program, or 32-bit | `file PROGRAM` shows the interpreter | Get the `gnu` or a static build |
| `GLIBC_2.40 not found` | Built for a newer system | `ldd --version` (2.39 here) | Older release, static build, or build it here |
| `Bad system call`, exit 159 | Android forbids that kernel call | which program: last line of `bash -x` | Other version or tool; some have a flag (`--no-sandbox`) |
| `Killed`, exit 137 | Out of memory, or Android ended it | `free -m` right after | Fewer jobs, close apps, stop the local model: `sith-ai stop` |
| `Address already in use` | Old copy still running | `ss -ltnp` or `pgrep -a NAME` | End the copy you started, or use another port |
| `Permission denied` on `/sdcard` | Sith OS has no storage access | `ls /sdcard` | Death Star > Phone storage > allow, then a new tab; or `sith-import` |
| `Operation not permitted` for `chown`, `mknod` | proot can only pretend | | Usually harmless; skip with the tool's own flag |
| File watchers miss changes | Too many watches | | Use polling (`CHOKIDAR_USEPOLLING=1`) |
| Everything is slow in a folder with many small files | proot checks every path | | Work in `~`, keep `node_modules` small, use `rg` |
| Colors or boxes look wrong | Wrong `TERM` | `echo $TERM` | `export TERM=xterm-256color` |
| "Linux didn't start" | Broken files | Try again twice | "Reinstall Linux": the home folder stays, installed programs go |

## The tree for "it doesn't work"
1. Did it ever work here? No: check chip (`file`), memory, and the table of differences in SKILL.md. Yes: what changed since (`tail ~/.bash_history`, `git diff`)?
2. Does the smallest example work? Cut the command down until it does. The last thing removed is the suspect.
3. Is it the program, the network or the phone? Run it on a tiny local file; then with the network; then after closing other apps.
4. Still stuck after three tries: stop, write down what is known, search the exact message, and tell the owner plainly.
