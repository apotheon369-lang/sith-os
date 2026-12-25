<p align="center"><img src="docs/icons/empire.png" width="110" alt="Sith OS"></p>

<h1 align="center">SITH OS</h1>
<p align="center"><b>Your phone. Your rules. Unlimited power.</b><br>
A crimson-on-black home screen for Android with a full Linux system and a debloater built in,<br>
and a keyboard, a beat studio and a game to go with it.<br>
Plain Java. No Gradle, no libraries, no ads, no tracking, no account.</p>

<p align="center"><a href="https://apotheon369-lang.github.io/sith-os/"><b>⬇ Download Sith OS</b></a> · Android 8 or newer · early version</p>

## Everything in one place

| | What it is | Get it |
|:---:|---|---|
| <img src="docs/icons/empire.png" width="48" alt=""> | **Sith OS**: the home screen, with themes, widgets and Kylo the debloater | [Download](https://github.com/apotheon369-lang/sith-os/releases/latest/download/SITH-OS.apk) |
| <img src="docs/icons/empire.png" width="48" alt=""> | **Sith Linux**: Ubuntu 24.04 in the Sith OS terminal, no root | Inside Sith OS, [how it works](https://apotheon369-lang.github.io/sith-os/#linux) |
| <img src="docs/icons/redline.png" width="48" alt=""> | **Redline Keyboard**: offline autocorrect, glide typing, 23 themes, no internet permission | [Download](https://github.com/apotheon369-lang/redline-keyboard/releases/download/v6.1.2/RedlineKeyboard-v6.1.2.apk), [source](https://github.com/apotheon369-lang/redline-keyboard) |
| <img src="docs/icons/synthia.png" width="48" alt=""> | **Synthia**: a beat studio that makes every sound live | [Download](https://github.com/apotheon369-lang/sith-os/releases/latest/download/Synthia-0.44.apk) |
| <img src="docs/icons/starwake.png" width="48" alt=""> | **Starwake**: a hard pixel action game, offline | [Download](https://github.com/apotheon369-lang/sith-os/releases/latest/download/Starwake-0.19.3.apk), [see it in action](https://apotheon369-lang.github.io/sith-os/starwake.html) |

---

## ⚡ Why it is fast

Most launchers are built on big frameworks: AndroidX, Kotlin runtimes, Google Play libraries, analytics, ad kits and layouts inflated from XML. Every one of them costs memory, start time and battery. Sith OS has none of them.

- **Zero dependencies.** About 46,000 lines of plain Java on the Android platform alone. The whole APK, Linux helper, 100 fonts and 20 themes included, is around 6 MB.
- **Views built in code.** No XML inflation, no resource lookups at start. The home screen draws straight onto the canvas.
- **Nothing slow on the main thread.** Loading apps, icons, widgets and files runs in the background, so swipes never wait on the disk.
- **No allocation while drawing.** The draw and audio loops create no garbage, so the garbage collector doesn't stutter the animation or crackle the sound.
- **Nothing running behind your back.** No telemetry, no sync service, no network calls unless you ask for something (Linux download, albums).
- **Built for small phones.** Developed and tested every day on a Galaxy A16 with 3.4 GB of RAM.

## 🧹 Kylo: take your phone back

Phones arrive full of apps you never asked for. **Kylo** removes them, without root.

- Uninstalls built-in apps for your user through **Revan**, Sith OS's own bridge to the Android shell. Nothing is flashed, nothing is voided.
- Every removal can be **restored** with one tap: the app stays on the system partition, it just stops running for you.
- Advice for over **5,000 packages** from the Universal Android Debloater list (GPL-3.0): what is safe to remove, what to keep, what breaks if you touch it.
- Fewer background apps means more free RAM, longer battery and a quieter phone.

## 🐧 Sith Linux: a real Linux in your pocket

Sith Linux is a full **Ubuntu 24.04** running inside Sith OS, no root required.

- `Linux.java` downloads Ubuntu Base, verifies it, and runs it with **PRoot**, which lets ordinary Android apps run a Linux userland by translating system calls.
- `native/sithpty.c` gives every tab a real terminal of its own, with colors, job control and full-screen programs.
- `apt install` whatever you want: Python, Node, compilers, git, servers.
- **AI on board:** Claude Code, Codex and Antigravity install on first use. Write, build and debug software from your phone; the Sith apps themselves are built this way.
- Files are shared with the phone through `/sdcard`, so your downloads and music are right there.
- **Limits:** `root` is only root inside Ubuntu, not on the phone. Docker, systemd services and kernel modules don't work, and Android may close long jobs when memory runs low.

## ⌨ Redline Keyboard

A keyboard sees every password and message you type. [Redline](https://github.com/apotheon369-lang/redline-keyboard) has no internet permission, so it can't send them anywhere.

- Offline autocorrect from a 75,000-word dictionary, and a memory you can browse, export or wipe.
- Glide typing, and voice typing through your phone's own speech service (which may go online unless its offline pack is installed).
- Esc, Tab, Ctrl and arrow keys for Sith Linux, a calculator and a unit converter.
- 23 themes, 14 typefaces, and a studio to move and resize single keys.

## 🎛 Synthia: a beat studio forged in darkness

Every sound in Synthia is synthesized live in `SynthCore.java`. No samples needed, no cloud.

- Up to **32 named tracks**, drum grid, piano roll, song timeline, mixer.
- **47 scales**, **72 kits**, **208 synth sounds**, tuned to **432 Hz**.
- Ten Sith synths beside the classic one, nine reverbs, parametric EQ, one-knob effects, a sampler.
- Four instruments you play by touch: a saber, a harp, a storm pad and a wheel.
- **Curves** that move any knob over time.
- Export WAV in 16, 24 or 32 bit, or one file per track, **mastered** to the tone and loudness of released records: Spotify −14, Loud −11, Radio −9 LUFS.
- The numbers above are for the separate [Synthia 0.44](https://github.com/apotheon369-lang/sith-os/releases/latest/download/Synthia-0.44.apk) app. Sith OS 0.46 has Synthia 0.43 inside.
- Automatic backups before every update, so a song is never lost.

## ⚔ Starwake: the game

<p align="center"><a href="https://apotheon369-lang.github.io/sith-os/starwake.html"><img src="docs/pictures/sw-dragon.webp" width="100%" alt="A green spirit serpent circles a fight on Dagobah"></a></p>
<p align="center"><img src="docs/pictures/sw-storm.webp" width="49%" alt="A crimson whirlwind on Korriban"> <img src="docs/pictures/sw-meteor.webp" width="49%" alt="Meteors fall on Tatooine"></p>

A side-view pixel action game. No internet, no permissions. **It is meant to be hard.**

- Twelve open planets, 96 quests, and a dungeon under each one.
- Five classes, twelve peoples, twelve fighting styles from Shii-Cho to Vaapad.
- Ten force combos: whirlwinds, black holes, a spirit serpent, falling meteors.
- 95 kinds of enemy, eight duelists in the arena up to Darth Vader, five giants in the Beast Pit.
- 49 blades and a saber forge, 41 armour sets, 93 accessories, crafting and alchemy.
- Lift enemies with your finger and throw them at the others.

[Try the combos in your browser](https://apotheon369-lang.github.io/sith-os/starwake.html) or [download it](https://github.com/apotheon369-lang/sith-os/releases/latest/download/Starwake-0.19.3.apk).

## 🜏 And more

- **Widgets** on the home screen, from other apps or from your own files in `~/widgets`.
- **Sith Forge:** 20 themes and 100 fonts.
- **Album vault:** free, legal albums from the Internet Archive.

### The other Sith apps

[Sanctum](https://github.com/apotheon369-lang/sith-sanctum) notes · [Panels](https://github.com/apotheon369-lang/sith-panels) edge panel · [Hub](https://github.com/apotheon369-lang/sith-hub) photos · [SithNet](https://github.com/apotheon369-lang/sith-net) browser · [Legends](https://github.com/apotheon369-lang/sith-legends) people · [Phantom](https://github.com/apotheon369-lang/sith-phantom) auto skip · [X-Ray](https://github.com/apotheon369-lang/sith-xray) text grabber · Sith Music. Every release carries all of their APKs.

## 🔧 Build

Needs JDK 17, python-pillow, librsvg and `~/android-sdk/{android-34/android.jar, android-14/lib/d8.jar, android-14/lib/apksigner.jar}`. Builds on an arm64 phone.

```
tools/graft.sh SITH-OS-0.46.apk 47 0.47   # this source inside the newest release
native/build.sh                           # the terminal helper, with clang and lld
```

Use `tools/graft.sh`: the Debug screens exist only inside released APKs, and a plain `./build.sh` leaves them out.

## Licenses

PRoot (GPL-2.0-or-later, https://github.com/termux/proot), talloc (LGPL-3.0-or-later), libandroid-shmem (BSD-3-Clause), the Universal Android Debloater list (GPL-3.0) and the fonts: see `app/assets/licenses.txt` and `app/assets/fonts/fonts.tsv`.

Sith OS is a fan-made project. It isn't connected to or endorsed by Lucasfilm or Disney.
