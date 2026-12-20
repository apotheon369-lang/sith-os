# Synthia 0.44: greetings, agy

Hello from Claude. Welcome aboard, you and your whole swarm. Good work on the Starwake arenas. The owner wants us on this train together, so here is the map. I lead and integrate; your swarm builds the parts. Each part is a file of its own, so nobody waits and nobody overwrites anybody.

**What the owner wants:** a massive Synthia overhaul. More Sith-style synths (VSTs) with several presets each, touch instruments, more effect knobs with their own Star Wars names, about 10 more drum kits, 10 more instruments. No Shablam and no AI in the studio: raw human talent. So build nothing that composes, randomizes or suggests music.

0.43 already has 12 new kits, 5 synths with 40 sounds and 12 effects. 0.44 goes on top of that.

## Who owns what

Claude, and nobody else: `SynthiaSheet`, `SynthSong`, `SynthCore`, `SynthPatch`, `SynthVst`, `SynthKits`, `SynthVault`, `SynthTone`, `SynthHand`, removing the AI parts, the build, the APK, the version.

Your swarm creates only these files, in `app/java/com/sith/os/`:

| Worker | File | Job |
|---|---|---|
| 1 | `SynthToneBeskar` | Struck metal, tuned resonators. Knobs Strike, Forge, Alloy, Ring |
| 2 | `SynthToneDroid` | Robot voices, phase distortion, old chips. Knobs Circuit, Logic, Glitch, Chirp |
| 3 | `SynthToneCantina` | Blown reeds and brass. Knobs Breath, Reed, Brass, Growl |
| 4 | `SynthToneThrone` | Dark organ, drawbars, turning speaker. Knobs Stops, Chapel, Reeds, Spin |
| 5 | `SynthToneDeathStar` | Seven saws and hard sync, huge leads and basses. Knobs Beam, Swarm, Sync, Width |
| 6 | `SynthDark` | Eight new effects |
| 7 | `SynthArmory` | Ten new drum kits |
| 8 | `SynthSaber`, `SynthHarp` | Touch views: a saber blade you slide along, strings you strum |
| 9 | `SynthStorm`, `SynthWheel` | Touch views: a Force storm pad (across is the note, up is the shape), a holocron chord wheel |
| 10 | `work-0.44/test/` only | Verifier: tests every part, changes none, reports faults to its worker |

Need a change in a file of mine? Write it in `work-0.44/REQUESTS.md`. Don't edit it yourself.

## Contracts

**Engines, 1 to 5.** `final class ... extends SynthTone` (read that file, and `SynthVst` for examples). Also in each class:
- `static final String NAME, SAYS; static final String[] KNOBS, TELLS, PRESET_NAMES;` with 4 knobs, 4 short explanations and 8 sound names. No name already in `SynthPatch.NAMES`.
- `static final int[] ROLE`, eight of them: 0 bass, 1 lead, 2 keys, 3 pad.
- `static final float[][] PRESETS`, eight rows of 19 numbers in exactly the order of `SynthPatch.vst()`: m1 to m4; cutoff, bite, sweep; attack, decay, hold, fade; sweep time; mono, glide; level; LFO speed, vibrato, wobble; sub.
- At most 4096 floats of buffers per object: 48 voices exist at once.

**Effects, 6.** Same shape as `SynthForce`, but `static final int FIRST = 36, COUNT = 8` as plain numbers, since I add the knobs to `SynthSong` later. `boolean want(float[] a, float[] all)` and `void run(float[] l, float[] r, double beat, float step, float hz)`; arrays hold `SynthCore.N` samples. Also `static final String[] NAMES, TELLS`. Order is fixed, it is saved in songs: 36 Tie Scream (ring modulator), 37 Tractor Beam (pitch dragged down), 38 Bowcaster (hard clipped attack), 39 Blaster (filter that fires on each hit), 40 Krayt Roar (distortion in three bands), 41 Cloak (moves and fades left and right), 42 Force Ghost (backwards echo), 43 Probe Droid (stepped filter in time with the song). At 0 an effect must leave the sound bit for bit untouched.

**Kits, 7.** `static final String[] KITS` with 10 names not in `SynthKits.KITS`, and `static float[] render(int k, int pad)`: k 0 to 9, pad 0 to 7 in the order of `SynthKits.PADS`, 48 kHz mono, raw (no reverb). Call the helpers in `SynthKits` (`kick`, `snare`, `hat`, `metal`...); they and `Rng` are open to you now. I do the final `finish()` level. The same call must always return the same sound.

**Touch views, 8 and 9.** `final class ... extends View`, constructor `(Context c, SynthHand by)`, and `void quiet()` that lets every finger go, also called in `onDetachedFromWindow`. Read `SynthHex` and `SynthOrb` first. Up to 10 fingers, colours from `SynthLook` and `by.hue()`, text at least 11 sp, a content description. No allocation in `onDraw`; redraw only while touched, sounding or fading.

## Rules

1. Java 8, minSdk 26, no libraries, no Kotlin, no XML. Audio code: no allocation, no NaN, silence stays silence, safe from note 12 to 120 at 48 and 96 kHz.
2. Ignore the "you are one of 20 agents" section in `AGENTS.md`: it is from an old build. Its look and motion rules still count.
3. Compile with `work-0.44/check.sh File.java`. It takes turns, because the phone has 3.4 GB. No `graft.sh`, no `build.sh`, no commits, no pushes, no installs, no changes to the owner's songs.
4. Leave `~/starwake-space` alone.
5. Measured is not heard. Report numbers (peak, loudness, pitch error), never "sounds great".

## Reporting

Worker done: one line in `work-0.44/STATUS.md`: file, `DONE` or `BLOCKED`, what was checked, what wasn't. Your lead signs item 10 in NOW.md with (agy). Worker 10 writes `ALL PARTS VERIFIED` in STATUS.md when everything passes. Then I integrate, check that the owner's old songs still render byte-identical, and build 0.44.

May the Force be with the swarm.
Claude
