---
name: sith-files
description: Use when finding, moving, copying, opening, editing, sharing, deleting or restoring files on a phone with Sith OS, when the owner asks about Death Star, the DEATH STAR drive in the Files app, the trash, /sdcard, Android/data, full storage, or why a file or folder can't be opened, changed or deleted.
---

# Death Star: files on Sith OS

One file manager for three worlds. Know which one a file lives in, and most questions answer themselves.

| Zone | Its top | Same place in a Linux tab | Who does the work | Can change |
|---|---|---|---|---|
| Phone storage | `/storage/emulated/0` | `/sdcard` | Sith OS, after "all files access" | Everything except other apps' folders |
| Linux home | `/root` | `~` | Sith OS | Everything |
| Linux core | `/` of Linux | `/` | Sith OS | `/root /home /opt /srv /tmp /mnt /media /usr/local`. Other files can be edited, not deleted |
| Bridge root | `/` of Android | `sith-revan run ls /` | Revan, as `shell` | `/sdcard`, with `Android/data`, and `/data/local/tmp` |
| Trash | - | `~/.deathstar`, `/sdcard/.deathstar` | Sith OS | Waits 30 days, then goes |

## Doing things

| Want | In Death Star | From Linux |
|---|---|---|
| Open the manager | App library > Death Star | `sith-widget` button `"open": "star"` |
| What fills the phone | Tap the station | `du -xhd1 /sdcard \| sort -h \| tail` |
| Pick several | Hold one, tap the rest; More > Pick all | globs |
| Move between zones | Pick > Move, open the folder, Move here | `mv ~/a /sdcard/Download/` |
| Edit text | Tap it, Save | `nano FILE` |
| Terminal in this folder | New > Terminal in this folder | `cd` |
| Share | Pick > More > Share | - |
| Undo a delete | Trash > pick > Bring back | `ls ~/.deathstar` (`time~name`) |
| App's private files on storage | Bridge root > sdcard > Android > data | `sith-revan run ls /sdcard/Android/data/PACKAGE` |
| Reach Linux from any app | Files app > menu > DEATH STAR | - |

## When it says no

| Message | Reason | Way out |
|---|---|---|
| Android keeps this folder closed | `Android/data` and `Android/obb` are shut to all apps | Same folder through Bridge root |
| That belongs to Linux itself | Deleting it would break Linux | `apt-get remove PACKAGE` takes programs out cleanly |
| That belongs to Android itself | Outside what `shell` may change | Nothing without real root; it wouldn't free usable space |
| Android doesn't allow that | The system refused the shell user too | Look whether the app has its own export |
| Revan is asleep | Phone restarted or Sith OS updated | `sith-revan start` |
| Links to folders were left out | Phone storage can't hold Linux links | `tar czf` the folder first, move the archive |

## Rules for an AI working on someone's files

1. **Look, then act.** `ls -la` the source and the target before any `mv`, `cp` or `rm`. Say how many files and how much.
2. **Never `rm -rf` the owner's things.** From a tab nothing goes to the trash. Move to a dated folder and let the owner delete it.
3. Copy, compare, then delete the original: `cp -a A B && diff -rq A B`.
4. Phone storage has no permissions, no links, and treats `A.txt` and `a.txt` as one name. Keep code in `~`, finished things in `/sdcard`.
5. Photos, messages and documents are private: open only what the task needs, and repeat none of it.

`references/levels.md`: seven levels, beginner to godlike. `board.md`: a board for a clean-up.
