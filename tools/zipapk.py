"""Assemble an unsigned APK: zipapk.py <out.apk> <stage_dir> <assets_dir>
resources.arsc and PNGs are stored uncompressed and 4-byte aligned (required for targetSdk 30+)."""
import os, sys, zipfile

out, stage, assets = sys.argv[1:4]
files = [("AndroidManifest.xml", f"{stage}/AndroidManifest.xml"), ("classes.dex", f"{stage}/classes.dex"),
         ("resources.arsc", f"{stage}/resources.arsc")]
for d, _, fs in os.walk(f"{stage}/res"):
    for f in fs:
        p = os.path.join(d, f); files.append((os.path.relpath(p, stage), p))
for d, _, fs in os.walk(assets):
    for f in sorted(fs):
        p = os.path.join(d, f); files.append(("assets/" + os.path.relpath(p, assets), p))

jni = os.path.join(os.path.dirname(assets), "jni")
for d, _, fs in os.walk(jni):
    for f in sorted(fs):
        p = os.path.join(d, f); files.append(("lib/" + os.path.relpath(p, jni), p))

STORE_EXT = (".arsc", ".png", ".woff2", ".tgz")
with zipfile.ZipFile(out, "w") as z:
    for name, path in files:
        data = open(path, "rb").read()
        zi = zipfile.ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
        zi.create_system = 0
        if name.endswith(STORE_EXT):
            zi.compress_type = zipfile.ZIP_STORED
            # pad the local header's extra field so file data starts on a 4-byte boundary
            offset = z.fp.tell() + 30 + len(name.encode())
            pad = (4 - offset % 4) % 4
            zi.extra = b"\0" * pad
        else:
            zi.compress_type = zipfile.ZIP_DEFLATED
        z.writestr(zi, data, compress_type=zi.compress_type, compresslevel=9 if zi.compress_type == zipfile.ZIP_DEFLATED else None)
print(len(files), "entries")
