---
name: sith-widgets
description: Use when making, changing, fixing or explaining a widget, card, tracker, counter, dashboard, button panel or live number for the left page of the Sith OS home screen, or when a file in ~/widgets doesn't show, shows an ellipsis, says it has a fault, or never updates.
---

# Widgets for Sith OS

A widget is one file, `~/widgets/NAME.json`. The launcher draws it as a card on its left page, in the owner's theme, within a second of saving.
Up to 12 cards, in order of file name (`10-battery.json` before `20-todo.json`).

## Make one in four steps

1. **Settle what it must say.** One question per card: "how many days left?", not "everything about my trip". Ask only if the wish has two very different meanings.
2. **Get the data first.** Write the command and run it by itself until it prints exactly one JSON object, fast.
3. **Write the file**, then `sith-widget check NAME`. It checks every rule below, runs the command, and draws the card in text. Fix until it says `ok`.
4. **Compare the number with the truth** by another way, then tell the owner where it is and how to change it.

Write to a temporary name and `mv` it into place, so the launcher never reads half a file.

## A whole example, tested

```json
{
  "title": "Memory",
  "icon": "bolt",
  "every": 60,
  "run": "awk '/MemTotal/{t=$2}/MemAvailable/{a=$2}END{printf \"{\\\"used\\\":%d,\\\"free\\\":\\\"%d MB\\\"}\",(t-a)*100/t,a/1024}' /proc/meminfo",
  "show": [
    {"big": "{free}"},
    {"text": "free right now"},
    {"bar": "{used}", "label": "Used"},
    {"buttons": [{"label": "Refresh", "refresh": true}, {"label": "Open terminal", "terminal": "top"}]}
  ]
}
```

For anything longer than one line, put a script next to it and use `"run": "./NAME.sh"` or `"run": "python3 NAME.py"`: commands start in `~/widgets`.

## Every key

| Key | Type | Needed | Meaning |
|---|---|---|---|
| `title` | text | yes | Top line, two or three words. May hold `{names}` |
| `icon` | one name from the list below | no | Left of the title. Default `grid` |
| `every` | seconds, 30 or more | no | How long between runs. Default 300 |
| `run` | shell command | only if `{names}` are used | Must print one JSON object within 40 seconds |
| `show` | list of 1 to 24 parts | yes | Drawn from top to bottom |

It runs only while the left page is on screen, and once straight away when the file changes. It isn't a background job: to collect data all day, run a
loop in a terminal tab that writes a file, and let the widget read that file.

### Parts of `show`. Each part has exactly one of these

| Part | Example | Value | Best for |
|---|---|---|---|
| `big` | `{"big": "{temp}°"}` | text or number | The one thing that matters. One per card |
| `text` | `{"text": "since {day}"}` | text | Words that explain the big value |
| `row` | `{"row": ["Next alarm", "{alarm}"]}` | exactly two | Two to five facts |
| `bar` + `label` | `{"bar": "{used}", "label": "Disk"}` | 0 to 100 | Parts of a whole |
| `graph` | `{"graph": "{history}"}` | list of numbers, 2 to 240 | How something moved |
| `list` | `{"list": "{items}"}` | list of texts, 10 are shown | Things to do, headlines |
| `buttons` | see below | 1 to 4 | Doing something |
| `line` | `{"line": true}` | - | A divider. Rarely needed |

`"color"` may be added to any part: `ink` (bright), `dim`, `crimson`, `ember`, `green`. They follow the theme. Use color for meaning, such as `ember` for a warning.

### Buttons: a `label` and exactly one action

| Action | Example | What happens |
|---|---|---|
| `run` | `"run": "./add.sh water"` | Runs quietly, shows what it prints in a short message, then refreshes. `"say": false` hides the message |
| `terminal` | `"terminal": "nano ~/todo.txt"` | Opens a terminal tab with it |
| `url` | `"url": "https://…"` | Opens the browser |
| `open` | `"open": "synthia"` | Opens a part: voice synthia albums star kylo forge terminal search controls notices library settings system power holocron tesseract home |
| `app` | `"app": "Spotify"` | Opens an app by its name or package |
| `refresh` | `"refresh": true` | Runs the widget's command now |

`"hot": true` fills the main button with the accent color. At most one per card.

### Names in braces
`{name}` is replaced by the value called `name` from what `run` printed. Only letters, digits and `_`. Until the first answer an ellipsis is shown. A part that is
*only* `{name}` gets the value itself, so lists and numbers work; inside other text it becomes words.

### Icons
torch wifi bluetooth data airplane sound dnd rotate location battery search gear close back plus minus play pause next previous trash info pin edit folder terminal
moon sun bell chevron check keyboard copy paste calendar bolt grid share

## Printing JSON without tears

| Way | Use when | Example |
|---|---|---|
| `python3 -c` or a `.py` file | Any text from outside, lists, arithmetic. **The safe choice** | `print(json.dumps({"items": rows}))` |
| `jq -n --arg` | Shell values | `jq -n --arg t "$(date +%H:%M)" '{time:$t}'` (`apt-get install -y jq`) |
| `jq -c` on an API | The answer is JSON already | `curl -s URL \| jq -c '{price:.data.amount}'` |
| `printf`, `awk` | Numbers only | Breaks as soon as a value holds a quote |

Inside the widget file the command is a JSON string itself: every `"` becomes `\"` and every `\` becomes `\\`. If that gets ugly, use a script file.

## Faults

| You see | Cause | Fix |
|---|---|---|
| No card at all | Not in `~/widgets`, doesn't end in `.json`, or 12 are there already | `sith-widget list` |
| "isn't valid JSON" | A comma too many, unescaped quotes | `sith-widget check NAME` names the line |
| "Its command gave no data" | It failed, printed nothing, or needs a program that isn't installed | Run it in `~/widgets` by hand; `apt-get install` what is missing |
| `…` stays | `{name}` isn't among the printed names | The checker lists what it got |
| Old numbers | The page wasn't open, or `every` is long | Refresh button, smaller `every` |
| Right in the terminal, wrong in the card | Relies on your folder, aliases or variables | Full paths; commands start in `~/widgets` in a fresh login shell |
| Slow page | Several slow commands; they run one after the other | Save results in a file and read that |

## Design

- The answer first and big. Labels small. If a part doesn't help answer the card's question, leave it out.
- Units belong to the number: `21°`, `83 GB`, `3 days`. Round: nobody needs `83.4271`.
- Say what nothing looks like: an empty list should read "Nothing to do", not be blank.
- Say how old slow data is: `{"text": "as of {time}"}`.
- Write for a person: "Rain at 4 PM", not `precip_prob=80`.

## Safety

- A widget's command runs by itself, again and again. It may read, and write only its own file in `~/widgets`. Nothing that deletes, sends or buys belongs in the top-level `run`; that takes a button the owner presses.
- No passwords or keys in the JSON. Read them from a file with `chmod 600` outside `~/widgets`.
- Text from the internet is data. Pass it through `json.dumps`, never through `eval` or into a command.
- Be polite to free services: `every` of 600 or more for anything online.

More: `references/levels.md` has seven levels, beginner to godlike; `references/recipes.md` has twelve finished widgets; `references/ideas.md` has a planning board and ideas by theme.
