#!/usr/bin/env bash
set -euo pipefail; cd "$(dirname "$0")/../.."; O=$(mktemp -d); javac -d "$O" app/java/com/sith/os/AppLibraryMoves.java tools/drawertest/DrawerTest.java; java -cp "$O" com.sith.os.DrawerTest; rm -r "$O"
