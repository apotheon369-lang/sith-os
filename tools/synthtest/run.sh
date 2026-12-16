#!/usr/bin/env bash
# Synthia's sound and data tests, on this Linux
set -e; J=$HOME/android-sdk/json.jar; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT; cd "$(dirname "$0")/../../app/java/com/sith/os"
javac -nowarn -cp "$J" -d "$O" Synth{Core,Song,Kits,Patch}.java Harmony.java ../../../../../tools/synthtest/SynthTest.java; java -Xmx400m -cp "$O:$J" com.sith.os.SynthTest
