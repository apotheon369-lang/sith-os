---
name: sith-android
description: Use when debugging the Android side of the phone from Sith Linux - app crashes, logcat, adb, wireless debugging, pairing, battery drain, slow or disappearing apps, installing APKs, removing built-in apps, Revan, Kylo, permissions, or any question about root, bootloader, Magisk, Knox or what is possible without root.
---

# Android from Sith Linux: debugging and root

## Three kinds of power. Know which one you have

| | Linux root | Android shell (Revan, adb) | Android root |
|---|---|---|---|
| Who you are | `root` in proot, really the app's own user | user `shell`, id 2000 | user 0, the real thing |
| How to get it | Always, in every tab | `sith-revan start`, over Wireless debugging | Unlocked bootloader and a patched boot image |
| Read other apps' data | No | No | Yes |
| Install, remove, freeze apps | No | Yes, for this user | Yes |
| Change hidden settings | No | Most of them | All |
| See logs of all apps | No | Yes | Yes |
| Edit system files | No | No | Yes, until the next update |
| Risk | None to Android | Small: nearly everything can be undone | Large: data loss, no banking apps, warranty |
| Survives a restart | Yes | No: wake Revan again | Depends |

**Say this plainly when the owner asks for root:** `whoami` printing `root` in Sith Linux is not root on the phone. Most things people want root for work
with the Android shell. See `references/root.md` before saying more than that.

## Revan: the bridge that is ours

Revan is part of Sith OS. It is a small server that `sith-revan start` launches as the Android user `shell`. Kylo, Death Star's Bridge root and these commands use it. After that
no Wi-Fi and no wireless debugging are needed until the phone restarts.

```bash
sith-revan start                         # once after each restart; the first time it asks for the pairing code
sith-revan status                        # Awake, as Android user 2000
sith-revan run pm list packages -3       # any Android command; words stay whole, so spaces are safe
sith-revan run sh -c 'dumpsys battery | grep level'      # pipes need sh -c
sith-revan stop
```

| Fact | Detail |
|---|---|
| Who may use it | Only Sith OS and its Linux: both sides prove they know a key in `/run/sith/revan.key`. Never print, copy or share that file |
| Where it listens | `127.0.0.1:47218`, never the network |
| What it can't do | Anything needing real root. "Permission denied" from Revan is Android's last word |
| "Revan is asleep" | The phone restarted, Sith OS was updated, or Android ended it: `sith-revan start` |
| It doesn't wake | `adb shell cat /data/local/tmp/revan.log` |

Use `sith-revan run X` wherever this skill says `adb shell X`. `adb` itself is still needed for `install`, `logcat` in bulk, `pull` and `push`.

## Connect with adb

```bash
sith-get adb                  # once
sith-bridge pair              # once: asks for the address and six-digit code from
                              # Settings > Developer options > Wireless debugging > Pair device with pairing code
sith-bridge connect           # after every restart of wireless debugging
sith-bridge status
adb shell id                  # uid=2000(shell) means you are in
```

| Trouble | Cause | Fix |
|---|---|---|
| No Developer options | Hidden | Settings > About phone > Software information, tap Build number seven times |
| `failed to connect`, times out | Wireless debugging only runs on **Wi-Fi** | `ip -4 addr`: only `rmnet` or `ccmni` means mobile data. Join Wi-Fi |
| Worked yesterday | The port changes each time | `sith-bridge connect` finds the new one |
| `device offline` | Stale connection | `adb disconnect; sith-bridge connect` |
| `unauthorized` | Pairing was revoked | `sith-bridge pair` again |
| `more than one device` | Same phone listed twice | `export ANDROID_SERIAL=$(adb devices \| awk 'NR>1&&$2=="device"{print $1;exit}')` |
| Pairing code refused | It expires, and only works while its window is open | Split screen: settings above, terminal below |

Wireless debugging lets anyone paired control the phone. Tell the owner to switch it off when finished, and never to use it on public Wi-Fi.

## Find out why an app crashes

```bash
adb logcat -c                                              # empty the log
# the owner makes it crash now
adb logcat -d -v time AndroidRuntime:E '*:S' | tail -40    # Java crashes
adb logcat -d -b crash -v time | tail -60                  # native crashes too
adb shell dumpsys activity exit-info PACKAGE | head -40    # why Android ended it
```

Read a Java crash from `FATAL EXCEPTION`: the last `Caused by:` is the reason, and the first line below it that names the app's own package is the place.

| In the log | Meaning | Next |
|---|---|---|
| `NullPointerException`, `IllegalStateException` | Bug in the app | Update or report it; clear its data as a last try |
| `OutOfMemoryError`, `am_kill … lowmem` | Not enough memory | Close apps, restart |
| `SecurityException: … permission` | Missing permission | Grant it in App info |
| `ANR in PACKAGE` | Froze for five seconds | `adb shell dumpsys activity anr \| head -60` |
| `SIGSEGV`, `signal 11` | Native crash | App or system update; WebView update if it names `libwebviewchromium` |
| `Trimming phantom processes` | Too many child processes | "Processes that vanish" below |
| `UnsatisfiedLinkError` | App built for another chip | The right APK |

## Quick looks

| Question | Command |
|---|---|
| What is on screen | `adb shell dumpsys window \| grep mCurrentFocus` |
| Version of an app | `adb shell dumpsys package PACKAGE \| grep -m1 versionName` |
| Package name of an app | `adb shell pm list packages \| grep -i WORD` |
| What drains the battery | `adb shell dumpsys batterystats --charged \| grep -A25 'Estimated power'` |
| Battery health and heat | `adb shell dumpsys battery` (temperature is tenths of a degree) |
| Hungriest apps | `adb shell dumpsys meminfo \| sed -n '/Total PSS by process/,/^$/p' \| head -20` |
| What keeps it awake | `adb shell dumpsys power \| grep -A12 'Wake Locks'` |
| A picture of the screen | `sith-bridge shot` |
| Everything, for a report | `adb bugreport` (big, and full of private data: don't share it unread) |

## Processes that vanish

Android 12 and later end child processes of apps when there are more than 32 in all. Terminals feel it first.
```bash
adb logcat -d | grep -i 'phantom' | tail
adb shell settings put global settings_enable_monitor_phantom_procs false     # stops it
adb shell settings delete global settings_enable_monitor_phantom_procs        # undoes that
```

## Apps: install, freeze, remove, restore

| Do | Command | Undo |
|---|---|---|
| Install or update | `sith-bridge install app.apk` | uninstall |
| Stop it now | `adb shell am force-stop PACKAGE` | open it |
| Freeze, data kept | `adb shell pm disable-user --user 0 PACKAGE` | `adb shell pm enable PACKAGE` |
| Remove a built-in app for this user | `adb shell pm uninstall --user 0 PACKAGE` | `adb shell cmd package install-existing PACKAGE` (its data is gone) |
| Empty it | `adb shell pm clear PACKAGE` | **nothing: all its data is gone** |

Easier for the owner: **Kylo** in the app library does removal and restoring with advice on each app. It works through Revan.
Removing an app the **user installed** can't be undone this way. Ask first, always.

`references/levels.md` has seven levels, beginner to godlike. `references/packages.md` has what must never be removed, and degoogling in safe steps. `references/settings.md` has useful hidden settings and how to undo each.

## Rules

1. Read before you change: print the old value and write it down, so it can be put back.
2. One change, then test. Never paste a list of removals from the internet.
3. Never touch the lock screen, accounts, payment or the SIM by script. Never type or ask for the owner's PIN, pattern or codes.
4. Other people's phones only with that person there and agreeing.
