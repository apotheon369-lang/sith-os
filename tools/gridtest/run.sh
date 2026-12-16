#!/usr/bin/env bash
set -euo pipefail; cd "$(dirname "$0")/../.."; O=$(mktemp -d); javac -d "$O" app/java/com/sith/os/WidgetGrid.java tools/gridtest/GridTest.java; java -cp "$O" com.sith.os.GridTest; rm -r "$O"
