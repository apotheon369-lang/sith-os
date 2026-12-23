<p align="center"><img src="docs/icons/empire.png" width="110" alt="Sith OS"></p>

<h1 align="center">SITH OS</h1>
<p align="center"><b>Your phone. Your rules. Unlimited power.</b><br>
A crimson-on-black home screen for Android with a full Linux system, a beat studio and a debloater built in.<br>
Plain Java. No Gradle, no libraries, no ads, no tracking, no account.</p>

<p align="center"><a href="https://apotheon369-lang.github.io/sith-os/"><b>⬇ Download Sith OS</b></a> · Android 8 or newer · early version</p>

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

## 🎛 Synthia: a beat studio forged in darkness

Every sound in Synthia is synthesized live in `SynthCore.java`. No samples needed, no cloud.

- Up to **32 named tracks**, drum grid, piano roll, song timeline, mixer.
- **47 scales**, **62 kits**, **30 loops**, tuned to **432 Hz**.
- Five synths of its own: **Kyber, Holocron, Sarlacc, Sandstorm, Nightsister**. Nine reverbs, parametric EQ, effects, a sampler.
- **Curves** that move any knob over time.
- Export WAV in 16, 24 or 32 bit, or one file per track, **mastered** to the tone and loudness of released records: Spotify −14, Loud −11, Radio −9 LUFS.
- Automatic backups before every update, so a song is never lost.

## ⚔ Starwake: the game

<p align="center"><img src="docs/pictures/storm.png" width="32%" alt="A firestorm on Mustafar"> <img src="docs/pictures/dungeon.png" width="32%" alt="A dungeon lord"> <img src="docs/pictures/pillars.png" width="32%" alt="Force pillars"></p>

A side-view pixel action game, one HTML file, no internet, no permissions. **It is meant to be hard.**

- Five classes (Sith, Jedi, Grey, Mandalorian, Nightsister) and twelve peoples.
- Twelve fighting styles from Shii-Cho to Vaapad; light, heavy and force attacks that chain into whirlwinds, black holes and pillars of stone.
- Lift enemies with your finger and throw them at the others.
- Over 80 kinds of enemy, twelve planets, 96 quests, a dungeon under every planet.
- Crafting, alchemy, armour sets, combined accessories and finishing moves.

Get it as an optional download on the [Sith OS page](https://apotheon369-lang.github.io/sith-os/).

## 🜏 And more

- **Widgets** on the home screen, from other apps or from your own files in `~/widgets`.
- **Sith Forge:** 20 themes and 100 fonts.
- **Album vault:** free, legal albums from the Internet Archive.

### The other Sith apps

[Sanctum](https://github.com/apotheon369-lang/sith-sanctum) notes · [Panels](https://github.com/apotheon369-lang/sith-panels) edge panel · [Hub](https://github.com/apotheon369-lang/sith-hub) photos · [SithNet](https://github.com/apotheon369-lang/sith-net) browser · [Legends](https://github.com/apotheon369-lang/sith-legends) people · [Phantom](https://github.com/apotheon369-lang/sith-phantom) auto skip · [X-Ray](https://github.com/apotheon369-lang/sith-xray) text grabber · Sith Music. Every release carries all of their APKs.

## 🔧 Build

Needs JDK 17, python-pillow, librsvg and `~/android-sdk/{android-34/android.jar, android-14/lib/d8.jar, android-14/lib/apksigner.jar}`. Builds on an arm64 phone.

```
tools/graft.sh SITH-OS-0.43.apk 44 0.44   # this source inside the newest release
native/build.sh                           # the terminal helper, with clang and lld
python3 docs/make.py                      # the website
```

Use `tools/graft.sh`: the Debug screens exist only inside released APKs, and a plain `./build.sh` leaves them out.

## Licenses

PRoot (GPL-2.0-or-later, https://github.com/termux/proot), talloc (LGPL-3.0-or-later), libandroid-shmem (BSD-3-Clause), the Universal Android Debloater list (GPL-3.0) and the fonts: see `app/assets/licenses.txt` and `app/assets/fonts/fonts.tsv`.

Sith OS is a fan-made project. It isn't connected to or endorsed by Lucasfilm or Disney.
