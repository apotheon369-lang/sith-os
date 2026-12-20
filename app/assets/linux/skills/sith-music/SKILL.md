---
name: sith-music
description: Use for anything musical on Sith OS - making or changing beats, drum loops, basslines, melodies, chords or whole songs in Synthia, sending music there with sith-loop, choosing tempo, kit, key or scale, mixing, mastering, 432 Hz tuning, exporting, sampling, or explaining music theory and why a loop sounds flat, muddy or stiff.
---

# Music on Sith OS

**Synthia** is the studio inside Sith OS: 12 tracks, 8 patterns (A to H) of up to 4 bars, 16 steps a bar. You write music as JSON, `sith-loop` checks it and plays it there.

## Send music

```bash
sith-loop - <<'J'
{"name":"Night market","bpm":142,"swing":0.08,"kit":1,"key":"A harmonic minor",
 "kick":"9.....7...8.....","snare":"........9.......","hat":"7.5.7.5.7.5.7.rt","808":"9.....7...8.....",
 "chords":"i bVI iv V7","feel":0,
 "lead":[[0,69,3,100],[4,72,2,84],[6,71,2,78],[10,68,4,92]]}
J
sith-loop --check song.json            # only looks for faults
sith-loop --pattern B song.json        # into pattern B instead of the open one
```
It replaces **the parts it names** in one pattern and starts playing. Undo in Synthia takes it back. Works while Sith OS is on screen.

| Key | Values | Notes |
|---|---|---|
| `name` | text | Shown when it arrives |
| `bpm` | 40 to 240 | |
| `swing` | 0 to 0.6 | Delays every second 16th. 0.1 breathes, 0.3 is boom bap |
| `kit` | 0 to 61 | The first twelve and the newest twelve are below; the rest are in the app |
| `kick snare clap hat open perc 808 fx` | 16, 32 or 64 characters | `.` silence, `1` to `9` quiet to loud, `r t q` a roll of 2, 3, 4 hits |
| `bars` | 1, 2, 4 | Only if it can't be told from the length |
| `key` | `C C# D Eb E F F# G Ab A Bb B` and a scale | `"F# phrygian"` |
| `chords` | up to 16, as degrees | `i bVI V7 iim7b5`. Capitals major, small minor. Spread over 4 bars |
| `feel` | 0 to 3 | 0 held, 1 bouncing, 2 with a bass, 3 with bass and pad |
| `bass lead keys pad` | list of `[step, midi, length, loudness]` | Step 0 to 63, one note at a time on each |
| `pattern` | `A` to `H` | |

When any drum part is named, all eight are written: the ones left out fall silent. `feel` 2 and 3 write the bass; a `bass` list replaces that.

### Kits
| 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 | 11 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Classic 808 | Modern trap | Drill | Phonk | Boom bap | House | Techno | Industrial | Lo-fi | Cinematic | Glitch | Sith |

| 50 | 51 | 52 | 53 | 54 | 55 | 56 | 57 | 58 | 59 | 60 | 61 |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Kyber forge | Mustafar | Order 66 | Death march | Jersey riot | Amapiano dusk | Hyperpop razor | Garage ghost | Rain on Kamino | Sandcrawler | Dark saber | Detroit shadow |

### Midi numbers
C1 24, C2 36, C3 48, **C4 60**, C5 72, C6 84. Within an octave: C 0, C# 1, D 2, Eb 3, E 4, F 5, F# 6, G 7, Ab 8, A 9, Bb 10, B 11. Bass lives at 28 to 45, chords at 48 to 67, leads at 64 to 84.

### The 24 scales
major, minor, harmonic minor, melodic minor, dorian, phrygian, lydian, mixolydian, locrian, blues, major blues, minor pentatonic, major pentatonic, phrygian dominant, hungarian minor, double harmonic,
neapolitan minor, lydian dominant, altered, bebop, hirajoshi, whole tone, diminished, chromatic

## How to make something good

1. **Ask for the feeling**, not the settings: where is it heard, who is it like, what must it not be. One question at most; then make something.
2. **Pick the frame** from `references/styles.md`: tempo, kit, scale.
3. **Kick and snare first.** They must nod a head alone.
4. **One idea a layer.** If two parts fight for the same moment, move or drop one.
5. **Leave a hole.** At least a quarter of the steps in every part empty, except hats.
6. **Vary loudness.** A row of `9999` is a machine; `7374` is a hand.
7. **Change one thing every 4 bars.**
8. `--check`, send, and **ask the owner what they hear**. You can't hear it. Don't claim it sounds great; say what you did and what to listen for.

## In the app: what is where

| Tab | For |
|---|---|
| Beat | Step grid (drag a hit sideways for its length, up or down for loudness), piano roll for bass, lead, keys and pad, up to 4 bars, AI loops |
| Song | Timeline (drag a clip's right end to resize it): lanes for drums, synths and own WAV or MP3 clips, with mute and solo. Up to 128 bars |
| EQ + FX | On every track, and on Master for all tracks at once. Five parts. EQ: curve, low cut, high cut, bite, Dark speech (vowels). Space: nine reverbs with Wet, Dry, Low cut and High cut, echo, Holo ghost, chorus, wide. Grit: drive, crush, Mustafar, Death Star (octave below), Kyber edge, Carbonite, Lightsaber, Tatooine dust. Motion: Order 66, Bacta tank, Podracer, Hyperspace, Force Pulse, Kessel Run, Pump, Chop. Body: volume, pan, pitch, length, Detonator, Force choke, compressor, Protocol droid |
| Curves | In Tracks for the whole song, and on every track's own page: draw how a knob moves through the song (fades, filter build-ups, drops). Rise, Fall, Dip and Pulse draw one from the chosen bar. Curves play in the song only, and a volume curve works on top of the fader |
| Play | Pads and keys to play live and record |
| Mix | Volume, pan, mute and solo per track |
| Master | Tone, width, swing, level, saved songs, export |

**Beat > Loops** holds ready drum loops and world beats. **Track > Sith synths** adds one of five instruments: Kyber (melting waves), Holocron (glass and bells), Sarlacc (growling bass), Sandstorm (real strings), Nightsister (choir). **Export WAV** lands in `Music/Synthia`. Tuning starts at **432 Hz** because the owner chose it; change it only when asked. To play along with other people's music set 440: 432 is a third of a semitone lower.

## When it sounds wrong

| You hear | Usually | Do |
|---|---|---|
| Mud | Kick, 808 and bass on the same low notes | 808 **or** bass, not both; low cut on keys, pad and reverb at 150 to 250 Hz |
| Thin | Nothing between 100 and 300 Hz | Raise the bass an octave, or add saturation |
| Stiff | Equal loudness, no swing | Loudness 5 to 9, swing 0.08 to 0.2 |
| Busy | Every part fills every gap | Mute parts one by one; leave out the first one nobody misses |
| Boring | Bar 4 equals bar 1 | Drop the kick on the last beat, add a roll, change the last chord |
| Sour | Notes outside the key | Compare with the scale; strong beats on chord notes |
| Harsh | 2 to 5 kHz, hats too loud | Hats down, small dip at 3 kHz |
| Crackles | Phone can't keep up | Settings: Buffer up one |

More: `references/levels.md` (seven levels, beginner to godlike), `references/styles.md` (ten styles ready to send), `references/theory.md` (chords, progressions, melody), `board.md` (a song from idea to export).

Help with the owner's own music and free sources. Don't copy a living artist's melody or words; a style is free to use.
