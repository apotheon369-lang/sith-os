package com.sith.os;

import java.util.*;

public class DrawerTest {
    static void eq(Object want, Object got, String what) { if (!want.equals(got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); System.out.println("ok " + what); }
    static Map<String, String> map(String... kv) { Map<String, String> m = new TreeMap<>(); for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); return m; }
    static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }
    public static void main(String[] a) {
        Map<String, String> auto = map("x", "Tools", "y", "Media", "z", "Other");
        eq(set("y", "z"), AppLibraryMoves.offered(auto, map(), "Tools"), "offers apps from other folders only");
        eq(set("y", "z"), AppLibraryMoves.offered(auto, map("y", "Tools"), "Tools"), "still offers an app you added, to untick");
        eq(set("x", "y", "z"), AppLibraryMoves.offered(auto, map("x", "Media"), "Tools"), "offers an app that was moved out");
        eq(map("y", "Tools"), AppLibraryMoves.apply(auto, map(), "Tools", set("y")), "adds a ticked app");
        eq(map(), AppLibraryMoves.apply(auto, map("y", "Tools"), "Tools", set()), "unticking sends it back");
        eq(map(), AppLibraryMoves.apply(auto, map("x", "Media"), "Tools", set("x")), "moving it home forgets the move");
        eq(map("y", "Tools"), AppLibraryMoves.apply(auto, map("y", "Other"), "Tools", set("y")), "moves between folders");
        eq(map("z", "Media", "gone", "Tools"), AppLibraryMoves.apply(auto, map("z", "Media", "gone", "Tools"), "Tools", set()), "leaves other folders and missing apps alone");
    }
}
