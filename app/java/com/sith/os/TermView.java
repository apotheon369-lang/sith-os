package com.sith.os;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewParent;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.OverScroller;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Terminal canvas: draws a TermEmulator with crisp box shapes, smooth scrollback, selection and full IME support. */
final class TermView extends View {
    interface Keys {
        void send(byte[] b);
        void grid(int cols, int rows);
    }

    private static final int FLAG_BOLD = 1;
    private static final int FLAG_DIM = 2;
    private static final int FLAG_ITALIC = 4;
    private static final int FLAG_UNDERLINE = 8;
    private static final int FLAG_INVERSE = 16;
    private static final int FLAG_STRIKE = 32;
    private static final int FLAG_HIDDEN = 128;
    private static final int STYLE_MASK = FLAG_BOLD | FLAG_DIM | FLAG_ITALIC | FLAG_UNDERLINE | FLAG_STRIKE;

    private static final int WIDE_CONTINUATION = 0x1FFFFF;
    private static final float MIN_SP = 7f;
    private static final float MAX_SP = 28f;
    private static final String COPY_LABEL = "Copy";

    private static final int[] PALETTE = buildPalette();

    private static final int DASH_H = 0x100;
    private static final int DASH_V = 0x200;
    private static final int ARC = 0x300;
    private static final int DIAG = 0x400;
    private static final int HEAVY = 0x10;
    private static final int[] BOX_TABLE = buildBoxTable();
    private static final int[] QUAD_MASKS = {4, 8, 1, 13, 9, 7, 11, 2, 6, 14};

    private TermEmulator emu;
    private Keys keys;

    private final Paint bgPaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint boxPaint = new Paint();
    private final Paint boxArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cursorPaint = new Paint();
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handleRimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint copyTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics fm = new Paint.FontMetrics();

    private final RectF tmpRect = new RectF();
    private final RectF copyBtnRect = new RectF();
    private final Path tmpPath = new Path();
    private final GradientDrawable copyPillBg;
    private final GradientDrawable copyPillPressedBg;
    private final Glyph copyGlyph;
    private final float copyLabelW;
    private final float copyTextOffsetY;

    private Typeface tfRegular, tfBold, tfItalic, tfBoldItalic;
    private float textSizeSp = 13f;
    private float cellW = 12f;
    private float cellH = 24f;
    private float baseline = 18f;
    private int lastGridCols = -1;
    private int lastGridRows = -1;

    private int drawnVersion = Integer.MIN_VALUE;
    private int queuedVersion = Integer.MIN_VALUE;
    private int lastHistory = 0;
    private boolean lastAltScreen = false;
    private boolean uiDirty = true;

    private float scrollPx = 0f;
    private float wheelAccumPx = 0f;
    private final OverScroller scroller;
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaler;
    private boolean scaling = false;
    private boolean pinchedThisGesture = false;

    private boolean selecting = false;
    private int selStartRow, selStartCol;
    private int selEndRow, selEndCol;
    private int activeHandle = 0; // 0 = none, 1 = start, 2 = end
    private float handleGrabDx, handleGrabDy;
    private boolean pressingCopy = false;
    private float startHandleCx, startHandleCy;
    private float endHandleCx, endHandleCy;
    private boolean startHandleVisible = false;
    private boolean endHandleVisible = false;
    private boolean copyBtnVisible = false;

    private boolean modCtrl = false;
    private boolean modAlt = false;
    private int deadAccent = 0;

    private char[] runBuf = new char[256];
    private final char[] singleChar = new char[2];
    private int appliedFg = 0;
    private int appliedFlags = -1;

    private TermInputConnection activeIc;
    private final Runnable showImeRunnable = new Runnable() {
        @Override public void run() {
            requestFocus();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(TermView.this, InputMethodManager.SHOW_IMPLICIT);
        }
    };

    TermView(Context c) {
        super(c);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setContentDescription("Terminal");

        Typeface base = T.mono() != null ? T.mono() : Typeface.MONOSPACE;
        tfRegular = base;
        tfBold = Typeface.create(base, Typeface.BOLD);
        tfItalic = Typeface.create(base, Typeface.ITALIC);
        tfBoldItalic = Typeface.create(base, Typeface.BOLD_ITALIC);

        bgPaint.setStyle(Paint.Style.FILL);
        boxPaint.setStyle(Paint.Style.FILL);
        boxArcPaint.setStyle(Paint.Style.STROKE);
        boxArcPaint.setStrokeCap(Paint.Cap.BUTT);
        boxArcPaint.setStrokeJoin(Paint.Join.ROUND);

        handlePaint.setStyle(Paint.Style.FILL);
        handlePaint.setColor(T.CRIMSON);
        handleRimPaint.setStyle(Paint.Style.STROKE);
        handleRimPaint.setStrokeWidth(Math.max(1.5f, T.dp(1.5f)));
        handleRimPaint.setColor(T.EMBER);

        barPaint.setStyle(Paint.Style.FILL);
        barPaint.setColor(T.alpha(T.CRIMSON, 0.6f));

        copyTextPaint.setTypeface(T.body() != null ? T.body() : Typeface.SANS_SERIF);
        copyTextPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, getResources().getDisplayMetrics()));
        copyTextPaint.setColor(T.INK);
        copyLabelW = copyTextPaint.measureText(COPY_LABEL);
        copyTextPaint.getFontMetrics(fm);
        copyTextOffsetY = -(fm.descent + fm.ascent) * 0.5f;

        copyPillBg = T.hot(22f);
        copyPillPressedBg = T.round(T.BLOOD, 22f, T.CRIMSON);
        copyGlyph = new Glyph("copy", T.INK);

        scroller = new OverScroller(c);
        gestures = new GestureDetector(c, new GestureListener());
        gestures.setIsLongpressEnabled(true);
        scaler = new ScaleGestureDetector(c, new ScaleListener());

        updateMetrics();
    }

    void attach(TermEmulator e, Keys k) {
        this.emu = e;
        this.keys = k;
        scroller.forceFinished(true);
        scrollPx = 0f;
        wheelAccumPx = 0f;
        lastHistory = (e != null) ? Math.max(0, e.history()) : 0;
        lastAltScreen = (e != null && e.altScreen());
        drawnVersion = Integer.MIN_VALUE;
        queuedVersion = Integer.MIN_VALUE;
        lastGridCols = -1;
        lastGridRows = -1;
        clearSelection(false);
        clearInputState();
        uiDirty = true;
        notifyGrid();
        invalidate();
    }

    void refresh() {
        if (emu == null) return;
        int v = emu.version();
        if (v == drawnVersion && !uiDirty) return;
        if (v == queuedVersion && !uiDirty) return;
        queuedVersion = v;
        syncHistory();
        invalidate();
    }

    void textSize(float sp) {
        if (Float.isNaN(sp) || Float.isInfinite(sp)) return;
        float clamped = Math.max(MIN_SP, Math.min(MAX_SP, sp));
        if (Math.abs(clamped - textSizeSp) < 0.05f) return;
        float scrollRows = cellH > 0f ? (scrollPx / cellH) : 0f;
        textSizeSp = clamped;
        updateMetrics();
        scrollPx = scrollRows * cellH;
        clampScroll();
        notifyGrid();
        uiDirty = true;
        invalidate();
    }

    void setModifiers(boolean ctrl, boolean alt) {
        this.modCtrl = ctrl;
        this.modAlt = alt;
        if ((ctrl || alt) && activeIc != null && activeIc.hasComposing()) {
            activeIc.clearState();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.restartInput(this);
        }
    }

    void showKeyboard() {
        requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && hasWindowFocus()) {
            imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
        } else {
            removeCallbacks(showImeRunnable);
            post(showImeRunnable);
        }
    }

    void key(String name, boolean ctrl, boolean alt) {
        if (name == null) return;
        boolean c = ctrl || modCtrl;
        boolean a = alt || modAlt;
        modCtrl = false;
        modAlt = false;
        deadAccent = 0;
        clearInputState();

        String k = name.toLowerCase(Locale.US);
        String seq = null;
        int mod = 1 + (a ? 2 : 0) + (c ? 4 : 0);
        boolean app = (emu != null && emu.appCursor());

        switch (k) {
            case "esc":
                seq = a ? "\u001b\u001b" : "\u001b";
                break;
            case "tab":
                seq = a ? "\u001b\t" : "\t";
                break;
            case "enter":
                seq = a ? "\u001b\r" : "\r";
                break;
            case "backspace":
                if (c) seq = a ? "\u001b\b" : "\b";
                else seq = a ? "\u001b\u007f" : "\u007f";
                break;
            case "del":
                seq = mod > 1 ? "\u001b[3;" + mod + "~" : "\u001b[3~";
                break;
            case "up":
                seq = cursorSeq('A', mod, app);
                break;
            case "down":
                seq = cursorSeq('B', mod, app);
                break;
            case "right":
                seq = cursorSeq('C', mod, app);
                break;
            case "left":
                seq = cursorSeq('D', mod, app);
                break;
            case "home":
                seq = cursorSeq('H', mod, app);
                break;
            case "end":
                seq = cursorSeq('F', mod, app);
                break;
            case "pgup":
                seq = mod > 1 ? "\u001b[5;" + mod + "~" : "\u001b[5~";
                break;
            case "pgdn":
                seq = mod > 1 ? "\u001b[6;" + mod + "~" : "\u001b[6~";
                break;
            default:
                break;
        }
        if (seq != null) {
            sendString(seq);
            resetScrollOnInput();
        }
    }

    void paste() {
        if (keys == null) return;
        String text = readClipboard();
        if (text == null || text.isEmpty()) return;
        clearInputState();
        String normalized = text.replace("\r\n", "\r").replace('\n', '\r');
        if (emu != null && emu.bracketedPaste()) {
            normalized = normalized.replace("\u001b[201~", "");
            sendString("\u001b[200~" + normalized + "\u001b[201~");
        } else {
            sendString(normalized);
        }
        resetScrollOnInput();
    }

    void copyScreen() {
        if (emu == null) return;
        int rows = emu.rows();
        int cols = emu.cols();
        if (rows <= 0 || cols <= 0) return;
        String text = extractText(0, 0, rows - 1, cols - 1, true);
        if (!text.isEmpty()) writeClipboard(text);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        notifyGrid();
        clampScroll();
        uiDirty = true;
        invalidate();
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        uiDirty = true;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(showImeRunnable);
        scroller.forceFinished(true);
        activeHandle = 0;
        pressingCopy = false;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onCheckIsTextEditor() {
        return true;
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI
                | EditorInfo.IME_ACTION_NONE;
        outAttrs.initialSelStart = 0;
        outAttrs.initialSelEnd = 0;
        activeIc = new TermInputConnection();
        return activeIc;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (handleKeyDown(keyCode, event)) return true;
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isHandledKeyEvent(keyCode, event)) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean onKeyMultiple(int keyCode, int repeatCount, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN && event != null) {
            String chars = event.getCharacters();
            if (chars != null && !chars.isEmpty()) {
                sendPlainText(chars);
                resetScrollOnInput();
                return true;
            }
        }
        return super.onKeyMultiple(keyCode, repeatCount, event);
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            float next = scroller.getCurrY();
            float max = maxScrollPx();
            if (next < 0f) next = 0f;
            if (next > max) next = max;
            if (Math.abs(next - scrollPx) > 0.01f) {
                scrollPx = next;
                uiDirty = true;
            }
            if (!scroller.isFinished()) {
                postInvalidateOnAnimation();
            } else {
                invalidate();
            }
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        float x = e.getX();
        float y = e.getY();

        if (action == MotionEvent.ACTION_DOWN) {
            scroller.forceFinished(true);
            wheelAccumPx = 0f;
            pinchedThisGesture = false;

            if (selecting) {
                if (copyBtnVisible && hitCopyButton(x, y)) {
                    pressingCopy = true;
                    uiDirty = true;
                    invalidate();
                    return true;
                }
                int hit = hitSelectionHandle(x, y);
                if (hit != 0) {
                    activeHandle = hit;
                    if (hit == 1) {
                        handleGrabDx = x - startHandleCx;
                        handleGrabDy = y - startHandleCy;
                    } else {
                        handleGrabDx = x - endHandleCx;
                        handleGrabDy = y - endHandleCy;
                    }
                    disallowParentIntercept(true);
                    uiDirty = true;
                    invalidate();
                    return true;
                }
            }
        }

        if (pressingCopy) {
            if (action == MotionEvent.ACTION_MOVE) {
                return true;
            }
            boolean inside = (action == MotionEvent.ACTION_UP) && hitCopyButton(x, y);
            pressingCopy = false;
            if (inside) {
                T.tick(this);
                copySelection();
                clearSelection(true);
            } else {
                uiDirty = true;
                invalidate();
            }
            return true;
        }

        if (activeHandle != 0) {
            if (action == MotionEvent.ACTION_MOVE) {
                updateDraggedHandle(x, y);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                activeHandle = 0;
                disallowParentIntercept(false);
                uiDirty = true;
                invalidate();
                return true;
            }
        }

        if (action == MotionEvent.ACTION_POINTER_DOWN || e.getPointerCount() > 1) {
            pinchedThisGesture = true;
        }

        scaler.onTouchEvent(e);
        if (scaling || pinchedThisGesture) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                scaling = false;
                pinchedThisGesture = false;
                disallowParentIntercept(false);
            }
            return true;
        }

        gestures.onTouchEvent(e);

        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            disallowParentIntercept(false);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawColor(T.VOID);
        if (emu == null) return;

        int cols = emu.cols();
        int rows = emu.rows();
        if (cols <= 0 || rows <= 0) return;

        syncHistory();
        int hist = lastHistory;

        int padL = getPaddingLeft();
        int padT = getPaddingTop();
        int padR = getPaddingRight();
        int padB = getPaddingBottom();
        int viewW = getWidth();
        int viewH = getHeight();
        int clipR = viewW - padR;
        int clipB = viewH - padB;

        int nStartRow = 0, nStartCol = 0, nEndRow = -1, nEndCol = -1;
        if (selecting) {
            if (selStartRow < selEndRow || (selStartRow == selEndRow && selStartCol <= selEndCol)) {
                nStartRow = selStartRow; nStartCol = selStartCol;
                nEndRow = selEndRow; nEndCol = selEndCol;
            } else {
                nStartRow = selEndRow; nStartCol = selEndCol;
                nEndRow = selStartRow; nEndCol = selStartCol;
            }
        }

        int firstRow = Math.max(-hist, (int) Math.floor((0f - scrollPx) / cellH));
        int lastRow = Math.min(rows - 1, (int) Math.floor((clipB - padT - scrollPx) / cellH));

        canvas.save();
        canvas.clipRect(padL, padT, clipR, clipB);

        appliedFg = 0;
        appliedFlags = -1;

        for (int r = firstRow; r <= lastRow; r++) {
            long[] line = emu.line(r);
            if (line == null) continue;
            int len = Math.min(cols, line.length);
            if (len <= 0) continue;

            float rowTop = padT + r * cellH + scrollPx;
            float rowBottom = rowTop + cellH;
            if (rowBottom <= padT || rowTop >= clipB) continue;

            boolean rowHasSel = selecting && r >= nStartRow && r <= nEndRow;
            int rowSelA = rowHasSel ? (r == nStartRow ? nStartCol : 0) : -1;
            int rowSelB = rowHasSel ? (r == nEndRow ? nEndCol : cols - 1) : -1;

            // Pass 1: merged background runs
            int bgRunStart = -1;
            int bgRunColor = T.VOID;
            for (int c = 0; c < len; c++) {
                boolean sel = rowHasSel && c >= rowSelA && c <= rowSelB;
                int bg = sel ? T.BLOOD : resolveBg(line[c]);
                if (bg != bgRunColor) {
                    if (bgRunStart >= 0 && bgRunColor != T.VOID) {
                        bgPaint.setColor(bgRunColor);
                        canvas.drawRect(cellEdge(padL, bgRunStart), rowTop, cellEdge(padL, c), rowBottom, bgPaint);
                    }
                    bgRunStart = c;
                    bgRunColor = bg;
                }
            }
            if (bgRunStart >= 0 && bgRunColor != T.VOID) {
                bgPaint.setColor(bgRunColor);
                canvas.drawRect(cellEdge(padL, bgRunStart), rowTop, cellEdge(padL, len), rowBottom, bgPaint);
            }

            // Pass 2: merged style text runs and geometric box/block/braille shapes
            int runStart = 0;
            int runLen = 0;
            int runNonSpaceLen = 0;
            int runFg = 0;
            int runFlags = 0;
            float baseLineY = rowTop + baseline;

            for (int c = 0; c < len; c++) {
                long cell = line[c];
                int cp = (int) (cell & 0x1FFFFFL);
                if (cp == WIDE_CONTINUATION) {
                    if (runLen > 0) {
                        flushRun(canvas, padL, runStart, runLen, runNonSpaceLen, rowTop, baseLineY, runFg, runFlags);
                        runLen = 0;
                        runNonSpaceLen = 0;
                    }
                    continue;
                }
                if (cp > 0 && (cp < 0x20 || cp == 0x7F)) cp = 0;

                boolean sel = rowHasSel && c >= rowSelA && c <= rowSelB;
                int flags = (int) ((cell >>> 21) & 0xFFL);
                int fg = sel ? T.INK : resolveFg(cell, flags);
                int styleFlags = flags & STYLE_MASK;
                boolean hidden = (flags & FLAG_HIDDEN) != 0;

                if (!hidden && isShapeChar(cp)) {
                    if (runLen > 0) {
                        flushRun(canvas, padL, runStart, runLen, runNonSpaceLen, rowTop, baseLineY, runFg, runFlags);
                        runLen = 0;
                        runNonSpaceLen = 0;
                    }
                    float x0 = cellEdge(padL, c);
                    float x1 = cellEdge(padL, c + 1);
                    drawShapeChar(canvas, cp, x0, rowTop, x1, rowBottom, applyDim(fg, styleFlags));
                    drawDecorations(canvas, x0, x1, rowTop, baseLineY, applyDim(fg, styleFlags), styleFlags);
                    continue;
                }

                boolean ascii = (cp == 0 || (cp >= 0x20 && cp <= 0x7E));
                if (ascii) {
                    boolean blank = (cp == 0 || cp == ' ' || hidden);
                    boolean hasDeco = (styleFlags & (FLAG_UNDERLINE | FLAG_STRIKE)) != 0;
                    if (runLen == 0 && blank && !hasDeco) {
                        continue;
                    }
                    if (runLen > 0 && (fg != runFg || styleFlags != runFlags || runLen >= runBuf.length)) {
                        flushRun(canvas, padL, runStart, runLen, runNonSpaceLen, rowTop, baseLineY, runFg, runFlags);
                        runLen = 0;
                        runNonSpaceLen = 0;
                        if (blank && !hasDeco) continue;
                    }
                    if (runLen == 0) {
                        runStart = c;
                        runFg = fg;
                        runFlags = styleFlags;
                    }
                    runBuf[runLen++] = blank ? ' ' : (char) cp;
                    if (!blank) runNonSpaceLen = runLen;
                } else {
                    if (runLen > 0) {
                        flushRun(canvas, padL, runStart, runLen, runNonSpaceLen, rowTop, baseLineY, runFg, runFlags);
                        runLen = 0;
                        runNonSpaceLen = 0;
                    }
                    boolean wide = (c + 1 < len && (int) (line[c + 1] & 0x1FFFFFL) == WIDE_CONTINUATION);
                    if (!hidden && Character.isValidCodePoint(cp)) {
                        applyTextStyle(fg, styleFlags);
                        int count = Character.toChars(cp, singleChar, 0);
                        canvas.drawText(singleChar, 0, count, padL + c * cellW, baseLineY, textPaint);
                    }
                    drawDecorations(canvas, cellEdge(padL, c), cellEdge(padL, c + (wide ? 2 : 1)),
                            rowTop, baseLineY, applyDim(fg, styleFlags), styleFlags);
                    if (wide) c++;
                }
            }
            if (runLen > 0) {
                flushRun(canvas, padL, runStart, runLen, runNonSpaceLen, rowTop, baseLineY, runFg, runFlags);
            }
        }

        // Pass 3: cursor block
        if (emu.cursorVisible()) {
            int cx = emu.cursorX();
            int cy = emu.cursorY();
            if (cx >= 0 && cx < cols && cy >= 0 && cy < rows) {
                float cTop = padT + cy * cellH + scrollPx;
                float cBot = cTop + cellH;
                if (cBot > padT && cTop < clipB) {
                    long[] cLine = emu.line(cy);
                    boolean wide = (cLine != null && cx + 1 < cLine.length && cx + 1 < cols
                            && (int) (cLine[cx + 1] & 0x1FFFFFL) == WIDE_CONTINUATION);
                    float x0 = cellEdge(padL, cx);
                    float x1 = cellEdge(padL, cx + (wide ? 2 : 1));
                    boolean focused = isFocused();
                    if (focused) {
                        cursorPaint.setStyle(Paint.Style.FILL);
                        cursorPaint.setColor(T.CRIMSON);
                        canvas.drawRect(x0, cTop, x1, cBot, cursorPaint);
                        if (cLine != null && cx < cLine.length) {
                            long cell = cLine[cx];
                            int cp = (int) (cell & 0x1FFFFFL);
                            int flags = (int) ((cell >>> 21) & 0xFFL);
                            if (cp != 0 && cp != ' ' && cp != WIDE_CONTINUATION && (flags & FLAG_HIDDEN) == 0) {
                                if (isShapeChar(cp)) {
                                    drawShapeChar(canvas, cp, x0, cTop, x1, cBot, T.INK);
                                } else if (Character.isValidCodePoint(cp)) {
                                    applyTextStyle(T.INK, flags & (FLAG_BOLD | FLAG_ITALIC));
                                    int count = Character.toChars(cp, singleChar, 0);
                                    canvas.drawText(singleChar, 0, count, padL + cx * cellW, cTop + baseline, textPaint);
                                }
                            }
                        }
                    } else {
                        cursorPaint.setStyle(Paint.Style.FILL);
                        cursorPaint.setColor(T.alpha(T.CRIMSON, 0.25f));
                        canvas.drawRect(x0, cTop, x1, cBot, cursorPaint);
                        cursorPaint.setStyle(Paint.Style.STROKE);
                        cursorPaint.setStrokeWidth(Math.max(1.5f, T.dp(1.5f)));
                        cursorPaint.setColor(T.CRIMSON);
                        float inset = cursorPaint.getStrokeWidth() * 0.5f;
                        canvas.drawRect(x0 + inset, cTop + inset, x1 - inset, cBot - inset, cursorPaint);
                    }
                }
            }
        }

        // Scrollback indicator thumb
        if (scrollPx > 0.5f && hist > 0 && !emu.altScreen()) {
            float trackH = Math.max(1f, clipB - padT - T.dp(16));
            float totalRows = hist + rows;
            float thumbH = Math.max(T.dp(28), trackH * (rows / totalRows));
            float frac = 1f - (scrollPx / (hist * cellH));
            float thumbTop = padT + T.dp(8) + (trackH - thumbH) * frac;
            float thumbW = T.dp(3);
            float right = clipR - T.dp(3);
            tmpRect.set(right - thumbW, thumbTop, right, thumbTop + thumbH);
            canvas.drawRoundRect(tmpRect, thumbW, thumbW, barPaint);
        }

        canvas.restore();

        // Selection handles and floating Copy pill (unclipped)
        copyBtnVisible = false;
        startHandleVisible = false;
        endHandleVisible = false;
        if (selecting) {
            drawSelectionOverlay(canvas, padL, padT, viewW, viewH, nStartRow, nStartCol, nEndRow, nEndCol);
        }

        drawnVersion = emu.version();
        queuedVersion = drawnVersion;
        uiDirty = false;
    }

    private void drawSelectionOverlay(Canvas canvas, int padL, int padT, int viewW, int viewH,
                                      int r0, int c0, int r1, int c1) {
        float handleR = T.dp(9);
        float stemW = Math.max(2f, T.dp(2));

        float sx = cellEdge(padL, c0);
        float sTop = padT + r0 * cellH + scrollPx;
        float sBot = sTop + cellH;
        startHandleCx = clamp(sx, handleR + T.dp(2), viewW - handleR - T.dp(2));
        startHandleCy = sBot + handleR;

        float ex = cellEdge(padL, c1 + 1);
        float eTop = padT + r1 * cellH + scrollPx;
        float eBot = eTop + cellH;
        endHandleCx = clamp(ex, handleR + T.dp(2), viewW - handleR - T.dp(2));
        endHandleCy = eBot + handleR;

        // Start handle stem + bulb
        if (sBot >= padT - cellH && sTop <= viewH + cellH) {
            startHandleVisible = true;
            canvas.drawRect(sx - stemW * 0.5f, sTop, sx + stemW * 0.5f, sBot + handleR * 0.3f, handlePaint);
            canvas.drawCircle(startHandleCx, startHandleCy, handleR, handlePaint);
            canvas.drawCircle(startHandleCx, startHandleCy, handleR - handleRimPaint.getStrokeWidth() * 0.5f, handleRimPaint);
        }

        // End handle stem + bulb
        if (eBot >= padT - cellH && eTop <= viewH + cellH) {
            endHandleVisible = true;
            canvas.drawRect(ex - stemW * 0.5f, eTop, ex + stemW * 0.5f, eBot + handleR * 0.3f, handlePaint);
            canvas.drawCircle(endHandleCx, endHandleCy, handleR, handlePaint);
            canvas.drawCircle(endHandleCx, endHandleCy, handleR - handleRimPaint.getStrokeWidth() * 0.5f, handleRimPaint);
        }

        // Floating Copy pill (hidden while actively dragging a handle)
        if (activeHandle == 0) {
            float iconSize = T.dp(18);
            float iconGap = T.dp(8);
            float padH = T.dp(18);
            float pillW = padH * 2f + iconSize + iconGap + copyLabelW;
            float pillH = T.dp(44);
            float sideMargin = T.dp(16);

            float anchorX = (r0 == r1) ? (sx + ex) * 0.5f : viewW * 0.5f;
            float left = clamp(anchorX - pillW * 0.5f, sideMargin, Math.max(sideMargin, viewW - sideMargin - pillW));

            float aboveY = sTop - pillH - T.dp(12);
            float belowY = eBot + handleR * 2f + T.dp(12);
            float top;
            if (aboveY >= padT + T.dp(8)) {
                top = aboveY;
            } else if (belowY + pillH <= viewH - getPaddingBottom() - T.dp(8)) {
                top = belowY;
            } else {
                top = Math.max(padT + T.dp(8), viewH - getPaddingBottom() - pillH - T.dp(16));
            }

            copyBtnRect.set(left, top, left + pillW, top + pillH);
            copyBtnVisible = true;

            GradientDrawable bg = pressingCopy ? copyPillPressedBg : copyPillBg;
            bg.setBounds((int) copyBtnRect.left, (int) copyBtnRect.top, (int) copyBtnRect.right, (int) copyBtnRect.bottom);
            bg.draw(canvas);

            int iconL = Math.round(left + padH);
            int iconT = Math.round(top + (pillH - iconSize) * 0.5f);
            copyGlyph.setBounds(iconL, iconT, iconL + Math.round(iconSize), iconT + Math.round(iconSize));
            copyGlyph.draw(canvas);

            float textY = top + pillH * 0.5f + copyTextOffsetY;
            canvas.drawText(COPY_LABEL, left + padH + iconSize + iconGap, textY, copyTextPaint);
        }
    }

    private void flushRun(Canvas canvas, int padL, int startCol, int runLen, int nonSpaceLen,
                          float rowTop, float baseLineY, int fg, int styleFlags) {
        int drawFg = applyDim(fg, styleFlags);
        if (nonSpaceLen > 0) {
            applyTextStyle(fg, styleFlags);
            canvas.drawText(runBuf, 0, nonSpaceLen, padL + startCol * cellW, baseLineY, textPaint);
        }
        drawDecorations(canvas, cellEdge(padL, startCol), cellEdge(padL, startCol + runLen),
                rowTop, baseLineY, drawFg, styleFlags);
    }

    private void drawDecorations(Canvas canvas, float x0, float x1, float rowTop, float baseLineY,
                                 int color, int styleFlags) {
        if ((styleFlags & (FLAG_UNDERLINE | FLAG_STRIKE)) == 0) return;
        float thick = Math.max(1f, cellH * 0.06f);
        bgPaint.setColor(color);
        if ((styleFlags & FLAG_UNDERLINE) != 0) {
            float uy = Math.min(rowTop + cellH - thick, baseLineY + Math.max(1f, cellH * 0.08f));
            canvas.drawRect(x0, uy, x1, uy + thick, bgPaint);
        }
        if ((styleFlags & FLAG_STRIKE) != 0) {
            float sy = rowTop + cellH * 0.52f;
            canvas.drawRect(x0, sy, x1, sy + thick, bgPaint);
        }
    }

    private void applyTextStyle(int fg, int styleFlags) {
        int drawFg = applyDim(fg, styleFlags);
        if (drawFg == appliedFg && styleFlags == appliedFlags) return;
        appliedFg = drawFg;
        appliedFlags = styleFlags;

        boolean bold = (styleFlags & FLAG_BOLD) != 0;
        boolean italic = (styleFlags & FLAG_ITALIC) != 0;
        Typeface tf = bold ? (italic ? tfBoldItalic : tfBold) : (italic ? tfItalic : tfRegular);
        textPaint.setTypeface(tf);
        textPaint.setFakeBoldText(bold && !tf.isBold());
        textPaint.setTextSkewX(italic && !tf.isItalic() ? -0.22f : 0f);
        textPaint.setColor(drawFg);
    }

    private static int applyDim(int color, int flags) {
        if ((flags & FLAG_DIM) == 0) return color;
        return (color & 0x00FFFFFF) | 0x9C000000;
    }

    private static int resolveFg(long cell, int flags) {
        int fgRaw = (int) ((cell >>> 29) & 0x1FFFFL);
        int bgRaw = (int) ((cell >>> 46) & 0x1FFFFL);
        int fg = decodeColor(fgRaw, T.INK, (flags & FLAG_BOLD) != 0);
        if ((flags & FLAG_INVERSE) != 0) {
            return decodeColor(bgRaw, T.VOID, false);
        }
        return fg;
    }

    private static int resolveBg(long cell) {
        int flags = (int) ((cell >>> 21) & 0xFFL);
        if ((flags & FLAG_INVERSE) != 0) {
            int fgRaw = (int) ((cell >>> 29) & 0x1FFFFL);
            return decodeColor(fgRaw, T.INK, (flags & FLAG_BOLD) != 0);
        }
        int bgRaw = (int) ((cell >>> 46) & 0x1FFFFL);
        return decodeColor(bgRaw, T.VOID, false);
    }

    private static int decodeColor(int c17, int defaultColor, boolean brightenAnsi) {
        if (c17 == 0) return defaultColor;
        if ((c17 & 0x10000) != 0) {
            int rgb565 = c17 & 0xFFFF;
            int r5 = (rgb565 >>> 11) & 0x1F;
            int g6 = (rgb565 >>> 5) & 0x3F;
            int b5 = rgb565 & 0x1F;
            int r = (r5 << 3) | (r5 >>> 2);
            int g = (g6 << 2) | (g6 >>> 4);
            int b = (b5 << 3) | (b5 >>> 2);
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        int idx = c17 - 1;
        if (idx >= 0 && idx < 256) {
            if (brightenAnsi && idx < 8) idx += 8;
            return PALETTE[idx];
        }
        return defaultColor;
    }

    private static boolean isShapeChar(int cp) {
        return (cp >= 0x2500 && cp <= 0x259F) || (cp >= 0x2800 && cp <= 0x28FF);
    }

    private void drawShapeChar(Canvas canvas, int cp, float x0, float y0, float x1, float y1, int color) {
        if (cp >= 0x2500 && cp <= 0x257F) {
            drawBoxDrawing(canvas, cp - 0x2500, x0, y0, x1, y1, color);
        } else if (cp >= 0x2580 && cp <= 0x259F) {
            drawBlockElement(canvas, cp, x0, y0, x1, y1, color);
        } else if (cp >= 0x2800 && cp <= 0x28FF) {
            drawBraille(canvas, cp - 0x2800, x0, y0, x1, y1, color);
        }
    }

    private void drawBoxDrawing(Canvas canvas, int idx, float x0, float y0, float x1, float y1, int color) {
        int spec = BOX_TABLE[idx];
        int type = spec & 0xF00;
        float w = x1 - x0;
        float h = y1 - y0;
        float cx = (float) Math.floor((x0 + x1) * 0.5f);
        float cy = (float) Math.floor((y0 + y1) * 0.5f);
        float t1 = Math.max(1f, (float) Math.round(Math.min(w, h) * 0.11f));
        float t2 = Math.max(t1 + 1f, (float) Math.round(t1 * 2f));

        if (type == DASH_H || type == DASH_V) {
            boxPaint.setColor(color);
            int count = spec & 0x0F;
            float t = (spec & HEAVY) != 0 ? t2 : t1;
            float half = t * 0.5f;
            if (type == DASH_H) {
                float seg = w / count;
                float gap = Math.max(1f, seg * 0.30f);
                for (int i = 0; i < count; i++) {
                    float a = x0 + i * seg + gap * 0.5f;
                    float b = x0 + (i + 1) * seg - gap * 0.5f;
                    canvas.drawRect(a, cy - half, b, cy + half, boxPaint);
                }
            } else {
                float seg = h / count;
                float gap = Math.max(1f, seg * 0.30f);
                for (int i = 0; i < count; i++) {
                    float a = y0 + i * seg + gap * 0.5f;
                    float b = y0 + (i + 1) * seg - gap * 0.5f;
                    canvas.drawRect(cx - half, a, cx + half, b, boxPaint);
                }
            }
            return;
        }

        if (type == ARC) {
            boxArcPaint.setColor(color);
            boxArcPaint.setStrokeWidth(t1);
            float r = Math.max(0f, Math.min(Math.min(cx - x0, x1 - cx), Math.min(cy - y0, y1 - cy)));
            tmpPath.reset();
            int dir = spec & 0x0F;
            if (r <= 0.5f) {
                tmpPath.moveTo(dir == 0 || dir == 3 ? x1 : x0, cy);
                tmpPath.lineTo(cx, cy);
                tmpPath.lineTo(cx, dir == 0 || dir == 1 ? y1 : y0);
            } else if (dir == 0) { // ╭ R+D
                tmpPath.moveTo(x1, cy);
                tmpPath.lineTo(cx + r, cy);
                tmpRect.set(cx, cy, cx + 2f * r, cy + 2f * r);
                tmpPath.arcTo(tmpRect, 270f, -90f, false);
                tmpPath.lineTo(cx, y1);
            } else if (dir == 1) { // ╮ L+D
                tmpPath.moveTo(x0, cy);
                tmpPath.lineTo(cx - r, cy);
                tmpRect.set(cx - 2f * r, cy, cx, cy + 2f * r);
                tmpPath.arcTo(tmpRect, 270f, 90f, false);
                tmpPath.lineTo(cx, y1);
            } else if (dir == 2) { // ╯ L+U
                tmpPath.moveTo(x0, cy);
                tmpPath.lineTo(cx - r, cy);
                tmpRect.set(cx - 2f * r, cy - 2f * r, cx, cy);
                tmpPath.arcTo(tmpRect, 90f, -90f, false);
                tmpPath.lineTo(cx, y0);
            } else { // ╰ R+U
                tmpPath.moveTo(x1, cy);
                tmpPath.lineTo(cx + r, cy);
                tmpRect.set(cx, cy - 2f * r, cx + 2f * r, cy);
                tmpPath.arcTo(tmpRect, 90f, 90f, false);
                tmpPath.lineTo(cx, y0);
            }
            canvas.drawPath(tmpPath, boxArcPaint);
            return;
        }

        if (type == DIAG) {
            boxArcPaint.setColor(color);
            boxArcPaint.setStrokeWidth(t1);
            int d = spec & 0x0F;
            if ((d & 1) != 0) canvas.drawLine(x0, y1, x1, y0, boxArcPaint);
            if ((d & 2) != 0) canvas.drawLine(x0, y0, x1, y1, boxArcPaint);
            return;
        }

        boxPaint.setColor(color);
        int l = spec & 3;
        int r = (spec >>> 2) & 3;
        int u = (spec >>> 4) & 3;
        int d = (spec >>> 6) & 3;

        float rawOff = Math.max(t1 + 1f, (float) Math.round(Math.min(w, h) * 0.16f));
        float off = Math.min(rawOff, Math.max(1f, (Math.min(w, h) - t1) * 0.42f));
        float half1 = t1 * 0.5f;

        // Single / heavy arms
        int maxV = Math.max(u == 3 ? 0 : u, d == 3 ? 0 : d);
        int maxH = Math.max(l == 3 ? 0 : l, r == 3 ? 0 : r);
        float vHalf = maxV == 2 ? t2 * 0.5f : (maxV == 1 ? half1 : 0f);
        float hHalf = maxH == 2 ? t2 * 0.5f : (maxH == 1 ? half1 : 0f);

        if (l == 1 || l == 2) {
            float hh = (l == 2 ? t2 : t1) * 0.5f;
            float endX;
            if (u == 3 && d == 3 && r == 0) endX = cx - off + half1;
            else if ((u == 3 || d == 3) && r == 0) endX = cx + off + half1;
            else endX = cx + vHalf;
            canvas.drawRect(x0, cy - hh, endX, cy + hh, boxPaint);
        }
        if (r == 1 || r == 2) {
            float hh = (r == 2 ? t2 : t1) * 0.5f;
            float startX;
            if (u == 3 && d == 3 && l == 0) startX = cx + off - half1;
            else if ((u == 3 || d == 3) && l == 0) startX = cx - off - half1;
            else startX = cx - vHalf;
            canvas.drawRect(startX, cy - hh, x1, cy + hh, boxPaint);
        }
        if (u == 1 || u == 2) {
            float vh = (u == 2 ? t2 : t1) * 0.5f;
            float endY;
            if (l == 3 && r == 3 && d == 0) endY = cy - off + half1;
            else if ((l == 3 || r == 3) && d == 0) endY = cy + off + half1;
            else endY = cy + hHalf;
            canvas.drawRect(cx - vh, y0, cx + vh, endY, boxPaint);
        }
        if (d == 1 || d == 2) {
            float vh = (d == 2 ? t2 : t1) * 0.5f;
            float startY;
            if (l == 3 && r == 3 && u == 0) startY = cy + off - half1;
            else if ((l == 3 || r == 3) && u == 0) startY = cy - off - half1;
            else startY = cy - hHalf;
            canvas.drawRect(cx - vh, startY, cx + vh, y1, boxPaint);
        }

        // Double arms
        if (l == 3) {
            float topEnd = (u == 3) ? (cx - off + half1) : (r == 3 ? cx : (d == 3 ? cx + off + half1 : cx + half1));
            float botEnd = (d == 3) ? (cx - off + half1) : (r == 3 ? cx : (u == 3 ? cx + off + half1 : cx + half1));
            canvas.drawRect(x0, cy - off - half1, topEnd, cy - off + half1, boxPaint);
            canvas.drawRect(x0, cy + off - half1, botEnd, cy + off + half1, boxPaint);
        }
        if (r == 3) {
            float topStart = (u == 3) ? (cx + off - half1) : (l == 3 ? cx : (d == 3 ? cx - off - half1 : cx - half1));
            float botStart = (d == 3) ? (cx + off - half1) : (l == 3 ? cx : (u == 3 ? cx - off - half1 : cx - half1));
            canvas.drawRect(topStart, cy - off - half1, x1, cy - off + half1, boxPaint);
            canvas.drawRect(botStart, cy + off - half1, x1, cy + off + half1, boxPaint);
        }
        if (u == 3) {
            float leftEnd = (l == 3) ? (cy - off + half1) : (d == 3 ? cy : (r == 3 ? cy + off + half1 : cy + half1));
            float rightEnd = (r == 3) ? (cy - off + half1) : (d == 3 ? cy : (l == 3 ? cy + off + half1 : cy + half1));
            canvas.drawRect(cx - off - half1, y0, cx - off + half1, leftEnd, boxPaint);
            canvas.drawRect(cx + off - half1, y0, cx + off + half1, rightEnd, boxPaint);
        }
        if (d == 3) {
            float leftStart = (l == 3) ? (cy + off - half1) : (u == 3 ? cy : (r == 3 ? cy - off - half1 : cy - half1));
            float rightStart = (r == 3) ? (cy + off - half1) : (u == 3 ? cy : (l == 3 ? cy - off - half1 : cy - half1));
            canvas.drawRect(cx - off - half1, leftStart, cx - off + half1, y1, boxPaint);
            canvas.drawRect(cx + off - half1, rightStart, cx + off + half1, y1, boxPaint);
        }
    }

    private void drawBlockElement(Canvas canvas, int cp, float x0, float y0, float x1, float y1, int color) {
        float w = x1 - x0;
        float h = y1 - y0;
        float cx = (float) Math.floor((x0 + x1) * 0.5f);
        float cy = (float) Math.floor((y0 + y1) * 0.5f);
        boxPaint.setColor(color);

        if (cp == 0x2580) { // Upper half
            canvas.drawRect(x0, y0, x1, cy, boxPaint);
        } else if (cp >= 0x2581 && cp <= 0x2588) { // Lower 1/8 .. 8/8
            int n = cp - 0x2580;
            float top = (n == 8) ? y0 : (float) Math.floor(y1 - h * n / 8f);
            canvas.drawRect(x0, top, x1, y1, boxPaint);
        } else if (cp >= 0x2589 && cp <= 0x258F) { // Left 7/8 .. 1/8
            int n = 0x2590 - cp;
            float right = (float) Math.floor(x0 + w * n / 8f);
            canvas.drawRect(x0, y0, right, y1, boxPaint);
        } else if (cp == 0x2590) { // Right half
            canvas.drawRect(cx, y0, x1, y1, boxPaint);
        } else if (cp == 0x2591 || cp == 0x2592 || cp == 0x2593) { // Shades 25%, 50%, 75%
            float frac = (cp == 0x2591) ? 0.25f : (cp == 0x2592 ? 0.50f : 0.75f);
            int baseA = (color >>> 24) & 0xFF;
            boxPaint.setColor((color & 0x00FFFFFF) | (Math.round(baseA * frac) << 24));
            canvas.drawRect(x0, y0, x1, y1, boxPaint);
        } else if (cp == 0x2594) { // Upper 1/8
            canvas.drawRect(x0, y0, x1, Math.max(y0 + 1f, (float) Math.floor(y0 + h / 8f)), boxPaint);
        } else if (cp == 0x2595) { // Right 1/8
            canvas.drawRect(Math.min(x1 - 1f, (float) Math.floor(x1 - w / 8f)), y0, x1, y1, boxPaint);
        } else if (cp >= 0x2596 && cp <= 0x259F) { // Quadrants
            int mask = QUAD_MASKS[cp - 0x2596];
            if ((mask & 1) != 0) canvas.drawRect(x0, y0, cx, cy, boxPaint);
            if ((mask & 2) != 0) canvas.drawRect(cx, y0, x1, cy, boxPaint);
            if ((mask & 4) != 0) canvas.drawRect(x0, cy, cx, y1, boxPaint);
            if ((mask & 8) != 0) canvas.drawRect(cx, cy, x1, y1, boxPaint);
        }
    }

    private void drawBraille(Canvas canvas, int bits, float x0, float y0, float x1, float y1, int color) {
        if (bits == 0) return;
        boxPaint.setColor(color);
        float w = x1 - x0;
        float h = y1 - y0;
        float dw = Math.max(1f, w * 0.28f);
        float dh = Math.max(1f, h * 0.14f);
        float lx = x0 + w * 0.27f - dw * 0.5f;
        float rx = x0 + w * 0.73f - dw * 0.5f;
        float yStep = h * 0.25f;
        float yBase = y0 + yStep * 0.5f - dh * 0.5f;

        if ((bits & 0x01) != 0) canvas.drawRect(lx, yBase, lx + dw, yBase + dh, boxPaint);
        if ((bits & 0x02) != 0) canvas.drawRect(lx, yBase + yStep, lx + dw, yBase + yStep + dh, boxPaint);
        if ((bits & 0x04) != 0) canvas.drawRect(lx, yBase + yStep * 2f, lx + dw, yBase + yStep * 2f + dh, boxPaint);
        if ((bits & 0x40) != 0) canvas.drawRect(lx, yBase + yStep * 3f, lx + dw, yBase + yStep * 3f + dh, boxPaint);
        if ((bits & 0x08) != 0) canvas.drawRect(rx, yBase, rx + dw, yBase + dh, boxPaint);
        if ((bits & 0x10) != 0) canvas.drawRect(rx, yBase + yStep, rx + dw, yBase + yStep + dh, boxPaint);
        if ((bits & 0x20) != 0) canvas.drawRect(rx, yBase + yStep * 2f, rx + dw, yBase + yStep * 2f + dh, boxPaint);
        if ((bits & 0x80) != 0) canvas.drawRect(rx, yBase + yStep * 3f, rx + dw, yBase + yStep * 3f + dh, boxPaint);
    }

    private float cellEdge(int padL, int col) {
        return (float) Math.floor(padL + col * cellW);
    }

    private void updateMetrics() {
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, textSizeSp, getResources().getDisplayMetrics());
        textPaint.setTypeface(tfRegular);
        textPaint.setFakeBoldText(false);
        textPaint.setTextSkewX(0f);
        textPaint.setTextSize(px);
        textPaint.getFontMetrics(fm);

        float mw = textPaint.measureText("M");
        cellW = Math.max(2f, mw > 0.5f ? mw : px * 0.6f);
        float lineH = fm.descent - fm.ascent + Math.max(0f, fm.leading);
        cellH = Math.max(4f, (float) Math.ceil(lineH));
        baseline = -fm.ascent + (cellH - (fm.descent - fm.ascent)) * 0.5f;
        appliedFg = 0;
        appliedFlags = -1;
    }

    private void notifyGrid() {
        int contentW = getWidth() - getPaddingLeft() - getPaddingRight();
        int contentH = getHeight() - getPaddingTop() - getPaddingBottom();
        if (contentW <= 0 || contentH <= 0) return;

        int cols = Math.max(2, (int) Math.floor(contentW / cellW));
        int rows = Math.max(1, (int) Math.floor(contentH / cellH));
        if (cols > runBuf.length) {
            runBuf = new char[Math.max(cols, runBuf.length * 2)];
        }
        if (cols == lastGridCols && rows == lastGridRows) return;
        lastGridCols = cols;
        lastGridRows = rows;

        if (keys != null) keys.grid(cols, rows);
        if (emu != null && (emu.cols() != cols || emu.rows() != rows)) {
            emu.resize(cols, rows);
        }
    }

    private void syncHistory() {
        if (emu == null) return;
        boolean alt = emu.altScreen();
        if (alt != lastAltScreen) {
            lastAltScreen = alt;
            clearSelection(false);
            if (alt) {
                scrollPx = 0f;
                scroller.forceFinished(true);
            }
        }
        int hist = Math.max(0, emu.history());
        int dh = hist - lastHistory;
        if (dh > 0) {
            if (scrollPx > 0f && !alt) scrollPx += dh * cellH;
            if (selecting) {
                selStartRow = Math.max(-hist, selStartRow - dh);
                selEndRow = Math.max(-hist, selEndRow - dh);
            }
        }
        lastHistory = hist;
        if (alt) {
            scrollPx = 0f;
            scroller.forceFinished(true);
        } else {
            clampScroll();
        }
    }

    private float maxScrollPx() {
        if (emu == null || emu.altScreen()) return 0f;
        return Math.max(0, emu.history()) * cellH;
    }

    private void clampScroll() {
        float max = maxScrollPx();
        if (scrollPx < 0f) scrollPx = 0f;
        if (scrollPx > max) scrollPx = max;
    }

    private void resetScrollOnInput() {
        if (scrollPx > 0f || !scroller.isFinished()) {
            scroller.forceFinished(true);
            scrollPx = 0f;
            uiDirty = true;
            invalidate();
        }
    }

    private void clearSelection(boolean redraw) {
        if (!selecting) return;
        selecting = false;
        activeHandle = 0;
        pressingCopy = false;
        copyBtnVisible = false;
        startHandleVisible = false;
        endHandleVisible = false;
        if (redraw) {
            uiDirty = true;
            invalidate();
        }
    }

    private boolean hitCopyButton(float x, float y) {
        float extraY = Math.max(0f, (T.dp(48) - copyBtnRect.height()) * 0.5f);
        float extraX = T.dp(6);
        return x >= copyBtnRect.left - extraX && x <= copyBtnRect.right + extraX
                && y >= copyBtnRect.top - extraY && y <= copyBtnRect.bottom + extraY;
    }

    private int hitSelectionHandle(float x, float y) {
        float radius = T.dp(28);
        float r2 = radius * radius;
        float d1 = Float.MAX_VALUE;
        float d2 = Float.MAX_VALUE;
        if (startHandleVisible) {
            float dx1 = x - startHandleCx;
            float dy1 = y - startHandleCy;
            d1 = dx1 * dx1 + dy1 * dy1;
        }
        if (endHandleVisible) {
            float dx2 = x - endHandleCx;
            float dy2 = y - endHandleCy;
            d2 = dx2 * dx2 + dy2 * dy2;
        }
        if (d1 <= r2 && d1 <= d2) return 1;
        if (d2 <= r2) return 2;
        return 0;
    }

    private void updateDraggedHandle(float x, float y) {
        if (emu == null) return;
        int cols = emu.cols();
        int rows = emu.rows();
        if (cols <= 0 || rows <= 0) return;

        float handleR = T.dp(9);
        float targetX = x - handleGrabDx;
        float targetY = y - handleGrabDy - handleR - cellH * 0.5f;

        // Edge auto-scroll when dragging a handle near top or bottom on normal screen
        if (!emu.altScreen()) {
            int padT = getPaddingTop();
            int bot = getHeight() - getPaddingBottom();
            if (y < padT + cellH * 1.5f) {
                scrollPx = Math.min(maxScrollPx(), scrollPx + cellH * 0.35f);
            } else if (y > bot - cellH * 1.5f) {
                scrollPx = Math.max(0f, scrollPx - cellH * 0.35f);
            }
        }

        int row = screenYToEmuRow(targetY);
        int col = screenXToCol(targetX, activeHandle == 2);

        if (activeHandle == 1) {
            selStartRow = row;
            selStartCol = col;
        } else {
            selEndRow = row;
            selEndCol = col;
        }
        if (selStartRow > selEndRow || (selStartRow == selEndRow && selStartCol > selEndCol)) {
            int tr = selStartRow; selStartRow = selEndRow; selEndRow = tr;
            int tc = selStartCol; selStartCol = selEndCol; selEndCol = tc;
            activeHandle = (activeHandle == 1) ? 2 : 1;
        }
        uiDirty = true;
        invalidate();
    }

    private int screenYToEmuRow(float y) {
        if (emu == null) return 0;
        int hist = Math.max(0, emu.history());
        int rows = Math.max(1, emu.rows());
        int r = (int) Math.floor((y - getPaddingTop() - scrollPx) / cellH);
        return Math.max(-hist, Math.min(rows - 1, r));
    }

    private int screenXToCol(float x, boolean isEndEdge) {
        if (emu == null) return 0;
        int cols = Math.max(1, emu.cols());
        float raw = (x - getPaddingLeft()) / cellW;
        int c = isEndEdge ? (int) Math.floor(raw - 0.15f) : (int) Math.floor(raw);
        return Math.max(0, Math.min(cols - 1, c));
    }

    private void selectWordAt(float x, float y) {
        if (emu == null) return;
        int cols = emu.cols();
        int rows = emu.rows();
        if (cols <= 0 || rows <= 0) return;

        int row = screenYToEmuRow(y);
        int col = screenXToCol(x, false);
        long[] line = emu.line(row);

        int c0 = col;
        int c1 = col;
        if (line != null && col < line.length) {
            int len = Math.min(cols, line.length);
            int cp = (int) (line[col] & 0x1FFFFFL);
            if (cp == WIDE_CONTINUATION && col > 0) {
                col--;
                c0 = col;
                cp = (int) (line[col] & 0x1FFFFFL);
            }
            if (cp != 0 && cp != ' ') {
                int cls = wordClass(cp);
                while (c0 > 0) {
                    int prev = (int) (line[c0 - 1] & 0x1FFFFFL);
                    if (prev == WIDE_CONTINUATION && c0 > 1) prev = (int) (line[c0 - 2] & 0x1FFFFFL);
                    if (prev == 0 || prev == ' ' || wordClass(prev) != cls) break;
                    c0--;
                }
                while (c1 + 1 < len) {
                    int next = (int) (line[c1 + 1] & 0x1FFFFFL);
                    if (next == WIDE_CONTINUATION) {
                        c1++;
                        continue;
                    }
                    if (next == 0 || next == ' ' || wordClass(next) != cls) break;
                    c1++;
                }
            }
        }

        selStartRow = row;
        selStartCol = c0;
        selEndRow = row;
        selEndCol = c1;
        selecting = true;
        activeHandle = 0;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        uiDirty = true;
        invalidate();
    }

    private static int wordClass(int cp) {
        if (Character.isLetterOrDigit(cp)) return 1;
        switch (cp) {
            case '_': case '-': case '.': case '/': case ':': case '~': case '@': case '+':
                return 1;
            default:
                return 2;
        }
    }

    private void copySelection() {
        if (emu == null || !selecting) return;
        int r0, c0, r1, c1;
        if (selStartRow < selEndRow || (selStartRow == selEndRow && selStartCol <= selEndCol)) {
            r0 = selStartRow; c0 = selStartCol; r1 = selEndRow; c1 = selEndCol;
        } else {
            r0 = selEndRow; c0 = selEndCol; r1 = selStartRow; c1 = selStartCol;
        }
        String text = extractText(r0, c0, r1, c1, false);
        if (!text.isEmpty()) writeClipboard(text);
    }

    private String extractText(int r0, int c0, int r1, int c1, boolean trimTrailingEmptyLines) {
        if (emu == null) return "";
        int cols = emu.cols();
        int rows = emu.rows();
        int hist = Math.max(0, emu.history());
        r0 = Math.max(-hist, Math.min(rows - 1, r0));
        r1 = Math.max(-hist, Math.min(rows - 1, r1));
        if (r0 > r1) return "";

        StringBuilder sb = new StringBuilder();
        StringBuilder lineSb = new StringBuilder();
        for (int r = r0; r <= r1; r++) {
            lineSb.setLength(0);
            long[] line = emu.line(r);
            if (line != null) {
                int len = Math.min(cols, line.length);
                int start = (r == r0) ? Math.max(0, c0) : 0;
                int end = (r == r1) ? Math.min(len - 1, c1) : (len - 1);
                for (int c = start; c <= end; c++) {
                    int cp = (int) (line[c] & 0x1FFFFFL);
                    if (cp == WIDE_CONTINUATION) continue;
                    if (cp == 0) lineSb.append(' ');
                    else if (Character.isValidCodePoint(cp)) lineSb.appendCodePoint(cp);
                }
                int trim = lineSb.length();
                while (trim > 0 && lineSb.charAt(trim - 1) == ' ') trim--;
                lineSb.setLength(trim);
            }
            if (r > r0) sb.append('\n');
            sb.append(lineSb);
        }
        if (trimTrailingEmptyLines) {
            int end = sb.length();
            while (end > 0 && sb.charAt(end - 1) == '\n') end--;
            sb.setLength(end);
        }
        return sb.toString();
    }

    private void writeClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Terminal", text));
        } catch (RuntimeException ignored) {
        }
    }

    private String readClipboard() {
        try {
            ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence cs = clip.getItemAt(0).coerceToText(getContext());
            return cs != null ? cs.toString() : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void sendMouseEvent(int cb, boolean release, float x, float y) {
        if (emu == null || keys == null) return;
        int cols = Math.max(1, emu.cols());
        int rows = Math.max(1, emu.rows());
        int cx = clampInt((int) Math.floor((x - getPaddingLeft()) / cellW), 0, cols - 1) + 1;
        int cy = clampInt((int) Math.floor((y - getPaddingTop()) / cellH), 0, rows - 1) + 1;
        if (emu.mouseSgr()) {
            sendString("\u001b[<" + cb + ";" + cx + ";" + cy + (release ? 'm' : 'M'));
        } else {
            int code = release ? 3 : cb;
            byte[] b = new byte[]{
                    0x1B, '[', 'M',
                    (byte) (32 + code),
                    (byte) (32 + Math.min(cx, 223)),
                    (byte) (32 + Math.min(cy, 223))
            };
            keys.send(b);
        }
    }

    private boolean handleKeyDown(int keyCode, KeyEvent event) {
        if (isSystemOrModifierKey(keyCode)) return false;

        boolean ctrl = event.isCtrlPressed() || modCtrl;
        boolean alt = event.isAltPressed() || modAlt;
        boolean shift = event.isShiftPressed();

        // Hardware Ctrl+Shift+C / Ctrl+Shift+V shortcuts
        if (event.isCtrlPressed() && shift && !alt) {
            if (keyCode == KeyEvent.KEYCODE_V) {
                paste();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_C && selecting) {
                copySelection();
                clearSelection(true);
                return true;
            }
        }

        int mod = 1 + (shift ? 1 : 0) + (alt ? 2 : 0) + (ctrl ? 4 : 0);
        boolean app = (emu != null && emu.appCursor());
        String seq = null;

        switch (keyCode) {
            case KeyEvent.KEYCODE_ESCAPE:
                seq = alt ? "\u001b\u001b" : "\u001b";
                break;
            case KeyEvent.KEYCODE_TAB:
                seq = shift ? "\u001b[Z" : (alt ? "\u001b\t" : "\t");
                break;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                seq = alt ? "\u001b\r" : "\r";
                break;
            case KeyEvent.KEYCODE_DEL:
                if (ctrl) seq = alt ? "\u001b\b" : "\b";
                else seq = alt ? "\u001b\u007f" : "\u007f";
                break;
            case KeyEvent.KEYCODE_FORWARD_DEL:
                seq = mod > 1 ? "\u001b[3;" + mod + "~" : "\u001b[3~";
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                seq = cursorSeq('A', mod, app);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                seq = cursorSeq('B', mod, app);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                seq = cursorSeq('C', mod, app);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                seq = cursorSeq('D', mod, app);
                break;
            case KeyEvent.KEYCODE_MOVE_HOME:
                seq = cursorSeq('H', mod, app);
                break;
            case KeyEvent.KEYCODE_MOVE_END:
                seq = cursorSeq('F', mod, app);
                break;
            case KeyEvent.KEYCODE_PAGE_UP:
                seq = mod > 1 ? "\u001b[5;" + mod + "~" : "\u001b[5~";
                break;
            case KeyEvent.KEYCODE_PAGE_DOWN:
                seq = mod > 1 ? "\u001b[6;" + mod + "~" : "\u001b[6~";
                break;
            case KeyEvent.KEYCODE_INSERT:
                seq = mod > 1 ? "\u001b[2;" + mod + "~" : "\u001b[2~";
                break;
            case KeyEvent.KEYCODE_F1:
                seq = fKey1To4('P', mod);
                break;
            case KeyEvent.KEYCODE_F2:
                seq = fKey1To4('Q', mod);
                break;
            case KeyEvent.KEYCODE_F3:
                seq = fKey1To4('R', mod);
                break;
            case KeyEvent.KEYCODE_F4:
                seq = fKey1To4('S', mod);
                break;
            case KeyEvent.KEYCODE_F5:
                seq = fKeyTilde(15, mod);
                break;
            case KeyEvent.KEYCODE_F6:
                seq = fKeyTilde(17, mod);
                break;
            case KeyEvent.KEYCODE_F7:
                seq = fKeyTilde(18, mod);
                break;
            case KeyEvent.KEYCODE_F8:
                seq = fKeyTilde(19, mod);
                break;
            case KeyEvent.KEYCODE_F9:
                seq = fKeyTilde(20, mod);
                break;
            case KeyEvent.KEYCODE_F10:
                seq = fKeyTilde(21, mod);
                break;
            case KeyEvent.KEYCODE_F11:
                seq = fKeyTilde(23, mod);
                break;
            case KeyEvent.KEYCODE_F12:
                seq = fKeyTilde(24, mod);
                break;
            default:
                break;
        }

        if (seq != null) {
            modCtrl = false;
            modAlt = false;
            deadAccent = 0;
            clearInputState();
            sendString(seq);
            resetScrollOnInput();
            return true;
        }

        int strippedMeta = event.getMetaState() & ~(KeyEvent.META_CTRL_MASK | KeyEvent.META_ALT_MASK);
        int cp = event.getUnicodeChar(strippedMeta);
        if (cp == 0 && (ctrl || alt)) {
            cp = event.getUnicodeChar(0);
        }
        if (cp == 0) return false;

        if ((cp & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            deadAccent = cp & KeyCharacterMap.COMBINING_ACCENT_MASK;
            return true;
        }
        if (deadAccent != 0) {
            int combined = KeyCharacterMap.getDeadChar(deadAccent, cp);
            deadAccent = 0;
            if (combined != 0) cp = combined;
        }

        modCtrl = false;
        modAlt = false;
        clearInputState();
        sendCharWithModifiers(cp, ctrl, alt);
        resetScrollOnInput();
        return true;
    }

    private static boolean isSystemOrModifierKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_APP_SWITCH:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_CAMERA:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_CTRL_LEFT:
            case KeyEvent.KEYCODE_CTRL_RIGHT:
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
            case KeyEvent.KEYCODE_META_LEFT:
            case KeyEvent.KEYCODE_META_RIGHT:
            case KeyEvent.KEYCODE_CAPS_LOCK:
            case KeyEvent.KEYCODE_NUM_LOCK:
            case KeyEvent.KEYCODE_SCROLL_LOCK:
            case KeyEvent.KEYCODE_FUNCTION:
                return true;
            default:
                return false;
        }
    }

    private static boolean isHandledKeyEvent(int keyCode, KeyEvent event) {
        if (isSystemOrModifierKey(keyCode)) return false;
        switch (keyCode) {
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_TAB:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DEL:
            case KeyEvent.KEYCODE_FORWARD_DEL:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MOVE_HOME:
            case KeyEvent.KEYCODE_MOVE_END:
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
            case KeyEvent.KEYCODE_INSERT:
            case KeyEvent.KEYCODE_F1:
            case KeyEvent.KEYCODE_F2:
            case KeyEvent.KEYCODE_F3:
            case KeyEvent.KEYCODE_F4:
            case KeyEvent.KEYCODE_F5:
            case KeyEvent.KEYCODE_F6:
            case KeyEvent.KEYCODE_F7:
            case KeyEvent.KEYCODE_F8:
            case KeyEvent.KEYCODE_F9:
            case KeyEvent.KEYCODE_F10:
            case KeyEvent.KEYCODE_F11:
            case KeyEvent.KEYCODE_F12:
                return true;
            default:
                return (event != null && event.isPrintingKey()) || keyCode == KeyEvent.KEYCODE_SPACE;
        }
    }

    private static String cursorSeq(char letter, int mod, boolean app) {
        if (mod > 1) return "\u001b[1;" + mod + letter;
        return (app ? "\u001bO" : "\u001b[") + letter;
    }

    private static String fKey1To4(char letter, int mod) {
        if (mod > 1) return "\u001b[1;" + mod + letter;
        return "\u001bO" + letter;
    }

    private static String fKeyTilde(int code, int mod) {
        if (mod > 1) return "\u001b[" + code + ";" + mod + "~";
        return "\u001b[" + code + "~";
    }

    private void sendCharWithModifiers(int cp, boolean ctrl, boolean alt) {
        if (keys == null) return;
        if (cp == '\n') cp = '\r';

        if (ctrl) {
            int c = -1;
            if (cp >= 'a' && cp <= 'z') c = cp - 'a' + 1;
            else if (cp >= 'A' && cp <= 'Z') c = cp - 'A' + 1;
            else if (cp == '@' || cp == ' ' || cp == '2') c = 0x00;
            else if (cp == '[' || cp == '3') c = 0x1B;
            else if (cp == '\\' || cp == '4') c = 0x1C;
            else if (cp == ']' || cp == '5') c = 0x1D;
            else if (cp == '^' || cp == '~' || cp == '6') c = 0x1E;
            else if (cp == '_' || cp == '/' || cp == '-' || cp == '7') c = 0x1F;
            else if (cp == '?' || cp == '8') c = 0x7F;
            else if (cp == '\r') c = '\r';

            if (c >= 0) {
                if (alt) keys.send(new byte[]{0x1B, (byte) c});
                else keys.send(new byte[]{(byte) c});
                return;
            }
        }

        if (!Character.isValidCodePoint(cp)) return;
        String s = new String(Character.toChars(cp));
        if (alt) sendString("\u001b" + s);
        else sendString(s);
    }

    private void sendPlainText(CharSequence cs) {
        if (keys == null || cs == null || cs.length() == 0) return;
        StringBuilder sb = new StringBuilder(cs.length());
        for (int i = 0; i < cs.length(); i++) {
            char ch = cs.charAt(i);
            if (ch == '\r') {
                sb.append('\r');
                if (i + 1 < cs.length() && cs.charAt(i + 1) == '\n') i++;
            } else if (ch == '\n') {
                sb.append('\r');
            } else {
                sb.append(ch);
            }
        }
        sendString(sb.toString());
    }

    private void sendBackspaces(int count) {
        if (keys == null || count <= 0) return;
        byte[] b = new byte[count];
        for (int i = 0; i < count; i++) b[i] = 0x7F;
        keys.send(b);
    }

    private void sendForwardDeletes(int count) {
        if (keys == null || count <= 0) return;
        StringBuilder sb = new StringBuilder(count * 4);
        for (int i = 0; i < count; i++) sb.append("\u001b[3~");
        sendString(sb.toString());
    }

    private void sendString(String s) {
        if (keys == null || s == null || s.isEmpty()) return;
        keys.send(s.getBytes(StandardCharsets.UTF_8));
    }

    private void clearInputState() {
        if (activeIc != null) activeIc.clearState();
    }

    private void disallowParentIntercept(boolean disallow) {
        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(disallow);
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private final class GestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent e) {
            return true;
        }

        @Override
        public boolean onSingleTapUp(MotionEvent e) {
            if (pinchedThisGesture || scaling) return false;
            performClick();
            if (selecting) {
                clearSelection(true);
                return true;
            }
            if (emu != null && emu.mouseMode() != 0) {
                requestFocus();
                sendMouseEvent(0, false, e.getX(), e.getY());
                sendMouseEvent(0, true, e.getX(), e.getY());
                return true;
            }
            showKeyboard();
            return true;
        }

        @Override
        public void onLongPress(MotionEvent e) {
            if (pinchedThisGesture || scaling || emu == null) return;
            selectWordAt(e.getX(), e.getY());
        }

        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
            if (pinchedThisGesture || scaling || emu == null) return false;
            disallowParentIntercept(true);

            if (emu.mouseMode() != 0) {
                wheelAccumPx += distanceY;
                float step = Math.max(cellH, T.dp(14));
                while (wheelAccumPx >= step) {
                    wheelAccumPx -= step;
                    sendMouseEvent(65, false, e2.getX(), e2.getY());
                }
                while (wheelAccumPx <= -step) {
                    wheelAccumPx += step;
                    sendMouseEvent(64, false, e2.getX(), e2.getY());
                }
                return true;
            }

            if (emu.altScreen()) {
                wheelAccumPx += distanceY;
                float step = Math.max(cellH, T.dp(14));
                boolean app = emu.appCursor();
                while (wheelAccumPx >= step) {
                    wheelAccumPx -= step;
                    sendString(cursorSeq('B', 1, app));
                }
                while (wheelAccumPx <= -step) {
                    wheelAccumPx += step;
                    sendString(cursorSeq('A', 1, app));
                }
                return true;
            }

            float prev = scrollPx;
            scrollPx = clamp(scrollPx - distanceY, 0f, maxScrollPx());
            if (Math.abs(scrollPx - prev) > 0.01f) {
                uiDirty = true;
                invalidate();
            }
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
            if (pinchedThisGesture || scaling || emu == null) return false;
            if (emu.mouseMode() != 0 || emu.altScreen()) return false;
            float max = maxScrollPx();
            if (max <= 0f) return false;
            scroller.forceFinished(true);
            scroller.fling(0, Math.round(scrollPx), 0, Math.round(velocityY), 0, 0, 0, Math.round(max));
            postInvalidateOnAnimation();
            return true;
        }
    }

    private final class ScaleListener extends ScaleGestureDetector.SimpleOnScaleGestureListener {
        private float startSp;

        @Override
        public boolean onScaleBegin(ScaleGestureDetector detector) {
            scaling = true;
            pinchedThisGesture = true;
            startSp = textSizeSp;
            scroller.forceFinished(true);
            disallowParentIntercept(true);
            return true;
        }

        @Override
        public boolean onScale(ScaleGestureDetector detector) {
            float target = clamp(textSizeSp * detector.getScaleFactor(), MIN_SP, MAX_SP);
            if (Math.abs(target - textSizeSp) >= 0.2f) {
                float scrollRows = cellH > 0f ? (scrollPx / cellH) : 0f;
                textSizeSp = target;
                updateMetrics();
                scrollPx = scrollRows * cellH;
                clampScroll();
                notifyGrid();
                uiDirty = true;
                invalidate();
            }
            return true;
        }

        @Override
        public void onScaleEnd(ScaleGestureDetector detector) {
            scaling = false;
            if (Math.abs(textSizeSp - startSp) > 0.05f) {
                notifyGrid();
            }
        }
    }

    private final class TermInputConnection extends BaseInputConnection {
        private final StringBuilder composing = new StringBuilder();

        TermInputConnection() {
            super(TermView.this, true);
            Editable ed = getEditable();
            if (ed != null) Selection.setSelection(ed, 0);
        }

        boolean hasComposing() {
            return composing.length() > 0;
        }

        void clearState() {
            composing.setLength(0);
            Editable ed = getEditable();
            if (ed != null) {
                removeComposingSpans(ed);
                if (ed.length() > 0) ed.clear();
                Selection.setSelection(ed, 0);
            }
        }

        @Override
        public boolean setComposingText(CharSequence text, int newCursorPosition) {
            CharSequence t = (text == null) ? "" : text;
            if ((modCtrl || modAlt) && composing.length() == 0 && t.length() > 0) {
                int cp = Character.codePointAt(t, 0);
                boolean c = modCtrl;
                boolean a = modAlt;
                modCtrl = false;
                modAlt = false;
                sendCharWithModifiers(cp, c, a);
                resetScrollOnInput();
                clearState();
                InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.restartInput(TermView.this);
                return true;
            }
            applyComposingDiff(t, false);
            return super.setComposingText(t, newCursorPosition);
        }

        @Override
        public boolean commitText(CharSequence text, int newCursorPosition) {
            CharSequence t = (text == null) ? "" : text;
            if ((modCtrl || modAlt) && composing.length() == 0 && t.length() > 0) {
                int cp = Character.codePointAt(t, 0);
                int cc = Character.charCount(cp);
                boolean c = modCtrl;
                boolean a = modAlt;
                modCtrl = false;
                modAlt = false;
                sendCharWithModifiers(cp, c, a);
                if (cc < t.length()) {
                    sendPlainText(t.subSequence(cc, t.length()));
                }
                resetScrollOnInput();
                clearState();
                return true;
            }

            applyComposingDiff(t, true);
            if (containsNewline(t)) {
                clearState();
                return true;
            }
            boolean ok = super.commitText(t, newCursorPosition);
            trimEditableIfIdle();
            return ok;
        }

        @Override
        public boolean finishComposingText() {
            composing.setLength(0);
            return super.finishComposingText();
        }

        @Override
        public boolean setComposingRegion(int start, int end) {
            boolean ok = super.setComposingRegion(start, end);
            syncComposingFromEditable();
            return ok;
        }

        @Override
        public boolean deleteSurroundingText(int beforeLength, int afterLength) {
            int before = Math.max(0, beforeLength);
            int after = Math.max(0, afterLength);
            if (before == 0 && after == 0) {
                return super.deleteSurroundingText(0, 0);
            }
            if (before == 1 && after == 0 && (modCtrl || modAlt)) {
                key("backspace", false, false);
                super.deleteSurroundingText(1, 0);
                syncComposingFromEditable();
                return true;
            }

            int delBefore = before;
            int delAfter = after;
            Editable ed = getEditable();
            if (ed != null) {
                int selStart = Selection.getSelectionStart(ed);
                int selEnd = Selection.getSelectionEnd(ed);
                if (selStart >= 0 && before > 0) {
                    int s = Math.max(0, selStart - before);
                    int availChars = selStart - s;
                    delBefore = Character.codePointCount(ed, s, selStart) + (before - availChars);
                }
                if (selEnd >= 0 && after > 0) {
                    int e = Math.min(ed.length(), selEnd + after);
                    int availChars = e - selEnd;
                    delAfter = Character.codePointCount(ed, selEnd, e) + (after - availChars);
                }
            }

            if (delBefore > 0) sendBackspaces(delBefore);
            if (delAfter > 0) sendForwardDeletes(delAfter);
            resetScrollOnInput();

            boolean ok = super.deleteSurroundingText(before, after);
            syncComposingFromEditable();
            return ok;
        }

        @Override
        public boolean deleteSurroundingTextInCodePoints(int beforeLength, int afterLength) {
            int before = Math.max(0, beforeLength);
            int after = Math.max(0, afterLength);
            if (before == 0 && after == 0) {
                return super.deleteSurroundingTextInCodePoints(0, 0);
            }
            if (before == 1 && after == 0 && (modCtrl || modAlt)) {
                key("backspace", false, false);
                super.deleteSurroundingTextInCodePoints(1, 0);
                syncComposingFromEditable();
                return true;
            }

            if (before > 0) sendBackspaces(before);
            if (after > 0) sendForwardDeletes(after);
            resetScrollOnInput();

            boolean ok = super.deleteSurroundingTextInCodePoints(before, after);
            syncComposingFromEditable();
            return ok;
        }

        @Override
        public boolean performEditorAction(int actionCode) {
            if (actionCode == EditorInfo.IME_ACTION_UNSPECIFIED
                    || actionCode == EditorInfo.IME_ACTION_DONE
                    || actionCode == EditorInfo.IME_ACTION_GO
                    || actionCode == EditorInfo.IME_ACTION_SEND
                    || actionCode == EditorInfo.IME_ACTION_SEARCH
                    || actionCode == EditorInfo.IME_ACTION_NEXT) {
                key("enter", false, false);
                return true;
            }
            return super.performEditorAction(actionCode);
        }

        @Override
        public boolean sendKeyEvent(KeyEvent event) {
            if (event == null) return false;
            int code = event.getKeyCode();
            if (isSystemOrModifierKey(code)) {
                return super.sendKeyEvent(event);
            }
            int action = event.getAction();
            if (action == KeyEvent.ACTION_DOWN) {
                if (handleKeyDown(code, event)) return true;
                return super.sendKeyEvent(event);
            }
            if (action == KeyEvent.ACTION_UP) {
                if (isHandledKeyEvent(code, event)) return true;
                return super.sendKeyEvent(event);
            }
            if (action == KeyEvent.ACTION_MULTIPLE) {
                if (onKeyMultiple(code, event.getRepeatCount(), event)) return true;
                return super.sendKeyEvent(event);
            }
            return super.sendKeyEvent(event);
        }

        private void applyComposingDiff(CharSequence next, boolean commit) {
            int oldLen = composing.length();
            int newLen = next.length();
            int common = 0;
            while (common < oldLen && common < newLen && composing.charAt(common) == next.charAt(common)) {
                common++;
            }
            if (common > 0 && Character.isHighSurrogate(composing.charAt(common - 1))) {
                common--;
            }

            if (common < oldLen) {
                int delCp = Character.codePointCount(composing, common, oldLen);
                sendBackspaces(delCp);
            }
            if (common < newLen) {
                sendPlainText(next.subSequence(common, newLen));
            }
            if (common < oldLen || common < newLen) {
                resetScrollOnInput();
            }

            composing.setLength(0);
            if (!commit) {
                composing.append(next);
            }
        }

        private void syncComposingFromEditable() {
            composing.setLength(0);
            Editable ed = getEditable();
            if (ed == null) return;
            int cs = getComposingSpanStart(ed);
            int ce = getComposingSpanEnd(ed);
            if (cs >= 0 && ce > cs && ce <= ed.length()) {
                composing.append(ed, cs, ce);
            }
        }

        private void trimEditableIfIdle() {
            Editable ed = getEditable();
            if (ed != null && ed.length() > 128 && getComposingSpanStart(ed) < 0) {
                int cut = ed.length() - 64;
                if (cut > 0 && Character.isLowSurrogate(ed.charAt(cut))) cut++;
                if (cut > 0 && cut < ed.length()) {
                    ed.delete(0, cut);
                }
            }
        }

        private boolean containsNewline(CharSequence cs) {
            for (int i = 0; i < cs.length(); i++) {
                char c = cs.charAt(i);
                if (c == '\n' || c == '\r') return true;
            }
            return false;
        }
    }

    private static int[] buildPalette() {
        int[] p = new int[256];
        // 0..7 standard ANSI (harmonized with Sith crimson theme)
        p[0] = T.CARD;       // black
        p[1] = T.CRIMSON;    // red
        p[2] = T.GREEN;      // green
        p[3] = 0xFFE8B84B;   // yellow
        p[4] = 0xFF5A8DEE;   // blue
        p[5] = 0xFFD45BA8;   // magenta
        p[6] = 0xFF4CC9D0;   // cyan
        p[7] = 0xFFE5D2D6;   // white
        // 8..15 bright ANSI
        p[8] = 0xFF845E67;   // bright black
        p[9] = T.EMBER;      // bright red
        p[10] = 0xFF74E6A8;  // bright green
        p[11] = 0xFFF7D572;  // bright yellow
        p[12] = 0xFF82AEFF;  // bright blue
        p[13] = 0xFFED84C8;  // bright magenta
        p[14] = 0xFF7CE6EC;  // bright cyan
        p[15] = T.INK;       // bright white
        // 16..231 6x6x6 xterm color cube
        int[] lv = {0, 95, 135, 175, 215, 255};
        for (int i = 0; i < 216; i++) {
            int r = lv[i / 36];
            int g = lv[(i / 6) % 6];
            int b = lv[i % 6];
            p[16 + i] = 0xFF000000 | (r << 16) | (g << 8) | b;
        }
        // 232..255 grayscale ramp
        for (int i = 0; i < 24; i++) {
            int v = 8 + i * 10;
            p[232 + i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        return p;
    }

    private static int box(int l, int r, int u, int d) {
        return l | (r << 2) | (u << 4) | (d << 6);
    }

    private static int[] buildBoxTable() {
        return new int[]{
                // 2500..250F
                box(1, 1, 0, 0), box(2, 2, 0, 0), box(0, 0, 1, 1), box(0, 0, 2, 2),
                DASH_H | 3, DASH_H | 3 | HEAVY, DASH_V | 3, DASH_V | 3 | HEAVY,
                DASH_H | 4, DASH_H | 4 | HEAVY, DASH_V | 4, DASH_V | 4 | HEAVY,
                box(0, 1, 0, 1), box(0, 2, 0, 1), box(0, 1, 0, 2), box(0, 2, 0, 2),
                // 2510..251F
                box(1, 0, 0, 1), box(2, 0, 0, 1), box(1, 0, 0, 2), box(2, 0, 0, 2),
                box(0, 1, 1, 0), box(0, 2, 1, 0), box(0, 1, 2, 0), box(0, 2, 2, 0),
                box(1, 0, 1, 0), box(2, 0, 1, 0), box(1, 0, 2, 0), box(2, 0, 2, 0),
                box(0, 1, 1, 1), box(0, 2, 1, 1), box(0, 1, 2, 1), box(0, 1, 1, 2),
                // 2520..252F
                box(0, 1, 2, 2), box(0, 2, 2, 1), box(0, 2, 1, 2), box(0, 2, 2, 2),
                box(1, 0, 1, 1), box(2, 0, 1, 1), box(1, 0, 2, 1), box(1, 0, 1, 2),
                box(1, 0, 2, 2), box(2, 0, 2, 1), box(2, 0, 1, 2), box(2, 0, 2, 2),
                box(1, 1, 0, 1), box(2, 1, 0, 1), box(1, 2, 0, 1), box(2, 2, 0, 1),
                // 2530..253F
                box(1, 1, 0, 2), box(2, 1, 0, 2), box(1, 2, 0, 2), box(2, 2, 0, 2),
                box(1, 1, 1, 0), box(2, 1, 1, 0), box(1, 2, 1, 0), box(2, 2, 1, 0),
                box(1, 1, 2, 0), box(2, 1, 2, 0), box(1, 2, 2, 0), box(2, 2, 2, 0),
                box(1, 1, 1, 1), box(2, 1, 1, 1), box(1, 2, 1, 1), box(2, 2, 1, 1),
                // 2540..254F
                box(1, 1, 2, 1), box(1, 1, 1, 2), box(1, 1, 2, 2), box(2, 1, 2, 1),
                box(1, 2, 2, 1), box(2, 1, 1, 2), box(1, 2, 1, 2), box(2, 2, 2, 1),
                box(2, 2, 1, 2), box(2, 1, 2, 2), box(1, 2, 2, 2), box(2, 2, 2, 2),
                DASH_H | 2, DASH_H | 2 | HEAVY, DASH_V | 2, DASH_V | 2 | HEAVY,
                // 2550..255F
                box(3, 3, 0, 0), box(0, 0, 3, 3), box(0, 3, 0, 1), box(0, 1, 0, 3),
                box(0, 3, 0, 3), box(3, 0, 0, 1), box(1, 0, 0, 3), box(3, 0, 0, 3),
                box(0, 3, 1, 0), box(0, 1, 3, 0), box(0, 3, 3, 0), box(3, 0, 1, 0),
                box(1, 0, 3, 0), box(3, 0, 3, 0), box(0, 3, 1, 1), box(0, 1, 3, 3),
                // 2560..256F
                box(0, 3, 3, 3), box(3, 0, 1, 1), box(1, 0, 3, 3), box(3, 0, 3, 3),
                box(3, 3, 0, 1), box(1, 1, 0, 3), box(3, 3, 0, 3), box(3, 3, 1, 0),
                box(1, 1, 3, 0), box(3, 3, 3, 0), box(3, 3, 1, 1), box(1, 1, 3, 3),
                box(3, 3, 3, 3), ARC | 0, ARC | 1, ARC | 2,
                // 2570..257F
                ARC | 3, DIAG | 1, DIAG | 2, DIAG | 3,
                box(1, 0, 0, 0), box(0, 0, 1, 0), box(0, 1, 0, 0), box(0, 0, 0, 1),
                box(2, 0, 0, 0), box(0, 0, 2, 0), box(0, 2, 0, 0), box(0, 0, 0, 2),
                box(1, 2, 0, 0), box(0, 0, 1, 2), box(2, 1, 0, 0), box(0, 0, 2, 1)
        };
    }
}
