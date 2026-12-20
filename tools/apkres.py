"""Write Android binary XML (AXML), a minimal resources.arsc and the app icon, without aapt2.
Usage: apkres.py <outdir>  -> outdir/AndroidManifest.xml, resources.arsc, res/..."""
import os, struct, sys
try: from PIL import Image, ImageDraw, ImageFilter
except ImportError: pass  # only the icons need it

ANDROID_NS = "http://schemas.android.com/apk/res/android"
ATTR = {  # android.R.attr ids (from android.jar)
    "theme": 0x01010000, "excludeFromRecents": 0x01010017, "taskAffinity": 0x01010012, "resource": 0x01010025, "description": 0x01010020, "accessibilityFeedbackType": 0x01010382, "accessibilityFlags": 0x01010384, "accessibilityEventTypes": 0x01010380, "canRetrieveWindowContent": 0x01010385, "stateNotNeeded": 0x01010016, "screenOrientation": 0x0101001e, "resizeableActivity": 0x010104f6, "label": 0x01010001, "icon": 0x01010002, "name": 0x01010003,
    "exported": 0x01010010, "configChanges": 0x0101001f, "launchMode": 0x0101001d,
    "drawable": 0x01010199, "minSdkVersion": 0x0101020c, "versionCode": 0x0101021b, "versionName": 0x0101021c,
    "windowSoftInputMode": 0x0101022b, "targetSdkVersion": 0x01010270, "allowBackup": 0x01010280,
    "hardwareAccelerated": 0x010102d3, "roundIcon": 0x0101052c, "requestLegacyExternalStorage": 0x01010603,
    "permission": 0x01010006, "value": 0x01010024, "foregroundServiceType": 0x01010599, "mimeType": 0x01010026, "usesCleartextTraffic": 0x010104ec, "extractNativeLibs": 0x010104ea, "maxSdkVersion": 0x01010271, "authorities": 0x01010018, "multiprocess": 0x01010013, "enabled": 0x0101000e, "required": 0x0101028e,
}
T_REF, T_STR, T_DEC, T_HEX, T_BOOL = 0x01, 0x03, 0x10, 0x11, 0x12


def string_pool(strings):
    """UTF-16 string pool chunk."""
    offs, data = [], b""
    for s in strings:
        offs.append(len(data))
        u = s.encode("utf-16-le")
        n = len(u) // 2
        data += (struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF) if n > 0x7FFF else struct.pack("<H", n)) + u + b"\0\0"
    while len(data) % 4: data += b"\0"
    hdr = 28
    start = hdr + 4 * len(strings)
    body = b"".join(struct.pack("<I", o) for o in offs) + data
    return struct.pack("<HHIIIIII", 0x0001, hdr, hdr + len(body), len(strings), 0, 0, start, 0) + body


class AXML:
    """el = (tag, [(name, type, value)], [children]); android-namespaced attrs are those in ATTR."""
    def __init__(self, root):
        self.root = root
        attrs, others = [], []
        def walk(e):
            tag, at, kids = e
            for (n, _, v) in at:
                if n in ATTR and n not in attrs: attrs.append(n)
            for (n, t, v) in at:
                if n not in ATTR and n not in others: others.append(n)
                if t == T_STR and v not in others: others.append(v)
            if tag not in others: others.append(tag)
            for k in kids: walk(k)
        walk(root)
        attrs.sort(key=lambda n: ATTR[n])
        self.strings = attrs + [s for s in others + ["android", ANDROID_NS] if s not in attrs]
        self.strings = list(dict.fromkeys(self.strings))
        self.nattr = len(attrs)

    def idx(self, s): return self.strings.index(s)

    def build(self):
        S = self.idx
        chunks = []
        resmap = b"".join(struct.pack("<I", ATTR[n]) for n in self.strings[: self.nattr])
        chunks.append(struct.pack("<HHI", 0x0180, 8, 8 + len(resmap)) + resmap)
        chunks.append(struct.pack("<HHIIIII", 0x0100, 16, 24, 1, 0xFFFFFFFF, S("android"), S(ANDROID_NS)))
        def el(e):
            tag, at, kids = e
            at = sorted(at, key=lambda a: ATTR.get(a[0], 0xFFFFFFFF))
            ab = b""
            for (n, t, v) in at:
                ns = S(ANDROID_NS) if n in ATTR else 0xFFFFFFFF
                if t == T_STR: raw, data = S(v), S(v)
                elif t == T_BOOL: raw, data = 0xFFFFFFFF, 0xFFFFFFFF if v else 0
                else: raw, data = 0xFFFFFFFF, v
                ab += struct.pack("<IIIHBBI", ns, S(n), raw, 8, 0, t, data)
            body = struct.pack("<IIHHHHHH", 0xFFFFFFFF, S(tag), 20, 20, len(at), 0, 0, 0) + ab
            chunks.append(struct.pack("<HHIII", 0x0102, 16, 16 + len(body), 1, 0xFFFFFFFF) + body)
            for k in kids: el(k)
            chunks.append(struct.pack("<HHIIIII", 0x0103, 16, 24, 1, 0xFFFFFFFF, 0xFFFFFFFF, S(tag)))
        el(self.root)
        chunks.append(struct.pack("<HHIIIII", 0x0101, 16, 24, 1, 0xFFFFFFFF, S("android"), S(ANDROID_NS)))
        body = string_pool(self.strings) + b"".join(chunks)
        return struct.pack("<HHI", 0x0003, 8, 8 + len(body)) + body


# Another app's "Add to home screen" for a widget. Its own task: Android clears the task it starts this in.
PIN = ("activity", [("name", T_STR, "com.sith.os.WidgetPin"), ("exported", T_BOOL, True), ("theme", T_REF, 0x01030010), ("excludeFromRecents", T_BOOL, True),
                    ("taskAffinity", T_STR, "com.sith.os.pin"), ("screenOrientation", T_DEC, 1), ("configChanges", T_HEX, 0xFB0)],
       [("intent-filter", [], [("action", [("name", T_STR, "android.content.pm.action.CONFIRM_PIN_APPWIDGET")], [])])])


# the terminal's own window, which can be resized and split
TERM = ("activity", [("name", T_STR, "com.sith.os.TermWindow"), ("exported", T_BOOL, True), ("label", T_STR, "Sith Terminal"), ("launchMode", T_DEC, 2), ("resizeableActivity", T_BOOL, True),
                     ("taskAffinity", T_STR, "com.sith.os.terminal"), ("configChanges", T_HEX, 0x1FF0), ("windowSoftInputMode", T_HEX, 0x10)],
        [("intent-filter", [], [("action", [("name", T_STR, "android.intent.action.MAIN")], []), ("category", [("name", T_STR, "android.intent.category.LAUNCHER")], [])])])


def config(density=0, sdk=0):
    c = bytearray(64)
    struct.pack_into("<I", c, 0, 64)
    struct.pack_into("<H", c, 14, density)
    struct.pack_into("<H", c, 24, sdk)
    return bytes(c)


def arsc(package, entries):
    """entries: list of (key, {config_bytes: path}) for type 'drawable' (type id 1)."""
    paths = []
    for _, m in entries:
        for p in m.values():
            if p not in paths: paths.append(p)
    keys = [k for k, _ in entries]
    configs = []
    for _, m in entries:
        for c in m:
            if c not in configs: configs.append(c)
    # typeSpec
    flags = []
    for _, m in entries:
        f = 0
        if len(m) > 1 or any(struct.unpack_from("<H", c, 14)[0] for c in m): f |= 0x0100
        if any(struct.unpack_from("<H", c, 24)[0] for c in m): f |= 0x0400
        flags.append(f)
    spec = struct.pack("<HHIBBHI", 0x0202, 16, 16 + 4 * len(keys), 1, 0, 0, len(keys)) + b"".join(struct.pack("<I", f) for f in flags)
    types = b""
    for c in configs:
        offs, data = [], b""
        for i, (k, m) in enumerate(entries):
            if c in m:
                offs.append(len(data))
                data += struct.pack("<HHI", 8, 0, i) + struct.pack("<HBBI", 8, 0, T_STR, paths.index(m[c]))
            else: offs.append(0xFFFFFFFF)
        hdr = 20 + len(c)
        start = hdr + 4 * len(keys)
        body = b"".join(struct.pack("<I", o) for o in offs) + data
        types += struct.pack("<HHIBBHII", 0x0201, hdr, hdr + len(body), 1, 0, 0, len(keys), start) + c + body
    tpool, kpool = string_pool(["drawable"]), string_pool(keys)
    name = package.encode("utf-16-le").ljust(256, b"\0")
    hdr = 288
    pkg_body = tpool + kpool + spec + types
    pkg = struct.pack("<HHII", 0x0200, hdr, hdr + len(pkg_body), 0x7F) + name + struct.pack("<IIIII", hdr, 1, hdr + len(tpool), len(keys), 0) + pkg_body
    gpool = string_pool(paths)
    body = gpool + pkg
    return struct.pack("<HHII", 0x0002, 12, 12 + len(body), 1) + body


def icons(out):
    """The crown: the same art as the icon set, split into an adaptive icon's two layers."""
    import subprocess
    sys.path.insert(0, os.path.expanduser("~/sith-icons/tools"))
    import icons as I
    d = f"{out}/res/drawable-nodpi-v4"; os.makedirs(d, exist_ok=True)
    full = I.svg("empire")
    cut = full.index('<g transform="translate(128 124)')
    head = full[:full.index("</defs>") + 7]
    fg = head.replace('viewBox="0 0 256 256"', 'viewBox="-64 -64 384 384"') + full[cut:]
    bg = head + '<rect width="256" height="256" fill="url(#plate)"/><rect width="256" height="256" fill="url(#glow)"/></svg>'
    for n, svg, px in (("icon", full, 192), ("icon_fg", fg, 432), ("icon_bg", bg, 432)):
        subprocess.run(["rsvg-convert", "-w", str(px), "-h", str(px), "-o", f"{d}/{n}.png"], input=svg.encode(), check=True)
    Image.open(f"{d}/icon.png").getchannel("A")
    t = Image.new("RGBA", (96, 96), (0, 0, 0, 0)); td = ImageDraw.Draw(t)
    td.polygon([(14, 70), (8, 28), (30, 46), (48, 16), (66, 46), (88, 28), (82, 70)], fill=(255, 255, 255, 255)); td.rectangle((16, 76, 80, 84), fill=(255, 255, 255, 255))
    t.save(f"{d}/note.png")
    # the Death Star in the Files app's list of drives
    t = Image.new("RGBA", (96, 96), (0, 0, 0, 0)); td = ImageDraw.Draw(t); td.ellipse((8, 8, 88, 88), fill=(255, 255, 255, 255)); td.rectangle((8, 47, 88, 52), fill=(0, 0, 0, 0)); td.ellipse((46, 18, 68, 40), fill=(0, 0, 0, 0)); td.ellipse((53, 25, 61, 33), fill=(255, 255, 255, 255)); t.save(f"{d}/star.png")


def main(out):
    os.makedirs(out, exist_ok=True)
    icons(out)
    ICON = 0x7F010000
    pkg = "com.sith.os"
    P = "android.permission."
    perms = [P + x for x in ("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "QUERY_ALL_PACKAGES", "REQUEST_DELETE_PACKAGES", "WRITE_SETTINGS",
             "WRITE_SECURE_SETTINGS", "ACCESS_NOTIFICATION_POLICY", "READ_CALENDAR", "READ_CONTACTS", "VIBRATE", "BLUETOOTH_CONNECT", "READ_PHONE_STATE",
             "POST_NOTIFICATIONS", "WAKE_LOCK", "EXPAND_STATUS_BAR", "FOREGROUND_SERVICE", "FOREGROUND_SERVICE_SPECIAL_USE", "RECORD_AUDIO", "MANAGE_EXTERNAL_STORAGE", "REQUEST_INSTALL_PACKAGES")]
    A = lambda n: ("action", [("name", T_STR, n)], [])
    K = lambda n: ("category", [("name", T_STR, "android.intent.category." + n)], [])
    manifest = ("manifest", [("package", T_STR, pkg), ("versionCode", T_DEC, int(os.environ.get("VCODE", "1"))), ("versionName", T_STR, os.environ.get("VNAME", "1.0"))], [
        ("uses-sdk", [("minSdkVersion", T_DEC, 26), ("targetSdkVersion", T_DEC, 34)], []),
        *[("uses-permission", [("name", T_STR, p)], []) for p in perms],
        ("uses-permission", [("name", T_STR, P + "WRITE_EXTERNAL_STORAGE"), ("maxSdkVersion", T_DEC, 29)], []),
        ("uses-permission", [("name", T_STR, P + "READ_EXTERNAL_STORAGE"), ("maxSdkVersion", T_DEC, 29)], []),
        # permissions imply hardware; without these lines tablets and phones that lack it are turned away
        *[("uses-feature", [("name", T_STR, "android.hardware." + f), ("required", T_BOOL, False)], []) for f in ("telephony", "bluetooth", "wifi", "touchscreen", "screen.portrait", "microphone", "camera", "camera.flash", "location")],
        ("application", [("label", T_STR, "Sith OS"), ("icon", T_REF, ICON), ("roundIcon", T_REF, ICON), ("allowBackup", T_BOOL, False), ("extractNativeLibs", T_BOOL, True),
                         ("hardwareAccelerated", T_BOOL, True), ("theme", T_REF, 0x01030009)], [
            ("activity", [("name", T_STR, pkg + ".MainActivity"), ("exported", T_BOOL, True), ("launchMode", T_DEC, 2), ("stateNotNeeded", T_BOOL, True),
                          ("screenOrientation", T_DEC, 1), ("configChanges", T_HEX, 0xFB0), ("windowSoftInputMode", T_HEX, 0x10)], [
                ("intent-filter", [], [A("android.intent.action.MAIN"), K("HOME"), K("DEFAULT"), K("LAUNCHER")]),
                ("intent-filter", [], [A("android.intent.action.ASSIST"), A("android.intent.action.VOICE_COMMAND"), K("DEFAULT")])]),
            ("activity", [("name", T_STR, pkg + ".LockActivity"), ("exported", T_BOOL, False), ("launchMode", T_DEC, 3), ("excludeFromRecents", T_BOOL, True),
                          ("taskAffinity", T_STR, pkg + ".lock"), ("screenOrientation", T_DEC, 1), ("configChanges", T_HEX, 0xFB0)], []),
            PIN, TERM,
            ("service", [("name", T_STR, pkg + ".NoticeService"), ("exported", T_BOOL, True), ("label", T_STR, "Sith OS"),
                         ("permission", T_STR, P + "BIND_NOTIFICATION_LISTENER_SERVICE")],
                [("intent-filter", [], [A("android.service.notification.NotificationListenerService")])]),
            ("service", [("name", T_STR, pkg + ".Sentinel"), ("exported", T_BOOL, True), ("label", T_STR, "Claude stop button"), ("permission", T_STR, P + "BIND_ACCESSIBILITY_SERVICE")],
                [("intent-filter", [], [A("android.accessibilityservice.AccessibilityService")]),
                 ("meta-data", [("name", T_STR, "android.accessibilityservice"), ("resource", T_REF, 0x7F010004)], [])]),
            ("service", [("name", T_STR, pkg + ".LinuxService"), ("exported", T_BOOL, False), ("foregroundServiceType", T_HEX, 0x40000000)],
                [("property", [("name", T_STR, "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE"), ("value", T_STR, "Keeps the terminal the user opened running")], [])]),
            # the Files app's way in; only the system holds this permission, others get single files the user picks
            ("provider", [("name", T_STR, pkg + ".DeathStar"), ("authorities", T_STR, pkg + ".files"), ("exported", T_BOOL, True), ("grantUriPermissions", T_BOOL, True), ("permission", T_STR, P + "MANAGE_DOCUMENTS")],
                [("intent-filter", [], [A("android.content.action.DOCUMENTS_PROVIDER")])]),
            ("receiver", [("name", T_STR, pkg + ".LinkReceiver"), ("exported", T_BOOL, True), ("permission", T_STR, P + "DUMP")], []),
        ]),
    ])
    open(f"{out}/AndroidManifest.xml", "wb").write(AXML(manifest).build())
    adaptive = ("adaptive-icon", [], [("background", [("drawable", T_REF, 0x7F010002)], []), ("foreground", [("drawable", T_REF, 0x7F010001)], [])])
    os.makedirs(f"{out}/res/drawable-anydpi-v26", exist_ok=True)
    open(f"{out}/res/drawable-anydpi-v26/icon.xml", "wb").write(AXML(adaptive).build())
    # feedback 16 generic, flag 0x100 the accessibility button; no events and no window content: it can't see the screen
    sentinel = ("accessibility-service", [("description", T_STR, "Shows when Claude is tapping on this phone. The shortcut stops it. It can't read your screen."),
                ("accessibilityEventTypes", T_HEX, 0), ("accessibilityFeedbackType", T_HEX, 16), ("accessibilityFlags", T_HEX, 0x100), ("canRetrieveWindowContent", T_BOOL, False)], [])
    open(f"{out}/res/drawable-nodpi-v4/sentinel.xml", "wb").write(AXML(sentinel).build())
    nodpi, anyv26 = config(density=0xFFFF, sdk=4), config(density=0xFFFE, sdk=26)
    table = arsc(pkg, [
        ("icon", {nodpi: "res/drawable-nodpi-v4/icon.png", anyv26: "res/drawable-anydpi-v26/icon.xml"}),
        ("icon_fg", {nodpi: "res/drawable-nodpi-v4/icon_fg.png"}),
        ("icon_bg", {nodpi: "res/drawable-nodpi-v4/icon_bg.png"}),
        ("note", {nodpi: "res/drawable-nodpi-v4/note.png"}),
        ("sentinel", {nodpi: "res/drawable-nodpi-v4/sentinel.xml"}),
        ("star", {nodpi: "res/drawable-nodpi-v4/star.png"}),
    ])
    open(f"{out}/resources.arsc", "wb").write(table)


if __name__ == "__main__":
    main(sys.argv[1])
