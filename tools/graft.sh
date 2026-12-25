#!/usr/bin/env bash
# graft.sh BASE.apk CODE NAME: this source's Synthia, top bar, Forge screen, home grid, left page, widgets, app menu and app drawer inside a newer release. Needs javac, apksigner, android.jar and r8.jar (JAR, R8).
set -euo pipefail; cd "$(dirname "$0")/.."; BASE=$1; JAR=${JAR:-$HOME/photo-widgets/tools/android.jar}; R8=${R8:-$HOME/photo-widgets/tools/r8.jar}; B=build/graft; rm -rf $B; mkdir -p $B/{base,cls,stubs,dex} dist
unzip -qo "$BASE" -d $B/base
javac -source 8 -target 8 -bootclasspath "$JAR" -Xlint:-options -d $B/stubs tools/stubs/java/lang/invoke/*.java
javac -source 8 -target 8 -bootclasspath "$JAR:$B/stubs" -Xlint:-options -nowarn -encoding UTF-8 -d $B/cls $(find app/java -name '*.java') 2>/dev/null
# KEEP_SYNTH=1 leaves Synthia as it is in BASE
OLDSYN=Lcom/sith/os/Synth; NEWSYN=$(echo $B/cls/com/sith/os/Synth*.class); if [ -n "${KEEP_SYNTH:-}" ]; then OLDSYN=; NEWSYN=; fi
python3 -I tools/graft.py strip $B/base/classes.dex $B/old.dex $OLDSYN Lcom/sith/os/{HomePager,Widget,AppMenu,AppLibrary,TermWindow,TopBar,Sentinel,ForgeSheet,TodayView,EmpireCard,Harmony,'App;','LinuxService;'}
(cd $B/cls && jar cf ../all.jar .)
java -Xmx900m -cp "$R8" com.android.tools.r8.D8 --release --min-api 26 --lib "$JAR" --classpath $B/all.jar --output $B/dex $B/old.dex $NEWSYN $B/cls/com/sith/os/{HomePager,Widget,AppMenu,AppLibrary,TermWindow,TopBar,Sentinel,ForgeSheet,TodayView,EmpireCard,Harmony}*.class $B/cls/com/sith/os/{App,LinuxService}.class
python3 -I tools/graft.py manifest $B/base/AndroidManifest.xml $B/numbered.xml "$2" "$3"
python3 -I tools/graft.py pin $B/numbered.xml $B/AndroidManifest.xml
[ -n "${KEEP_SYNTH:-}" ] || cp app/assets/linux/skills/sith-music/SKILL.md $B/base/assets/linux/skills/sith-music/SKILL.md
cp app/assets/linux/bin/{sith-bridge,sith-serve.py} $B/base/assets/linux/bin/
cat > $B/zip.py <<'P'
import sys, zipfile
base, root, out = sys.argv[1:4]; new = {'classes.dex': root + '/dex/classes.dex', 'AndroidManifest.xml': root + '/AndroidManifest.xml', 'assets/linux/skills/sith-music/SKILL.md': root + '/base/assets/linux/skills/sith-music/SKILL.md'}
for n in ('sith-bridge', 'sith-serve.py'): new['assets/linux/bin/' + n] = root + '/base/assets/linux/bin/' + n
with zipfile.ZipFile(base) as a, zipfile.ZipFile(out, 'w') as z:
    for i in a.infolist():
        if i.filename.startswith('META-INF/'): continue
        data = open(new[i.filename], 'rb').read() if i.filename in new else a.read(i); zi = zipfile.ZipInfo(i.filename, (2026, 1, 1, 0, 0, 0)); zi.create_system = 0; zi.external_attr = i.external_attr; zi.compress_type = i.compress_type
        if i.compress_type == 0: zi.extra = b'\0' * (-(z.fp.tell() + 30 + len(i.filename.encode())) % 4)
        z.writestr(zi, data, compress_type=i.compress_type, compresslevel=9 if i.compress_type else None)
P
python3 -I $B/zip.py "$BASE" $B $B/unsigned.apk
apksigner sign --ks sithos.keystore --ks-key-alias sithos --ks-pass pass:sithos1 --key-pass pass:sithos1 --out "dist/SITH-OS-$3.apk" $B/unsigned.apk
apksigner verify --print-certs "dist/SITH-OS-$3.apk" | head -2; ls -la "dist/SITH-OS-$3.apk"
