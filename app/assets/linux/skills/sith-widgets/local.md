A widget is one JSON object. It is a card on the left page of the phone.
Keys: "title" short name. "icon" one of: battery wifi folder terminal bolt bell calendar moon sun location sound search info grid play. "every" seconds between updates, 30 or more. "run" a bash command that prints ONE JSON object of values. "show" a list of parts, from top to bottom.
Each part has exactly one of these:
{"big":"{name}"} large number or word. {"text":"words {name}"} small text. {"row":["Label","{name}"]} label left, value right. {"bar":"{name}","label":"Label"} a bar, the value is 0 to 100 without %. {"graph":"{name}"} a line, the value is a list of numbers. {"list":"{name}"} the value is a list of texts.
{name} is filled with the value called name from what run prints. Every {name} in show must be printed by run.
run may only read. Inside run, print JSON with printf or jq -n or python3 -c.
Commands that work here:
disk used percent and free GB: df -P / | awk 'NR==2{gsub("%","",$5); printf "{\"used\":%s,\"free\":\"%.0f GB\"}",$5,$4/1048576}'
memory used percent and free MB: awk '/MemTotal/{t=$2}/MemAvailable/{a=$2}END{printf "{\"used\":%d,\"free\":\"%d MB\"}",(t-a)*100/t,a/1024}' /proc/meminfo
time and date: date '+{"time":"%H:%M","day":"%A %d %B"}'
countdown to a date: echo "{\"days\":$(( ($(date -d 2026-12-31 +%s)-$(date +%s))/86400 ))}"
weather now, no key: curl -s "https://wttr.in/London?format=j1" | jq -c '.current_condition[0]|{temp:.temp_C,feels:.FeelsLikeC,sky:.weatherDesc[0].value}'
battery: curl is not needed, read what Android shares: for f in capacity status; do cat /sys/class/power_supply/battery/$f; done may be blocked.
lines of a text file as a list: python3 -c 'import json,os;p=os.path.expanduser("~/todo.txt");print(json.dumps({"items":open(p).read().split("\n")[:8] if os.path.exists(p) else ["Nothing yet"]}))'
Example, memory:
{"file":"memory","title":"Memory","icon":"bolt","every":60,"run":"awk '/MemTotal/{t=$2}/MemAvailable/{a=$2}END{printf \"{\\\"used\\\":%d,\\\"free\\\":\\\"%d MB\\\"}\",(t-a)*100/t,a/1024}' /proc/meminfo","show":[{"big":"{free}"},{"text":"free right now"},{"bar":"{used}","label":"Used"}]}
