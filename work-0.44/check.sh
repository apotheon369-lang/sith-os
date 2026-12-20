#!/usr/bin/env bash
# check.sh Name.java ...: compiles these files of app/java/com/sith/os. One at a time, the phone has little memory.
set -e; cd "$(dirname "$0")/../app/java/com/sith/os"; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
flock /tmp/synthia-044.lock javac -J-Xmx500m -nowarn -proc:none -Xlint:-options -source 8 -target 8 -encoding UTF-8 -cp "$HOME/photo-widgets/tools/android.jar" -sourcepath ../../.. -d "$O" "$@" && echo "OK: $*"
