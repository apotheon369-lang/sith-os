# Files, in seven levels

Each level has what you can do, how, a drill, and a test. Move on when the test passes without looking.

## 1. Beginner: find your way
**You can** tell the three worlds apart and open anything.
| Learn | Do |
|---|---|
| Zones | Open each once. The line of names on top shows where you are; tap one to jump back |
| Kinds | Photos, Videos, Music, Documents, Apps, Biggest find files wherever they lie |
| Open | Tap. Text opens here, the rest in the app for it |
| Delete and undo | Hold, Delete, then Trash > Bring back |

**Drill:** make a folder "Test", a text file in it, write a line, delete it, bring it back.
**Pass when** you did that in under a minute.

## 2. Adept: keep order
**You can** move things between zones and stop filling the phone.
- One home for each kind: `Documents`, `Pictures/Year`, `Music`, `~/projects`. Downloads is a doorstep: empty it weekly.
- Names that sort: `2026-12-15 rent.pdf`. Year first, no `final2`.
- Copy keeps the original, Move doesn't. Between zones Move copies first and deletes after.

**Drill:** bring Downloads down to nothing: each file moved, shared or deleted.
**Pass when** Downloads is empty and you can find any of the files in three taps.

## 3. Advanced: the terminal does the boring part
**You can** handle a thousand files as easily as one.
```bash
find /sdcard/Download -type f -mtime +60 -printf '%s\t%p\n' | sort -n | tail       # old and big
cd /sdcard/Pictures && mkdir -p 2025 && find . -maxdepth 1 -type f -newermt 2025-01-01 ! -newermt 2026-01-01 -exec mv -n -t 2025 {} +
for f in *.jpeg; do mv -n "$f" "${f%.jpeg}.jpg"; done
```
| Habit | Why |
|---|---|
| `-n` on `mv` and `cp` | Never writes over a file |
| Quotes round `"$f"` | Names have spaces |
| `find … -print` first, the action second | See the list before it happens |

**Drill:** sort a folder of 50 photos into years. **Pass when** the count before equals the count after: `find . -type f | wc -l`.

## 4. Expert: nothing is ever lost
**You can** prove that a copy is whole, and bring back last week.
```bash
cd ~/projects && find . -type f -print0 | sort -z | xargs -0 sha256sum > /tmp/a.sum        # fingerprint
cd /sdcard/Documents/backup && sha256sum -c --quiet /tmp/a.sum && echo whole
tar czf "/sdcard/Documents/home-$(date +%F).tgz" -C ~ --exclude=node_modules --exclude=.cache projects && tar tzf /sdcard/Documents/home-*.tgz | tail -3
```
- 3-2-1: three copies, two kinds of places, one outside the house. The phone counts as one, whatever is on it.
- A backup nobody has restored is a hope. Unpack it somewhere and open a file.
- Logins don't belong in it: leave out `.claude/.credentials.json`, `.codex/auth.json`, `.gemini`, `.ssh`.

**Pass when** you deleted a test project and restored it, checksums equal.

## 5. Arcane: the walls between worlds
**You can** explain why a file behaves differently in each zone.
| Place | Really | So |
|---|---|---|
| `/sdcard` | A view made by Android over `/data/media/0` | No links, no owners, no `chmod`, big and small letters alike |
| Linux home | Plain folder in Sith OS's private space | Only Sith OS sees it; uninstalling deletes it |
| Hard links in Linux | proot turns them into links to `.l2s.` files | Copy with `cp -a`; Death Star hides the helpers |
| `Android/data/APP` | That app's corner of shared storage | Apps can't look, `shell` can |
| `/data/data/APP` | Each app's private room | Only that app, or real root |
| `/system`, `/vendor` | Sealed and checked at every start | Read only, also for Revan |

A moved file keeps its content, not always its date, its "run" mark or its links. `tar` keeps all of them: pack before crossing.
**Drill:** `tar` a folder with a link and a script to `/sdcard`, unpack it in `~/t`, compare with `diff -r` and `ls -l`.
**Pass when** you can predict the result before you run it.

## 6. Elite: files that look after themselves
**You can** build small machines for it.
```bash
# twins: same size first, then same checksum. Prints groups, deletes nothing
find /sdcard/DCIM /sdcard/Pictures -type f -size +100k -printf '%s %p\n' | sort -n | awk '{s=$1;$1="";if(s==p){if(!f)print l;print;f=1}else f=0;p=s;l=$0}' | sed 's/^ //' | tr '\n' '\0' | xargs -0 -r sha256sum | sort | uniq -w64 --all-repeated=separate
# a watcher in its own tab: new PDFs go where they belong
while :; do find /sdcard/Download -maxdepth 1 -name '*.pdf' -mmin +1 -exec mv -n -t /sdcard/Documents/ {} +; sleep 60; done
```
- A number on the left page: free space with a history (skill sith-widgets, recipe 12).
- Git for everything you write: `git init`, a private remote, one commit a day. It remembers each version.
- Every machine writes down what it did: `>> ~/files.log`.

**Pass when** one of your machines ran for a week and its log has no surprise.

## 7. Godlike: storage as a design
**You can** lose the phone today and be working again tonight.
| Question | The godlike answer |
|---|---|
| What exists? | One page that lists each kind of thing, its one true place and its copies |
| What if the phone dies? | Photos and documents are elsewhere since last night; projects are in git; the steps to rebuild are written down |
| What if I delete the wrong thing? | Trash, then yesterday's backup, then git. Tried, not assumed |
| What if a backup is wrong? | Checksums are made on one side and checked on the other |
| What may go? | Rules, not moods: downloads after 60 days, logs after 7 |
| Who else can read it? | Private things are encrypted before they leave: `tar cz DIR \| gpg -c > x.gpg` |

**The trial:** on a second device, with only your page and your backups, rebuild your projects and open ten chosen files. Time it. Everything missing is the next thing to fix.
**You're there when** the trial bores you.
