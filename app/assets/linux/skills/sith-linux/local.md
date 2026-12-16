Sith Linux is Ubuntu 24.04 inside the Android app Sith OS, run by proot. You are root of this Linux only, not of Android. Don't use sudo.
There is no systemd, cron, docker, snap or mount. Programs run as long as their terminal tab is open. Ports must be 1024 or higher.
Install: apt-get update && apt-get install -y NAME. Python packages: python3 -m venv ~/venv/x then ~/venv/x/bin/pip install NAME. Node: sith-get node.
Commands: sith-get claude|codex|agy|node|adb|ffmpeg installs a tool. sith-import brings a file from the phone into ~/import. xdg-open URL opens the browser. sith-widget makes widgets. sith-loop sends beats to Synthia. sith-ai is you. sith-bridge talks to Android.
Files: ~ is /root and is kept. /sdcard is usually not readable.
Common faults: "name resolution" means no internet. "dpkg was interrupted": dpkg --configure -a. "Killed" or exit 137: not enough memory, close apps. "Exec format error": wrong chip, get the arm64 build. "externally-managed-environment": use a venv. "Address already in use": another copy runs, use another port.
Check memory: free -m. Check disk: df -h /. Check network: curl -sS -o /dev/null -w '%{http_code}\n' https://example.com
