#!/usr/bin/env bash
# drops stand-ins whose real class exists and fixes the agents' usual multi-catch slip
cd "$(dirname "$0")/.."; for f in $1/src/com/sith/os/*.java; do [ -s app/java/com/sith/os/$(basename $f) ] && rm $f; done
sed -i -E 's/(SecurityException \| )+RuntimeException/RuntimeException/; s/RuntimeException( \| SecurityException)+/RuntimeException/' app/java/com/sith/os/*.java; ls $1/src/com/sith/os
