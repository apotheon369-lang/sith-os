# Sith OS

A crimson home screen for Android with a beat studio and its own Linux terminal. Plain Java, no Gradle, no libraries.

**Download: https://apotheon369-lang.github.io/sith-os/** (Android 8 or newer, no account needed). This is an early version.

- **Synthia**, a beat studio: drum grid, piano roll, 24 scales, 68 chord progressions, song timeline, parametric EQ and effects, sampler, WAV export. Every sound is synthesized in `SynthCore.java`.
- **Linux without root**: `Linux.java` downloads Ubuntu Base 24.04, checks it, and runs it with PRoot. `native/sithpty.c` gives every tab a terminal of its own. Claude Code, Codex and Antigravity install on first use.
- **Kylo**, a debloater: removes built-in apps for this user through Revan, Sith OS's own bridge to the Android shell, and restores them, with the Universal Android Debloater list (GPL-3.0) for advice.
- **Sith Forge**: 20 themes and 100 fonts. **Album vault**: free, legal albums from the Internet Archive.

## The other Sith apps

[Sanctum](https://github.com/apotheon369-lang/sith-sanctum) notes, [Panels](https://github.com/apotheon369-lang/sith-panels) edge panel, [Hub](https://github.com/apotheon369-lang/sith-hub) photos, [SithNet](https://github.com/apotheon369-lang/sith-net) browser, [Legends](https://github.com/apotheon369-lang/sith-legends) people,
[Phantom](https://github.com/apotheon369-lang/sith-phantom) auto skip, [X-Ray](https://github.com/apotheon369-lang/sith-xray) text grabber, and Sith Music. Every release here carries all of their APKs.

## Build

Needs JDK 17, python-pillow, librsvg and `~/android-sdk/{android-34/android.jar, android-14/lib/d8.jar, android-14/lib/apksigner.jar}`. Works on an arm64 phone.

```
VCODE=25 VNAME=0.25 ./build.sh     # dist/SITH-OS.apk
native/build.sh                    # the terminal helper, with clang and lld
python3 docs/make.py               # the website
```

The first build makes a signing key of your own.

## Licenses of what it carries

PRoot (GPL-2.0-or-later, https://github.com/termux/proot), talloc (LGPL-3.0-or-later), libandroid-shmem (BSD-3-Clause) and the fonts: see `app/assets/licenses.txt` and `app/assets/fonts/fonts.tsv`.

Sith OS is a fan-made project. It isn't connected to or endorsed by Lucasfilm or Disney.
