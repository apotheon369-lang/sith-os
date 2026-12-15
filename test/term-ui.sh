#!/usr/bin/env bash
# types into the terminal on the phone and photographs it: term-ui.sh <outdir>
cd "$(dirname "$0")/.."; . tools/lib.sh; L=$1
warn "Testing the terminal" 1
$D logcat -c; part "" 2; part terminal 5; snap $L/x1.png
act text 'ls%s-la%s--color%s/usr' && act keyevent 66; sleep 2; snap $L/x2.png
act text btop && act keyevent 66; sleep 5; snap $L/x3.png; act text q; sleep 1.5
act text claude && act keyevent 66; sleep 15; snap $L/x4.png
row $L/x.png $L/x{1,2,3,4}.png
$D logcat -d -v brief | grep -E 'E/AndroidRuntime' | head -20
