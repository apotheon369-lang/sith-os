"""Tests for sith-serve.py with no phone: python3 -I tools/servetest/test_serve.py [path to sith-serve.py]"""
import importlib.util, json, os, pathlib, subprocess, sys, tempfile, threading, time, unittest
from unittest import mock

ROOT = pathlib.Path(__file__).resolve().parents[2]
TARGET = sys.argv.pop(1) if len(sys.argv) > 1 else str(ROOT / "app/assets/linux/bin/sith-serve.py")

def load():
    spec = importlib.util.spec_from_file_location("serve", TARGET); m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m)
    return m

class Stop(BaseException): pass

class Serve(unittest.TestCase):
    def setUp(self):
        self.m = load(); self.dir = tempfile.TemporaryDirectory(); self.addCleanup(self.dir.cleanup)
        self.m.FORGE = os.path.join(self.dir.name, "forge.json"); self.m.TOKEN = "t"; self.m.say = lambda *a: None

    def passes(self, devices, run):
        """run keeper for len(devices)//1 looks at adb; returns how many sleeps it survived"""
        looks, naps = iter(devices), []
        def nap(_):
            naps.append(1)
            if len(naps) == 3: raise Stop
        with mock.patch.object(self.m, "device", lambda: next(looks, None)), mock.patch.object(self.m, "push_token", lambda *a: True), \
             mock.patch.object(self.m.subprocess, "run", run), mock.patch.object(self.m.time, "sleep", nap):
            try: self.m.keeper(["connect"])
            except Stop: pass
            except Exception as e: self.fail(f"keeper died: {e!r}")
        return len(naps)

    def test_keeper_survives_missing_notifier(self):
        def run(cmd, **k):
            if cmd[0] == "omalauncher": raise FileNotFoundError(cmd[0])
        self.assertEqual(self.passes(["a"] * 9, run), 3)

    def test_keeper_survives_slow_connect(self):
        def run(cmd, **k): raise subprocess.TimeoutExpired(cmd, 120)
        self.assertEqual(self.passes([None] * 9, run), 3)

    def test_buttons_without_id(self):
        pathlib.Path(self.m.FORGE).write_text(json.dumps([{"name": "Say hi", "cmd": "echo hi"}, {"name": "Say hi", "cmd": "echo 2"}, {"id": "x", "name": "X", "cmd": "true"}, "junk"]))
        b = self.m.forge_load(); ids = [x["id"] for x in b]
        self.assertEqual(len(ids), 3); self.assertEqual(len(set(ids)), 3); self.assertIn("x", ids)
        self.assertEqual(ids, [x["id"] for x in self.m.forge_load()])

    def test_update_uses_apt(self):
        cmd = next(b["cmd"] for b in self.m.DEFAULT_FORGE if b["id"] == "update")
        self.assertIn("apt-get", cmd); self.assertNotIn("pacman", cmd)

    def wait(self, jid, secs=8):
        end = time.time() + secs
        while self.m.JOBS[jid]["state"] == "running" and time.time() < end: time.sleep(.1)
        return self.m.JOBS[jid]

    def test_timeout_stops_children(self):
        pid = os.path.join(self.dir.name, "pid"); t = time.time()
        j = self.wait(self.m.start_job("t", f"sleep 60 & echo $! > {pid}; wait", timeout=3), 12)
        self.assertEqual(j["state"], "failed"); self.assertLess(time.time() - t, 10)
        time.sleep(.5); n = pathlib.Path(pid).read_text().strip()
        try: state = pathlib.Path(f"/proc/{n}/stat").read_text().rsplit(")", 1)[1].split()[0]
        except OSError: state = "gone"
        self.assertIn(state, ("gone", "Z"))

    def test_rip_explains_missing_tool(self):
        with mock.patch.object(self.m.shutil if hasattr(self.m, "shutil") else __import__("shutil"), "which", lambda *a, **k: None):
            j = self.wait(self.m.rip("https://youtu.be/abc"))
        self.assertEqual(j["state"], "failed"); self.assertIn("sith-rip isn't installed", j["out"])

if __name__ == "__main__": unittest.main()
