#!/usr/bin/env bash
set -euo pipefail
TESTDIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$TESTDIR/../.." && pwd)"
SRCDIR="$ROOT/app/java/com/sith/os"
OUT="$TESTDIR/out"
CP="$HOME/photo-widgets/tools/android.jar:$HOME/backups/synthia-preview/json.jar"

mkdir -p "$OUT"
rm -rf "$OUT"/*

if [ $# -eq 0 ]; then
    echo "Usage: $0 <target>..."
    exit 1
fi

TARGETS=("$@")
SRC_FILES=("$TESTDIR/Verify044.java")
AUDIT_ARGS=()

for t in "${TARGETS[@]}"; do
    case "$t" in
        dark)
            SRC_FILES+=("$SRCDIR/SynthDark.java")
            AUDIT_ARGS+=("SynthDark")
            ;;
        armory)
            SRC_FILES+=("$SRCDIR/SynthArmory.java")
            ;;
        SynthSaber|SynthHarp|SynthStorm|SynthWheel)
            AUDIT_ARGS+=("$t")
            ;;
        *)
            SRC_FILES+=("$SRCDIR/${t}.java")
            AUDIT_ARGS+=("$t")
            ;;
    esac
done

# Run static audit first if applicable
AUDIT_RC=0
if [ ${#AUDIT_ARGS[@]} -gt 0 ]; then
    python3 "$TESTDIR/audit_views.py" "${AUDIT_ARGS[@]}" || AUDIT_RC=1
fi

# Collect Java targets to run through Verify044
JAVA_TARGETS=()
for t in "${TARGETS[@]}"; do
    case "$t" in
        SynthSaber|SynthHarp|SynthStorm|SynthWheel) ;;
        *) JAVA_TARGETS+=("$t") ;;
    esac
done

JAVA_RC=0
if [ ${#JAVA_TARGETS[@]} -gt 0 ]; then
    flock /tmp/synthia-044.lock javac -J-Xmx500m -nowarn -proc:none -Xlint:-options -source 8 -target 8 -encoding UTF-8 -cp "$CP" -sourcepath "$ROOT/app/java" -d "$OUT" "${SRC_FILES[@]}"
    flock /tmp/synthia-044.lock java -Xmx256m -cp "$OUT:$CP" com.sith.os.Verify044 "${JAVA_TARGETS[@]}" || JAVA_RC=1
fi

if [ $AUDIT_RC -ne 0 ] || [ $JAVA_RC -ne 0 ]; then
    exit 1
fi
echo "ALL CHECKS PASSED FOR: $*"
