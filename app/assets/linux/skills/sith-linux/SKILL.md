---
name: sith-linux
description: Use when working in Sith Linux, the Ubuntu inside the Sith OS Android launcher - installing programs, running servers, moving files to and from the phone, choosing or updating Claude, agy, Codex or the local model, or when something that works on a normal Linux fails here (systemd, docker, ping, mount, chown, hard links, /sdcard, sudo, ports, background jobs, killed processes).
---

# Sith Linux

Ubuntu 24.04 in the private folder of the Android app Sith OS, run by **proot**. proot is a program that stands between every process and the
kernel and rewrites file paths and user ids. There is no virtual machine, no second kernel and no real root. That one fact explains almost
every surprise.

## First, look

```bash
cat /etc/os-release | head -2; uname -m; id -un; free -m | sed -n 2p; df -h / | tail -1; nproc
ls ~ ~/widgets 2>/dev/null; command -v claude agy codex ollama node adb
```

| You see | It means |
|---|---|
| `aarch64` | 64-bit phone: every tool here works |
| `armv7l` / `armv8l` with `dpkg --print-architecture` = `armhf` | 32-bit: no Claude, agy, Codex, Node or local model |
| `id -un` = `root` | Root of this Linux only. It can't touch Android (see sith-android) |
| Less than 400 MB "available" | Close apps before big builds or the local model |

## What is different here

| Normal Linux | Here | Do this instead |
|---|---|---|
| `sudo x` | You are root already, `sudo` isn't installed | `x` |
| `systemctl`, services, timers | No systemd | Run the program in a tab of its own, in the foreground |
| `cron` | Not running | A loop in a tab: `while :; do job; sleep 600; done` |
| `docker`, `podman`, `lxc`, `snap`, `flatpak` | Impossible: they need kernel features apps don't get | Install with `apt`, a release tarball, `npm` or `pip` |
| `mount`, `modprobe`, `iptables`, `tcpdump` | Impossible | Nothing in Linux; some have an Android way (sith-android) |
| `ping` | Often refused | `curl -sS -o /dev/null -w '%{http_code} %{time_total}s\n' https://example.com` |
| Ports below 1024 | Refused | Use 1024 and up, bound to `127.0.0.1` |
| Hard links | Imitated with hidden links | Works; `cp` a folder with `cp -a`, never move `/var/lib/proot` |
| Chromium, Electron | Need `--no-sandbox`, no screen | Headless only |
| `/proc/stat`, `uptime`, `top` totals | Made up when Android hides them | Don't base decisions on them; `free` and `df` are real |
| `strace`, `gdb` | Clash with proot, which uses the same kernel feature | Logging, `bash -x`, `python -X faulthandler` |

## Commands that belong to Sith Linux

| Command | What it does |
|---|---|
| `sith-setup` | Installs the basics; run again if the first start was cut off. `sith-setup again` repeats it |
| `sith-get claude\|codex\|agy\|node\|adb\|ffmpeg` | Installs or updates one tool |
| `claude` `codex` `agy` | Install themselves the first time, then start |
| `sith-ai` | The free model that runs on the phone: `setup`, `ask`, `chat`, `widget`, `loop` |
| `sith-widget` | `list`, `check`, `new`, `remove` for cards on the left page (skill sith-widgets) |
| `sith-loop FILE` or `-` | Sends drums and notes to Synthia (skill sith-music) |
| `sith-revan` | `start`, `run`, `status`, `stop`: runs Android commands as its shell user (skill sith-android) |
| `sith-bridge` | adb over wireless debugging: pair, connect, install, screenshots |
| `sith-import` | The user picks a file on the phone; it arrives in `~/import` |
| `xdg-open https://…` | Opens the phone's browser. Works only while Sith OS is on screen |
| `sith-skills` | Puts these skills back in place for all three AIs |

## Files

| Place | What |
|---|---|
| `~` = `/root` | The user's home. Survives app updates and "Reinstall Linux" |
| everything else | Survives updates, is replaced by "Reinstall Linux" |
| `/tmp` | Real storage, not memory. Clean up after yourself |
| `/sdcard` | The phone's storage, once the owner allows it: Death Star > Phone storage, then open a new tab. Until then `sith-import` brings files in |
| `/run/sith` | The doorbell to the launcher. Use the commands above, not the folder |

**Uninstalling Sith OS deletes all of this.** Anything that matters needs a copy elsewhere: a git remote is best.

## Programs that must keep running

Every tab has its own processes; closing a tab ends them. While any tab is open Android shows "Linux is running" and leaves it alone, also with the
screen off. Start long jobs in the foreground of a tab and say so to the user. `nohup x &` lives exactly as long as the app's Linux does, no longer.

If tabs die by themselves, Android's phantom process killer is the usual cause: see sith-android, "Processes that vanish".

## Installing well

1. `apt-get update && apt-get install -y --no-install-recommends NAME`. Recommended extras are off by default here to save space.
2. Not in apt, or too old: a release for `linux-arm64` / `aarch64`. Prefer `gnu` builds; `musl` static ones work too.
3. Python: `python3 -m venv ~/venv/NAME` and its own `pip` (`apt-get install -y python3-venv` first). Ubuntu refuses system-wide `pip`.
4. Node: `sith-get node`, then `npm i -g NAME` (goes to `~/.local`).
5. Check a download's checksum when one is published. Read an install script before running it.

Owners see these files in **Death Star**, the file manager (skill sith-files), and in Android's Files app as the drive DEATH STAR.

More: `references/levels.md` (seven levels, beginner to godlike), `references/recipes.md` (servers, git, backups, builds) and `references/trouble.md` (symptom to cause to fix).

## Working with the owner

- They may be new to Linux. Say what a command will do in one plain line before it, and what its result means after it.
- Ask before anything that deletes, publishes, sends, or uses a lot of mobile data (over about 100 MB).
- Check your work by running it. "It should work" isn't a result.
- Never print or store passwords, tokens or keys in files that get shared or committed.
