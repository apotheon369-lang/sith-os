# Widgets, in seven levels

## 1. Beginner: change one that works
**You can** make a working card yours.
1. `sith-widget new first`, look at it on the left page.
2. `nano ~/widgets/first.json`: new title, other icon.
3. `sith-widget check first`.

Commas between parts, none after the last. Text in `"double quotes"`.
**Pass when** you broke it on purpose and the checker told you where.

## 2. Adept: your own number
**You can** turn a command into a card.
- Command first, by itself, until it prints `{"name": value}`.
- `big` for the answer, `text` for what it means, `bar` for a part of 100.

**Drill:** days until something you look forward to. **Pass when** you made it without copying a recipe.

## 3. Advanced: scripts, buttons, the internet
**You can** make a card that does things.
- A script next to it: `"run": "python3 x.py"`. A word after it picks the job: `x.py done`.
- Buttons write to a file in `~/widgets`, the top `run` reads it. That's the whole secret of state.
- Online: `timeout=20`, `every` 600 or more, and print the last good answer when there's no net.

```python
import json, os, time, urllib.request
p = os.path.expanduser("~/widgets/.rate.json")
try: d = json.load(urllib.request.urlopen("https://open.er-api.com/v6/latest/USD", timeout=15)); o = {"eur": round(d["rates"]["EUR"], 3), "t": time.strftime("%H:%M")}; json.dump(o, open(p, "w"))
except Exception: o = json.load(open(p)) if os.path.exists(p) else {"eur": "?", "t": "never"}
print(json.dumps(o))
```
**Pass when** your card still makes sense in airplane mode.

## 4. Expert: it never lies
**You can** trust it without checking.
| Fault | Guard |
|---|---|
| Old number shown as new | Print its time, show it |
| Half-written file | Write `x.tmp`, then `os.replace` |
| Two taps at once | `fcntl.flock` round read and write |
| Wrong day at midnight | Use dates, never "24 hours ago" |
| Slow | `time` the command; over 2 seconds, save results and refresh apart |
| Odd text | `json.dumps` always |

**Drill:** feed it an empty file, a huge number, an emoji and no internet. **Pass when** none of them shows nonsense.

## 5. Arcane: less, and exactly that
**You can** design for a glance.
- A glance is under two seconds: one number, one word, one color. All else is for the second look.
- **Compare, don't report.** "12% more than last week" beats "431".
- **Color only for a change of behavior.** If `ember` is always there, it says nothing.
- **Silence is a state.** "All quiet" is the best card there is.
- Words as people speak: "Leave by 8:10", not "Departure 08:25, transit 15 min".
- Seven numbers side by side can be a `graph` with one `big`.

**Drill:** take your fullest card and halve it. **Pass when** someone else can say what it tells them after one second.

## 6. Elite: a small world of cards
**You can** let cards share data and lead to each other.
- One collector in its own tab writes `~/widgets/.data/*.json`; many cards read. One source, no double work.
- A chain: card > button > terminal with the right command typed > result back on the card.
- Make them with AI: `sith-ai widget "…"` for small ones, Claude, agy or Codex with this skill for the rest. The checker is the judge, your eye the last one.
- Order by time of day: name files `10-`, `20-`, and let the morning script rename them.

**Pass when** your left page replaced three apps you used to open each day.

## 7. Godlike: it knows before you ask
**You can** build a page that is right at the right moment.
| From | To |
|---|---|
| Shows the weather | Says "Umbrella" on the two days it matters, else nothing |
| Shows the to-do list | Shows the one thing that fits the next free half hour |
| Shows storage | Cleans what your rules allow, tells what it did, offers undo |
| Shows 12 cards | Shows three; the others wait until they have something to say |

Every guess it makes can be seen, corrected with one tap, and gets better from that: keep a log of shown, tapped, dismissed, and drop what is dismissed three times.
**The trial:** live a month with a page of at most three cards. Write down each time you still opened an app to find something out; that's the next card, or a better rule.
**You're there when** you look once in the morning and put the phone away.
