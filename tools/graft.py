"""Puts this source's Synth* classes into a newer release APK whose other sources aren't here.
graft.py strip <in.dex> <out.dex> PREFIX...   drops classes by name prefix; d8 then rewrites the file cleanly
graft.py manifest <in> <out> <code> <name>    sets versionCode and a versionName of the same length
graft.py pin <in> <out>                       adds the WidgetPin and TermWindow activities, if they aren't there"""
import hashlib, struct, sys, zlib
def strip(src, dst, *prefix):
    d = bytearray(open(src, 'rb').read()); u = lambda o: struct.unpack_from('<I', d, o)[0]
    def name(t):
        o = u(u(60) + 4 * u(u(68) + 4 * t))
        while d[o] & 128: o += 1
        o += 1; return d[o:d.index(0, o)].decode('utf8', 'replace')
    n, at = u(96), u(100); rows = [bytes(d[at + 32 * i:at + 32 * i + 32]) for i in range(n)]
    keep = [r for r in rows if not name(struct.unpack_from('<I', r)[0]).startswith(prefix)]
    d[at:at + 32 * n] = b''.join(keep).ljust(32 * n, b'\0'); struct.pack_into('<I', d, 96, len(keep))
    m = u(52)
    for i in range(u(m)):
        if struct.unpack_from('<H', d, m + 4 + 12 * i)[0] == 6: struct.pack_into('<I', d, m + 8 + 12 * i, len(keep))
    d[12:32] = hashlib.sha1(d[32:]).digest(); struct.pack_into('<I', d, 8, zlib.adler32(d[12:])); open(dst, 'wb').write(d); print(n, '->', len(keep), 'classes')
def manifest(src, dst, code, name):
    d = bytearray(open(src, 'rb').read()); h = lambda o: struct.unpack_from('<H', d, o)[0]; u = lambda o: struct.unpack_from('<I', d, o)[0]
    o = 8; ids = []
    while o < len(d):
        t, size = h(o), u(o + 4)
        if t == 1: pool = o
        if t == 0x180: ids = [u(o + 8 + 4 * i) for i in range((size - 8) // 4)]
        if t == 0x102:
            for i in range(h(o + 28)):
                a = o + 36 + 20 * i; k = u(a + 4); r = ids[k] if k < len(ids) else 0
                if r == 0x0101021b: print('versionCode', u(a + 16), '->', code); struct.pack_into('<I', d, a + 16, int(code))
                if r == 0x0101021c:
                    p = pool + u(pool + 20) + u(pool + 28 + 4 * u(a + 16)); n = h(p); old = d[p + 2:p + 2 + 2 * n].decode('utf-16le'); assert n == len(name); d[p + 2:p + 2 + 2 * n] = name.encode('utf-16le'); print('versionName', old, '->', name)
            break
        o += size
    open(dst, 'wb').write(d)
def pin(src, dst):
    """Reads the whole manifest into apkres's form, adds one activity and writes it again."""
    import os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__))); import apkres as A
    d = open(src, 'rb').read(); h = lambda o: struct.unpack_from('<H', d, o)[0]; u = lambda o: struct.unpack_from('<I', d, o)[0]; o = 8; ids = []; stack = []; root = None; no = 0xFFFFFFFF
    while o < len(d):
        t, size = h(o), u(o + 4)
        if t == 1:
            assert not u(o + 16) & 256, 'utf-8 pool'; S = []
            for i in range(u(o + 8)): p = o + u(o + 20) + u(o + 28 + 4 * i); n = h(p); assert n < 0x8000; S.append(d[p + 2:p + 2 + 2 * n].decode('utf-16le'))
        elif t == 0x180: ids = [u(o + 8 + 4 * i) for i in range((size - 8) // 4)]
        elif t == 0x102:
            at = []
            for i in range(h(o + 28)):
                a = o + 36 + 20 * i; k = u(a + 4); kind = d[a + 15]; v = u(a + 16); n = S[k]
                if k < len(ids): assert A.ATTR.setdefault(n, ids[k]) == ids[k], n
                at.append((n, kind, S[v] if kind == A.T_STR else v != 0 if kind == A.T_BOOL else v))
            e = (S[u(o + 20)], at, []); stack[-1][2].append(e) if stack else None; root = root or e; stack.append(e)
        elif t == 0x103: stack.pop()
        o += size
    app = next(e for e in root[2] if e[0] == 'application')
    if not any(x == ('name', A.T_STR, 'com.sith.os.WidgetPin') for e in app[2] for x in e[1]): app[2].append(A.PIN); print('added WidgetPin')
    if not any(x == ('name', A.T_STR, 'com.sith.os.TermWindow') for e in app[2] for x in e[1]): app[2].append(A.TERM); print('added TermWindow')
    open(dst, 'wb').write(A.AXML(root).build())
{'strip': strip, 'manifest': manifest, 'pin': pin}[sys.argv[1]](*sys.argv[2:])
