package com.sith.os;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Pure-Java xterm-256color terminal emulator.
 * Cell bit layout in a long:
 *   bits  0-20: Unicode code point (0 = blank, 0x1FFFFF = right half of wide char)
 *   bits 21-28: flags (1 bold, 2 dim, 4 italic, 8 underline, 16 inverse, 32 strike, 64 blink, 128 hidden)
 *   bits 29-45: foreground (0 default, 1..256 palette+1, 0x10000 | rgb565)
 *   bits 46-62: background (0 default, 1..256 palette+1, 0x10000 | rgb565)
 */
final class TermEmulator {

    interface Out {
        void send(byte[] b);
        void title(String t);
        void bell();
        void clipboard(String text);
    }

    static final int WIDE_CONT = 0x1FFFFF;
    private static final long CP_MASK = 0x1FFFFFL;

    private static final int FLAG_BOLD = 1;
    private static final int FLAG_DIM = 2;
    private static final int FLAG_ITALIC = 4;
    private static final int FLAG_UNDERLINE = 8;
    private static final int FLAG_INVERSE = 16;
    private static final int FLAG_STRIKE = 32;
    private static final int FLAG_BLINK = 64;
    private static final int FLAG_HIDDEN = 128;

    private static final int MAX_HISTORY = 5000;
    private static final int MAX_PARAMS = 32;
    private static final int MAX_SUBS = 8;
    private static final int MAX_OSC_LEN = 524288;
    private static final long SYNC_TIMEOUT_NANOS = 1_000_000_000L;

    // Line metadata flags
    private static final byte LINE_WRAPPED = 1;
    private static final byte LINE_WIDE_PAD = 2;

    // Parser states
    private static final int ST_GROUND = 0;
    private static final int ST_ESCAPE = 1;
    private static final int ST_ESC_INTER = 2;
    private static final int ST_CSI_ENTRY = 3;
    private static final int ST_CSI_PARAM = 4;
    private static final int ST_CSI_INTER = 5;
    private static final int ST_CSI_IGNORE = 6;
    private static final int ST_OSC = 7;
    private static final int ST_OSC_ESC = 8;
    private static final int ST_STR_IGNORE = 9;
    private static final int ST_STR_ESC = 10;

    // Character sets
    private static final int CS_ASCII = 0;
    private static final int CS_DEC_LINE = 1;
    private static final int CS_UK = 2;

    // Default Sith OS theme RGBs for OSC 10 / 11 / 12
    private static final int DEFAULT_FG_RGB = 0xF8ECEE;
    private static final int DEFAULT_BG_RGB = 0x070204;
    private static final int DEFAULT_CURSOR_RGB = 0xE0122F;

    private static final char[] DEC_SPECIAL_GRAPHICS = {
            ' ',      // 0x5F _
            '\u25C6', // 0x60 ` diamond
            '\u2592', // 0x61 a checkerboard
            '\u2409', // 0x62 b HT
            '\u240C', // 0x63 c FF
            '\u240D', // 0x64 d CR
            '\u240A', // 0x65 e LF
            '\u00B0', // 0x66 f degree
            '\u00B1', // 0x67 g plus/minus
            '\u2424', // 0x68 h NL
            '\u240B', // 0x69 i VT
            '\u2518', // 0x6A j lower-right corner
            '\u2510', // 0x6B k upper-right corner
            '\u250C', // 0x6C l upper-left corner
            '\u2514', // 0x6D m lower-left corner
            '\u253C', // 0x6E n crossing lines
            '\u23BA', // 0x6F o scan line 1
            '\u23BB', // 0x70 p scan line 3
            '\u2500', // 0x71 q horizontal line
            '\u23BC', // 0x72 r scan line 7
            '\u23BD', // 0x73 s scan line 9
            '\u251C', // 0x74 t left T
            '\u2524', // 0x75 u right T
            '\u2534', // 0x76 v bottom T
            '\u252C', // 0x77 w top T
            '\u2502', // 0x78 x vertical line
            '\u2264', // 0x79 y <=
            '\u2265', // 0x7A z >=
            '\u03C0', // 0x7B { pi
            '\u2260', // 0x7C | !=
            '\u00A3', // 0x7D } pound
            '\u00B7'  // 0x7E ~ centered dot
    };

    private static final int[] DEFAULT_ANSI_16 = {
            0x000000, 0xCD0000, 0x00CD00, 0xCDCD00, 0x0000EE, 0xCD00CD, 0x00CDCD, 0xE5E5E5,
            0x7F7F7F, 0xFF0000, 0x00FF00, 0xFFFF00, 0x5C5CFF, 0xFF00FF, 0x00FFFF, 0xFFFFFF
    };

    private static final int[] CUBE_LEVELS = {0x00, 0x5F, 0x87, 0xAF, 0xD7, 0xFF};

    // Sorted inclusive [start, end] pairs for East Asian Wide/Fullwidth + Emoji_Presentation=Yes.
    // Combining/zero-width characters are filtered before consulting this table.
    private static final int[] WIDE_RANGES = {
            0x1100, 0x115F,
            0x231A, 0x231B,
            0x2329, 0x232A,
            0x23E9, 0x23EC,
            0x23F0, 0x23F0,
            0x23F3, 0x23F3,
            0x25FD, 0x25FE,
            0x2614, 0x2615,
            0x2648, 0x2653,
            0x267F, 0x267F,
            0x2693, 0x2693,
            0x26A1, 0x26A1,
            0x26AA, 0x26AB,
            0x26BD, 0x26BE,
            0x26C4, 0x26C5,
            0x26CE, 0x26CE,
            0x26D4, 0x26D4,
            0x26EA, 0x26EA,
            0x26F2, 0x26F3,
            0x26F5, 0x26F5,
            0x26FA, 0x26FA,
            0x26FD, 0x26FD,
            0x2705, 0x2705,
            0x270A, 0x270B,
            0x2728, 0x2728,
            0x274C, 0x274C,
            0x274E, 0x274E,
            0x2753, 0x2755,
            0x2757, 0x2757,
            0x2795, 0x2797,
            0x27B0, 0x27B0,
            0x27BF, 0x27BF,
            0x2B1B, 0x2B1C,
            0x2B50, 0x2B50,
            0x2B55, 0x2B55,
            0x2E80, 0x303E,
            0x3040, 0x4DBF,
            0x4E00, 0xA4CF,
            0xA960, 0xA97C,
            0xAC00, 0xD7A3,
            0xF900, 0xFAFF,
            0xFE10, 0xFE19,
            0xFE30, 0xFE6F,
            0xFF01, 0xFF60,
            0xFFE0, 0xFFE6,
            0x16FE0, 0x16FE4,
            0x16FF0, 0x16FF1,
            0x17000, 0x187F7,
            0x18800, 0x18CD5,
            0x18D00, 0x18D08,
            0x1AFF0, 0x1B2FF,
            0x1F004, 0x1F004,
            0x1F0CF, 0x1F0CF,
            0x1F18E, 0x1F18E,
            0x1F191, 0x1F19A,
            0x1F1E6, 0x1F1FF,
            0x1F200, 0x1F2FF,
            0x1F300, 0x1F64F,
            0x1F680, 0x1F6FF,
            0x1F7E0, 0x1F7EB,
            0x1F7F0, 0x1F7F0,
            0x1F900, 0x1F9FF,
            0x1FA70, 0x1FAFF,
            0x20000, 0x2FFFD,
            0x30000, 0x3FFFD
    };

    private static final class SavedCursor {
        int x, y;
        int flags, fg, bg;
        boolean originMode, autoWrap = true, pendingWrap;
        final int[] charsets = new int[4];
        int gl;

        void reset() {
            x = 0; y = 0;
            flags = 0; fg = 0; bg = 0;
            originMode = false; autoWrap = true; pendingWrap = false;
            Arrays.fill(charsets, CS_ASCII);
            gl = 0;
        }
    }

    private final Out out;

    private int cols, rows;
    private long[][] mainLines;
    private byte[] mainFlags;
    private long[][] altLines;
    private byte[] altFlags;
    private long[][] activeLines;
    private byte[] activeFlags;
    private long[] emptyLine;

    // 5000-line scrollback ring buffer (oldest at histHead - histCount, newest at histHead - 1)
    private final long[][] histBuf = new long[MAX_HISTORY][];
    private final byte[] histFlags = new byte[MAX_HISTORY];
    private int histHead;
    private int histCount;

    // Cursor & main-screen backup while on alternate screen
    private int cursorX, cursorY;
    private boolean pendingWrap;
    private int scrollTop, scrollBottom;
    private int mainCursorX, mainCursorY;
    private boolean mainPendingWrap;
    private int mainScrollTop, mainScrollBottom;
    private boolean mainEnteredVia1049;

    // Current SGR state
    private int curFlags, curFg, curBg;

    // Modes
    private boolean altScreen;
    private boolean cursorVisible = true;
    private boolean autoWrap = true;
    private boolean originMode;
    private boolean insertMode;
    private boolean autoNewline;
    private boolean reverseWrap;
    private boolean appCursor;
    private boolean appKeypad;
    private boolean bracketedPaste;
    private boolean focusEvents;
    private int mouseMode;
    private boolean mouseSgr;

    // Character sets & tab stops
    private final int[] charsets = new int[4];
    private int gl;
    private int singleShift; // 0 = none, 2 = G2, 3 = G3
    private boolean[] tabStops;

    // Saved cursors (separate per screen)
    private final SavedCursor mainSaved = new SavedCursor();
    private final SavedCursor altSaved = new SavedCursor();

    // Combining / emoji / REP tracking
    private int lastCharRow = -1;
    private int lastCharCol = -1;
    private int lastGraphicCp;
    private boolean afterZwj;
    private boolean afterRegionalIndicator;

    // Palette & dynamic colors for OSC 4 / 10 / 11 / 12
    private final int[] palette = new int[256];
    private int fgRgb = DEFAULT_FG_RGB;
    private int bgRgb = DEFAULT_BG_RGB;
    private int cursorRgb = DEFAULT_CURSOR_RGB;

    // Title stack for XTWINOPS 22/23
    private String currentTitle = "";
    private final String[] titleStack = new String[8];
    private int titleDepth;

    // Synchronized output (?2026) freeze buffer
    private boolean syncMode;
    private boolean syncDirty;
    private long syncStartNanos;
    private long[][] syncLines;
    private int syncCursorX, syncCursorY;
    private boolean syncCursorVisible;
    private boolean syncAltScreen;
    private int syncHistory;

    // Version & dirty flag
    private int version;
    private boolean dirty;

    // UTF-8 decoder state (persists across feed() calls)
    private int utf8CodePoint;
    private int utf8Expected;
    private int utf8Min;

    // VT parser state (zero allocation per character)
    private int state = ST_GROUND;
    private int escInter;
    private int csiPrivate;
    private int csiInter;
    private boolean csiInvalid;
    private final int[] params = new int[MAX_PARAMS];
    private final int[] subCount = new int[MAX_PARAMS];
    private final int[] subs = new int[MAX_PARAMS * MAX_SUBS];
    private int paramCount;
    private boolean paramOverflow;
    private boolean inSubParam;
    private boolean subOverflow;

    // Reusable OSC string buffer
    private char[] oscBuf = new char[256];
    private int oscLen;
    private boolean oscOverflow;

    TermEmulator(int cols, int rows, Out out) {
        this.cols = Math.max(1, cols);
        this.rows = Math.max(1, rows);
        this.out = out;

        this.mainLines = new long[this.rows][this.cols];
        this.mainFlags = new byte[this.rows];
        this.altLines = new long[this.rows][this.cols];
        this.altFlags = new byte[this.rows];
        this.activeLines = this.mainLines;
        this.activeFlags = this.mainFlags;
        this.emptyLine = new long[this.cols];

        this.scrollTop = 0;
        this.scrollBottom = this.rows - 1;
        this.mainScrollTop = 0;
        this.mainScrollBottom = this.rows - 1;

        this.tabStops = new boolean[this.cols];
        resetTabStops();
        resetPalette();
    }

    // -------------------------------------------------------------------------
    // Public API (package-private per com.sith.os convention)
    // -------------------------------------------------------------------------

    synchronized void feed(byte[] b, int off, int len) {
        if (b == null || len <= 0) return;
        if (off < 0) {
            len += off;
            off = 0;
        }
        if (off >= b.length || len <= 0) return;
        if (off + len > b.length) len = b.length - off;

        checkSyncTimeout();
        dirty = false;

        int end = off + len;
        for (int i = off; i < end; i++) {
            processByte(b[i] & 0xFF);
        }

        if (dirty) {
            if (syncMode) {
                syncDirty = true;
            } else {
                version++;
            }
            dirty = false;
        }
    }

    synchronized void resize(int newCols, int newRows) {
        newCols = Math.max(1, newCols);
        newRows = Math.max(1, newRows);
        if (newCols == cols && newRows == rows) return;

        // End synchronized update cleanly on resize so snapshot dimensions stay valid
        if (syncMode) {
            syncMode = false;
            syncDirty = false;
        }
        syncLines = null;

        int oldCols = cols;
        int oldRows = rows;

        // Resize alternate screen without reflow
        long[][] newAlt = new long[newRows][newCols];
        byte[] newAltFlags = new byte[newRows];
        int copyR = Math.min(oldRows, newRows);
        int copyC = Math.min(oldCols, newCols);
        for (int r = 0; r < copyR; r++) {
            System.arraycopy(altLines[r], 0, newAlt[r], 0, copyC);
            if (newCols < oldCols && cellCp(altLines[r][newCols]) == WIDE_CONT) {
                newAlt[r][newCols - 1] &= ~CP_MASK;
            }
            if (newCols == oldCols) {
                newAltFlags[r] = altFlags[r];
            }
        }
        altLines = newAlt;
        altFlags = newAltFlags;

        // Reflow main screen (+ scrollback) and track main cursor
        int mCurX = altScreen ? mainCursorX : cursorX;
        int mCurY = altScreen ? mainCursorY : cursorY;
        boolean mPend = altScreen ? mainPendingWrap : pendingWrap;

        int[] outCursor = reflowMain(oldCols, oldRows, newCols, newRows, mCurX, mCurY, mPend);

        cols = newCols;
        rows = newRows;
        emptyLine = new long[newCols];

        // Update tab stops
        boolean[] newTabs = new boolean[newCols];
        int copyT = Math.min(oldCols, newCols);
        System.arraycopy(tabStops, 0, newTabs, 0, copyT);
        for (int c = copyT; c < newCols; c++) {
            newTabs[c] = (c > 0 && (c & 7) == 0);
        }
        tabStops = newTabs;

        // Reset scroll regions
        scrollTop = 0;
        scrollBottom = newRows - 1;
        mainScrollTop = 0;
        mainScrollBottom = newRows - 1;

        if (altScreen) {
            activeLines = altLines;
            activeFlags = altFlags;
            mainCursorX = outCursor[0];
            mainCursorY = outCursor[1];
            mainPendingWrap = outCursor[2] != 0;
            if (mainEnteredVia1049) {
                mainSaved.x = mainCursorX;
                mainSaved.y = mainCursorY;
                mainSaved.pendingWrap = mainPendingWrap;
            } else {
                mainSaved.x = clamp(mainSaved.x, 0, newCols - 1);
                mainSaved.y = clamp(mainSaved.y, 0, newRows - 1);
                mainSaved.pendingWrap = false;
            }
            cursorX = clamp(cursorX, 0, newCols - 1);
            cursorY = clamp(cursorY, 0, newRows - 1);
            pendingWrap = false;
            altSaved.x = clamp(altSaved.x, 0, newCols - 1);
            altSaved.y = clamp(altSaved.y, 0, newRows - 1);
            altSaved.pendingWrap = false;
        } else {
            activeLines = mainLines;
            activeFlags = mainFlags;
            cursorX = outCursor[0];
            cursorY = outCursor[1];
            pendingWrap = outCursor[2] != 0;
            mainSaved.x = clamp(mainSaved.x, 0, newCols - 1);
            mainSaved.y = clamp(mainSaved.y, 0, newRows - 1);
            mainSaved.pendingWrap = false;
            altSaved.x = clamp(altSaved.x, 0, newCols - 1);
            altSaved.y = clamp(altSaved.y, 0, newRows - 1);
            altSaved.pendingWrap = false;
        }

        clearCharTracking();
        version++;
    }

    synchronized int cols() { return cols; }
    synchronized int rows() { return rows; }

    synchronized int cursorX() {
        checkSyncTimeout();
        return syncMode ? syncCursorX : cursorX;
    }

    synchronized int cursorY() {
        checkSyncTimeout();
        return syncMode ? syncCursorY : cursorY;
    }

    synchronized boolean cursorVisible() {
        checkSyncTimeout();
        return syncMode ? syncCursorVisible : cursorVisible;
    }

    synchronized int history() {
        checkSyncTimeout();
        if (syncMode) return syncAltScreen ? 0 : syncHistory;
        return altScreen ? 0 : histCount;
    }

    synchronized long[] line(int row) {
        checkSyncTimeout();
        if (row >= 0) {
            if (row >= rows) return emptyLine;
            return syncMode ? syncLines[row] : activeLines[row];
        }
        boolean isAlt = syncMode ? syncAltScreen : altScreen;
        if (isAlt) return emptyLine;
        int offset = -row;
        if (offset > histCount) return emptyLine;
        int idx = histHead - offset;
        if (idx < 0) idx += MAX_HISTORY;
        long[] l = histBuf[idx];
        return l != null ? l : emptyLine;
    }

    synchronized boolean appCursor() { return appCursor; }
    synchronized boolean bracketedPaste() { return bracketedPaste; }
    synchronized int mouseMode() { return mouseMode; }
    synchronized boolean mouseSgr() { return mouseSgr; }
    synchronized boolean focusEvents() { return focusEvents; }

    synchronized boolean altScreen() {
        checkSyncTimeout();
        return syncMode ? syncAltScreen : altScreen;
    }

    synchronized int version() {
        checkSyncTimeout();
        return version;
    }

    // -------------------------------------------------------------------------
    // Resize & Reflow (Main Screen + Scrollback Ring)
    // -------------------------------------------------------------------------

    private int[] reflowMain(int oldCols, int oldRows, int newCols, int newRows,
                             int curX, int curY, boolean curPend) {
        curX = clamp(curX, 0, oldCols - 1);
        curY = clamp(curY, 0, oldRows - 1);

        // Find last non-empty row on main screen (always at least curY)
        int lastActive = curY;
        for (int r = oldRows - 1; r > curY; r--) {
            if ((mainFlags[r] & LINE_WRAPPED) != 0 || !isBlankLine(mainLines[r])) {
                lastActive = r;
                break;
            }
        }
        int activeMainRows = lastActive + 1;

        // Fast path when width is unchanged: only move lines between main & scrollback
        if (oldCols == newCols) {
            return resizeMainHeightOnly(oldRows, newCols, newRows, activeMainRows, curX, curY, curPend);
        }

        int totalIn = histCount + activeMainRows;
        int inCurRow = histCount + curY;

        // Output circular buffer holding up to MAX_HISTORY + room for main screen
        int outCap = MAX_HISTORY + Math.max(newRows, oldRows) + 256;
        long[][] outLines = new long[outCap][];
        byte[] outFlags = new byte[outCap];
        int outSeq = 0;

        int mainStartOutSeq = 0;
        boolean mainStartRecorded = false;
        int curOutSeq = 0;
        int curOutX = 0;
        boolean curOutPend = false;

        long[] logCells = new long[Math.max(oldCols * 4, 256)];

        int i = 0;
        while (i < totalIn) {
            // Collect one maximal logical line [a .. b]
            int a = i;
            int b = a;
            while (b + 1 < totalIn && (inFlag(b) & LINE_WRAPPED) != 0) {
                b++;
            }
            i = b + 1;

            if (!mainStartRecorded && b >= histCount) {
                mainStartOutSeq = outSeq;
                mainStartRecorded = true;
            }

            // Flatten [a .. b] into logCells, tracking cursor offset
            int logLen = 0;
            int curOffset = -1;
            int curExtra = 0;
            for (int k = a; k <= b; k++) {
                long[] row = inLine(k);
                byte fl = inFlag(k);
                int rowLen;
                if (k < b) {
                    rowLen = ((fl & LINE_WIDE_PAD) != 0 && oldCols > 1) ? oldCols - 1 : oldCols;
                } else {
                    rowLen = trimmedLength(row, oldCols);
                }

                if (k == inCurRow) {
                    if (curPend) {
                        int effPos = oldCols;
                        if (effPos <= rowLen) {
                            curOffset = logLen + effPos;
                        } else {
                            curOffset = logLen + rowLen;
                            curExtra = effPos - rowLen;
                        }
                    } else if (curX <= rowLen) {
                        curOffset = logLen + curX;
                    } else {
                        curOffset = logLen + rowLen;
                        curExtra = curX - rowLen;
                    }
                }

                if (logLen + rowLen > logCells.length) {
                    logCells = Arrays.copyOf(logCells, Math.max(logCells.length * 2, logLen + rowLen));
                }
                if (rowLen > 0) {
                    System.arraycopy(row, 0, logCells, logLen, rowLen);
                    logLen += rowLen;
                }
            }

            if (logLen == 0) {
                int slot = outSeq % outCap;
                long[] dst = outLines[slot];
                if (dst == null) {
                    dst = new long[newCols];
                    outLines[slot] = dst;
                } else {
                    Arrays.fill(dst, 0L);
                }
                outFlags[slot] = 0;
                if (curOffset >= 0) {
                    curOutSeq = outSeq;
                    curOutX = Math.min(curExtra, newCols - 1);
                    curOutPend = false;
                }
                outSeq++;
                continue;
            }

            // Wrap logCells[0 .. logLen-1] into physical rows of width newCols
            int rowSeq = outSeq++;
            int slot = rowSeq % outCap;
            long[] dst = outLines[slot];
            if (dst == null) {
                dst = new long[newCols];
                outLines[slot] = dst;
            } else {
                Arrays.fill(dst, 0L);
            }
            outFlags[slot] = 0;
            int col = 0;

            int idx = 0;
            while (idx < logLen) {
                long cell = logCells[idx];
                int cp = cellCp(cell);
                if (cp == WIDE_CONT) {
                    // Stray continuation cell; skip safely
                    if (curOffset == idx) {
                        curOutSeq = rowSeq;
                        curOutX = Math.min(col, newCols - 1);
                        curOutPend = false;
                    }
                    idx++;
                    continue;
                }

                boolean isWide = (idx + 1 < logLen && cellCp(logCells[idx + 1]) == WIDE_CONT);
                if (isWide) {
                    if (newCols == 1) {
                        if (col >= 1) {
                            outFlags[slot] = LINE_WRAPPED;
                            rowSeq = outSeq++;
                            slot = rowSeq % outCap;
                            dst = outLines[slot];
                            if (dst == null) {
                                dst = new long[newCols];
                                outLines[slot] = dst;
                            } else {
                                Arrays.fill(dst, 0L);
                            }
                            outFlags[slot] = 0;
                            col = 0;
                        }
                        if (curOffset == idx || curOffset == idx + 1) {
                            curOutSeq = rowSeq;
                            curOutX = 0;
                            curOutPend = false;
                        }
                        dst[0] = cell;
                        col = 1;
                        idx += 2;
                    } else {
                        if (col == newCols) {
                            outFlags[slot] = LINE_WRAPPED;
                            rowSeq = outSeq++;
                            slot = rowSeq % outCap;
                            dst = outLines[slot];
                            if (dst == null) {
                                dst = new long[newCols];
                                outLines[slot] = dst;
                            } else {
                                Arrays.fill(dst, 0L);
                            }
                            outFlags[slot] = 0;
                            col = 0;
                        } else if (col == newCols - 1) {
                            // Wide char cannot fit in 1 cell; pad & wrap
                            dst[col] = 0L;
                            outFlags[slot] = (byte) (LINE_WRAPPED | LINE_WIDE_PAD);
                            rowSeq = outSeq++;
                            slot = rowSeq % outCap;
                            dst = outLines[slot];
                            if (dst == null) {
                                dst = new long[newCols];
                                outLines[slot] = dst;
                            } else {
                                Arrays.fill(dst, 0L);
                            }
                            outFlags[slot] = 0;
                            col = 0;
                        }
                        if (curOffset == idx) {
                            curOutSeq = rowSeq;
                            curOutX = col;
                            curOutPend = false;
                        } else if (curOffset == idx + 1) {
                            curOutSeq = rowSeq;
                            curOutX = col + 1;
                            curOutPend = false;
                        }
                        dst[col] = cell;
                        dst[col + 1] = logCells[idx + 1];
                        col += 2;
                        idx += 2;
                    }
                } else {
                    if (col == newCols) {
                        outFlags[slot] = LINE_WRAPPED;
                        rowSeq = outSeq++;
                        slot = rowSeq % outCap;
                        dst = outLines[slot];
                        if (dst == null) {
                            dst = new long[newCols];
                            outLines[slot] = dst;
                        } else {
                            Arrays.fill(dst, 0L);
                        }
                        outFlags[slot] = 0;
                        col = 0;
                    }
                    if (curOffset == idx) {
                        curOutSeq = rowSeq;
                        curOutX = col;
                        curOutPend = false;
                    }
                    dst[col] = cell;
                    col++;
                    idx++;
                }
            }

            if (curOffset == logLen) {
                curOutSeq = rowSeq;
                if (curExtra > 0) {
                    curOutX = Math.min(col + curExtra, newCols - 1);
                    curOutPend = false;
                } else if (col == newCols) {
                    curOutX = newCols - 1;
                    curOutPend = true;
                } else {
                    curOutX = col;
                    curOutPend = false;
                }
            }
        }

        if (!mainStartRecorded) {
            mainStartOutSeq = outSeq;
        }

        int totalAvail = Math.min(outSeq, outCap);
        int earliestSeq = outSeq - totalAvail;
        int mainCount = Math.max(0, outSeq - mainStartOutSeq);

        int targetMain = mainCount;
        if (targetMain < newRows) {
            if (newRows > oldRows && activeMainRows >= oldRows) {
                targetMain = Math.min(newRows, targetMain + (newRows - oldRows));
            }
            if (newCols > oldCols && mainCount < activeMainRows) {
                targetMain = Math.min(newRows, Math.max(targetMain, activeMainRows));
            }
        }
        targetMain = Math.min(targetMain, Math.min(newRows, totalAvail));

        int displayStart = outSeq - targetMain;
        if (curOutSeq < displayStart) {
            displayStart = Math.max(earliestSeq, curOutSeq);
        } else if (curOutSeq >= displayStart + newRows) {
            displayStart = curOutSeq - newRows + 1;
        }
        if (displayStart < earliestSeq) displayStart = earliestSeq;

        // Rebuild scrollback ring with lines before displayStart (capped to MAX_HISTORY)
        int newHistCount = Math.min(MAX_HISTORY, Math.max(0, displayStart - earliestSeq));
        int histStartSeq = displayStart - newHistCount;
        Arrays.fill(histBuf, null);
        Arrays.fill(histFlags, (byte) 0);
        for (int h = 0; h < newHistCount; h++) {
            int srcSlot = (histStartSeq + h) % outCap;
            histBuf[h] = outLines[srcSlot];
            histFlags[h] = outFlags[srcSlot];
        }
        histHead = newHistCount % MAX_HISTORY;
        histCount = newHistCount;

        // Rebuild main screen with lines from displayStart
        long[][] newMain = new long[newRows][];
        byte[] newMainFlags = new byte[newRows];
        int availMain = Math.min(newRows, Math.max(0, outSeq - displayStart));
        for (int r = 0; r < availMain; r++) {
            int srcSlot = (displayStart + r) % outCap;
            newMain[r] = outLines[srcSlot];
            newMainFlags[r] = outFlags[srcSlot];
        }
        for (int r = availMain; r < newRows; r++) {
            newMain[r] = new long[newCols];
            newMainFlags[r] = 0;
        }
        mainLines = newMain;
        mainFlags = newMainFlags;

        int resY = clamp(curOutSeq - displayStart, 0, newRows - 1);
        int resX = clamp(curOutX, 0, newCols - 1);
        return new int[]{resX, resY, curOutPend ? 1 : 0};
    }

    private int[] resizeMainHeightOnly(int oldRows, int newCols, int newRows,
                                       int activeMainRows, int curX, int curY, boolean curPend) {
        long[][] newMain = new long[newRows][];
        byte[] newMainFlags = new byte[newRows];

        if (newRows < oldRows) {
            int excess = Math.max(0, activeMainRows - newRows);
            int push = Math.min(excess, curY);
            for (int i = 0; i < push; i++) {
                histBuf[histHead] = mainLines[i];
                histFlags[histHead] = mainFlags[i];
                histHead++;
                if (histHead == MAX_HISTORY) histHead = 0;
                if (histCount < MAX_HISTORY) histCount++;
            }
            int keep = Math.min(newRows, oldRows - push);
            for (int r = 0; r < keep; r++) {
                newMain[r] = mainLines[push + r];
                newMainFlags[r] = mainFlags[push + r];
            }
            for (int r = keep; r < newRows; r++) {
                newMain[r] = new long[newCols];
            }
            mainLines = newMain;
            mainFlags = newMainFlags;
            return new int[]{curX, clamp(curY - push, 0, newRows - 1), curPend ? 1 : 0};
        } else {
            // Growing taller: pull lines back from scrollback only if screen was full
            int pull = (activeMainRows >= oldRows && histCount > 0)
                    ? Math.min(histCount, newRows - oldRows)
                    : 0;
            for (int i = 0; i < pull; i++) {
                int idx = histHead - pull + i;
                if (idx < 0) idx += MAX_HISTORY;
                newMain[i] = histBuf[idx];
                newMainFlags[i] = histFlags[idx];
                histBuf[idx] = null;
                histFlags[idx] = 0;
            }
            if (pull > 0) {
                histHead -= pull;
                if (histHead < 0) histHead += MAX_HISTORY;
                histCount -= pull;
            }
            int copyMain = Math.min(oldRows, newRows - pull);
            for (int r = 0; r < copyMain; r++) {
                newMain[pull + r] = mainLines[r];
                newMainFlags[pull + r] = mainFlags[r];
            }
            for (int r = pull + copyMain; r < newRows; r++) {
                newMain[r] = new long[newCols];
            }
            mainLines = newMain;
            mainFlags = newMainFlags;
            return new int[]{curX, clamp(curY + pull, 0, newRows - 1), curPend ? 1 : 0};
        }
    }

    private long[] inLine(int index) {
        if (index < histCount) {
            int idx = histHead - histCount + index;
            if (idx < 0) idx += MAX_HISTORY;
            return histBuf[idx];
        }
        return mainLines[index - histCount];
    }

    private byte inFlag(int index) {
        if (index < histCount) {
            int idx = histHead - histCount + index;
            if (idx < 0) idx += MAX_HISTORY;
            return histFlags[idx];
        }
        return mainFlags[index - histCount];
    }

    private static boolean isBlankLine(long[] line) {
        for (int i = 0; i < line.length; i++) {
            if (line[i] != 0L) return false;
        }
        return true;
    }

    private static int trimmedLength(long[] line, int width) {
        int end = width;
        while (end > 0 && line[end - 1] == 0L) end--;
        return end;
    }

    // -------------------------------------------------------------------------
    // Byte-by-byte VT500 + UTF-8 State Machine
    // -------------------------------------------------------------------------

    private void processByte(int b) {
        // String-swallow states (DCS / SOS / PM / APC): zero UTF-8 work, zero buffering
        if (state == ST_STR_IGNORE) {
            if (b == 0x1B) {
                state = ST_STR_ESC;
            } else if (b == 0x18 || b == 0x1A) {
                state = ST_GROUND;
            }
            return;
        }
        if (state == ST_STR_ESC) {
            if (b == '\\') {
                state = ST_GROUND;
                return;
            }
            if (b == 0x18 || b == 0x1A) {
                state = ST_GROUND;
                return;
            }
            if (b == 0x1B) {
                state = ST_ESCAPE;
                escInter = 0;
                return;
            }
            // Unterminated string followed by another ESC sequence
            state = ST_ESCAPE;
            escInter = 0;
            if (b < 0x20) {
                executeC0(b);
            } else if (b != 0x7F) {
                processEscByte(b);
            }
            return;
        }

        // OSC escape-terminator check
        if (state == ST_OSC_ESC) {
            if (b == '\\') {
                dispatchOsc(false);
                state = ST_GROUND;
                return;
            }
            if (b == 0x18 || b == 0x1A) {
                oscLen = 0;
                oscOverflow = false;
                state = ST_GROUND;
                return;
            }
            // Aborted OSC, start new ESC sequence
            oscLen = 0;
            oscOverflow = false;
            state = ST_ESCAPE;
            escInter = 0;
            if (b < 0x20 && b != 0x1B) {
                executeC0(b);
            } else if (b != 0x1B && b != 0x7F) {
                processEscByte(b);
            }
            return;
        }

        // UTF-8 decoding in GROUND and OSC states
        if (state == ST_GROUND || state == ST_OSC) {
            if (utf8Expected > 0) {
                if ((b & 0xC0) == 0x80) {
                    utf8CodePoint = (utf8CodePoint << 6) | (b & 0x3F);
                    utf8Expected--;
                    if (utf8Expected == 0) {
                        int cp = utf8CodePoint;
                        if (cp < utf8Min || cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) {
                            cp = 0xFFFD;
                        }
                        if (state == ST_GROUND) {
                            printCodePoint(cp);
                        } else {
                            appendOscCodePoint(cp);
                        }
                    }
                    return;
                } else {
                    // Truncated UTF-8 sequence: emit replacement and reprocess current byte
                    utf8Expected = 0;
                    if (state == ST_GROUND) {
                        printCodePoint(0xFFFD);
                    } else {
                        appendOscCodePoint(0xFFFD);
                    }
                }
            }

            if (b >= 0x80) {
                if (b >= 0xC2 && b <= 0xDF) {
                    utf8CodePoint = b & 0x1F;
                    utf8Expected = 1;
                    utf8Min = 0x80;
                } else if (b >= 0xE0 && b <= 0xEF) {
                    utf8CodePoint = b & 0x0F;
                    utf8Expected = 2;
                    utf8Min = 0x800;
                } else if (b >= 0xF0 && b <= 0xF4) {
                    utf8CodePoint = b & 0x07;
                    utf8Expected = 3;
                    utf8Min = 0x10000;
                } else {
                    if (state == ST_GROUND) {
                        printCodePoint(0xFFFD);
                    } else {
                        appendOscCodePoint(0xFFFD);
                    }
                }
                return;
            }
        }

        // OSC ASCII bytes
        if (state == ST_OSC) {
            if (b == 0x07) {
                dispatchOsc(true);
                state = ST_GROUND;
            } else if (b == 0x1B) {
                state = ST_OSC_ESC;
            } else if (b == 0x18 || b == 0x1A) {
                oscLen = 0;
                oscOverflow = false;
                state = ST_GROUND;
            } else if (b >= 0x20 && b != 0x7F) {
                appendOscChar((char) b);
            }
            return;
        }

        // Universal ESC / CAN / SUB in GROUND, ESCAPE, CSI states
        if (b == 0x1B) {
            utf8Expected = 0;
            state = ST_ESCAPE;
            escInter = 0;
            return;
        }
        if (b == 0x18 || b == 0x1A) {
            utf8Expected = 0;
            state = ST_GROUND;
            return;
        }

        // C0 controls execute immediately even inside ESC/CSI per VT500
        if (b < 0x20) {
            executeC0(b);
            return;
        }
        if (b == 0x7F) {
            return;
        }

        switch (state) {
            case ST_GROUND:
                printAscii(b);
                break;
            case ST_ESCAPE:
                processEscByte(b);
                break;
            case ST_ESC_INTER:
                processEscInterByte(b);
                break;
            case ST_CSI_ENTRY:
            case ST_CSI_PARAM:
            case ST_CSI_INTER:
            case ST_CSI_IGNORE:
                processCsiByte(b);
                break;
            default:
                state = ST_GROUND;
                break;
        }
    }

    private void executeC0(int b) {
        switch (b) {
            case 0x07: // BEL
                if (out != null) out.bell();
                break;
            case 0x08: // BS
                clearCharTracking();
                if (pendingWrap) {
                    pendingWrap = false;
                    if (!reverseWrap && cursorX > 0) {
                        cursorX--;
                    }
                } else if (cursorX > 0) {
                    cursorX--;
                } else if (reverseWrap && cursorY > 0 && (activeFlags[cursorY - 1] & LINE_WRAPPED) != 0) {
                    cursorY--;
                    cursorX = cols - 1;
                }
                dirty = true;
                break;
            case 0x09: // HT (Tab)
                clearCharTracking();
                pendingWrap = false;
                cursorX = nextTabStop(cursorX);
                dirty = true;
                break;
            case 0x0A: // LF
            case 0x0B: // VT
            case 0x0C: // FF
                clearCharTracking();
                pendingWrap = false;
                index();
                if (autoNewline) cursorX = 0;
                dirty = true;
                break;
            case 0x0D: // CR
                clearCharTracking();
                pendingWrap = false;
                cursorX = 0;
                dirty = true;
                break;
            case 0x0E: // SO (Shift Out -> G1)
                gl = 1;
                break;
            case 0x0F: // SI (Shift In -> G0)
                gl = 0;
                break;
            default:
                break;
        }
    }

    private void processEscByte(int b) {
        if (b >= 0x20 && b <= 0x2F) {
            escInter = b;
            state = ST_ESC_INTER;
            return;
        }
        if (b >= 0x80) {
            state = ST_GROUND;
            return;
        }
        state = ST_GROUND;
        switch (b) {
            case '[': // CSI
                state = ST_CSI_ENTRY;
                csiPrivate = 0;
                csiInter = 0;
                csiInvalid = false;
                paramCount = 0;
                paramOverflow = false;
                inSubParam = false;
                subOverflow = false;
                break;
            case ']': // OSC
                state = ST_OSC;
                oscLen = 0;
                oscOverflow = false;
                break;
            case 'P': // DCS
            case 'X': // SOS
            case '^': // PM
            case '_': // APC
                state = ST_STR_IGNORE;
                break;
            case '\\': // ST
                break;
            case '7': // DECSC
                saveCursor();
                break;
            case '8': // DECRC
                restoreCursor();
                dirty = true;
                break;
            case 'D': // IND
                clearCharTracking();
                pendingWrap = false;
                index();
                dirty = true;
                break;
            case 'E': // NEL
                clearCharTracking();
                pendingWrap = false;
                cursorX = 0;
                index();
                dirty = true;
                break;
            case 'H': // HTS
                if (cursorX >= 0 && cursorX < cols) tabStops[cursorX] = true;
                break;
            case 'M': // RI
                clearCharTracking();
                pendingWrap = false;
                reverseIndex();
                dirty = true;
                break;
            case 'N': // SS2
                singleShift = 2;
                break;
            case 'O': // SS3
                singleShift = 3;
                break;
            case 'Z': // DECID
                sendAscii("\033[?62;22c");
                break;
            case 'c': // RIS (Full reset)
                fullReset();
                dirty = true;
                break;
            case '=': // DECKPAM
                appKeypad = true;
                break;
            case '>': // DECKPNM
                appKeypad = false;
                break;
            default:
                break;
        }
    }

    private void processEscInterByte(int b) {
        if (b >= 0x20 && b <= 0x2F) {
            // Multiple intermediates: keep first or swallow cleanly until final
            escInter = -1;
            return;
        }
        state = ST_GROUND;
        if (b < 0x30 || b > 0x7E) return;

        switch (escInter) {
            case '(':
                designateCharset(0, b);
                break;
            case ')':
                designateCharset(1, b);
                break;
            case '*':
                designateCharset(2, b);
                break;
            case '+':
                designateCharset(3, b);
                break;
            case '#':
                if (b == '8') { // DECALN
                    decaln();
                    dirty = true;
                }
                break;
            default:
                break;
        }
    }

    private void designateCharset(int slot, int finalByte) {
        if (finalByte == '0') {
            charsets[slot] = CS_DEC_LINE;
        } else if (finalByte == 'A') {
            charsets[slot] = CS_UK;
        } else {
            charsets[slot] = CS_ASCII;
        }
    }

    // -------------------------------------------------------------------------
    // CSI Parsing & Dispatch
    // -------------------------------------------------------------------------

    private void processCsiByte(int b) {
        if (b >= 0x80) return;

        if (b >= 0x40 && b <= 0x7E) {
            int finalByte = b;
            boolean valid = !csiInvalid && state != ST_CSI_IGNORE;
            state = ST_GROUND;
            if (valid) {
                dispatchCsi(finalByte);
            }
            return;
        }

        if (state == ST_CSI_IGNORE) return;

        if (b >= 0x3C && b <= 0x3F) { // Private prefix: < = > ?
            if (state == ST_CSI_ENTRY && csiPrivate == 0) {
                csiPrivate = b;
                state = ST_CSI_PARAM;
            } else {
                csiInvalid = true;
                state = ST_CSI_IGNORE;
            }
            return;
        }

        if (b >= 0x20 && b <= 0x2F) { // Intermediate byte
            if (csiInter == 0) {
                csiInter = b;
                state = ST_CSI_INTER;
            } else {
                csiInvalid = true;
                state = ST_CSI_IGNORE;
            }
            return;
        }

        if (state == ST_CSI_INTER) {
            // Parameter byte after intermediate is invalid per VT500
            csiInvalid = true;
            state = ST_CSI_IGNORE;
            return;
        }

        state = ST_CSI_PARAM;
        if (b >= '0' && b <= '9') {
            int d = b - '0';
            if (!inSubParam) {
                if (paramCount == 0) {
                    paramCount = 1;
                    params[0] = -1;
                    subCount[0] = 0;
                }
                if (!paramOverflow) {
                    int idx = paramCount - 1;
                    int cur = params[idx];
                    params[idx] = cur < 0 ? d : Math.min(1_000_000, cur * 10 + d);
                }
            } else if (!paramOverflow && !subOverflow) {
                int idx = paramCount - 1;
                int sc = subCount[idx];
                if (sc > 0) {
                    int sIdx = idx * MAX_SUBS + (sc - 1);
                    int cur = subs[sIdx];
                    subs[sIdx] = cur < 0 ? d : Math.min(1_000_000, cur * 10 + d);
                }
            }
        } else if (b == ';') {
            if (paramCount == 0) {
                paramCount = 1;
                params[0] = -1;
                subCount[0] = 0;
            }
            inSubParam = false;
            subOverflow = false;
            if (paramCount < MAX_PARAMS) {
                params[paramCount] = -1;
                subCount[paramCount] = 0;
                paramCount++;
            } else {
                paramOverflow = true;
            }
        } else if (b == ':') {
            if (paramCount == 0) {
                paramCount = 1;
                params[0] = -1;
                subCount[0] = 0;
            }
            inSubParam = true;
            if (!paramOverflow) {
                int idx = paramCount - 1;
                int sc = subCount[idx];
                if (sc < MAX_SUBS) {
                    subs[idx * MAX_SUBS + sc] = -1;
                    subCount[idx] = sc + 1;
                    subOverflow = false;
                } else {
                    subOverflow = true;
                }
            }
        } else {
            csiInvalid = true;
            state = ST_CSI_IGNORE;
        }
    }

    private int param0(int idx) {
        if (idx < 0 || idx >= paramCount) return 0;
        int v = params[idx];
        return v < 0 ? 0 : v;
    }

    private int param1(int idx) {
        if (idx < 0 || idx >= paramCount) return 1;
        int v = params[idx];
        return v <= 0 ? 1 : v;
    }

    private int subVal(int pIdx, int sIdx) {
        if (pIdx < 0 || pIdx >= paramCount || sIdx < 0 || sIdx >= subCount[pIdx]) return -1;
        return subs[pIdx * MAX_SUBS + sIdx];
    }

    private void dispatchCsi(int finalByte) {
        // Sequences with intermediate bytes
        if (csiInter != 0) {
            if (csiInter == '$' && finalByte == 'p') {
                handleDecrqm();
            } else if (csiInter == '!' && csiPrivate == 0 && finalByte == 'p') {
                softReset();
                dirty = true;
            }
            // DECSCUSR (CSI Ps SP q) and other intermediate CSIs swallowed safely
            return;
        }

        // Private-prefix sequences
        if (csiPrivate != 0) {
            if (csiPrivate == '?') {
                switch (finalByte) {
                    case 'h':
                        setDecModes(true);
                        break;
                    case 'l':
                        setDecModes(false);
                        break;
                    case 'n':
                        if (param0(0) == 6) reportCursorPosition(true);
                        break;
                    case 'J':
                        eraseInDisplay(param0(0));
                        dirty = true;
                        break;
                    case 'K':
                        eraseInLine(param0(0));
                        dirty = true;
                        break;
                    default:
                        break;
                }
            } else if (csiPrivate == '>') {
                if (finalByte == 'c' && param0(0) == 0) {
                    // Secondary DA: VT220 / modern xterm
                    sendAscii("\033[>1;370;0c");
                } else if (finalByte == 'q' && param0(0) == 0) {
                    // XTVERSION
                    sendAscii("\033P>|SithTerm 1.0\033\\");
                }
            } else if (csiPrivate == '=') {
                if (finalByte == 'c' && param0(0) == 0) {
                    // Tertiary DA
                    sendAscii("\033P!|00000000\033\\");
                }
            }
            return;
        }

        // Standard CSI sequences (no private marker, no intermediate)
        switch (finalByte) {
            case '@': // ICH - Insert Blank Characters
                insertChars(param1(0));
                dirty = true;
                break;
            case 'A': // CUU - Cursor Up
                moveCursorUp(param1(0));
                dirty = true;
                break;
            case 'B': // CUD - Cursor Down
            case 'e': // VPR
                moveCursorDown(param1(0));
                dirty = true;
                break;
            case 'C': // CUF - Cursor Forward
            case 'a': // HPR
                clearCharTracking();
                pendingWrap = false;
                cursorX = Math.min(cols - 1, cursorX + param1(0));
                dirty = true;
                break;
            case 'D': // CUB - Cursor Backward
                clearCharTracking();
                pendingWrap = false;
                cursorX = Math.max(0, cursorX - param1(0));
                dirty = true;
                break;
            case 'E': // CNL - Cursor Next Line
                moveCursorDown(param1(0));
                cursorX = 0;
                dirty = true;
                break;
            case 'F': // CPL - Cursor Previous Line
                moveCursorUp(param1(0));
                cursorX = 0;
                dirty = true;
                break;
            case 'G': // CHA - Cursor Horizontal Absolute
            case '`': // HPA
                clearCharTracking();
                pendingWrap = false;
                cursorX = clamp(param1(0) - 1, 0, cols - 1);
                dirty = true;
                break;
            case 'H': // CUP - Cursor Position
            case 'f': // HVP
                setCursorPos(param1(0) - 1, param1(1) - 1);
                dirty = true;
                break;
            case 'I': // CHT - Cursor Forward Tabulation
                clearCharTracking();
                pendingWrap = false;
                for (int n = Math.min(param1(0), cols); n > 0; n--) {
                    cursorX = nextTabStop(cursorX);
                }
                dirty = true;
                break;
            case 'J': // ED - Erase in Display
                eraseInDisplay(param0(0));
                dirty = true;
                break;
            case 'K': // EL - Erase in Line
                eraseInLine(param0(0));
                dirty = true;
                break;
            case 'L': // IL - Insert Lines
                insertLines(param1(0));
                dirty = true;
                break;
            case 'M': // DL - Delete Lines
                deleteLines(param1(0));
                dirty = true;
                break;
            case 'P': // DCH - Delete Characters
                deleteChars(param1(0));
                dirty = true;
                break;
            case 'S': // SU - Scroll Up
                clearCharTracking();
                scrollUp(scrollTop, scrollBottom, param1(0), true);
                dirty = true;
                break;
            case 'T': // SD - Scroll Down (only single-param form)
                if (paramCount <= 1) {
                    clearCharTracking();
                    scrollDown(scrollTop, scrollBottom, param1(0));
                    dirty = true;
                }
                break;
            case 'X': // ECH - Erase Characters
                eraseChars(param1(0));
                dirty = true;
                break;
            case 'Z': // CBT - Cursor Backward Tabulation
                clearCharTracking();
                pendingWrap = false;
                for (int n = Math.min(param1(0), cols); n > 0; n--) {
                    cursorX = prevTabStop(cursorX);
                }
                dirty = true;
                break;
            case 'b': // REP - Repeat Preceding Graphic Character
                if (lastGraphicCp != 0) {
                    int n = Math.min(param1(0), cols * rows);
                    for (int k = 0; k < n; k++) {
                        printCodePoint(lastGraphicCp);
                    }
                }
                break;
            case 'c': // DA1 - Primary Device Attributes
                if (param0(0) == 0) {
                    sendAscii("\033[?62;22c");
                }
                break;
            case 'd': // VPA - Vertical Position Absolute
                clearCharTracking();
                pendingWrap = false;
                if (originMode) {
                    cursorY = clamp(scrollTop + param1(0) - 1, scrollTop, scrollBottom);
                } else {
                    cursorY = clamp(param1(0) - 1, 0, rows - 1);
                }
                dirty = true;
                break;
            case 'g': { // TBC - Tab Clear
                int mode = param0(0);
                if (mode == 0) {
                    if (cursorX >= 0 && cursorX < cols) tabStops[cursorX] = false;
                } else if (mode == 3) {
                    Arrays.fill(tabStops, false);
                }
                break;
            }
            case 'h': // SM - Set Mode
                setAnsiModes(true);
                break;
            case 'l': // RM - Reset Mode
                setAnsiModes(false);
                break;
            case 'm': // SGR - Select Graphic Rendition
                handleSgr();
                break;
            case 'n': { // DSR - Device Status Report
                int p = param0(0);
                if (p == 5) {
                    sendAscii("\033[0n");
                } else if (p == 6) {
                    reportCursorPosition(false);
                }
                break;
            }
            case 'r': // DECSTBM - Set Top and Bottom Margins
                setScrollRegion();
                dirty = true;
                break;
            case 's': // SCOSC - Save Cursor (only when no margins mode)
                if (paramCount == 0) saveCursor();
                break;
            case 't': // XTWINOPS
                handleWindowOps();
                break;
            case 'u': // SCORC - Restore Cursor
                restoreCursor();
                dirty = true;
                break;
            default:
                break;
        }
    }

    // -------------------------------------------------------------------------
    // Modes & DECRQM
    // -------------------------------------------------------------------------

    private void setAnsiModes(boolean set) {
        int count = Math.min(paramCount, MAX_PARAMS);
        for (int i = 0; i < count; i++) {
            int p = param0(i);
            if (p == 4) {
                insertMode = set;
            } else if (p == 20) {
                autoNewline = set;
            }
        }
    }

    private void setDecModes(boolean set) {
        int count = Math.min(paramCount, MAX_PARAMS);
        for (int i = 0; i < count; i++) {
            int p = param0(i);
            switch (p) {
                case 1: // DECCKM - Application Cursor Keys
                    appCursor = set;
                    dirty = true;
                    break;
                case 6: // DECOM - Origin Mode
                    originMode = set;
                    setCursorPos(0, 0);
                    dirty = true;
                    break;
                case 7: // DECAWM - Auto-Wrap Mode
                    autoWrap = set;
                    break;
                case 25: // DECTCEM - Cursor Visibility
                    cursorVisible = set;
                    dirty = true;
                    break;
                case 45: // Reverse Wraparound
                    reverseWrap = set;
                    break;
                case 47: // Alternate screen (no clear, no save cursor)
                    if (set) enterAltScreen(false, false);
                    else exitAltScreen(false, false);
                    break;
                case 1000: // Normal mouse tracking
                    if (set) mouseMode = 1000;
                    else if (mouseMode == 1000) mouseMode = 0;
                    dirty = true;
                    break;
                case 1002: // Button-event mouse tracking
                    if (set) mouseMode = 1002;
                    else if (mouseMode == 1002) mouseMode = 0;
                    dirty = true;
                    break;
                case 1003: // Any-event mouse tracking
                    if (set) mouseMode = 1003;
                    else if (mouseMode == 1003) mouseMode = 0;
                    dirty = true;
                    break;
                case 1004: // Focus events
                    focusEvents = set;
                    dirty = true;
                    break;
                case 1006: // SGR mouse encoding
                    mouseSgr = set;
                    dirty = true;
                    break;
                case 1047: // Alternate screen (clear alt on exit)
                    if (set) enterAltScreen(false, false);
                    else exitAltScreen(true, false);
                    break;
                case 1048: // Save / restore cursor
                    if (set) saveCursor();
                    else {
                        restoreCursor();
                        dirty = true;
                    }
                    break;
                case 1049: // Save cursor, switch to cleared alt screen / clear & restore on exit
                    if (set) enterAltScreen(true, true);
                    else exitAltScreen(true, true);
                    break;
                case 2004: // Bracketed paste
                    bracketedPaste = set;
                    dirty = true;
                    break;
                case 2026: // Synchronized output
                    setSyncMode(set);
                    break;
                default:
                    break;
            }
        }
    }

    private void handleDecrqm() {
        int mode = param0(0);
        int pm = 0; // 0 = unrecognized, 1 = set, 2 = reset
        if (csiPrivate == '?') {
            switch (mode) {
                case 1: pm = appCursor ? 1 : 2; break;
                case 6: pm = originMode ? 1 : 2; break;
                case 7: pm = autoWrap ? 1 : 2; break;
                case 25: pm = cursorVisible ? 1 : 2; break;
                case 45: pm = reverseWrap ? 1 : 2; break;
                case 47:
                case 1047:
                case 1049: pm = altScreen ? 1 : 2; break;
                case 1000: pm = (mouseMode == 1000) ? 1 : 2; break;
                case 1002: pm = (mouseMode == 1002) ? 1 : 2; break;
                case 1003: pm = (mouseMode == 1003) ? 1 : 2; break;
                case 1004: pm = focusEvents ? 1 : 2; break;
                case 1006: pm = mouseSgr ? 1 : 2; break;
                case 2004: pm = bracketedPaste ? 1 : 2; break;
                case 2026: pm = syncMode ? 1 : 2; break;
                default: pm = 0; break;
            }
            sendAscii("\033[?" + mode + ";" + pm + "$y");
        } else if (csiPrivate == 0) {
            if (mode == 4) pm = insertMode ? 1 : 2;
            else if (mode == 20) pm = autoNewline ? 1 : 2;
            sendAscii("\033[" + mode + ";" + pm + "$y");
        }
    }

    private void setSyncMode(boolean enable) {
        if (enable) {
            if (!syncMode) {
                // Commit any prior changes in this feed before snapshotting
                if (dirty) {
                    version++;
                    dirty = false;
                }
                if (syncLines == null || syncLines.length != rows || syncLines[0].length != cols) {
                    syncLines = new long[rows][cols];
                }
                for (int r = 0; r < rows; r++) {
                    System.arraycopy(activeLines[r], 0, syncLines[r], 0, cols);
                }
                syncCursorX = cursorX;
                syncCursorY = cursorY;
                syncCursorVisible = cursorVisible;
                syncAltScreen = altScreen;
                syncHistory = histCount;
                syncMode = true;
                syncDirty = false;
                syncStartNanos = System.nanoTime();
            } else {
                syncStartNanos = System.nanoTime();
            }
        } else if (syncMode) {
            syncMode = false;
            if (syncDirty || dirty) {
                dirty = true;
                syncDirty = false;
            }
        }
    }

    private void checkSyncTimeout() {
        if (syncMode && (System.nanoTime() - syncStartNanos) >= SYNC_TIMEOUT_NANOS) {
            syncMode = false;
            if (syncDirty) {
                version++;
                syncDirty = false;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Alternate Screen & Saved Cursor
    // -------------------------------------------------------------------------

    private void enterAltScreen(boolean clearAlt, boolean saveMainCursor) {
        if (altScreen) return;
        if (saveMainCursor) {
            saveCursor();
        }
        mainCursorX = cursorX;
        mainCursorY = cursorY;
        mainPendingWrap = pendingWrap;
        mainScrollTop = scrollTop;
        mainScrollBottom = scrollBottom;
        mainEnteredVia1049 = saveMainCursor;

        altScreen = true;
        activeLines = altLines;
        activeFlags = altFlags;
        scrollTop = 0;
        scrollBottom = rows - 1;
        pendingWrap = false;

        if (clearAlt) {
            for (int r = 0; r < rows; r++) {
                Arrays.fill(altLines[r], 0L);
            }
            Arrays.fill(altFlags, (byte) 0);
            cursorX = 0;
            cursorY = 0;
            originMode = false;
        }
        clearCharTracking();
        dirty = true;
    }

    private void exitAltScreen(boolean clearAltBeforeExit, boolean restoreMainCursor) {
        if (!altScreen) return;
        if (clearAltBeforeExit) {
            for (int r = 0; r < rows; r++) {
                Arrays.fill(altLines[r], 0L);
            }
            Arrays.fill(altFlags, (byte) 0);
        }
        altScreen = false;
        activeLines = mainLines;
        activeFlags = mainFlags;
        scrollTop = clamp(mainScrollTop, 0, rows - 1);
        scrollBottom = clamp(mainScrollBottom, scrollTop, rows - 1);
        mainEnteredVia1049 = false;

        if (restoreMainCursor) {
            restoreCursor();
        } else {
            cursorX = clamp(cursorX, 0, cols - 1);
            cursorY = clamp(cursorY, 0, rows - 1);
            pendingWrap = false;
        }
        clearCharTracking();
        dirty = true;
    }

    private void saveCursor() {
        SavedCursor s = altScreen ? altSaved : mainSaved;
        s.x = cursorX;
        s.y = cursorY;
        s.flags = curFlags;
        s.fg = curFg;
        s.bg = curBg;
        s.originMode = originMode;
        s.autoWrap = autoWrap;
        s.pendingWrap = pendingWrap;
        System.arraycopy(charsets, 0, s.charsets, 0, 4);
        s.gl = gl;
    }

    private void restoreCursor() {
        SavedCursor s = altScreen ? altSaved : mainSaved;
        curFlags = s.flags;
        curFg = s.fg;
        curBg = s.bg;
        originMode = s.originMode;
        autoWrap = s.autoWrap;
        System.arraycopy(s.charsets, 0, charsets, 0, 4);
        gl = s.gl;
        singleShift = 0;
        cursorX = clamp(s.x, 0, cols - 1);
        if (originMode) {
            cursorY = clamp(s.y, scrollTop, scrollBottom);
        } else {
            cursorY = clamp(s.y, 0, rows - 1);
        }
        pendingWrap = s.pendingWrap && cursorX == cols - 1;
        clearCharTracking();
    }

    // -------------------------------------------------------------------------
    // SGR (Select Graphic Rendition): ; and : forms, 256-color & RGB565 true color
    // -------------------------------------------------------------------------

    private void handleSgr() {
        if (paramCount == 0) {
            curFlags = 0;
            curFg = 0;
            curBg = 0;
            return;
        }
        int count = Math.min(paramCount, MAX_PARAMS);
        for (int i = 0; i < count; i++) {
            int p = param0(i);
            int sc = subCount[i];
            switch (p) {
                case 0:
                    curFlags = 0;
                    curFg = 0;
                    curBg = 0;
                    break;
                case 1:
                    curFlags |= FLAG_BOLD;
                    break;
                case 2:
                    curFlags |= FLAG_DIM;
                    break;
                case 3:
                    curFlags |= FLAG_ITALIC;
                    break;
                case 4:
                    if (sc > 0) {
                        int style = subVal(i, 0);
                        if (style == 0) curFlags &= ~FLAG_UNDERLINE;
                        else curFlags |= FLAG_UNDERLINE;
                    } else {
                        curFlags |= FLAG_UNDERLINE;
                    }
                    break;
                case 5:
                case 6:
                    curFlags |= FLAG_BLINK;
                    break;
                case 7:
                    curFlags |= FLAG_INVERSE;
                    break;
                case 8:
                    curFlags |= FLAG_HIDDEN;
                    break;
                case 9:
                    curFlags |= FLAG_STRIKE;
                    break;
                case 21:
                    curFlags |= FLAG_UNDERLINE;
                    break;
                case 22:
                    curFlags &= ~(FLAG_BOLD | FLAG_DIM);
                    break;
                case 23:
                    curFlags &= ~FLAG_ITALIC;
                    break;
                case 24:
                    curFlags &= ~FLAG_UNDERLINE;
                    break;
                case 25:
                    curFlags &= ~FLAG_BLINK;
                    break;
                case 27:
                    curFlags &= ~FLAG_INVERSE;
                    break;
                case 28:
                    curFlags &= ~FLAG_HIDDEN;
                    break;
                case 29:
                    curFlags &= ~FLAG_STRIKE;
                    break;
                case 30: case 31: case 32: case 33:
                case 34: case 35: case 36: case 37:
                    curFg = (p - 30) + 1;
                    break;
                case 38:
                    i = parseExtendedColor(i, count, 1);
                    break;
                case 39:
                    curFg = 0;
                    break;
                case 40: case 41: case 42: case 43:
                case 44: case 45: case 46: case 47:
                    curBg = (p - 40) + 1;
                    break;
                case 48:
                    i = parseExtendedColor(i, count, 2);
                    break;
                case 49:
                    curBg = 0;
                    break;
                case 58:
                    // Underline color: consume subparams/params cleanly without applying to fg/bg
                    i = parseExtendedColor(i, count, 0);
                    break;
                case 59:
                    break;
                case 90: case 91: case 92: case 93:
                case 94: case 95: case 96: case 97:
                    curFg = (p - 90 + 8) + 1;
                    break;
                case 100: case 101: case 102: case 103:
                case 104: case 105: case 106: case 107:
                    curBg = (p - 100 + 8) + 1;
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * Parses SGR 38/48/58 in colon form (38:5:N, 38:2::R:G:B, 38:2:R:G:B),
     * semicolon form (38;5;N, 38;2;R;G;B), or mixed form (38;2:R:G:B).
     * target: 1 = fg, 2 = bg, 0 = consume only (SGR 58).
     * Returns updated parameter index i.
     */
    private int parseExtendedColor(int i, int count, int target) {
        int sc = subCount[i];
        int color = -1;

        if (sc > 0) {
            // Colon subparameter form: 38:5:N or 38:2::R:G:B or 38:2:R:G:B
            int mode = subVal(i, 0);
            if (mode == 5 && sc >= 2) {
                int idx = Math.max(0, subVal(i, 1));
                if (idx <= 255) color = idx + 1;
            } else if (mode == 2) {
                if (sc >= 5) {
                    // ISO 8613-6 form: 38:2:<colorspace>:R:G:B[:...]
                    int r = Math.max(0, subVal(i, 2));
                    int g = Math.max(0, subVal(i, 3));
                    int b = Math.max(0, subVal(i, 4));
                    color = packRgb(r, g, b);
                } else if (sc == 4) {
                    // Short colon form: 38:2:R:G:B
                    int r = Math.max(0, subVal(i, 1));
                    int g = Math.max(0, subVal(i, 2));
                    int b = Math.max(0, subVal(i, 3));
                    color = packRgb(r, g, b);
                }
            }
            applyColor(target, color);
            return i;
        }

        // Semicolon form (also supports mixed e.g. 38;5:N or 38;2::R:G:B)
        if (i + 1 >= count) return i;
        int mode = param0(i + 1);
        int nextSc = subCount[i + 1];

        if (nextSc > 0) {
            if (mode == 5) {
                int idx = Math.max(0, subVal(i + 1, 0));
                if (idx <= 255) color = idx + 1;
            } else if (mode == 2) {
                if (nextSc >= 4) {
                    int r = Math.max(0, subVal(i + 1, 1));
                    int g = Math.max(0, subVal(i + 1, 2));
                    int b = Math.max(0, subVal(i + 1, 3));
                    color = packRgb(r, g, b);
                } else if (nextSc == 3) {
                    int r = Math.max(0, subVal(i + 1, 0));
                    int g = Math.max(0, subVal(i + 1, 1));
                    int b = Math.max(0, subVal(i + 1, 2));
                    color = packRgb(r, g, b);
                }
            }
            applyColor(target, color);
            return i + 1;
        }

        if (mode == 5) {
            if (i + 2 < count) {
                int idx = param0(i + 2);
                if (idx >= 0 && idx <= 255) color = idx + 1;
                applyColor(target, color);
                return i + 2;
            }
            return i + 1;
        } else if (mode == 2) {
            if (i + 4 < count) {
                int r = param0(i + 2);
                int g = param0(i + 3);
                int b = param0(i + 4);
                color = packRgb(r, g, b);
                applyColor(target, color);
                return i + 4;
            }
            return count - 1;
        }
        return i;
    }

    private void applyColor(int target, int color) {
        if (color < 0) return;
        if (target == 1) curFg = color;
        else if (target == 2) curBg = color;
    }

    private static int packRgb(int r, int g, int b) {
        r = clamp(r, 0, 255);
        g = clamp(g, 0, 255);
        b = clamp(b, 0, 255);
        int rgb565 = ((r & 0xF8) << 8) | ((g & 0xFC) << 3) | (b >>> 3);
        return 0x10000 | rgb565;
    }

    // -------------------------------------------------------------------------
    // Cursor, Scrolling, Erase, Insert/Delete Operations
    // -------------------------------------------------------------------------

    private void moveCursorUp(int n) {
        clearCharTracking();
        pendingWrap = false;
        int limit = (cursorY >= scrollTop) ? scrollTop : 0;
        cursorY = Math.max(limit, cursorY - n);
    }

    private void moveCursorDown(int n) {
        clearCharTracking();
        pendingWrap = false;
        int limit = (cursorY <= scrollBottom) ? scrollBottom : rows - 1;
        cursorY = Math.min(limit, cursorY + n);
    }

    private void setCursorPos(int r, int c) {
        clearCharTracking();
        pendingWrap = false;
        if (originMode) {
            cursorY = clamp(scrollTop + r, scrollTop, scrollBottom);
        } else {
            cursorY = clamp(r, 0, rows - 1);
        }
        cursorX = clamp(c, 0, cols - 1);
    }

    private void setScrollRegion() {
        int p0 = paramCount >= 1 ? params[0] : -1;
        int p1 = paramCount >= 2 ? params[1] : -1;
        if (p0 <= 0 && p1 <= 0) {
            scrollTop = 0;
            scrollBottom = rows - 1;
            setCursorPos(0, 0);
        } else {
            int top = (p0 <= 0 ? 1 : p0) - 1;
            int bot = Math.min((p1 <= 0 ? rows : p1) - 1, rows - 1);
            if (top >= 0 && top < bot) {
                scrollTop = top;
                scrollBottom = bot;
                setCursorPos(0, 0);
            }
        }
    }

    private void index() {
        if (cursorY == scrollBottom) {
            scrollUp(scrollTop, scrollBottom, 1, true);
        } else if (cursorY < rows - 1) {
            cursorY++;
        }
    }

    private void reverseIndex() {
        if (cursorY == scrollTop) {
            scrollDown(scrollTop, scrollBottom, 1);
        } else if (cursorY > 0) {
            cursorY--;
        }
    }

    private void scrollUp(int top, int bottom, int n, boolean pushToHistory) {
        if (top < 0) top = 0;
        if (bottom >= rows) bottom = rows - 1;
        if (top > bottom || n <= 0) return;
        int region = bottom - top + 1;
        if (n > region) n = region;

        long blank = blankCell();
        boolean saveHist = pushToHistory && !altScreen && top == 0 && bottom == rows - 1;

        for (int step = 0; step < n; step++) {
            long[] evicted = activeLines[top];
            byte evictedFlag = activeFlags[top];
            long[] fresh;
            if (saveHist) {
                fresh = histBuf[histHead];
                histBuf[histHead] = evicted;
                histFlags[histHead] = evictedFlag;
                histHead++;
                if (histHead == MAX_HISTORY) histHead = 0;
                if (histCount < MAX_HISTORY) histCount++;
                if (fresh == null || fresh.length != cols) {
                    fresh = new long[cols];
                }
            } else {
                fresh = evicted;
            }
            int shift = bottom - top;
            if (shift > 0) {
                System.arraycopy(activeLines, top + 1, activeLines, top, shift);
                System.arraycopy(activeFlags, top + 1, activeFlags, top, shift);
            }
            Arrays.fill(fresh, blank);
            activeLines[bottom] = fresh;
            activeFlags[bottom] = 0;
        }
    }

    private void scrollDown(int top, int bottom, int n) {
        if (top < 0) top = 0;
        if (bottom >= rows) bottom = rows - 1;
        if (top > bottom || n <= 0) return;
        int region = bottom - top + 1;
        if (n > region) n = region;

        long blank = blankCell();
        for (int step = 0; step < n; step++) {
            long[] fresh = activeLines[bottom];
            int shift = bottom - top;
            if (shift > 0) {
                System.arraycopy(activeLines, top, activeLines, top + 1, shift);
                System.arraycopy(activeFlags, top, activeFlags, top + 1, shift);
            }
            Arrays.fill(fresh, blank);
            activeLines[top] = fresh;
            activeFlags[top] = 0;
        }
    }

    private void insertLines(int n) {
        clearCharTracking();
        pendingWrap = false;
        if (cursorY < scrollTop || cursorY > scrollBottom) return;
        cursorX = 0;
        scrollDown(cursorY, scrollBottom, n);
    }

    private void deleteLines(int n) {
        clearCharTracking();
        pendingWrap = false;
        if (cursorY < scrollTop || cursorY > scrollBottom) return;
        cursorX = 0;
        scrollUp(cursorY, scrollBottom, n, false);
    }

    private void insertChars(int n) {
        clearCharTracking();
        pendingWrap = false;
        long[] row = activeLines[cursorY];
        int avail = cols - cursorX;
        if (avail <= 0) return;
        if (n > avail) n = avail;

        // Clean wide char split at insertion point (both halves, so WIDE_CONT isn't shifted right)
        if (cellCp(row[cursorX]) == WIDE_CONT) {
            if (cursorX > 0) row[cursorX - 1] &= ~CP_MASK;
            row[cursorX] &= ~CP_MASK;
        }

        // If a wide char's right half gets pushed off the right edge, clear its left half
        int move = avail - n;
        if (move > 0) {
            boolean rightEdgeSplit = (cursorX + move < cols) && (cellCp(row[cursorX + move]) == WIDE_CONT);
            System.arraycopy(row, cursorX, row, cursorX + n, move);
            if (rightEdgeSplit) {
                row[cols - 1] = blankCell();
            }
        }
        Arrays.fill(row, cursorX, cursorX + n, blankCell());
        activeFlags[cursorY] = 0;
    }

    private void deleteChars(int n) {
        clearCharTracking();
        pendingWrap = false;
        long[] row = activeLines[cursorY];
        int avail = cols - cursorX;
        if (avail <= 0) return;
        if (n > avail) n = avail;

        cleanWideLeftIfCont(row, cursorX);
        if (cursorX + n < cols && cellCp(row[cursorX + n]) == WIDE_CONT) {
            row[cursorX + n] = blankCell();
        }

        int move = avail - n;
        if (move > 0) {
            System.arraycopy(row, cursorX + n, row, cursorX, move);
        }
        Arrays.fill(row, cols - n, cols, blankCell());
        activeFlags[cursorY] = 0;
    }

    private void eraseChars(int n) {
        clearCharTracking();
        pendingWrap = false;
        long[] row = activeLines[cursorY];
        int end = Math.min(cols, cursorX + n);
        if (cursorX >= end) return;
        cleanWideLeftIfCont(row, cursorX);
        if (end < cols && cellCp(row[end]) == WIDE_CONT) {
            row[end] &= ~CP_MASK;
        }
        Arrays.fill(row, cursorX, end, blankCell());
        if (end == cols) {
            activeFlags[cursorY] = 0;
        }
    }

    private void eraseInLine(int mode) {
        clearCharTracking();
        pendingWrap = false;
        long[] row = activeLines[cursorY];
        long blank = blankCell();
        switch (mode) {
            case 0: // Cursor to end of line
                cleanWideLeftIfCont(row, cursorX);
                Arrays.fill(row, cursorX, cols, blank);
                activeFlags[cursorY] = 0;
                break;
            case 1: // Start of line to cursor inclusive
                if (cursorX + 1 < cols && cellCp(row[cursorX + 1]) == WIDE_CONT) {
                    row[cursorX + 1] &= ~CP_MASK;
                }
                Arrays.fill(row, 0, cursorX + 1, blank);
                if (cursorX == cols - 1) {
                    activeFlags[cursorY] = 0;
                }
                break;
            case 2: // Entire line
                Arrays.fill(row, blank);
                activeFlags[cursorY] = 0;
                break;
            default:
                break;
        }
    }

    private void eraseInDisplay(int mode) {
        clearCharTracking();
        pendingWrap = false;
        long blank = blankCell();
        switch (mode) {
            case 0: // Cursor to end of display
                eraseInLine(0);
                for (int r = cursorY + 1; r < rows; r++) {
                    Arrays.fill(activeLines[r], blank);
                    activeFlags[r] = 0;
                }
                break;
            case 1: // Start of display to cursor
                for (int r = 0; r < cursorY; r++) {
                    Arrays.fill(activeLines[r], blank);
                    activeFlags[r] = 0;
                }
                eraseInLine(1);
                break;
            case 2: // Entire display
                for (int r = 0; r < rows; r++) {
                    Arrays.fill(activeLines[r], blank);
                    activeFlags[r] = 0;
                }
                break;
            case 3: // Erase scrollback
                Arrays.fill(histBuf, null);
                Arrays.fill(histFlags, (byte) 0);
                histHead = 0;
                histCount = 0;
                break;
            default:
                break;
        }
    }

    private void decaln() {
        clearCharTracking();
        pendingWrap = false;
        long eCell = packCell('E', 0, 0, 0);
        for (int r = 0; r < rows; r++) {
            Arrays.fill(activeLines[r], eCell);
            activeFlags[r] = 0;
        }
        scrollTop = 0;
        scrollBottom = rows - 1;
        cursorX = 0;
        cursorY = 0;
    }

    private void softReset() {
        clearCharTracking();
        cursorVisible = true;
        originMode = false;
        autoWrap = true;
        insertMode = false;
        autoNewline = false;
        reverseWrap = false;
        appCursor = false;
        appKeypad = false;
        scrollTop = 0;
        scrollBottom = rows - 1;
        curFlags = 0;
        curFg = 0;
        curBg = 0;
        Arrays.fill(charsets, CS_ASCII);
        gl = 0;
        singleShift = 0;
        lastGraphicCp = 0;
        pendingWrap = false;
        mainSaved.reset();
        altSaved.reset();
    }

    private void fullReset() {
        if (syncMode) {
            syncMode = false;
            syncDirty = false;
        }
        altScreen = false;
        activeLines = mainLines;
        activeFlags = mainFlags;
        bracketedPaste = false;
        focusEvents = false;
        mouseMode = 0;
        mouseSgr = false;
        softReset();
        for (int r = 0; r < rows; r++) {
            Arrays.fill(mainLines[r], 0L);
            Arrays.fill(altLines[r], 0L);
        }
        Arrays.fill(mainFlags, (byte) 0);
        Arrays.fill(altFlags, (byte) 0);
        cursorX = 0;
        cursorY = 0;
        mainCursorX = 0;
        mainCursorY = 0;
        mainPendingWrap = false;
        mainScrollTop = 0;
        mainScrollBottom = rows - 1;
        mainEnteredVia1049 = false;
        resetTabStops();
        resetPalette();
        fgRgb = DEFAULT_FG_RGB;
        bgRgb = DEFAULT_BG_RGB;
        cursorRgb = DEFAULT_CURSOR_RGB;
    }

    // -------------------------------------------------------------------------
    // Character Placement, Wide Chars, Combining Chars, Emoji, Line Drawing
    // -------------------------------------------------------------------------

    private void printAscii(int b) {
        int cp = mapCharset(b);
        lastGraphicCp = cp;
        afterZwj = false;
        afterRegionalIndicator = false;
        writeNarrowChar(cp);
    }

    private int mapCharset(int b) {
        int cs;
        if (singleShift != 0) {
            cs = charsets[singleShift];
            singleShift = 0;
        } else {
            cs = charsets[gl];
        }
        if (cs == CS_DEC_LINE && b >= 0x5F && b <= 0x7E) {
            return DEC_SPECIAL_GRAPHICS[b - 0x5F];
        }
        if (cs == CS_UK && b == '#') {
            return 0x00A3; // £
        }
        return b;
    }

    private void printCodePoint(int cp) {
        singleShift = 0;
        if (cp < 0x20 || (cp >= 0x7F && cp <= 0x9F)) return;

        // ZWJ joins the following emoji into the preceding cluster
        if (cp == 0x200D) {
            if (lastCharCol >= 0) afterZwj = true;
            return;
        }

        // Character immediately after ZWJ: absorb into previous cluster without advancing
        if (afterZwj) {
            afterZwj = false;
            return;
        }

        // Emoji Fitzpatrick skin tone modifiers attach to the preceding emoji
        if (cp >= 0x1F3FB && cp <= 0x1F3FF && lastCharCol >= 0 && lastCharRow == cursorY) {
            int base = cellCp(activeLines[lastCharRow][lastCharCol]);
            if (isEmojiBase(base)) {
                return;
            }
        }

        // Regional indicator pair (flag emoji = 2 RIs occupying 2 cells total)
        if (cp >= 0x1F1E6 && cp <= 0x1F1FF) {
            if (afterRegionalIndicator) {
                afterRegionalIndicator = false;
                return;
            }
            afterRegionalIndicator = true;
            lastGraphicCp = cp;
            writeWideChar(cp);
            return;
        }
        afterRegionalIndicator = false;

        int w = charWidth(cp);
        if (w == 0) {
            handleCombining(cp);
            return;
        }

        lastGraphicCp = cp;
        if (w == 2) {
            writeWideChar(cp);
        } else {
            writeNarrowChar(cp);
        }
    }

    private void handleCombining(int cp) {
        // Variation selectors (VS15/VS16), zero-width spaces, combining marks: never move cursor
        if (lastCharCol < 0 || lastCharRow != cursorY) return;
        long[] row = activeLines[lastCharRow];
        long baseCell = row[lastCharCol];
        int baseCp = cellCp(baseCell);
        int composed = composeLatin(baseCp, cp);
        if (composed != 0) {
            row[lastCharCol] = (baseCell & ~CP_MASK) | (composed & CP_MASK);
            dirty = true;
        }
    }

    private void writeNarrowChar(int cp) {
        if (pendingWrap) {
            if (autoWrap) {
                activeFlags[cursorY] |= LINE_WRAPPED;
                cursorX = 0;
                index();
            }
            pendingWrap = false;
        }

        if (insertMode) {
            shiftRightForInsert(activeLines[cursorY], cursorX, 1);
        }

        long[] row = activeLines[cursorY];
        cleanWideOverlap(row, cursorX);
        row[cursorX] = packCell(cp, curFlags, curFg, curBg);
        if (cursorX == cols - 1) {
            activeFlags[cursorY] &= ~LINE_WIDE_PAD;
        }

        lastCharRow = cursorY;
        lastCharCol = cursorX;
        dirty = true;

        if (cursorX == cols - 1) {
            if (autoWrap) {
                pendingWrap = true;
            }
        } else {
            cursorX++;
        }
    }

    private void writeWideChar(int cp) {
        if (cols < 2) {
            // 1-column terminal edge case: write left half without continuation
            writeNarrowChar(cp);
            return;
        }

        if (pendingWrap) {
            if (autoWrap) {
                activeFlags[cursorY] |= LINE_WRAPPED;
                cursorX = 0;
                index();
            }
            pendingWrap = false;
        }

        if (cursorX == cols - 1) {
            if (autoWrap) {
                long[] curRow = activeLines[cursorY];
                cleanWideOverlap(curRow, cursorX);
                curRow[cursorX] = blankCell();
                activeFlags[cursorY] = (byte) (LINE_WRAPPED | LINE_WIDE_PAD);
                cursorX = 0;
                index();
            } else {
                cursorX = cols - 2;
            }
        }

        if (insertMode) {
            shiftRightForInsert(activeLines[cursorY], cursorX, 2);
        }

        long[] row = activeLines[cursorY];
        cleanWideLeftIfCont(row, cursorX);
        if (cursorX + 2 < cols && cellCp(row[cursorX + 2]) == WIDE_CONT) {
            row[cursorX + 2] &= ~CP_MASK;
        }

        row[cursorX] = packCell(cp, curFlags, curFg, curBg);
        row[cursorX + 1] = packCell(WIDE_CONT, curFlags, curFg, curBg);
        if (cursorX + 2 >= cols) {
            activeFlags[cursorY] &= ~LINE_WIDE_PAD;
        }

        lastCharRow = cursorY;
        lastCharCol = cursorX;
        dirty = true;

        if (cursorX + 2 >= cols) {
            cursorX = cols - 1;
            if (autoWrap) {
                pendingWrap = true;
            }
        } else {
            cursorX += 2;
        }
    }

    private void shiftRightForInsert(long[] row, int x, int count) {
        int avail = cols - x;
        if (avail <= count) return;
        if (cellCp(row[x]) == WIDE_CONT) {
            if (x > 0) row[x - 1] &= ~CP_MASK;
            row[x] &= ~CP_MASK;
        }
        int move = avail - count;
        boolean rightSplit = (x + move < cols) && (cellCp(row[x + move]) == WIDE_CONT);
        System.arraycopy(row, x, row, x + count, move);
        if (rightSplit) {
            row[cols - 1] = blankCell();
        }
        activeFlags[cursorY] = 0;
    }

    private void cleanWideOverlap(long[] row, int x) {
        cleanWideLeftIfCont(row, x);
        if (x + 1 < cols && cellCp(row[x + 1]) == WIDE_CONT) {
            row[x + 1] &= ~CP_MASK;
        }
    }

    private static void cleanWideLeftIfCont(long[] row, int x) {
        if (x > 0 && cellCp(row[x]) == WIDE_CONT) {
            row[x - 1] &= ~CP_MASK;
        }
    }

    private void clearCharTracking() {
        lastCharRow = -1;
        lastCharCol = -1;
        afterZwj = false;
        afterRegionalIndicator = false;
    }

    // -------------------------------------------------------------------------
    // OSC Handling (0, 2 Title; 52 Write-Only Clipboard; 4, 10, 11, 12 Colors)
    // -------------------------------------------------------------------------

    private void appendOscChar(char c) {
        if (oscOverflow) return;
        if (oscLen >= MAX_OSC_LEN) {
            oscOverflow = true;
            return;
        }
        if (oscLen >= oscBuf.length) {
            int nextCap = Math.min(MAX_OSC_LEN, oscBuf.length * 2);
            oscBuf = Arrays.copyOf(oscBuf, nextCap);
        }
        oscBuf[oscLen++] = c;
    }

    private void appendOscCodePoint(int cp) {
        if (cp <= 0xFFFF) {
            appendOscChar((char) cp);
        } else if (cp <= 0x10FFFF) {
            appendOscChar(Character.highSurrogate(cp));
            appendOscChar(Character.lowSurrogate(cp));
        }
    }

    private void dispatchOsc(boolean belTerminated) {
        int len = oscLen;
        boolean overflow = oscOverflow;
        oscLen = 0;
        oscOverflow = false;
        if (overflow || len == 0) return;

        // Parse leading numeric command before ';'
        int sep = -1;
        int cmd = 0;
        boolean hasDigits = false;
        for (int i = 0; i < len; i++) {
            char c = oscBuf[i];
            if (c == ';') {
                sep = i;
                break;
            }
            if (c >= '0' && c <= '9') {
                hasDigits = true;
                cmd = Math.min(100000, cmd * 10 + (c - '0'));
            } else {
                return;
            }
        }
        if (!hasDigits) return;

        int payloadStart = (sep >= 0) ? sep + 1 : len;
        String term = belTerminated ? "\007" : "\033\\";

        switch (cmd) {
            case 0: // Icon name and window title
            case 2: // Window title
                if (sep >= 0) {
                    currentTitle = new String(oscBuf, payloadStart, len - payloadStart);
                    if (out != null) out.title(currentTitle);
                }
                break;
            case 4: // Palette color set/query
                if (sep >= 0) handleOsc4(payloadStart, len, term);
                break;
            case 10: // Dynamic foreground (chains to 11, 12)
            case 11: // Dynamic background (chains to 12)
            case 12: // Dynamic cursor color
                if (sep >= 0) handleOscDynamicColor(cmd, payloadStart, len, term);
                break;
            case 52: // Clipboard (WRITE ONLY)
                if (sep >= 0) handleOsc52(payloadStart, len);
                break;
            case 104: // Reset palette color(s)
                handleOsc104(sep >= 0 ? payloadStart : len, len);
                break;
            case 110:
                fgRgb = DEFAULT_FG_RGB;
                break;
            case 111:
                bgRgb = DEFAULT_BG_RGB;
                break;
            case 112:
                cursorRgb = DEFAULT_CURSOR_RGB;
                break;
            default:
                // Unknown OSC (e.g. OSC 7, 8, 9, 133, 777): swallow safely
                break;
        }
    }

    private void handleOsc4(int start, int end, String term) {
        int pos = start;
        while (pos < end) {
            int s1 = indexOfChar(oscBuf, ';', pos, end);
            if (s1 < 0) break;
            int idx = parseNonNegInt(oscBuf, pos, s1);
            int s2 = indexOfChar(oscBuf, ';', s1 + 1, end);
            int specEnd = (s2 < 0) ? end : s2;
            if (idx >= 0 && idx < 256) {
                int specStart = s1 + 1;
                if (specEnd - specStart == 1 && oscBuf[specStart] == '?') {
                    sendColorReply(4, idx, palette[idx], term);
                } else {
                    int rgb = parseColorSpec(oscBuf, specStart, specEnd);
                    if (rgb >= 0) palette[idx] = rgb;
                }
            }
            if (s2 < 0) break;
            pos = s2 + 1;
        }
    }

    private void handleOsc104(int start, int end) {
        if (start >= end) {
            resetPalette();
            return;
        }
        int pos = start;
        while (pos < end) {
            int sep = indexOfChar(oscBuf, ';', pos, end);
            int segEnd = (sep < 0) ? end : sep;
            int idx = parseNonNegInt(oscBuf, pos, segEnd);
            if (idx >= 0 && idx < 256) {
                palette[idx] = defaultPaletteRgb(idx);
            }
            if (sep < 0) break;
            pos = sep + 1;
        }
    }

    private void handleOscDynamicColor(int startCmd, int start, int end, String term) {
        int cmd = startCmd;
        int pos = start;
        while (pos <= end && cmd <= 12) {
            int sep = indexOfChar(oscBuf, ';', pos, end);
            int segEnd = (sep < 0) ? end : sep;
            if (segEnd - pos == 1 && oscBuf[pos] == '?') {
                int rgb = (cmd == 10) ? fgRgb : (cmd == 11 ? bgRgb : cursorRgb);
                sendColorReply(cmd, -1, rgb, term);
            } else if (segEnd > pos) {
                int rgb = parseColorSpec(oscBuf, pos, segEnd);
                if (rgb >= 0) {
                    if (cmd == 10) fgRgb = rgb;
                    else if (cmd == 11) bgRgb = rgb;
                    else cursorRgb = rgb;
                }
            }
            if (sep < 0) break;
            pos = sep + 1;
            cmd++;
        }
    }

    private void sendColorReply(int cmd, int paletteIdx, int rgb, String term) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        int r16 = (r << 8) | r;
        int g16 = (g << 8) | g;
        int b16 = (b << 8) | b;
        StringBuilder sb = new StringBuilder(36);
        sb.append("\033]").append(cmd).append(';');
        if (paletteIdx >= 0) sb.append(paletteIdx).append(';');
        sb.append("rgb:");
        appendHex4(sb, r16);
        sb.append('/');
        appendHex4(sb, g16);
        sb.append('/');
        appendHex4(sb, b16);
        sb.append(term);
        sendAscii(sb.toString());
    }

    private static void appendHex4(StringBuilder sb, int v) {
        for (int shift = 12; shift >= 0; shift -= 4) {
            int d = (v >>> shift) & 0xF;
            sb.append((char) (d < 10 ? ('0' + d) : ('a' + d - 10)));
        }
    }

    private void handleOsc52(int start, int end) {
        // Format: <selection>;<base64-data>
        int sep = indexOfChar(oscBuf, ';', start, end);
        if (sep < 0) return;
        int dataStart = sep + 1;
        int dataLen = end - dataStart;

        // Write-only: ignore clipboard read query ("?")
        if (dataLen == 1 && oscBuf[dataStart] == '?') return;
        if (out == null) return;
        if (dataLen == 0) {
            out.clipboard("");
            return;
        }

        byte[] decoded = decodeBase64(oscBuf, dataStart, end);
        if (decoded != null) {
            out.clipboard(new String(decoded, StandardCharsets.UTF_8));
        }
    }

    private static byte[] decodeBase64(char[] buf, int start, int end) {
        int maxOut = ((end - start) * 3) / 4 + 3;
        byte[] out = new byte[maxOut];
        int outLen = 0;
        int acc = 0;
        int bits = 0;
        for (int i = start; i < end; i++) {
            char c = buf[i];
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') continue;
            if (c == '=') break;
            int val;
            if (c >= 'A' && c <= 'Z') val = c - 'A';
            else if (c >= 'a' && c <= 'z') val = c - 'a' + 26;
            else if (c >= '0' && c <= '9') val = c - '0' + 52;
            else if (c == '+' || c == '-') val = 62;
            else if (c == '/' || c == '_') val = 63;
            else return null;

            acc = (acc << 6) | val;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[outLen++] = (byte) ((acc >>> bits) & 0xFF);
            }
        }
        return Arrays.copyOf(out, outLen);
    }

    private static int parseColorSpec(char[] buf, int start, int end) {
        int len = end - start;
        if (len <= 0) return -1;
        if (len > 4 && (buf[start] == 'r' || buf[start] == 'R')
                && (buf[start + 1] == 'g' || buf[start + 1] == 'G')
                && (buf[start + 2] == 'b' || buf[start + 2] == 'B')
                && buf[start + 3] == ':') {
            int p = start + 4;
            int s1 = indexOfChar(buf, '/', p, end);
            if (s1 < 0) return -1;
            int s2 = indexOfChar(buf, '/', s1 + 1, end);
            if (s2 < 0) return -1;
            int r = parseHexComponent(buf, p, s1);
            int g = parseHexComponent(buf, s1 + 1, s2);
            int b = parseHexComponent(buf, s2 + 1, end);
            if (r < 0 || g < 0 || b < 0) return -1;
            return (r << 16) | (g << 8) | b;
        }
        if (buf[start] == '#') {
            int hexLen = len - 1;
            if (hexLen == 3 || hexLen == 6 || hexLen == 9 || hexLen == 12) {
                int w = hexLen / 3;
                int r = parseHexComponent(buf, start + 1, start + 1 + w);
                int g = parseHexComponent(buf, start + 1 + w, start + 1 + 2 * w);
                int b = parseHexComponent(buf, start + 1 + 2 * w, end);
                if (r < 0 || g < 0 || b < 0) return -1;
                return (r << 16) | (g << 8) | b;
            }
        }
        return -1;
    }

    private static int parseHexComponent(char[] buf, int start, int end) {
        int n = end - start;
        if (n < 1 || n > 4) return -1;
        int v = 0;
        for (int i = start; i < end; i++) {
            int d = hexDigit(buf[i]);
            if (d < 0) return -1;
            v = (v << 4) | d;
        }
        if (n == 1) return (v << 4) | v;
        if (n == 2) return v;
        if (n == 3) return v >>> 4;
        return v >>> 8;
    }

    private static int hexDigit(char c) {
        if (c >= '0' && c <= '9') return c - '0';
        if (c >= 'a' && c <= 'f') return c - 'a' + 10;
        if (c >= 'A' && c <= 'F') return c - 'A' + 10;
        return -1;
    }

    // -------------------------------------------------------------------------
    // Window Ops & Replies
    // -------------------------------------------------------------------------

    private void handleWindowOps() {
        int op = param0(0);
        if (op == 18) {
            // Report text area size in characters
            sendAscii("\033[8;" + rows + ";" + cols + "t");
        } else if (op == 22) {
            if (param0(1) != 1 && titleDepth < titleStack.length) {
                titleStack[titleDepth++] = currentTitle;
            }
        } else if (op == 23) {
            if (param0(1) != 1 && titleDepth > 0) {
                currentTitle = titleStack[--titleDepth];
                if (out != null) out.title(currentTitle);
            }
        }
    }

    private void reportCursorPosition(boolean decPrivate) {
        int r = (originMode ? (cursorY - scrollTop) : cursorY) + 1;
        int c = cursorX + 1;
        if (decPrivate) {
            sendAscii("\033[?" + r + ";" + c + "R");
        } else {
            sendAscii("\033[" + r + ";" + c + "R");
        }
    }

    private void sendAscii(String s) {
        if (out == null) return;
        byte[] bytes = new byte[s.length()];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) s.charAt(i);
        }
        out.send(bytes);
    }

    // -------------------------------------------------------------------------
    // Tab Stops & Palette Initialization
    // -------------------------------------------------------------------------

    private void resetTabStops() {
        for (int c = 0; c < cols; c++) {
            tabStops[c] = (c > 0 && (c & 7) == 0);
        }
    }

    private int nextTabStop(int col) {
        for (int c = col + 1; c < cols; c++) {
            if (tabStops[c]) return c;
        }
        return cols - 1;
    }

    private int prevTabStop(int col) {
        for (int c = col - 1; c >= 0; c--) {
            if (tabStops[c]) return c;
        }
        return 0;
    }

    private void resetPalette() {
        for (int i = 0; i < 256; i++) {
            palette[i] = defaultPaletteRgb(i);
        }
    }

    private static int defaultPaletteRgb(int idx) {
        if (idx < 16) return DEFAULT_ANSI_16[idx];
        if (idx < 232) {
            int n = idx - 16;
            int r = CUBE_LEVELS[n / 36];
            int g = CUBE_LEVELS[(n / 6) % 6];
            int b = CUBE_LEVELS[n % 6];
            return (r << 16) | (g << 8) | b;
        }
        int v = 8 + 10 * (idx - 232);
        return (v << 16) | (v << 8) | v;
    }

    // -------------------------------------------------------------------------
    // Unicode Width & Combining Helpers (Zero Allocation)
    // -------------------------------------------------------------------------

    private static int charWidth(int cp) {
        if (cp >= 0x20 && cp < 0x7F) return 1;
        if (cp < 0x20 || (cp >= 0x7F && cp < 0xA0)) return 0;

        // Hangul Jamo medial vowels & trailing consonants are zero-width
        if ((cp >= 0x1160 && cp <= 0x11FF) || (cp >= 0xD7B0 && cp <= 0xD7FF)) {
            return 0;
        }

        int type = Character.getType(cp);
        if (type == Character.NON_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || type == Character.FORMAT) {
            return 0;
        }

        if (cp < 0x1100) return 1;
        return isWide(cp) ? 2 : 1;
    }

    private static boolean isWide(int cp) {
        int lo = 0;
        int hi = (WIDE_RANGES.length >>> 1) - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            int start = WIDE_RANGES[mid << 1];
            int end = WIDE_RANGES[(mid << 1) + 1];
            if (cp < start) {
                hi = mid - 1;
            } else if (cp > end) {
                lo = mid + 1;
            } else {
                return true;
            }
        }
        return false;
    }

    private static boolean isEmojiBase(int cp) {
        return (cp >= 0x1F300 && cp <= 0x1FAFF)
                || (cp >= 0x2600 && cp <= 0x27BF);
    }

    private static int composeLatin(int base, int comb) {
        switch (comb) {
            case 0x0300: // Grave
                switch (base) {
                    case 'A': return 0x00C0; case 'E': return 0x00C8; case 'I': return 0x00CC;
                    case 'O': return 0x00D2; case 'U': return 0x00D9;
                    case 'a': return 0x00E0; case 'e': return 0x00E8; case 'i': return 0x00EC;
                    case 'o': return 0x00F2; case 'u': return 0x00F9;
                    default: return 0;
                }
            case 0x0301: // Acute
                switch (base) {
                    case 'A': return 0x00C1; case 'E': return 0x00C9; case 'I': return 0x00CD;
                    case 'O': return 0x00D3; case 'U': return 0x00DA; case 'Y': return 0x00DD;
                    case 'C': return 0x0106; case 'N': return 0x0143; case 'S': return 0x015A; case 'Z': return 0x0179;
                    case 'a': return 0x00E1; case 'e': return 0x00E9; case 'i': return 0x00ED;
                    case 'o': return 0x00F3; case 'u': return 0x00FA; case 'y': return 0x00FD;
                    case 'c': return 0x0107; case 'n': return 0x0144; case 's': return 0x015B; case 'z': return 0x017A;
                    default: return 0;
                }
            case 0x0302: // Circumflex
                switch (base) {
                    case 'A': return 0x00C2; case 'E': return 0x00CA; case 'I': return 0x00CE;
                    case 'O': return 0x00D4; case 'U': return 0x00DB;
                    case 'a': return 0x00E2; case 'e': return 0x00EA; case 'i': return 0x00EE;
                    case 'o': return 0x00F4; case 'u': return 0x00FB;
                    default: return 0;
                }
            case 0x0303: // Tilde
                switch (base) {
                    case 'A': return 0x00C3; case 'N': return 0x00D1; case 'O': return 0x00D5;
                    case 'a': return 0x00E3; case 'n': return 0x00F1; case 'o': return 0x00F5;
                    default: return 0;
                }
            case 0x0308: // Diaeresis
                switch (base) {
                    case 'A': return 0x00C4; case 'E': return 0x00CB; case 'I': return 0x00CF;
                    case 'O': return 0x00D6; case 'U': return 0x00DC; case 'Y': return 0x0178;
                    case 'a': return 0x00E4; case 'e': return 0x00EB; case 'i': return 0x00EF;
                    case 'o': return 0x00F6; case 'u': return 0x00FC; case 'y': return 0x00FF;
                    default: return 0;
                }
            case 0x030A: // Ring above
                if (base == 'A') return 0x00C5;
                if (base == 'a') return 0x00E5;
                return 0;
            case 0x030C: // Caron
                switch (base) {
                    case 'C': return 0x010C; case 'S': return 0x0160; case 'Z': return 0x017D;
                    case 'c': return 0x010D; case 's': return 0x0161; case 'z': return 0x017E;
                    default: return 0;
                }
            case 0x0327: // Cedilla
                if (base == 'C') return 0x00C7;
                if (base == 'c') return 0x00E7;
                return 0;
            default:
                return 0;
        }
    }

    // -------------------------------------------------------------------------
    // Cell Packing & Utility Helpers
    // -------------------------------------------------------------------------

    private long blankCell() {
        return (curBg == 0) ? 0L : ((curBg & 0x1FFFFL) << 46);
    }

    private static long packCell(int cp, int flags, int fg, int bg) {
        return (cp & CP_MASK)
                | ((flags & 0xFFL) << 21)
                | ((fg & 0x1FFFFL) << 29)
                | ((bg & 0x1FFFFL) << 46);
    }

    private static int cellCp(long cell) {
        return (int) (cell & CP_MASK);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int indexOfChar(char[] buf, char ch, int start, int end) {
        for (int i = start; i < end; i++) {
            if (buf[i] == ch) return i;
        }
        return -1;
    }

    private static int parseNonNegInt(char[] buf, int start, int end) {
        if (start >= end) return -1;
        int v = 0;
        for (int i = start; i < end; i++) {
            char c = buf[i];
            if (c < '0' || c > '9') return -1;
            v = v * 10 + (c - '0');
            if (v > 100000) return -1;
        }
        return v;
    }
}
