package com.sith.os;
import java.util.*;
/** Run: bash tools/gridtest/run.sh */
public class GridTest {
    static int n; static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": " + a + " but wanted " + b); }
    static String p(int rows, int... wh) { int k = wh.length / 2; int[] w = new int[k], h = new int[k]; for (int i = 0; i < k; i++) { w[i] = wh[2 * i]; h[i] = wh[2 * i + 1]; } return Arrays.toString(WidgetGrid.pack(w, h, k, rows)); }
    public static void main(String[] a) {
        int[] one = new int[40]; Arrays.fill(one, 1); eq(p(5, one), Arrays.toString(java.util.stream.IntStream.range(0, 20).toArray()), "icons only: as before");
        eq(p(5, 2, 2, 1, 1, 1, 1, 1, 1), "[0, 2, 3, 6]", "icons flow beside a small widget");
        eq(p(5, 1, 1, 2, 2, 1, 1), "[0, 2, 1]", "a small one never starts in column 1");
        eq(p(5, 1, 1, 4, 2, 1, 1), "[0, 4, 1]", "icons fill the row over a medium one");
        eq(p(3, 4, 4), "[-1]", "a large one can't be on page one");
        eq(p(3, 2, 2, 2, 2, 4, 2), "[0, 2, -1]", "full page");
        int[] w = {2, 1}, h = {2, 1}, at = {0, 2}; eq(WidgetGrid.indexAt(5, at, w, h, 2), 0, "inside a widget"); eq(WidgetGrid.indexAt(2, at, w, h, 2), 1, "icon"); eq(WidgetGrid.indexAt(19, at, w, h, 2), 2, "free"); 
        eq(WidgetGrid.indexAt(1, new int[]{0, 4}, new int[]{1, 4}, new int[]{1, 2}, 2), 1, "gap over a widget");
        Random r = new Random(7); for (int t = 0; t < 20000; t++) { int k = r.nextInt(22), rows = r.nextBoolean() ? 3 : 5; int[] W = new int[k], H = new int[k]; for (int i = 0; i < k; i++) { int s = r.nextInt(8); W[i] = s < 3 ? WidgetGrid.SIZES[s][0] : 1; H[i] = s < 3 ? WidgetGrid.SIZES[s][1] : 1; } int[] at2 = WidgetGrid.pack(W, H, k, rows); Set<Integer> u = new HashSet<>(); for (int i = 0; i < k; i++) if (at2[i] >= 0) for (int y = 0; y < H[i]; y++) for (int x = 0; x < W[i]; x++) { int c = at2[i] + y * 4 + x; if (!u.add(c) || c >= rows * 4 || at2[i] % 4 + W[i] > 4) throw new AssertionError("overlap"); if (WidgetGrid.indexAt(c, at2, W, H, k) != i) throw new AssertionError("index"); } }
        System.out.println(n + " cases and 20000 random pages: ok");
    }
}
