#!/usr/bin/env bash
# shots.sh <outdir> <screen>...: opens parts of Sith OS and photographs each
D="adb -s ${DEV:-10.140.15.104:41867}"; O=$1; shift
for s in "$@"; do
  if [ $s = home ]; then $D shell am start -n com.sith.os/.MainActivity >/dev/null; else $D shell am start -n com.sith.os/.MainActivity --es open $s >/dev/null; fi
  sleep 2.5; $D exec-out screencap -p > $O/$s.png
done
python3 - $O "$@" <<'P'
import sys; from PIL import Image
o,n=sys.argv[1],sys.argv[2:]; s=Image.new('RGB',(len(n)*440,936),'#666')
for i,x in enumerate(n): s.paste(Image.open(f'{o}/{x}.png').convert('RGB').resize((432,936)),(i*440,0))
s.save(f'{o}/sheet.png')
P
