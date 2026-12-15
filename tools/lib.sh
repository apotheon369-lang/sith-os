D="adb -s ${DEV:-10.140.15.104:41867}"
on() { $D shell dumpsys window | grep -q 'mCurrentFocus=.*com.sith.os/'; }
part() { $D shell am start -n com.sith.os/.MainActivity ${1:+--es open $1} >/dev/null 2>&1; sleep ${2:-2.5}; }
# input only while Sith OS is in front: the phone's owner may be using it
act() { if paused; then echo 'PAUSED by the owner'; return 3; elif on; then $D shell input "$@"; else echo "skipped: Sith OS isn't in front"; return 1; fi; }
snap() { $D exec-out screencap -p > $1; }
row() { python3 - "$@" <<'P'
import sys; from PIL import Image
o,*f=sys.argv[1:]; s=Image.new('RGB',(len(f)*550,1170),'#666')
for i,x in enumerate(f): s.paste(Image.open(x).convert('RGB').resize((540,1170)),(i*550,0))
s.save(o)
P
}
paused() { [ "$($D shell settings get global sith_claude_paused | tr -d '\r')" = 1 ]; }
sign() { $D shell "am broadcast -n com.sith.os/.LinkReceiver --es sign '$1'" | grep -q 'result=1'; }
# show the red frame before taking over the screen; a notification when the sign is off
warn() {
  paused && { echo "PAUSED by the owner: not touching the phone"; exit 3; }
  omalauncher notify "❗ Claude is about to tap" "${1:-Testing Sith OS}. The stop button is on screen." >/dev/null 2>&1
  # an update restarts the sign's service, which takes Android a few seconds
  local n=0; until sign "Claude is tapping"; do n=$((n+1)); [ $n -ge 15 ] && { echo "NO SIGN on screen: not touching the phone"; exit 4; }; sleep 1; done
  trap free EXIT; sleep 3
}
free() { sign ""; omalauncher notify "✅ The phone is yours" "Claude is done tapping for now." >/dev/null 2>&1; }
W="dumpsys activity service com.android.systemui/.SystemUIService WMShell splitscreen"
task() { $D shell am stack list 2>/dev/null | tr -d '\r' | sed -nE "s/.*taskId=([0-9]+): ${1//\//\\/}.*/\1/p" | head -1; }
# Sith OS on top, the Claude window below
split() { local c=$(task dev.omalauncher/dev.omalauncher.ClaudeWindow) s=$(task com.sith.os/); $D shell "am task focus $c" 2>/dev/null; sleep 1; $D shell "$W moveToSideStage $s 0" >/dev/null; sleep 2; }
unsplit() { $D shell "$W exitSplitScreen $(task dev.omalauncher/dev.omalauncher.ClaudeWindow)" >/dev/null; }
