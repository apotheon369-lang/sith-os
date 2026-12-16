# Twelve widgets to start from

Save each as `~/widgets/NAME.json` (and its script next to it), then `sith-widget check NAME`.

## 1. Countdown
```json
{"title":"New Year","icon":"calendar","every":3600,"run":"echo \"{\\\"days\\\":$(( ($(date -d 2027-01-01 +%s)-$(date +%s)+86399)/86400 ))}\"","show":[{"big":"{days} days"},{"text":"until 2027"}]}
```

## 2. To-do list, with buttons
`todo.py`
```python
import json, os, sys
p = os.path.expanduser("~/widgets/todo.txt"); l = [x.strip() for x in open(p)] if os.path.exists(p) else []; l = [x for x in l if x]
if sys.argv[1:] == ["done"]:
    if l: print("Done: " + l.pop(0)); open(p, "w").write("\n".join(l))
    else: print("Nothing to do")
else: print(json.dumps({"items": l or ["Nothing to do"], "n": len(l)}))
```
```json
{"title":"To do: {n}","icon":"check","every":300,"run":"python3 todo.py","show":[{"list":"{items}"},{"buttons":[{"label":"First one done","run":"python3 todo.py done","hot":true},{"label":"Edit","terminal":"nano ~/widgets/todo.txt"}]}]}
```

## 3. Water counter, new every day
`water.sh`
```bash
#!/bin/bash
f=~/widgets/water-$(date +%F); n=$(cat "$f" 2>/dev/null || echo 0)
case "$1" in add) echo $((n+1)) > "$f"; echo "Glass $((n+1))"; find ~/widgets -name 'water-*' -mtime +7 -delete ;; *) echo "{\"n\":$n,\"part\":$((n>=8?100:n*100/8))}" ;; esac
```
```json
{"title":"Water","icon":"plus","run":"bash water.sh","show":[{"big":"{n} of 8"},{"bar":"{part}","label":"Today"},{"buttons":[{"label":"Drank one","run":"bash water.sh add","hot":true}]}]}
```

## 4. Weather, no account
`weather.py` (change the place)
```python
import json, urllib.request
d = json.load(urllib.request.urlopen("https://wttr.in/Chicago?format=j1", timeout=20)); n = d["current_condition"][0]; t = d["weather"][0]
print(json.dumps({"temp": n["temp_C"], "sky": n["weatherDesc"][0]["value"].strip(), "feels": n["FeelsLikeC"], "hi": t["maxtempC"], "lo": t["mintempC"], "day": [int(h["tempC"]) for h in t["hourly"]]}))
```
```json
{"title":"Chicago","icon":"sun","every":1800,"run":"python3 weather.py","show":[{"big":"{temp}°"},{"text":"{sky}, feels like {feels}°"},{"graph":"{day}"},{"row":["Low and high","{lo}° to {hi}°"]}]}
```
For Fahrenheit use `temp_F`, `FeelsLikeF`, `maxtempF`, `mintempF`, `tempF`.

## 5. Disk and memory
```json
{"title":"Phone","icon":"folder","every":120,"run":"python3 -c \"import json,shutil;d=shutil.disk_usage('/');m={l.split(':')[0]:int(l.split()[1]) for l in open('/proc/meminfo')};print(json.dumps({'disk':round(d.used*100/d.total),'mem':round(100-m['MemAvailable']*100/m['MemTotal']),'free':f'{d.free/1e9:.0f} GB'}))\"","show":[{"row":["Free space","{free}"]},{"bar":"{disk}","label":"Storage"},{"bar":"{mem}","label":"Memory"}]}
```

## 6. Is my site up?
```json
{"title":"My site","icon":"wifi","every":600,"run":"curl -s -o /dev/null -m 15 -w '{\"code\":\"%{http_code}\",\"t\":\"%{time_total} s\"}' https://example.com","show":[{"big":"{code}"},{"text":"answered in {t}. 200 is good"},{"buttons":[{"label":"Open","url":"https://example.com"}]}]}
```

## 7. Headlines
`news.py`
```python
import json, urllib.request, xml.etree.ElementTree as E
r = E.fromstring(urllib.request.urlopen("https://feeds.bbci.co.uk/news/world/rss.xml", timeout=20).read())
print(json.dumps({"items": [i.findtext("title") for i in r.iter("item")][:5]}))
```
```json
{"title":"World news","icon":"bell","every":1800,"run":"python3 news.py","show":[{"list":"{items}"},{"buttons":[{"label":"Read","url":"https://www.bbc.com/news/world"}]}]}
```

## 8. A quote a day
`quote.py`
```python
import datetime, json, os
p = os.path.expanduser("~/widgets/quotes.txt"); l = [x.strip() for x in open(p) if x.strip()] if os.path.exists(p) else ["Put one quote per line in ~/widgets/quotes.txt"]
print(json.dumps({"q": l[datetime.date.today().toordinal() % len(l)]}))
```
```json
{"title":"Today","icon":"moon","every":3600,"run":"python3 quote.py","show":[{"text":"{q}","color":"ink"}]}
```

## 9. Habit streak
`streak.py`
```python
import datetime as d, json, os, sys
p = os.path.expanduser("~/widgets/streak.json"); s = json.load(open(p)) if os.path.exists(p) else []; t = d.date.today(); k = t.isoformat()
if sys.argv[1:] == ["yes"]:
    if k not in s: s = (s + [k])[-400:]; json.dump(s, open(p, "w"))
    print("Kept")
else:
    n = 0; x = t if k in s else t - d.timedelta(1)
    while x.isoformat() in s: n += 1; x -= d.timedelta(1)
    print(json.dumps({"n": n, "today": "Done today" if k in s else "Not yet today", "weeks": [sum((t - d.timedelta(i + 7 * w)).isoformat() in s for i in range(7)) for w in range(7, -1, -1)]}))
```
```json
{"title":"Practice","icon":"check","run":"python3 streak.py","show":[{"big":"{n} days"},{"text":"{today}"},{"graph":"{weeks}"},{"buttons":[{"label":"Did it","run":"python3 streak.py yes","hot":true}]}]}
```

## 10. Launch pad, no command at all
```json
{"title":"Studio","icon":"play","show":[{"buttons":[{"label":"Synthia","open":"synthia","hot":true},{"label":"Albums","open":"albums"},{"label":"Voice","open":"voice"}]}]}
```

## 11. Ask an AI
```json
{"title":"Ask","icon":"search","show":[{"text":"Opens a terminal tab"},{"buttons":[{"label":"Claude","terminal":"claude"},{"label":"agy","terminal":"agy"},{"label":"Local","terminal":"sith-ai chat"}]}]}
```

## 12. Any number with a history
`track.py NAME COMMAND…` runs the command, keeps its last 200 answers and prints both. Use it for prices, battery, followers, temperatures.
```python
import json, os, subprocess, sys
p = os.path.expanduser(f"~/widgets/{sys.argv[1]}-history.json"); h = json.load(open(p)) if os.path.exists(p) else []
v = float(subprocess.run(sys.argv[2:], capture_output=True, text=True, timeout=30).stdout.strip()); h = (h + [v])[-200:]; json.dump(h, open(p, "w")); d = v - h[0]
print(json.dumps({"now": f"{v:g}", "history": h if len(h) > 1 else h * 2, "change": f"{d:+g} since the start"}))
```
```json
{"title":"Free space","icon":"folder","every":3600,"run":"python3 track.py disk bash -c \"df -P --block-size=1M / | awk 'NR==2{print \\$4}'\"","show":[{"big":"{now} MB"},{"graph":"{history}"},{"text":"{change}"}]}
```
