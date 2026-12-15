package com.sith.os;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Tabbed Linux terminal sheet. Sessions stay alive when the sheet is hidden. */
final class TermSheet extends FrameLayout implements Live {
    private static final String[][] PRESETS = {
        {"Shell", ""},
        {"Claude", "claude"},
        {"agy", "agy"},
        {"Codex", "codex"},
        {"Sith Empire", "if type sith-empire >/dev/null 2>&1; then sith-empire; elif [ -d \"$HOME/sith-empire\" ]; then ls -la \"$HOME/sith-empire\"; elif [ -d \"$HOME/sith-os\" ]; then ls -la \"$HOME/sith-os\"; else echo 'Sith Empire not found'; fi"}
    };

    private static final String OMALAUNCHER_PKG = "dev.omalauncher";

    private final Context ctx;
    private final Host host;

    private final LinearLayout body;
    private final LinearLayout tabStrip;
    private final HorizontalScrollView tabScroll;
    private final HorizontalScrollView launchBar;
    private final View launchDivider;
    private final FrameLayout stage;
    private final TermView termView;
    private final LinearLayout emptyHint;
    private final LinearLayout asleepCard;
    private final TextView asleepDetail;
    private final LinearLayout endedBar;
    private final TextView endedLabel;

    private TextView ctrlPill, altPill;
    private boolean ctrlSticky, altSticky;

    private final List<Tab> tabs = new ArrayList<>();
    private Tab active;
    private int lastCols = 80, lastRows = 24;
    private int inLeft, inTop, inRight, inBottom;
    private boolean visible;
    private int savedSoftInput = -1;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
        new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
                if (Store.TERM_SIZE.equals(key)) applyTermSize();
            }
        };

    private final TermView.Keys termKeys = new TermView.Keys() {
        @Override public void send(byte[] b) {
            if (b == null || b.length == 0) return;
            if (active == null) return;
            if (!active.started) {
                startTab(active, "Shell", "");
            } else if (active.showLaunch) {
                active.showLaunch = false;
                updateLaunchBar();
            }
            active.client.send(b);
            if (ctrlSticky || altSticky) clearModifiers();
        }

        @Override public void grid(int cols, int rows) {
            if (cols <= 0 || rows <= 0) return;
            lastCols = cols;
            lastRows = rows;
            if (active != null && active.emulator != null) {
                if (active.emulator.cols() != cols || active.emulator.rows() != rows) {
                    active.emulator.resize(cols, rows);
                }
                if (active.started && active.client != null) {
                    active.client.resize(cols, rows);
                }
            }
        }
    };

    TermSheet(Context c, Host h) {
        super(c);
        this.ctx = c;
        this.host = h;

        // Inner container holds T.VOID so reopening the sheet never turns transparent.
        body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackgroundColor(T.VOID);
        addView(body, new FrameLayout.LayoutParams(-1, -1));

        // 1. Top tab bar
        LinearLayout topBar = new LinearLayout(c);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(T.CARD);
        topBar.setPadding(T.dp(8), T.dp(4), T.dp(8), T.dp(4));
        body.addView(topBar, new LinearLayout.LayoutParams(-1, T.dp(56)));

        tabScroll = new HorizontalScrollView(c);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        tabStrip = new LinearLayout(c);
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabStrip.setGravity(Gravity.CENTER_VERTICAL);
        tabScroll.addView(tabStrip, new FrameLayout.LayoutParams(-2, -1));
        topBar.addView(tabScroll, new LinearLayout.LayoutParams(0, -1, 1f));

        View addBtn = iconButton("plus", T.INK, "New terminal tab", new Runnable() {
            @Override public void run() { addLauncherTab(); }
        });
        topBar.addView(addBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        View hideBtn = iconButton("close", T.DIM, "Hide terminal", new Runnable() {
            @Override public void run() { host.dismiss(); }
        });
        topBar.addView(hideBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        body.addView(divider(), new LinearLayout.LayoutParams(-1, Math.max(1, T.dp(1))));

        // 2. Launch row (shown on a new tab)
        launchBar = buildLaunchBar();
        body.addView(launchBar, new LinearLayout.LayoutParams(-1, -2));
        launchDivider = divider();
        body.addView(launchDivider, new LinearLayout.LayoutParams(-1, Math.max(1, T.dp(1))));

        // 3. Stage: TermView + overlays (empty new-tab prompt, asleep card, ended banner)
        stage = new FrameLayout(c);
        stage.setBackgroundColor(T.VOID);
        body.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        termView = new TermView(c);
        stage.addView(termView, new FrameLayout.LayoutParams(-1, -1));

        emptyHint = buildEmptyHint();
        FrameLayout.LayoutParams ehLp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        stage.addView(emptyHint, ehLp);

        asleepDetail = T.text(c, "", 12, T.DIM);
        asleepCard = buildAsleepCard();
        FrameLayout.LayoutParams acLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        acLp.setMargins(T.dp(24), T.dp(16), T.dp(24), T.dp(16));
        stage.addView(asleepCard, acLp);

        endedLabel = T.text(c, "Session ended", 13, T.INK);
        endedBar = buildEndedBar();
        FrameLayout.LayoutParams ebLp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        ebLp.setMargins(T.dp(16), T.dp(8), T.dp(16), T.dp(8));
        stage.addView(endedBar, ebLp);

        // 4. Key row above the keyboard
        body.addView(divider(), new LinearLayout.LayoutParams(-1, Math.max(1, T.dp(1))));
        body.addView(buildKeyRow(), new LinearLayout.LayoutParams(-1, T.dp(52)));

        applyTermSize();
        applyInsetsPadding();
    }

    void open(String title, String command) {
        String cmd = command == null ? "" : command.trim();
        String label = (title == null || title.trim().isEmpty()) ? (cmd.isEmpty() ? "Shell" : cmd) : title.trim();

        // Reopening plain Shell while sessions are alive returns to the active session.
        if (cmd.isEmpty() && !tabs.isEmpty()) {
            selectTab(active != null ? active : tabs.get(0));
            return;
        }

        Tab t = createTab(label);
        t.showLaunch = false; // a plain shell starts at once; the launch row is for the plus
        tabs.add(t);
        selectTab(t);
        startTab(t, label, cmd);
        if (visible) termView.showKeyboard();
    }

    boolean back() {
        if (active != null && !active.started && tabs.size() > 1) {
            closeTab(active);
            return true;
        }
        return false;
    }

    @Override public void onShow() {
        visible = true;
        host.store().onChange(prefListener);
        applyTermSize();
        setAdjustResize(true);
        WindowInsets wi = getRootWindowInsets();
        if (wi != null) consumeInsets(wi);
        requestApplyInsets();

        if (tabs.isEmpty()) {
            addLauncherTab();
        } else {
            selectTab(active != null ? active : tabs.get(0));
        }
        if (active != null && active.started) {
            termView.refresh();
            termView.requestFocus();
            postDelayed(() -> { if (visible && active != null && active.started) termView.showKeyboard(); }, 360); // once it has slid in
        }
    }

    @Override public void onHide() {
        visible = false;
        host.store().off(prefListener);
        setAdjustResize(false);
        clearModifiers();
    }

    @Override public void onApps() {
        // Launch lookup checks PackageManager / Host.apps() on tap.
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestApplyInsets();
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
        consumeInsets(in);
        return super.onApplyWindowInsets(in);
    }

    private void consumeInsets(WindowInsets in) {
        if (in == null) return;
        int l, t, r, b;
        if (Build.VERSION.SDK_INT >= 30) {
            Insets sys = in.getInsets(WindowInsets.Type.systemBars());
            Insets ime = in.getInsets(WindowInsets.Type.ime());
            l = sys.left;
            t = sys.top;
            r = sys.right;
            b = Math.max(sys.bottom, ime.bottom);
        } else {
            l = in.getSystemWindowInsetLeft();
            t = in.getSystemWindowInsetTop();
            r = in.getSystemWindowInsetRight();
            b = in.getSystemWindowInsetBottom();
        }
        if (l != inLeft || t != inTop || r != inRight || b != inBottom) {
            inLeft = l;
            inTop = t;
            inRight = r;
            inBottom = b;
            applyInsetsPadding();
        }
    }

    private void applyInsetsPadding() {
        int top = Math.max(inTop, host.insetTop());
        int bottom = Math.max(inBottom, host.insetBottom());
        body.setPadding(inLeft, top, inRight, bottom);
    }

    private void setAdjustResize(boolean enable) {
        Activity a = host.activity();
        if (a == null) return;
        Window w = a.getWindow();
        if (w == null) return;
        if (enable) {
            if (savedSoftInput < 0) savedSoftInput = w.getAttributes().softInputMode;
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED);
        } else if (savedSoftInput >= 0) {
            w.setSoftInputMode(savedSoftInput);
            savedSoftInput = -1;
        }
    }

    private void applyTermSize() {
        int sp = host.store().get(Store.TERM_SIZE, 13);
        if (sp < 10) sp = 10;
        if (sp > 24) sp = 24;
        termView.textSize(sp);
    }

    private HorizontalScrollView buildLaunchBar() {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setBackgroundColor(T.CARD);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(T.dp(16), T.dp(6), T.dp(16), T.dp(6));
        scroll.addView(row, new FrameLayout.LayoutParams(-2, -2));

        for (int i = 0; i < PRESETS.length; i++) {
            final String name = PRESETS[i][0];
            final String cmd = PRESETS[i][1];

            FrameLayout hit = new FrameLayout(ctx);
            hit.setMinimumHeight(T.dp(48));

            TextView pill = T.text(ctx, name, 13, T.INK);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(T.dp(14), T.dp(8), T.dp(14), T.dp(8));
            pill.setBackground(i == 0 ? T.hot(18) : T.plate(18));
            FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(-2, T.dp(36), Gravity.CENTER);
            hit.addView(pill, pLp);

            T.tap(hit, new Runnable() {
                @Override public void run() { launchPreset(name, cmd); }
            });

            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-2, T.dp(48));
            if (i > 0) hLp.leftMargin = T.dp(8);
            row.addView(hit, hLp);
        }
        return scroll;
    }

    private LinearLayout buildEmptyHint() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(T.dp(24), T.dp(16), T.dp(24), T.dp(16));

        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new Glyph("terminal", T.CRIMSON));
        box.addView(icon, new LinearLayout.LayoutParams(T.dp(32), T.dp(32)));

        TextView title = T.text(ctx, "New terminal tab", 16, T.INK);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(-2, -2);
        tLp.topMargin = T.dp(12);
        box.addView(title, tLp);

        TextView sub = T.text(ctx, "Pick a session above to begin.", 13, T.DIM);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-2, -2);
        sLp.topMargin = T.dp(4);
        box.addView(sub, sLp);

        return box;
    }

    private LinearLayout buildAsleepCard() {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(24), T.dp(24), T.dp(24), T.dp(24));
        card.setVisibility(GONE);

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new Glyph("terminal", T.CRIMSON));
        header.addView(icon, new LinearLayout.LayoutParams(T.dp(26), T.dp(26)));

        TextView title = T.heading(ctx, "Linux is asleep", 20);
        LinearLayout.LayoutParams tlLp = new LinearLayout.LayoutParams(-2, -2);
        tlLp.leftMargin = T.dp(12);
        header.addView(title, tlLp);

        TextView explain = T.text(
            ctx,
            "The local Linux terminal bridge is not running yet. Open Omalauncher to wake Linux, then retry.",
            14,
            T.DIM
        );
        LinearLayout.LayoutParams exLp = new LinearLayout.LayoutParams(-1, -2);
        exLp.topMargin = T.dp(12);
        card.addView(explain, exLp);

        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, -2);
        dLp.topMargin = T.dp(8);
        asleepDetail.setVisibility(GONE);
        card.addView(asleepDetail, dLp);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(-1, -2);
        actLp.topMargin = T.dp(20);
        card.addView(actions, actLp);

        final TextView wakeBtn = T.text(ctx, "Open Omalauncher", 14, T.INK);
        wakeBtn.setGravity(Gravity.CENTER);
        wakeBtn.setBackground(T.hot(18));
        wakeBtn.setPadding(T.dp(12), 0, T.dp(12), 0);
        T.tap(wakeBtn, new Runnable() {
            @Override public void run() { openOmalauncher(wakeBtn); }
        });
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        actions.addView(wakeBtn, wLp);

        TextView retryBtn = T.text(ctx, "Retry", 14, T.INK);
        retryBtn.setGravity(Gravity.CENTER);
        retryBtn.setBackground(T.plate(18));
        retryBtn.setPadding(T.dp(16), 0, T.dp(16), 0);
        T.tap(retryBtn, new Runnable() {
            @Override public void run() { retryActiveTab(); }
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, T.dp(48));
        rLp.leftMargin = T.dp(10);
        retryBtn.setMinWidth(T.dp(88));
        actions.addView(retryBtn, rLp);

        return card;
    }

    private LinearLayout buildEndedBar() {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(T.plate(18));
        bar.setPadding(T.dp(16), T.dp(6), T.dp(8), T.dp(6));
        bar.setVisibility(GONE);

        endedLabel.setSingleLine(true);
        endedLabel.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(endedLabel, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView restartBtn = T.text(ctx, "Restart", 14, T.INK);
        restartBtn.setGravity(Gravity.CENTER);
        restartBtn.setBackground(T.hot(18));
        restartBtn.setPadding(T.dp(16), 0, T.dp(16), 0);
        T.tap(restartBtn, new Runnable() {
            @Override public void run() { retryActiveTab(); }
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-2, T.dp(48));
        rLp.leftMargin = T.dp(8);
        bar.addView(restartBtn, rLp);

        return bar;
    }

    private HorizontalScrollView buildKeyRow() {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setBackgroundColor(T.CARD);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(T.dp(8), T.dp(2), T.dp(8), T.dp(2));
        scroll.addView(row, new FrameLayout.LayoutParams(-2, -1));

        addKey(row, "Esc", "Escape", new Runnable() {
            @Override public void run() { sendSpecialKey("esc"); }
        });
        addKey(row, "Tab", "Tab", new Runnable() {
            @Override public void run() { sendSpecialKey("tab"); }
        });
        ctrlPill = addKey(row, "Ctrl", "Control modifier", new Runnable() {
            @Override public void run() {
                ctrlSticky = !ctrlSticky;
                syncModifiers();
            }
        });
        altPill = addKey(row, "Alt", "Alt modifier", new Runnable() {
            @Override public void run() {
                altSticky = !altSticky;
                syncModifiers();
            }
        });
        addKey(row, "\u2190", "Left arrow", new Runnable() {
            @Override public void run() { sendSpecialKey("left"); }
        });
        addKey(row, "\u2193", "Down arrow", new Runnable() {
            @Override public void run() { sendSpecialKey("down"); }
        });
        addKey(row, "\u2191", "Up arrow", new Runnable() {
            @Override public void run() { sendSpecialKey("up"); }
        });
        addKey(row, "\u2192", "Right arrow", new Runnable() {
            @Override public void run() { sendSpecialKey("right"); }
        });
        addKey(row, "/", "Slash", new Runnable() {
            @Override public void run() { sendCharKey('/'); }
        });
        addKey(row, "-", "Hyphen", new Runnable() {
            @Override public void run() { sendCharKey('-'); }
        });
        addKey(row, "|", "Pipe", new Runnable() {
            @Override public void run() { sendCharKey('|'); }
        });
        addKey(row, "~", "Tilde", new Runnable() {
            @Override public void run() { sendCharKey('~'); }
        });
        addKey(row, "Paste", "Paste clipboard", new Runnable() {
            @Override public void run() {
                if (active != null && active.started) {
                    termView.paste();
                    if (ctrlSticky || altSticky) clearModifiers();
                }
            }
        });

        return scroll;
    }

    private TextView addKey(LinearLayout row, String label, String desc, Runnable action) {
        FrameLayout hit = new FrameLayout(ctx);
        hit.setContentDescription(desc);

        TextView pill = T.text(ctx, label, 13, T.INK);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(T.plate(14));
        pill.setPadding(T.dp(12), 0, T.dp(12), 0);
        pill.setMinWidth(T.dp(42));
        hit.addView(pill, new FrameLayout.LayoutParams(-2, T.dp(38), Gravity.CENTER));

        T.tap(hit, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, T.dp(48));
        lp.leftMargin = T.dp(2);
        lp.rightMargin = T.dp(2);
        hit.setMinimumWidth(T.dp(48));
        row.addView(hit, lp);
        return pill;
    }

    private View iconButton(String glyphId, int color, String desc, Runnable action) {
        FrameLayout hit = new FrameLayout(ctx);
        hit.setContentDescription(desc);

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(new Glyph(glyphId, color));
        hit.addView(iv, new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));

        T.tap(hit, action);
        return hit;
    }

    private View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(T.LINE);
        return v;
    }

    private void sendSpecialKey(String name) {
        if (active == null) return;
        if (!active.started) startTab(active, "Shell", "");
        if (active.showLaunch) {
            active.showLaunch = false;
            updateLaunchBar();
        }
        boolean c = ctrlSticky, a = altSticky;
        clearModifiers();
        termView.key(name, c, a);
    }

    private void sendCharKey(char ch) {
        if (active == null) return;
        if (!active.started) startTab(active, "Shell", "");
        if (active.showLaunch) {
            active.showLaunch = false;
            updateLaunchBar();
        }
        boolean c = ctrlSticky, a = altSticky;
        clearModifiers();
        int b = ch;
        if (c) {
            if (ch == '/' || ch == '-') b = 0x1F;
            else if (ch == '|') b = 0x1C;
            else if (ch == '~') b = 0x1E;
            else b = ch & 0x1F;
        }
        byte[] data = a ? new byte[] { 0x1B, (byte) b } : new byte[] { (byte) b };
        active.client.send(data);
    }

    private void syncModifiers() {
        if (ctrlPill != null) ctrlPill.setBackground(ctrlSticky ? T.hot(14) : T.plate(14));
        if (altPill != null) altPill.setBackground(altSticky ? T.hot(14) : T.plate(14));
        termView.setModifiers(ctrlSticky, altSticky);
    }

    private void clearModifiers() {
        ctrlSticky = false;
        altSticky = false;
        syncModifiers();
    }

    private void addLauncherTab() {
        Tab t = createTab("New tab");
        t.showLaunch = true;
        tabs.add(t);
        selectTab(t);
        tabScroll.post(new Runnable() {
            @Override public void run() { tabScroll.fullScroll(View.FOCUS_RIGHT); }
        });
    }

    private void launchPreset(String title, String command) {
        if (active == null) {
            open(title, command);
            return;
        }
        if (!active.started) {
            active.showLaunch = false;
            startTab(active, title, command);
        } else if (active.showLaunch) {
            // Fresh initial Shell tab before user input: switch it to the chosen preset.
            active.showLaunch = false;
            if (command.isEmpty() && active.command.isEmpty()
                    && (active.state == TermClient.UP || active.state == TermClient.CONNECTING)) {
                updateLaunchBar();
            } else {
                startTab(active, title, command);
            }
        } else {
            open(title, command);
            return;
        }
        if (visible) termView.showKeyboard();
    }

    private TermEmulator makeEmulator(final Tab t) {
        return new TermEmulator(lastCols, lastRows, new TermEmulator.Out() {
            @Override public void send(byte[] b) {
                if (t.client != null && b != null && b.length > 0) t.client.send(b);
            }

            @Override public void title(final String titleText) {
                if (titleText == null || titleText.trim().isEmpty()) return;
                post(new Runnable() {
                    @Override public void run() {
                        if (!tabs.contains(t)) return;
                        t.title = titleText.trim();
                        rebuildTabs();
                    }
                });
            }

            @Override public void bell() {
                if (visible && t == active) T.tick(TermSheet.this);
            }

            @Override public void clipboard(final String text) {
                if (text == null) return;
                try {
                    ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Terminal", text));
                } catch (RuntimeException ignored) {}
            }
        });
    }

    private Tab createTab(String title) {
        final Tab t = new Tab();
        t.title = title;
        t.command = "";
        t.emulator = makeEmulator(t);
        t.client = new TermClient(ctx, new TermClient.Listener() {
            @Override public void state(int s, String message) {
                if (!tabs.contains(t)) return;
                t.state = s;
                t.statusMsg = message == null ? "" : message;
                if (s == TermClient.UP) t.everUp = true;
                rebuildTabs();
                if (t == active) updateStageState();
            }

            @Override public void data(byte[] b, int len) {
                if (!tabs.contains(t) || b == null || len <= 0) return;
                t.emulator.feed(b, 0, len);
                if (visible && t == active) termView.refresh();
            }
        });
        return t;
    }

    private void startTab(Tab t, String title, String command) {
        t.title = title;
        t.command = command == null ? "" : command;
        t.started = true;
        t.everUp = false;
        t.state = TermClient.CONNECTING;
        t.statusMsg = "Connecting…";
        t.emulator = makeEmulator(t);
        if (t == active) {
            termView.attach(t.emulator, termKeys);
            termView.refresh();
        }
        t.client.open(t.command, lastCols, lastRows);
        rebuildTabs();
        if (t == active) updateStageState();
    }

    private void retryActiveTab() {
        if (active == null || !active.started) return;
        active.everUp = false;
        active.state = TermClient.CONNECTING;
        active.statusMsg = "Connecting…";
        active.client.open(active.command, lastCols, lastRows);
        rebuildTabs();
        updateStageState();
    }

    private void selectTab(Tab t) {
        if (t == null) return;
        active = t;
        termView.attach(t.emulator, termKeys);
        if (lastCols > 0 && lastRows > 0
                && (t.emulator.cols() != lastCols || t.emulator.rows() != lastRows)) {
            t.emulator.resize(lastCols, lastRows);
            if (t.started && (t.state == TermClient.UP || t.state == TermClient.CONNECTING)) {
                t.client.resize(lastCols, lastRows);
            }
        }
        termView.refresh();
        rebuildTabs();
        updateLaunchBar();
        updateStageState();
    }

    private void closeTab(Tab t) {
        int idx = tabs.indexOf(t);
        if (idx < 0) return;
        tabs.remove(idx);
        if (t.client != null) t.client.close();
        if (tabs.isEmpty()) {
            active = null;
            addLauncherTab();
        } else if (t == active) {
            selectTab(tabs.get(Math.min(idx, tabs.size() - 1)));
        } else {
            rebuildTabs();
        }
    }

    private void rebuildTabs() {
        tabStrip.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final Tab t = tabs.get(i);
            boolean isSel = (t == active);

            FrameLayout hit = new FrameLayout(ctx);

            LinearLayout pill = new LinearLayout(ctx);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setBackground(isSel ? T.hot(18) : T.plate(18));
            pill.setPadding(T.dp(12), 0, 0, 0);

            View dot = new View(ctx);
            GradientDrawable dg = new GradientDrawable();
            dg.setShape(GradientDrawable.OVAL);
            int dotColor = !t.started ? T.DIM
                    : t.state == TermClient.UP ? T.GREEN
                    : t.state == TermClient.CONNECTING ? T.EMBER
                    : T.DIM;
            dg.setColor(dotColor);
            dot.setBackground(dg);
            pill.addView(dot, new LinearLayout.LayoutParams(T.dp(6), T.dp(6)));

            TextView name = T.text(ctx, t.title, 13, isSel ? T.INK : T.DIM);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(T.dp(112));
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-2, -2);
            nLp.leftMargin = T.dp(6);
            pill.addView(name, nLp);

            FrameLayout closeHit = new FrameLayout(ctx);
            closeHit.setContentDescription("Close tab " + t.title);
            ImageView closeIv = new ImageView(ctx);
            closeIv.setImageDrawable(new Glyph("close", isSel ? T.INK : T.DIM));
            closeHit.addView(closeIv, new FrameLayout.LayoutParams(T.dp(14), T.dp(14), Gravity.CENTER));
            T.tap(closeHit, new Runnable() {
                @Override public void run() { closeTab(t); }
            });
            pill.addView(closeHit, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

            hit.addView(pill, new FrameLayout.LayoutParams(-2, T.dp(48), Gravity.CENTER_VERTICAL));
            T.tap(hit, new Runnable() {
                @Override public void run() { selectTab(t); }
            });

            LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(-2, T.dp(48));
            if (i > 0) hLp.leftMargin = T.dp(6);
            tabStrip.addView(hit, hLp);
        }
    }

    private void updateLaunchBar() {
        boolean asleep = active != null && active.started && active.state == TermClient.GONE && !active.everUp;
        boolean show = active != null && !asleep && (!active.started || active.showLaunch);
        int vis = show ? VISIBLE : GONE;
        launchBar.setVisibility(vis);
        launchDivider.setVisibility(vis);
    }

    private void updateStageState() {
        updateLaunchBar();
        if (active == null || !active.started) {
            termView.setVisibility(INVISIBLE);
            emptyHint.setVisibility(VISIBLE);
            hideAnimated(asleepCard);
            endedBar.setVisibility(GONE);
            return;
        }

        emptyHint.setVisibility(GONE);
        if (active.state == TermClient.GONE && !active.everUp) {
            termView.setVisibility(INVISIBLE);
            endedBar.setVisibility(GONE);
            String msg = active.statusMsg;
            if (msg != null && !msg.isEmpty() && !"Linux is asleep".equals(msg)) {
                asleepDetail.setText(msg);
                asleepDetail.setVisibility(VISIBLE);
            } else {
                asleepDetail.setVisibility(GONE);
            }
            showAnimated(asleepCard);
        } else {
            termView.setVisibility(VISIBLE);
            hideAnimated(asleepCard);
            if (active.state == TermClient.GONE) {
                String msg = (active.statusMsg == null || active.statusMsg.isEmpty())
                        ? "Session ended" : active.statusMsg;
                endedLabel.setText(msg);
                endedBar.setVisibility(VISIBLE);
            } else {
                endedBar.setVisibility(GONE);
            }
        }
    }

    private void showAnimated(View v) {
        if (v.getVisibility() == VISIBLE) return;
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(T.dp(10));
        v.setVisibility(VISIBLE);
        v.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(T.OUT).start();
    }

    private void hideAnimated(View v) {
        if (v.getVisibility() != VISIBLE) return;
        v.animate().cancel();
        v.setVisibility(GONE);
        v.setAlpha(1f);
        v.setTranslationY(0f);
    }

    private void openOmalauncher(View anchor) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(OMALAUNCHER_PKG);
            if (launch != null) {
                host.start(launch);
                return;
            }
        } catch (RuntimeException ignored) {}

        for (App a : host.apps()) {
            if (OMALAUNCHER_PKG.equals(a.pkg)) {
                host.launch(a, anchor);
                return;
            }
        }
        host.toast("Omalauncher is not installed");
    }

    /** Sessions still running. */
    int alive() { int n = 0; for (Tab t : tabs) if (t.started && t.state == TermClient.UP) n++; return n; }
    /** Ends every session: the launcher is going away. */
    void closeAll() { for (Tab t : tabs) if (t.client != null) t.client.close(); }
    private static final class Tab {
        String title;
        String command;
        TermEmulator emulator;
        TermClient client;
        int state = TermClient.OFF;
        String statusMsg = "";
        boolean started;
        boolean everUp;
        boolean showLaunch;
    }
}
