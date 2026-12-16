#!/usr/bin/env bash
# Revan's server, launcher side and Linux command against each other, on this Linux
cd "$(dirname "$0")/../.."; O=$(mktemp -d); trap 'kill $P 2>/dev/null; rm -rf "$O"' EXIT; javac -nowarn -d "$O" app/java/com/sith/os/Revan.java tools/revantest/RevanTest.java || exit 1
export K=$(python3 -c 'import secrets;print(secrets.token_hex(32))'); echo "$K" > "$O/key"; REVAN_KEY=$K java -Xmx64m -cp "$O" com.sith.os.Revan & P=$!
java -Xmx64m -cp "$O" com.sith.os.RevanTest || exit 1
export REVAN_KEYFILE=$O/key; B=app/assets/linux/bin/sith-revan; python3 $B status; python3 $B run sh -c 'echo "out $1"; exit 5' x 'two words'; echo "code $?"; python3 $B stop; sleep 1; python3 $B status; true
