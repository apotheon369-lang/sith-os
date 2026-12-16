#!/usr/bin/env bash
# Death Star's paths, links and limits, on this Linux
cd "$(dirname "$0")/../.."; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT; javac -nowarn -cp "$HOME/android-sdk/android-34/android.jar:build/classes" -d "$O" tools/startest/StarTest.java && java -Xmx64m -cp "$O:build/classes:$HOME/android-sdk/android-34/android.jar" com.sith.os.StarTest
