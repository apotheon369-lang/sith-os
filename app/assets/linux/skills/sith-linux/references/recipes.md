# Sith Linux recipes

## A web page on the phone
```bash
mkdir -p ~/site && cd ~/site && echo '<h1>Hi</h1>' > index.html
python3 -m http.server 8080 --bind 127.0.0.1     # leave this tab open
```
Open `http://127.0.0.1:8080` in the phone's browser. With `--bind 0.0.0.0` everyone on the same Wi-Fi can see the folder: only on purpose.

## Git and GitHub
```bash
git config --global user.name "NAME"; git config --global user.email "ID+NAME@users.noreply.github.com"
git config --global init.defaultBranch main
```
Sign in with `gh auth login` (`apt-get install -y gh`), never by pasting a token into a file. Before the first push: `git status`, then look for keys:
```bash
git diff --cached --name-only | grep -Ei 'keystore|\.jks|\.env|token|secret|credentials'
```
Anything it prints should not be pushed.

## A copy of what matters
```bash
tar czf /tmp/home-$(date +%F).tgz -C ~ --exclude='*/node_modules' --exclude='*/.venv' --exclude=.cache --exclude=.ollama .
```
It contains logins. Keep it private, or leave out `.claude/.credentials.json`, `.codex/auth.json`, `.gemini` and `.config/gh`.

## Building things
| Kind | Packages | Notes |
|---|---|---|
| C, C++ | `build-essential cmake pkg-config` | `make -j2`: more jobs run out of memory |
| Rust | `rustup` from rustup.rs | `CARGO_BUILD_JOBS=2`; big crates take long |
| Go | tarball from go.dev, `linux-arm64` | fine |
| Java | `openjdk-17-jdk-headless` | `-Xmx512m` |
| Android APK | JDK, `android.jar`, `d8.jar`, `apksigner.jar`, python3-pil | No Gradle needed; aapt2 has no arm64 Linux build |
| Headless browser | `chromium` isn't in apt for real (it's a snap stub) | Use Playwright's arm64 build with `--no-sandbox` |

## Room on the disk
```bash
df -h / | tail -1; du -xhd1 ~ /opt /usr 2>/dev/null | sort -h | tail -15
apt-get clean; rm -rf ~/.cache/* /tmp/*; npm cache clean --force 2>/dev/null
```

## The four AIs
| | Start | One answer, no chat | Needs | Good at |
|---|---|---|---|---|
| Claude | `claude` | `claude -p "…" --output-format text` | Account, internet | Long work on files, code, careful reasoning |
| Antigravity | `agy` | `agy -p "…" --output-format text` | Google account, internet | Files, fast answers |
| Codex | `codex` | `codex exec --skip-git-repo-check "…"` | OpenAI account, internet | Code |
| Local | `sith-ai chat` | `sith-ai ask "…"` | Nothing | Private, offline, small jobs: widgets, loops, rewording |

Teach the local one a skill with `sith-ai ask -s widgets "…"`; `--best` makes it judge and rewrite its own answer.
