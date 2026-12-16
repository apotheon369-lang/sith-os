# Sith Linux, in seven levels

## 1. Beginner: the terminal is a conversation
**You can** look around, make things, and stop what runs.
| Say | It does |
|---|---|
| `pwd`, `ls -la`, `cd NAME`, `cd ..` | Where am I, what's here, go in, go up |
| `cat FILE`, `less FILE` (q leaves) | Read |
| `nano FILE` (Ctrl+O saves, Ctrl+X leaves) | Write |
| `mkdir A`, `cp A B`, `mv A B` | Make, copy, move or rename |
| Tab, arrow up, Ctrl+C, Ctrl+R | Finish my word, last command, stop, search what I typed |

**`rm` has no trash.** Move to `~/old` instead while learning.
**Drill:** make `~/notes`, three files in it, read them with one command. **Pass when** you needed no mouse and no help.

## 2. Adept: programs and pipes
**You can** install what you need and join small tools.
```bash
apt-get update && apt-get install -y --no-install-recommends jq tree
curl -s https://api.github.com/repos/ollama/ollama | jq '.stargazers_count'
history | awk '{print $2}' | sort | uniq -c | sort -rn | head        # what I use most
```
`|` hands output on, `>` writes a file **over the old one**, `>>` adds, `2>&1` takes the errors too, `&&` goes on only if it worked.
**Drill:** count the words in all your notes and list the five longest files. **Pass when** it's one line.

## 3. Advanced: scripts and git
**You can** teach the machine a job once.
```bash
#!/usr/bin/env bash
set -euo pipefail                       # stop at the first fault
src=${1:?usage: backup FOLDER}          # say what is missing
out=~/backups/$(basename "$src")-$(date +%F).tgz; mkdir -p ~/backups
tar czf "$out.part" -C "$(dirname "$src")" "$(basename "$src")" && mv "$out.part" "$out"   # whole or not at all
echo "$(du -h "$out" | cut -f1)  $out"
```
- Quote every `"$variable"`. Run `shellcheck` (`apt-get install -y shellcheck`) on all you write.
- Git: `init`, `add -p`, `commit -m "why"`, `log --oneline`, `restore FILE`, `switch -c idea`. Commit small, push often.

**Pass when** a script of yours survived a name with spaces, a missing folder and being run twice.

## 4. Expert: servers, languages, trouble
**You can** run your own services and find any fault by method.
| Tool | Question it answers |
|---|---|
| `ss -ltnp` | Who listens where |
| `curl -v`, `curl -w '%{http_code} %{time_total}\n'` | What does it really answer |
| `bash -x`, `python3 -X dev` | Which line |
| `free -m`, `ps aux --sort=-rss \| head` | Who eats the memory |
| `df -h`, `du -xhd1` | Who eats the disk |

**Method:** make it fail on demand > halve the space where the fault can be > test one guess > change one thing > keep the test.
Servers stay on `127.0.0.1` unless others should reach them. To show the world, use a tunnel with a login, not an open port.
**Pass when** you fixed something by reading its source.

## 5. Arcane: what proot really does
**You can** predict which programs will fail before trying.
- proot stops each process at each file-related kernel call (`ptrace`), rewrites the path, and lets it go on. A seccomp filter skips the calls it doesn't need, or all would crawl.
- So: many small files are slow, big files are not. 10,000 `stat`s hurt; one 1 GB read doesn't. Pack `node_modules` away, use `rg`, keep builds in few files.
- uid 0 is a story told to the program. The kernel sees the app's number, 10000 and up. `chown` nods and does nothing.
- Only one tracer per process: `strace` and `gdb` don't fit in.
- Android's own seccomp kills with `SIGSYS` ("Bad system call") where others return an error.
- Memory pressure comes from outside: Android picks victims by `oom_score_adj`. The "Linux is running" notice raises Sith OS above cached apps, not above what's on screen.

**Drill:** time `git status` in a big project, then after `git config core.untrackedCache true` and `git config feature.manyFiles true`. Explain the difference.
**Pass when** you can say for a new tool: works, works with a flag, or impossible, and be right nine times of ten.

## 6. Elite: your own tools, and a crew of AIs
**You can** build programs others use, and lead several agents.
| Agent work | Rule |
|---|---|
| Brief | Goal, limits, files it may touch, how it proves it's done |
| Proof | A test that failed before and passes now, run by you |
| Two at once | Different files, or `git worktree add ../b b` each |
| Memory | `CLAUDE.md`, `AGENTS.md`: facts that aren't in the code, short |
| Skills | Anything explained twice becomes a skill |
| Local model | Private and small: sorting, renaming, first drafts. Check every answer |

A tool is finished when `--help` has an example, errors say what to do next, and it does nothing surprising when run twice.
**Pass when** someone else used your tool for a week without asking you anything.

## 7. Godlike: the system serves the idea
**You can** rebuild everything from one repository, and you know what not to build.
- **One command** takes a fresh Sith Linux to yours: packages, settings, projects, skills. Run it on a reinstall, not only in your head.
- **Every fact once.** Settings in git, secrets apart and encrypted, generated things never edited.
- **Nothing silent.** What fails says so on the left page (skill sith-widgets).
- **Small parts, plain text between them.** Any part can be replaced in an afternoon.
- **Delete as you build.** The best day's work removes a hundred lines.

**The trial:** copy your home away, choose "Reinstall Linux", run your one command. Working again in 20 minutes, with nothing missing a day later.
**You're there when** you'd hand your setup to a stranger and not be ashamed of any line.
