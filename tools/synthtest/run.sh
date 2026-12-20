#!/usr/bin/env bash
# Synthia's sound and data tests, on this Linux
set -e; J=${JSON:-$(cd "$(dirname "$0")" && pwd)/json.jar}; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT; cd "$(dirname "$0")/../../app/java/com/sith/os"
javac -nowarn -cp "$J" -d "$O" Synth{Core,Song,Line,Kits,Patch,Roots,Space,Force,Vst,Dark,Armory,Tone,ToneBeskar,ToneDroid,ToneCantina,ToneThrone,ToneDeathStar}.java Harmony.java ../../../../../tools/synthtest/{SynthTest,Shablam}.java; java -Xmx900m -cp "$O:$J" com.sith.os.SynthTest
