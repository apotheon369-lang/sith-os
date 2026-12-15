#!/usr/bin/env bash
# side.sh <code>: build and install from a copy, with unfinished files left out (SKIP) or taken from the last commit (OLD)
cd "$(dirname "$0")/.."; B=/tmp/claude-0/s/373908770237/scratchpad/side; rm -rf $B; mkdir -p $B/logs
cp -r app tools build.sh sithos.keystore $B/ && for f in $SKIP; do rm -f $B/app/java/com/sith/os/$f.java; done; for f in $OLD; do git show HEAD:app/java/com/sith/os/$f.java > $B/app/java/com/sith/os/$f.java; done
bash $B/tools/go.sh $1
