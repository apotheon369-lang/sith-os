# Sith OS

A crimson home screen for Android with a beat studio and its own Linux terminal. Plain Java, no Gradle, no libraries.

**Download: https://apotheon369-lang.github.io/sith-os/** (Android 8 or newer, no account needed). This is an early version.

- **Synthia**, a beat studio: up to 32 named tracks, drum grid, piano roll, 47 scales, 62 kits, five synths of its own (Kyber, Holocron, Sarlacc, Sandstorm, Nightsister), nine reverbs, 30 loops, song timeline, curves that move any knob, mixer, parametric EQ and effects, sampler, backups. Exports WAV (16, 24 or 32 bit) or a file per track, mastered to the tone and loudness of released records (Spotify, Loud, Radio). Every sound is synthesized in `SynthCore.java`.
- **Linux without root**: `Linux.java` downloads Ubuntu Base 24.04, checks it, and runs it with PRoot. `native/sithpty.c` gives every tab a terminal of its own. Claude Code, Codex and Antigravity install on first use.
- **Kylo**, a debloater: removes built-in apps for this user through Revan, Sith OS's own bridge to the Android shell, and restores them, with the Universal Android Debloater list (GPL-3.0) for advice.
- **Widgets** on the home screen, from other apps or from your own files in `~/widgets`.
- **Sith Forge**: 20 themes and 100 fonts. **Album vault**: free, legal albums from the Internet Archive.

## The other Sith apps

[Sanctum](https://github.com/apotheon369-lang/sith-sanctum) notes, [Panels](https://github.com/apotheon369-lang/sith-panels) edge panel, [Hub](https://github.com/apotheon369-lang/sith-hub) photos, [SithNet](https://github.com/apotheon369-lang/sith-net) browser, [Legends](https://github.com/apotheon369-lang/sith-legends) people,
[Phantom](https://github.com/apotheon369-lang/sith-phantom) auto skip, [X-Ray](https://github.com/apotheon369-lang/sith-xray) text grabber, and Sith Music. Every release here carries all of their APKs.

## Build

Needs JDK 17, python-pillow, librsvg and `~/android-sdk/{android-34/android.jar, android-14/lib/d8.jar, android-14/lib/apksigner.jar}`. Works on an arm64 phone.

```
tools/graft.sh SITH-OS-0.42.apk 43 0.43   # this source inside a newer release: dist/SITH-OS-0.43.apk
native/build.sh                    # the terminal helper, with clang and lld
python3 docs/make.py               # the website
```

Use `tools/graft.sh`: the Debug screens exist only inside released APKs, and a plain `./build.sh` leaves them out.

## Licenses of what it carries

PRoot (GPL-2.0-or-later, https://github.com/termux/proot), talloc (LGPL-3.0-or-later), libandroid-shmem (BSD-3-Clause) and the fonts: see `app/assets/licenses.txt` and `app/assets/fonts/fonts.tsv`.

Sith OS is a fan-made project. It isn't connected to or endorsed by Lucasfilm or Disney.
