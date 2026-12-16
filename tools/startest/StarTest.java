package com.sith.os;
import java.io.*; import java.nio.file.*;
public class StarTest {
    static int bad; static void ok(boolean b, String s) { System.out.println((b ? "ok   " : "FAIL ") + s); if (!b) bad++; }
    static Path r; static String f(String p, boolean last) { try { return "/" + r.relativize(DeathStar.find(r, p, last)); } catch (FileNotFoundException e) { return "refused"; } }
    public static void main(String[] a) throws Exception {
        Path t = Files.createTempDirectory("ds").toRealPath(); r = t.resolve("root"); for (String d : new String[]{"root/work", "usr/bin", "usr/local/share/x", "etc", "var/lib/proot/l2s"}) Files.createDirectories(r.resolve(d)); Files.write(t.resolve("secret"), "s".getBytes()); Files.write(r.resolve("etc/passwd"), "p".getBytes()); Files.write(r.resolve("root/work/a.txt"), "a".getBytes());
        link("bin", "usr/bin"); link("root/skills", "/usr/local/share/x"); link("root/out", "../../../../secret"); link("root/abs", t + "/secret"); link("root/loop", "loop"); link("root/hard", r + "/var/lib/proot/l2s/h"); Files.write(r.resolve("var/lib/proot/l2s/h"), "h".getBytes()); link("root/pw", "/etc/passwd"); link("root/self", "/root");
        ok(f("/bin", true).equals("/usr/bin"), "relative link"); ok(f("/root/skills", true).equals("/usr/local/share/x"), "absolute link starts at Linux's root"); ok(f("/root/skills", false).equals("/root/skills"), "the link itself"); ok(f("/root/pw", true).equals("/etc/passwd"), "link to a file"); ok(f("/root/hard", true).equals("/var/lib/proot/l2s/h"), "proot's hard link"); ok(f("/root/loop", true).equals("refused"), "circle refused");
        ok(f("/root/../../secret", true).equals("refused"), "climbing refused"); ok(f("/root/out", true).equals("/secret") && !Files.exists(DeathStar.find(r, "/root/out", true)), "link that climbs stays inside"); ok(!Files.exists(DeathStar.find(r, "/root/abs", true)) && DeathStar.find(r, "/root/abs", true).startsWith(r), "absolute link out stays inside");
        ok(DeathStar.free("/root/x") && !DeathStar.free("/root") && !DeathStar.free("/usr/bin/sh") && !DeathStar.free("/rootx/y") && DeathStar.freeIn("/root") && !DeathStar.freeIn("/"), "what may be deleted");
        ok(Star.open(Star.BRIDGE, "/sdcard") && !Star.open(Star.BRIDGE, "/system") && !Star.open(Star.BRIDGE, "/") && !Star.open(Star.BRIDGE, "/data/local/tmpx") && !Star.open(Star.PHONE, "/storage/emulated"), "what the bridge may change");
        Files.createDirectories(r.resolve("root/del/in")); link("root/del/in/away", "/root/work"); link("root/del/in/host", t.toString()); DeathStar.wipe(r.resolve("root/del")); ok(!Files.exists(r.resolve("root/del")) && Files.exists(r.resolve("root/work/a.txt")) && Files.exists(t.resolve("secret")), "deleting a folder leaves what its links point to");
        DeathStar.copy(r.resolve("root/work"), r.resolve("root/work2")); ok(Files.exists(r.resolve("root/work2/a.txt")), "copy"); ok(DeathStar.unused(r.resolve("root/work"), "a.txt").equals("a (1).txt") && DeathStar.unused(r.resolve("root/work"), "x/../y").equals("x_.._y") && DeathStar.unused(r, "..").equals("file"), "names");
        System.out.println(bad == 0 ? "ALL OK" : bad + " FAILED"); System.exit(bad);
    }
    static void link(String p, String to) throws IOException { Files.createSymbolicLink(r.resolve(p), Paths.get(to)); }
}
