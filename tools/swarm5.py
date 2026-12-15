"""Run the agy swarm: every task in tasks/list5.txt once, as many at a time as memory allows. Agents may only edit files."""
import os, pathlib, subprocess, sys, threading, time
R = pathlib.Path(__file__).resolve().parent.parent
J = R / "app/java/com/sith/os"
MAX = int(os.environ.get("MAX", "6")); FLOOR = int(os.environ.get("FLOOR", "420")); only = set(sys.argv[1:])
import fcntl
_lock = open(R / "logs/swarm5.lock", "w")
try: fcntl.flock(_lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
except OSError: sys.exit("swarm5 is already running")
jobs = [l.split("|", 2) for l in (R / "tasks/list5.txt").read_text().splitlines() if l.strip()]
jobs = [j for j in jobs if (not only or j[0] in only) and not (J / f"{j[0]}.java").exists()]
FILES = {"SynthEngine": ["SynthPatch"], "TermSheet": ["TermClient"], "NoticeCenter": ["NoticeService"]}
def free():
    return int(next(l for l in open("/proc/meminfo") if l.startswith("MemAvailable")).split()[1]) // 1024
live, lock = set(), threading.Lock()
def say(*a): print(time.strftime("%H:%M:%S"), *a, flush=True)
def run(name, effort, task):
    need = [name] + FILES.get(name, [])
    try:
        for n in range(1, 4):
            t = time.time()
            prompt = f"Read AGENTS.md in this folder first and obey it, above all: no shell commands, only file tools. Your task: {task}"
            with open(R / f"logs/{name}.{n}.log", "w") as f:
                try: code = subprocess.run(["agy", "-p", prompt, "--mode", "accept-edits", "--effort", effort, "--output-format", "text"], cwd=R, stdout=f, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, timeout=2400).returncode
                except subprocess.TimeoutExpired: code = "timeout"
            ok = all((J / f"{x}.java").exists() for x in need)
            tail = (R / f"logs/{name}.{n}.log").read_text(errors="replace").strip()[-160:].replace("\n", " ")
            say("DONE" if ok else "retry", name, f"try {n}", f"{time.time()-t:.0f}s", "code", code, "" if ok else tail)
            if ok: return
            time.sleep(20 * n)
        say("FAILED", name)
    finally:
        with lock: live.discard(name)
threads = []
say(len(jobs), "tasks")
for j in jobs:
    while len(live) >= MAX or (live and free() < FLOOR): time.sleep(3)
    with lock: live.add(j[0])
    say("start", j[0], "free", free(), "MB, running", len(live))
    t = threading.Thread(target=run, args=j); t.start(); threads.append(t); time.sleep(12)
for t in threads: t.join()
say("ALL FINISHED", len(list(J.glob("*.java"))), "java files")
