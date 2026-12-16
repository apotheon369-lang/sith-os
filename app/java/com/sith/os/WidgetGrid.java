package com.sith.os;

/** Where things sit on a home page, like iOS: in order, each in the first place it fits. Pure Java, tested by tools/gridtest. */
final class WidgetGrid {
    static final int COLS = 4;
    /** Small, medium, large: columns and rows. */
    static final int[][] SIZES = {{2, 2}, {4, 2}, {4, 4}};
    static final String[] NAMES = {"Small", "Medium", "Large"};

    /** The cell (row * COLS + column) of every item, or -1 where the page is full. Widgets of two columns start at the left edge or the middle. */
    static int[] pack(int[] w, int[] h, int n, int rows) {
        int[] at = new int[n]; boolean[] used = new boolean[rows * COLS];
        for (int i = 0; i < n; i++) {
            at[i] = -1;
            for (int cell = 0; cell < used.length && at[i] < 0; cell++) {
                int c = cell % COLS, r = cell / COLS;
                if (c % w[i] != 0 || c + w[i] > COLS || r + h[i] > rows) continue;
                boolean free = true;
                for (int y = r; y < r + h[i]; y++) for (int x = c; x < c + w[i]; x++) free &= !used[y * COLS + x];
                if (!free) continue;
                for (int y = r; y < r + h[i]; y++) for (int x = c; x < c + w[i]; x++) used[y * COLS + x] = true;
                at[i] = cell;
            }
        }
        return at;
    }
    /** Which item a cell belongs to; for a free cell the place in the order where something dropped there goes. */
    static int indexAt(int cell, int[] at, int[] w, int[] h, int n) {
        int c = cell % COLS, r = cell / COLS;
        for (int i = 0; i < n; i++) if (at[i] >= 0) { int x = at[i] % COLS, y = at[i] / COLS; if (c >= x && c < x + w[i] && r >= y && r < y + h[i]) return i; }
        for (int i = 0; i < n; i++) if (at[i] > cell) return i;
        return n;
    }
    /** The closest of the three sizes for a widget that asks for this many cells. */
    static int sizeFor(int cols, int rows) { return rows > 2 ? 2 : cols > 2 ? 1 : 0; }
    private WidgetGrid() {}
}
