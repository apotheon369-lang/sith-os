package com.sith.os;

import android.Manifest;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;

/** iOS-style grouped settings sheet for appearance, terminal, hidden apps, permissions, and system info. */
final class SettingsSheet extends FrameLayout implements Live {
    private static final int TERM_MIN = 11, TERM_MAX = 22, TERM_DEF = 13;

    private final Context ctx;
    private final Host host;
    private final Store store;

    private final List<WallTile> wallTiles = new ArrayList<>();
    private final List<PermRow> permRows = new ArrayList<>();

    private TextView wallCurrent;
    private TogglePill labelsToggle;
    private TextView motionFullBtn, motionCalmBtn;
    private TextView termSizeValue, termSample;
    private ImageView termMinusIcon, termPlusIcon;
    private LinearLayout hiddenGroup;

    private boolean shown;

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                    if (!shown) return;
                    if (Store.WALL.equals(key)) syncWallpaper();
                    else if (Store.LABELS.equals(key)) syncLabels(true);
                    else if (Store.MOTION.equals(key)) syncMotion();
                    else if (Store.TERM_SIZE.equals(key)) syncTermSize();
                    else if (Store.HIDDEN.equals(key)) rebuildHidden();
                }
            };

    private final Runnable noticeListener = new Runnable() {
        @Override public void run() {
            post(new Runnable() {
                @Override public void run() {
                    if (shown) syncPermissions();
                }
            });
        }
    };

    SettingsSheet(Context c, Host h) {
        super(c);
        this.ctx = c;
        this.host = h;
        this.store = h.store();

        setBackgroundColor(T.VOID);
        setClickable(true);
        setFocusable(true);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, host.insetTop() + T.dp(8), 0, 0);
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        root.addView(buildHeader(), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(T.dp(16), T.dp(8), T.dp(16), host.insetBottom() + T.dp(32));
        scroll.addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content.addView(sectionLabel("Appearance"));
        content.addView(buildAppearanceGroup());

        content.addView(sectionLabel("Terminal"));
        content.addView(buildTerminalGroup());

        content.addView(sectionLabel("Hidden apps"));
        hiddenGroup = groupCard();
        content.addView(hiddenGroup);

        content.addView(sectionLabel("Permissions"));
        content.addView(buildPermissionsGroup());

        content.addView(sectionLabel("System"));
        content.addView(buildSystemGroup());

        content.addView(sectionLabel("About"));
        content.addView(buildAboutGroup());

        refreshAll(false);
    }

    @Override public void onShow() {
        if (shown) {
            refreshAll(false);
            return;
        }
        shown = true;
        store.onChange(prefListener);
        NoticeService.watch(noticeListener);
        refreshAll(false);
    }

    @Override public void onHide() {
        if (!shown) return;
        shown = false;
        store.off(prefListener);
        NoticeService.unwatch(noticeListener);
    }

    @Override public void onApps() {
        rebuildHidden();
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && shown) syncPermissions();
    }

    private void refreshAll(boolean animate) {
        syncWallpaper();
        syncLabels(animate);
        syncMotion();
        syncTermSize();
        rebuildHidden();
        syncPermissions();
    }

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(T.dp(16), T.dp(8), T.dp(16), T.dp(8));

        TextView title = T.heading(ctx, "Settings", 24);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(title, tlp);

        FrameLayout close = new FrameLayout(ctx);
        close.setBackground(T.plate(24));
        close.setContentDescription("Close settings");
        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new Glyph("close", T.INK));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER);
        close.addView(icon, ilp);
        T.tap(close, new Runnable() {
            @Override public void run() { host.dismiss(); }
        });
        bar.addView(close, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        return bar;
    }

    private TextView sectionLabel(String text) {
        TextView t = T.text(ctx, text, 12, T.DIM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(T.dp(8), T.dp(16), T.dp(8), T.dp(8));
        t.setLayoutParams(lp);
        return t;
    }

    private LinearLayout groupCard() {
        LinearLayout g = new LinearLayout(ctx);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setBackground(T.plate(26));
        g.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return g;
    }

    private View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(T.alpha(T.LINE, 0.7f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1)));
        lp.setMargins(T.dp(16), 0, T.dp(16), 0);
        v.setLayoutParams(lp);
        return v;
    }

    private View buildAppearanceGroup() {
        LinearLayout card = groupCard();

        // Wallpaper picker
        LinearLayout wallBlock = new LinearLayout(ctx);
        wallBlock.setOrientation(LinearLayout.VERTICAL);
        wallBlock.setPadding(0, T.dp(14), 0, T.dp(14));

        LinearLayout wallHead = new LinearLayout(ctx);
        wallHead.setOrientation(LinearLayout.HORIZONTAL);
        wallHead.setGravity(Gravity.CENTER_VERTICAL);
        wallHead.setPadding(T.dp(16), 0, T.dp(16), T.dp(10));
        wallHead.addView(T.text(ctx, "Wallpaper", 14, T.INK),
                new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        wallCurrent = T.text(ctx, "", 12, T.DIM);
        wallHead.addView(wallCurrent);
        wallBlock.addView(wallHead, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(T.dp(16), T.dp(2), T.dp(16), T.dp(2));
        hsv.addView(strip, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        String[] styles = Wallpaper.STYLES != null ? Wallpaper.STYLES : new String[0];
        for (int i = 0; i < styles.length; i++) {
            final String id = styles[i];
            WallTile tile = createWallTile(id);
            wallTiles.add(tile);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = T.dp(10);
            strip.addView(tile.root, lp);
        }
        wallBlock.addView(hsv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        card.addView(wallBlock, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        card.addView(divider());

        // App labels on/off
        LinearLayout labelsRow = new LinearLayout(ctx);
        labelsRow.setOrientation(LinearLayout.HORIZONTAL);
        labelsRow.setGravity(Gravity.CENTER_VERTICAL);
        labelsRow.setMinimumHeight(T.dp(56));
        labelsRow.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));

        LinearLayout labelsText = new LinearLayout(ctx);
        labelsText.setOrientation(LinearLayout.VERTICAL);
        labelsText.addView(T.text(ctx, "App labels", 14, T.INK));
        TextView labelsSub = T.text(ctx, "Show names under home icons", 12, T.DIM);
        labelsSub.setPadding(0, T.dp(2), 0, 0);
        labelsText.addView(labelsSub);
        labelsRow.addView(labelsText, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        labelsToggle = new TogglePill(ctx);
        labelsRow.addView(labelsToggle);
        T.tap(labelsRow, new Runnable() {
            @Override public void run() {
                boolean next = !readLabels();
                store.put(Store.LABELS, next);
                syncLabels(true);
            }
        });
        card.addView(labelsRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        card.addView(divider());

        // Motion: full or calm
        LinearLayout motionBlock = new LinearLayout(ctx);
        motionBlock.setOrientation(LinearLayout.VERTICAL);
        motionBlock.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(14));
        motionBlock.addView(T.text(ctx, "Motion", 14, T.INK));
        TextView motionSub = T.text(ctx, "Full animations or calm transitions", 12, T.DIM);
        motionSub.setPadding(0, T.dp(2), 0, T.dp(10));
        motionBlock.addView(motionSub);

        LinearLayout seg = new LinearLayout(ctx);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(T.round(T.VOID, 18, T.LINE));
        seg.setPadding(T.dp(4), T.dp(4), T.dp(4), T.dp(4));

        motionFullBtn = segmentButton("Full", new Runnable() {
            @Override public void run() {
                store.put(Store.MOTION, "full");
                syncMotion();
            }
        });
        motionCalmBtn = segmentButton("Calm", new Runnable() {
            @Override public void run() {
                store.put(Store.MOTION, "calm");
                syncMotion();
            }
        });
        seg.addView(motionFullBtn, new LinearLayout.LayoutParams(0, T.dp(48), 1f));
        LinearLayout.LayoutParams calmLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        calmLp.leftMargin = T.dp(4);
        seg.addView(motionCalmBtn, calmLp);
        motionBlock.addView(seg, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        card.addView(motionBlock, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return card;
    }

    private WallTile createWallTile(final String id) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setContentDescription("Wallpaper " + formatStyle(id));

        FrameLayout frame = new FrameLayout(ctx);
        final int radiusPx = T.dp(18);
        frame.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        frame.setClipToOutline(true);

        Wallpaper preview = new Wallpaper(ctx, host);
        preview.style(id);
        preview.offset(0f);
        frame.addView(preview, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        View border = new View(ctx);
        frame.addView(border, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrameLayout badge = new FrameLayout(ctx);
        badge.setBackground(T.hot(11));
        ImageView check = new ImageView(ctx);
        check.setImageDrawable(new Glyph("check", T.INK));
        badge.addView(check, new FrameLayout.LayoutParams(T.dp(12), T.dp(12), Gravity.CENTER));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(T.dp(22), T.dp(22), Gravity.TOP | Gravity.END);
        blp.setMargins(0, T.dp(6), T.dp(6), 0);
        frame.addView(badge, blp);

        col.addView(frame, new LinearLayout.LayoutParams(T.dp(72), T.dp(108)));

        TextView label = T.text(ctx, formatStyle(id), 12, T.DIM);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setPadding(0, T.dp(6), 0, 0);
        col.addView(label);

        T.tap(col, new Runnable() {
            @Override public void run() {
                store.put(Store.WALL, id);
                syncWallpaper();
            }
        });

        return new WallTile(id, col, border, badge, label);
    }

    private TextView segmentButton(String text, Runnable action) {
        TextView b = T.text(ctx, text, 14, T.DIM);
        b.setGravity(Gravity.CENTER);
        T.tap(b, action);
        return b;
    }

    private View buildTerminalGroup() {
        LinearLayout card = groupCard();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(56));
        row.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(T.text(ctx, "Text size", 14, T.INK));
        termSizeValue = T.text(ctx, TERM_DEF + " sp", 12, T.DIM);
        termSizeValue.setPadding(0, T.dp(2), 0, 0);
        left.addView(termSizeValue);
        row.addView(left, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        termMinusIcon = new ImageView(ctx);
        View termMinusBtn = stepButton(termMinusIcon, "minus", "Decrease terminal text size", new Runnable() {
            @Override public void run() { stepTermSize(-1); }
        });
        row.addView(termMinusBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        termPlusIcon = new ImageView(ctx);
        View termPlusBtn = stepButton(termPlusIcon, "plus", "Increase terminal text size", new Runnable() {
            @Override public void run() { stepTermSize(1); }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        plp.leftMargin = T.dp(8);
        row.addView(termPlusBtn, plp);

        card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout sampleBox = new FrameLayout(ctx);
        sampleBox.setBackground(T.round(T.VOID, 18, T.LINE));
        sampleBox.setPadding(T.dp(14), T.dp(10), T.dp(14), T.dp(10));
        termSample = T.text(ctx, "sith@phone:~$ uname -a", TERM_DEF, T.INK);
        termSample.setTypeface(T.mono());
        termSample.setSingleLine(true);
        termSample.setEllipsize(TextUtils.TruncateAt.END);
        sampleBox.addView(termSample, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slp.setMargins(T.dp(16), 0, T.dp(16), T.dp(14));
        card.addView(sampleBox, slp);

        return card;
    }

    private View stepButton(ImageView iv, String glyphId, String desc, Runnable action) {
        FrameLayout btn = new FrameLayout(ctx);
        btn.setBackground(T.plate(18));
        btn.setContentDescription(desc);
        iv.setImageDrawable(new Glyph(glyphId, T.INK));
        btn.addView(iv, new FrameLayout.LayoutParams(T.dp(18), T.dp(18), Gravity.CENTER));
        T.tap(btn, action);
        return btn;
    }

    private void stepTermSize(int delta) {
        int cur = readTermSize();
        int next = Math.max(TERM_MIN, Math.min(TERM_MAX, cur + delta));
        if (next != cur) {
            store.put(Store.TERM_SIZE, next);
            syncTermSize();
        }
    }

    private void rebuildHidden() {
        hiddenGroup.removeAllViews();
        JSONArray arr = store.array(Store.HIDDEN);
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            String k = arr.optString(i, "");
            if (!k.isEmpty()) keys.add(k);
        }

        if (keys.isEmpty()) {
            LinearLayout empty = new LinearLayout(ctx);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14));
            empty.addView(T.text(ctx, "No hidden apps", 14, T.DIM));
            TextView sub = T.text(ctx, "Hide an app from its long-press menu", 12, T.alpha(T.DIM, 0.8f));
            sub.setPadding(0, T.dp(2), 0, 0);
            empty.addView(sub);
            hiddenGroup.addView(empty, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            return;
        }

        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) hiddenGroup.addView(divider());
            final String key = keys.get(i);
            final App app = host.app(key);
            final String label = app != null ? app.label : key;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(T.dp(56));
            row.setPadding(T.dp(16), T.dp(8), T.dp(12), T.dp(8));

            if (app != null && app.icon != null) {
                ImageView iv = new ImageView(ctx);
                iv.setImageDrawable(app.icon);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(iv, new LinearLayout.LayoutParams(T.dp(36), T.dp(36)));
            } else {
                View ph = new View(ctx);
                ph.setBackground(T.round(T.RAISED, 10, T.LINE));
                row.addView(ph, new LinearLayout.LayoutParams(T.dp(36), T.dp(36)));
            }

            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.VERTICAL);
            mid.setPadding(T.dp(12), 0, T.dp(8), 0);
            TextView name = T.text(ctx, label, 14, T.INK);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name);
            if (app != null) {
                TextView pkg = T.text(ctx, app.pkg, 12, T.DIM);
                pkg.setSingleLine(true);
                pkg.setEllipsize(TextUtils.TruncateAt.END);
                pkg.setPadding(0, T.dp(2), 0, 0);
                mid.addView(pkg);
            }
            row.addView(mid, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            TextView unhide = T.text(ctx, "Unhide", 13, T.INK);
            unhide.setGravity(Gravity.CENTER);
            unhide.setBackground(T.hot(24));
            unhide.setPadding(T.dp(16), 0, T.dp(16), 0);
            T.tap(unhide, new Runnable() {
                @Override public void run() { unhideApp(key, label); }
            });
            row.addView(unhide, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48)));

            hiddenGroup.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    private void unhideApp(String key, String label) {
        JSONArray cur = store.array(Store.HIDDEN);
        JSONArray next = new JSONArray();
        for (int i = 0; i < cur.length(); i++) {
            String k = cur.optString(i, "");
            if (!k.isEmpty() && !k.equals(key)) next.put(k);
        }
        store.put(Store.HIDDEN, next);
        rebuildHidden();
        host.toast("Unhid " + label);
    }

    private View buildPermissionsGroup() {
        LinearLayout card = groupCard();
        permRows.clear();

        addPermRow(card, false, "Default home app", "Set Sith OS as your launcher",
                new BoolCheck() { @Override public boolean check() { return isDefaultHome(); } },
                new Runnable() { @Override public void run() { openSettings(new Intent(Settings.ACTION_HOME_SETTINGS)); } });

        addPermRow(card, true, "Notifications", "Show alerts in Notice Center",
                new BoolCheck() { @Override public boolean check() { return isNotificationAccessGranted(); } },
                new Runnable() { @Override public void run() { openSettings(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } });

        addPermRow(card, true, "Modify settings", "Adjust screen brightness",
                new BoolCheck() { @Override public boolean check() { return isModifySettingsGranted(); } },
                new Runnable() { @Override public void run() { openPackageSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS); } });

        addPermRow(card, true, "Do Not Disturb", "Control silent and DND mode",
                new BoolCheck() { @Override public boolean check() { return isDndGranted(); } },
                new Runnable() { @Override public void run() { openSettings(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)); } });

        addPermRow(card, true, "Calendar", "Show upcoming events in Today",
                new BoolCheck() { @Override public boolean check() { return hasRuntimePermission(Manifest.permission.READ_CALENDAR); } },
                new Runnable() { @Override public void run() { openPackageSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); } });

        addPermRow(card, true, "Contacts", "Search people quickly",
                new BoolCheck() { @Override public boolean check() { return hasRuntimePermission(Manifest.permission.READ_CONTACTS); } },
                new Runnable() { @Override public void run() { openPackageSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); } });

        return card;
    }

    private void addPermRow(LinearLayout card, boolean withDivider, String title, String subtitle,
                            BoolCheck checker, Runnable openAction) {
        if (withDivider) card.addView(divider());

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(56));
        row.setPadding(T.dp(16), T.dp(10), T.dp(14), T.dp(10));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(T.text(ctx, title, 14, T.INK));
        TextView sub = T.text(ctx, subtitle, 12, T.DIM);
        sub.setPadding(0, T.dp(2), 0, 0);
        textCol.addView(sub);
        row.addView(textCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = T.text(ctx, "Off", 12, T.EMBER);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(T.dp(10), T.dp(4), T.dp(10), T.dp(4));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        plp.rightMargin = T.dp(8);
        row.addView(pill, plp);

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new Glyph("chevron", T.DIM));
        row.addView(chev, new LinearLayout.LayoutParams(T.dp(16), T.dp(16)));

        T.tap(row, openAction);
        card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        permRows.add(new PermRow(pill, checker));
    }

    private View buildSystemGroup() {
        LinearLayout card = groupCard();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(56));
        row.setPadding(T.dp(16), T.dp(12), T.dp(14), T.dp(12));

        ImageView gear = new ImageView(ctx);
        gear.setImageDrawable(new Glyph("gear", T.CRIMSON));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        glp.rightMargin = T.dp(12);
        row.addView(gear, glp);

        LinearLayout mid = new LinearLayout(ctx);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.addView(T.text(ctx, "Android settings", 14, T.INK));
        TextView sub = T.text(ctx, "Open device settings", 12, T.DIM);
        sub.setPadding(0, T.dp(2), 0, 0);
        mid.addView(sub);
        row.addView(mid, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(ctx);
        chev.setImageDrawable(new Glyph("chevron", T.DIM));
        row.addView(chev, new LinearLayout.LayoutParams(T.dp(16), T.dp(16)));

        T.tap(row, new Runnable() {
            @Override public void run() { openSettings(new Intent(Settings.ACTION_SETTINGS)); }
        });
        card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return card;
    }

    private View buildAboutGroup() {
        LinearLayout card = groupCard();

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14));

        LinearLayout brand = new LinearLayout(ctx);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.addView(T.text(ctx, "Sith OS", 16, T.INK));

        TextView rune = T.text(ctx, "sith", 13, T.CRIMSON);
        rune.setTypeface(T.rune());
        rune.setPadding(T.dp(8), 0, 0, 0);
        brand.addView(rune);

        head.addView(brand, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        head.addView(T.text(ctx, appVersion(), 12, T.DIM));
        card.addView(head, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        card.addView(divider());
        card.addView(infoRow("Package", ctx.getPackageName()));

        card.addView(divider());
        String model = Build.MANUFACTURER != null && Build.MODEL != null
                && !Build.MODEL.toLowerCase(Locale.ROOT).startsWith(Build.MANUFACTURER.toLowerCase(Locale.ROOT))
                ? Build.MANUFACTURER + " " + Build.MODEL
                : (Build.MODEL != null ? Build.MODEL : "Android");
        card.addView(infoRow("Device", model));

        card.addView(divider());
        card.addView(infoRow("Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"));

        card.addView(divider());
        View lic = infoRow("Open source licenses", "Read");
        lic.setMinimumHeight(T.dp(48));
        T.tap(lic, this::licenses);
        card.addView(lic);

        return card;
    }

    private void licenses() {
        StringBuilder s = new StringBuilder();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(ctx.getAssets().open("licenses.txt"), "UTF-8"))) { for (String l; (l = r.readLine()) != null; ) s.append(l).append('\n'); } catch (java.io.IOException e) { return; }
        new android.app.AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Open source licenses").setMessage(s).setPositiveButton("Close", null).show();
    }

    private View infoRow(String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));
        row.addView(T.text(ctx, label, 14, T.DIM),
                new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView val = T.text(ctx, value, 13, T.INK);
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(val);
        return row;
    }

    private void syncWallpaper() {
        String def = Wallpaper.STYLES != null && Wallpaper.STYLES.length > 0 ? Wallpaper.STYLES[0] : "";
        String cur;
        try {
            cur = store.get(Store.WALL, def);
        } catch (ClassCastException e) {
            cur = def;
        }
        if (cur == null || cur.isEmpty()) cur = def;
        if (wallCurrent != null) wallCurrent.setText(formatStyle(cur));

        for (int i = 0; i < wallTiles.size(); i++) {
            WallTile t = wallTiles.get(i);
            boolean sel = t.id.equals(cur);
            GradientDrawable border = new GradientDrawable();
            border.setColor(0);
            border.setCornerRadius(T.dp(18));
            border.setStroke(Math.max(1, T.dp(sel ? 2 : 1)), sel ? T.CRIMSON : T.LINE);
            t.border.setBackground(border);
            t.badge.setVisibility(sel ? VISIBLE : GONE);
            t.label.setTextColor(sel ? T.INK : T.DIM);
        }
    }

    private boolean readLabels() {
        try {
            return store.get(Store.LABELS, true);
        } catch (ClassCastException e) {
            return true;
        }
    }

    private void syncLabels(boolean animate) {
        if (labelsToggle != null) labelsToggle.setChecked(readLabels(), animate);
    }

    private String readMotion() {
        try {
            String m = store.get(Store.MOTION, "full");
            return "calm".equals(m) ? "calm" : "full";
        } catch (ClassCastException e) {
            return "full";
        }
    }

    private void syncMotion() {
        boolean calm = "calm".equals(readMotion());
        if (motionFullBtn != null) {
            motionFullBtn.setBackground(calm ? null : T.hot(14));
            motionFullBtn.setTextColor(calm ? T.DIM : T.INK);
        }
        if (motionCalmBtn != null) {
            motionCalmBtn.setBackground(calm ? T.hot(14) : null);
            motionCalmBtn.setTextColor(calm ? T.INK : T.DIM);
        }
    }

    private int readTermSize() {
        try {
            int s = store.get(Store.TERM_SIZE, TERM_DEF);
            return Math.max(TERM_MIN, Math.min(TERM_MAX, s));
        } catch (ClassCastException e) {
            return TERM_DEF;
        }
    }

    private void syncTermSize() {
        int s = readTermSize();
        if (termSizeValue != null) termSizeValue.setText(s + " sp");
        if (termSample != null) termSample.setTextSize(s);
        if (termMinusIcon != null) termMinusIcon.setAlpha(s <= TERM_MIN ? 0.35f : 1f);
        if (termPlusIcon != null) termPlusIcon.setAlpha(s >= TERM_MAX ? 0.35f : 1f);
    }

    private void syncPermissions() {
        for (int i = 0; i < permRows.size(); i++) {
            PermRow r = permRows.get(i);
            boolean granted = false;
            try {
                granted = r.checker.check();
            } catch (RuntimeException ignored) {
                granted = false;
            }
            r.pill.setText(granted ? "Allowed" : "Off");
            r.pill.setTextColor(granted ? T.GREEN : T.EMBER);
            r.pill.setBackground(T.round(
                    T.alpha(granted ? T.GREEN : T.CRIMSON, 0.16f),
                    12,
                    T.alpha(granted ? T.GREEN : T.CRIMSON, 0.5f)));
        }
    }

    private boolean isDefaultHome() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = ctx.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && ctx.getPackageName().equals(ri.activityInfo.packageName);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isNotificationAccessGranted() {
        if (NoticeService.live() != null) return true;
        try {
            String enabled = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
            if (enabled == null || enabled.isEmpty()) return false;
            String prefix = ctx.getPackageName() + "/";
            String[] parts = enabled.split(":");
            for (int i = 0; i < parts.length; i++) {
                if (parts[i].startsWith(prefix)) return true;
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isModifySettingsGranted() {
        try {
            return Settings.System.canWrite(ctx);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isDndGranted() {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.isNotificationPolicyAccessGranted();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean hasRuntimePermission(String perm) {
        try {
            return ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void openSettings(Intent intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            host.start(intent);
        } catch (RuntimeException e) {
            host.toast("Could not open settings");
        }
    }

    private void openPackageSettings(String action) {
        Intent i = new Intent(action);
        i.setData(Uri.parse("package:" + ctx.getPackageName()));
        openSettings(i);
    }

    @SuppressWarnings("deprecation")
    private String appVersion() {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            String name = pi.versionName != null ? pi.versionName : "1.0";
            long code = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? pi.getLongVersionCode() : pi.versionCode;
            return "v" + name + " (" + code + ")";
        } catch (Exception e) {
            return "v1.0";
        }
    }

    private static String formatStyle(String id) {
        if (id == null || id.isEmpty()) return "Default";
        String clean = id.replace('_', ' ').replace('-', ' ').trim();
        if (clean.isEmpty()) return "Default";
        return Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }

    private interface BoolCheck {
        boolean check();
    }

    private static final class WallTile {
        final String id;
        final View root;
        final View border;
        final View badge;
        final TextView label;
        WallTile(String id, View root, View border, View badge, TextView label) {
            this.id = id; this.root = root; this.border = border; this.badge = badge; this.label = label;
        }
    }

    private static final class PermRow {
        final TextView pill;
        final BoolCheck checker;
        PermRow(TextView pill, BoolCheck checker) {
            this.pill = pill; this.checker = checker;
        }
    }

    /** Compact iOS-style toggle pill using only transform and alpha. */
    private static final class TogglePill extends FrameLayout {
        private final View thumb;
        private final int travelPx;

        TogglePill(Context c) {
            super(c);
            int w = T.dp(50), h = T.dp(30), pad = T.dp(3), thumbSize = h - pad * 2;
            travelPx = w - h;
            setLayoutParams(new LinearLayout.LayoutParams(w, h));
            setPadding(pad, pad, pad, pad);

            thumb = new View(c);
            thumb.setBackground(T.round(T.INK, 14, 0));
            addView(thumb, new FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.START | Gravity.CENTER_VERTICAL));
            setChecked(false, false);
        }

        void setChecked(boolean on, boolean animate) {
            setBackground(on ? T.hot(15) : T.round(T.VOID, 15, T.LINE));
            float targetX = on ? travelPx : 0f;
            if (animate) {
                thumb.animate().translationX(targetX).setDuration(200).setInterpolator(T.OUT).start();
            } else {
                thumb.animate().cancel();
                thumb.setTranslationX(targetX);
            }
        }
    }
}
