# Android from the inside, in seven levels

## 1. Beginner: know your phone
**You can** fix the everyday with Android's own switches.
| Trouble | First |
|---|---|
| An app misbehaves | App info > Force stop. Then its update. Then Storage > Clear **cache**. "Clear data" deletes what it saved |
| Phone slow | Restart. Free 10% of storage |
| Battery | Settings > Battery > usage: one app, or the screen? |
| Wrong app opens links | App info > Open by default |

**Pass when** you tried the mild fix first three times in a row.

## 2. Adept: wake Revan, read the phone
**You can** ask Android questions.
```bash
sith-revan start
sith-revan run dumpsys battery
sith-revan run pm list packages -3                                   # apps you installed
sith-revan run sh -c 'dumpsys window | grep mCurrentFocus'           # what's on screen
sith-revan run settings get global window_animation_scale
```
Reading changes nothing. `set`, `put`, `clear`, `uninstall`, `grant` do: write the old value down first.
**Pass when** you named the five apps using most memory, from the terminal.

## 3. Advanced: lighter and faster
**You can** debloat and tune, with a way back for every step.
- Kylo, tab Safe, five apps a day. Use the phone between.
- Animations at 0.5, ad-blocking DNS, background limits for apps that don't message you (`settings.md`).
- A file `~/phone-changes.md`: date, command, old value, how to undo.

**Drill:** measure free memory and one app's start before and after: `sith-revan run am start -W -n PACKAGE/ACTIVITY` prints `TotalTime`.
**Pass when** you can undo everything from your file alone.

## 4. Expert: find the true cause
**You can** read a crash and say who is at fault.
| Evidence | Where |
|---|---|
| Java crash | `logcat -b crash -d` : last `Caused by`, first line of the app's own package |
| Ended by the system | `dumpsys activity exit-info PACKAGE`: reason, importance, memory |
| Froze | `dumpsys activity anr`: what the main thread waited for |
| Drain | `dumpsys batterystats --charged`: wake locks, jobs, radio |
| Slow drawing | `dumpsys gfxinfo PACKAGE framestats`: frames over 16 ms |
| Memory | `dumpsys meminfo PACKAGE`: Java, native, graphics, each apart |

**Method:** clear the log > make it happen once > read > one guess > one change > make it happen again.
**Pass when** you wrote a bug report its maker could act on: steps, expected, seen, log, versions.

## 5. Arcane: the machine under the glass
**You can** explain why something is forbidden, not only that it is.
- **Every app is a Linux user.** `u0_a298` is user 0, app 298. Its room is `/data/user/0/PACKAGE`.
- **Binder** carries nearly all talk between apps and system. `dumpsys` asks services there; `service list` names them.
- **Three locks in a row:** Linux user, SELinux label, permission. `shell` passes more of them than apps, root passes the first only. `avc: denied` in the log is the second lock.
- **Zygote** is the half-started app all others are copied from. That's why apps open fast.
- **Verified boot:** each stage checks the next one's signature. An unlocked bootloader stops the checking, and tells everyone it did.
- **Doze, standby buckets, phantom processes**: three separate hunters of background work. Know which one shot: `dumpsys deviceidle`, `am get-standby-bucket PACKAGE`, `logcat | grep phantom`.

**Drill:** follow one tap from `getevent -l` through `dumpsys input` to the app's log.
**Pass when** you can say for any wish: app, shell, or root, and which lock says so.

## 6. Elite: build for Android with your hands
**You can** make, sign and debug apps without Android Studio.
| Piece | Know |
|---|---|
| APK | Zip of code (`dex`), manifest, resources, libraries, signature |
| Signature | Same key or no update, ever. Two copies of the key, never public |
| Lifecycle | Android may end you at any moment after `onStop`. Save before |
| Threads | 16 ms (90 Hz: 11) for a frame. Disk and network elsewhere |
| Powers through shell | `app_process` runs your class as `shell`. Revan is made like this: a key, a check from both sides, a local port, few requests |
| Trust | Every exported door is open to every app. Close it or check who knocks |

**Pass when** your app ran a week on someone else's phone, of another make, without a crash.

## 7. Godlike: choose your power, carry its weight
**You can** shape a phone into a thing of your own, and know where to stop.
- Own the whole surface: launcher, keyboard, files, bridge, voice. Each replaceable, each removable without harm.
- **Threat model before feature.** Who would misuse it, what would they gain, what stops them? No answer, no feature.
- **Least power.** An app's right before shell, shell before root. Real root only on a phone bought for it.
- A phone you may brick, beside the one you live with. Custom ROMs, kernels and boot images belong there: start with the LineageOS build guide for a supported device and a PC.
- Give back: a fixed bug, a clear write-up, a tool others can check because the source is open.

**The trial:** set up a second-hand, officially unlockable phone from nothing to your own system, write the guide, and have somebody else follow it successfully.
**You're there when** people trust you with their phone, and you say no to the risky half of what they ask.
