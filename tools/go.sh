#!/usr/bin/env bash
# go.sh <version code>: build, install; stops at the first error
cd "$(dirname "$0")/.."; set -o pipefail
VCODE=$1 VNAME=${2:-0.$1} bash build.sh > logs/build.log 2>&1 || { grep -A2 'rror' logs/build.log | head -60; exit 1; }
adb -s ${DEV:-10.140.15.104:41867} install -r dist/SITH-OS.apk 2>&1 | grep -iE 'success|fail|complete'
