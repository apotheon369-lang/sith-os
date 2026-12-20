package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** iOS-style long-press menu for an app icon. */
final class AppMenu extends FrameLayout {
    private static final int MAX_SHORTCUTS = 4;
    private static final int MAX_DOCK = 4;
    private static final float ICON_SCALE = 1.14f;

    private final Host host;
    private final App app;
    private final Rect anchorScreen;
    private final View scrim;
    private final View iconView;
    private final int iconSize;
    private final LinearLayout menuCard;
    private final BoundedScroll scrollView;
    private final LinearLayout shortcutsBox;
    private volatile boolean detached;
    private boolean animatedIn;
    private ViewTreeObserver.OnPreDrawListener pendingPreDraw;

    AppMenu(Context c, Host h, App app, Rect anchorOnScreen) {
        super(c);
        this.host = h;
        this.app = app;
        this.anchorScreen = anchorOnScreen != null ? new Rect(anchorOnScreen) : new Rect();

        setClipChildren(false);
        setClipToPadding(false);

        // Dimmed backdrop over home; tapping outside dismisses.
        scrim = new View(c);
        scrim.setBackgroundColor(T.alpha(T.VOID, 0.72f));
        scrim.setAlpha(0f);
        scrim.setClickable(true);
        scrim.setOnClickListener(v -> host.dismiss());
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Compute icon box size from anchor, clamped to a clean touch size.
        int base = !anchorScreen.isEmpty() ? Math.min(anchorScreen.width(), anchorScreen.height()) : T.dp(60);
        iconSize = Math.max(T.dp(52), Math.min(T.dp(76), base));

        // Enlarged app icon at its on-screen position.
        iconView = buildIconView(c);
        LayoutParams iconLp = new LayoutParams(iconSize, iconSize);
        iconLp.gravity = Gravity.TOP | Gravity.START;
        addView(iconView, iconLp);

        // Rounded floating menu card.
        int menuWidth = Math.min(T.dp(248), Math.max(T.dp(200), c.getResources().getDisplayMetrics().widthPixels - T.dp(32)));
        menuCard = new LinearLayout(c);
        menuCard.setOrientation(LinearLayout.VERTICAL);
        menuCard.setBackground(T.plate(26));
        menuCard.setElevation(T.dp(16));
        menuCard.setClipToOutline(true);
        menuCard.setAlpha(0f);
        menuCard.setClickable(true);

        scrollView = new BoundedScroll(c);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setVerticalScrollBarEnabled(false);

        LinearLayout content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);

        if (app != null) {
            // Subtle app name header.
            TextView header = T.text(c, app.label != null ? app.label : "", 12, T.DIM);
            header.setSingleLine(true);
            header.setEllipsize(TextUtils.TruncateAt.END);
            header.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(10));
            content.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            content.addView(divider(c, T.alpha(T.LINE, 0.75f)));

            // Container for dynamic/manifest/pinned app shortcuts (loaded off main thread).
            shortcutsBox = new LinearLayout(c);
            shortcutsBox.setOrientation(LinearLayout.VERTICAL);
            shortcutsBox.setVisibility(View.GONE);
            content.addView(shortcutsBox, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            // Standard launcher actions.
            buildActions(c, content);
        } else {
            shortcutsBox = new LinearLayout(c);
            shortcutsBox.setVisibility(View.GONE);
        }

        scrollView.addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        menuCard.addView(scrollView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LayoutParams cardLp = new LayoutParams(menuWidth, LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.TOP | Gravity.START;
        addView(menuCard, cardLp);

        schedulePosition(true);
        if (app != null) loadShortcutsAsync(c);
    }

    private View buildIconView(Context c) {
        if (app != null && app.icon != null) {
            ImageView iv = new ImageView(c);
            Drawable.ConstantState cs = app.icon.getConstantState();
            Drawable d = cs != null ? cs.newDrawable(c.getResources()).mutate() : app.icon;
            iv.setImageDrawable(d);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setContentDescription(app.label != null ? app.label : "App");
            iv.setElevation(T.dp(12));
            iv.setOnClickListener(v -> {
                T.tick(v);
                host.dismiss();
                host.launch(app, v);
            });
            return iv;
        }
        String initial = (app != null && app.label != null && app.label.length() > 0)
                ? app.label.substring(0, 1).toUpperCase() : "?";
        TextView fallback = T.heading(c, initial, 22);
        fallback.setGravity(Gravity.CENTER);
        fallback.setBackground(T.plate(18));
        fallback.setElevation(T.dp(12));
        fallback.setContentDescription(app != null && app.label != null ? app.label : "App");
        if (app != null) {
            fallback.setOnClickListener(v -> {
                T.tick(v);
                host.dismiss();
                host.launch(app, v);
            });
        }
        return fallback;
    }

    private void buildActions(Context c, LinearLayout box) {
        final String key = app.key();
        final Store store = host.store();

        // 0. Add to home screen; HomePager takes it from the queue, as it does widgets
        final boolean onHome = onHome(store.array(Store.PAGES), key);
        box.addView(actionRow(c, onHome ? "On home screen" : "Add to home screen",
                new Glyph(onHome ? "check" : "plus", onHome ? T.DIM : T.CRIMSON), onHome ? T.DIM : T.INK, () -> {
            host.dismiss();
            if (onHome) { host.toast("Already on your home screen"); return; }
            WidgetKit.queueApp(store, key);
            host.toast("Added to home screen");
        }));
        box.addView(divider(c, T.alpha(T.LINE, 0.65f)));

        // 1. Edit home screen
        box.addView(actionRow(c, "Edit home screen", new Glyph("edit", T.INK), T.INK, () -> {
            host.dismiss();
            host.toast("Long-press empty home space to edit");
        }));

        box.addView(divider(c, T.alpha(T.LINE, 0.65f)));
        box.addView(actionRow(c, "Add a widget", new Glyph("grid", T.INK), T.INK, () -> {
            host.dismiss();
            host.show(new WidgetPicker(getContext(), host), 'b');
        }));

        // 2. Add to dock / Remove from dock (Store.DOCK, at most 4)
        JSONArray dock = store.array(Store.DOCK);
        final boolean inDock = containsKey(dock, key);
        final boolean dockFull = !inDock && dock.length() >= MAX_DOCK;
        box.addView(divider(c, T.alpha(T.LINE, 0.65f)));
        box.addView(actionRow(
                c,
                inDock ? "Remove from dock" : "Add to dock",
                new Glyph(inDock ? "minus" : "pin", dockFull ? T.DIM : (inDock ? T.INK : T.CRIMSON)),
                dockFull ? T.DIM : T.INK,
                () -> {
                    JSONArray cur = store.array(Store.DOCK);
                    if (containsKey(cur, key)) {
                        store.put(Store.DOCK, removeKey(cur, key));
                        host.dismiss();
                        host.toast("Removed from dock");
                    } else if (cur.length() >= MAX_DOCK) {
                        host.dismiss();
                        host.toast("Dock is full (4 apps max)");
                    } else {
                        cur.put(key);
                        store.put(Store.DOCK, cur);
                        host.dismiss();
                        host.toast("Added to dock");
                    }
                }));

        // 3. Hide from library / Show in library (Store.HIDDEN)
        final boolean hidden = containsKey(store.array(Store.HIDDEN), key);
        box.addView(divider(c, T.alpha(T.LINE, 0.65f)));
        box.addView(actionRow(
                c,
                hidden ? "Show in library" : "Hide from library",
                new Glyph(hidden ? "check" : "close", hidden ? T.CRIMSON : T.INK),
                T.INK,
                () -> {
                    JSONArray cur = store.array(Store.HIDDEN);
                    if (containsKey(cur, key)) {
                        store.put(Store.HIDDEN, removeKey(cur, key));
                        host.dismiss();
                        host.toast("Shown in library");
                    } else {
                        cur.put(key);
                        store.put(Store.HIDDEN, cur);
                        host.dismiss();
                        host.toast("Hidden from library");
                    }
                }));

        // 4. App info
        box.addView(divider(c, T.alpha(T.LINE, 0.65f)));
        box.addView(actionRow(c, "App info", new Glyph("info", T.INK), T.INK, () -> {
            host.dismiss();
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", app.pkg, null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            host.start(i);
        }));

        // 5. Uninstall (not for system apps)
        if (!app.system) {
            box.addView(divider(c, T.alpha(T.LINE, 0.65f)));
            box.addView(actionRow(c, "Uninstall", new Glyph("trash", T.EMBER), T.EMBER, () -> {
                host.dismiss();
                Intent i = new Intent(Intent.ACTION_DELETE,
                        Uri.fromParts("package", app.pkg, null));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                host.start(i);
            }));
        }
    }

    private View actionRow(Context c, String label, Drawable icon, int textColor, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(48));
        row.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));

        TextView tv = T.text(c, label, 14, textColor);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginEnd(T.dp(12));
        row.addView(tv, textLp);

        if (icon != null) {
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int sz = icon instanceof Glyph ? T.dp(20) : T.dp(24);
            row.addView(iv, new LinearLayout.LayoutParams(sz, sz));
        }

        T.tap(row, action);
        return row;
    }

    private View divider(Context c, int color) {
        View v = new View(c);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    private void loadShortcutsAsync(Context c) {
        final LauncherApps la = (LauncherApps) c.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        if (la == null) return;
        try {
            if (!la.hasShortcutHostPermission()) return;
        } catch (SecurityException | IllegalStateException e) {
            return;
        }

        final int dpi = c.getResources().getDisplayMetrics().densityDpi;
        Thread worker = new Thread(() -> {
            if (detached) return;
            List<ShortcutItem> items = new ArrayList<>();
            try {
                LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
                q.setPackage(app.pkg);
                q.setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                                | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                                | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
                List<ShortcutInfo> raw = la.getShortcuts(q, Process.myUserHandle());
                if (raw == null || raw.isEmpty()) return;

                List<ShortcutInfo> enabled = new ArrayList<>();
                for (ShortcutInfo s : raw) {
                    if (s == null || !s.isEnabled()) continue;
                    CharSequence label = s.getShortLabel();
                    if (TextUtils.isEmpty(label)) label = s.getLongLabel();
                    if (TextUtils.isEmpty(label)) continue;
                    enabled.add(s);
                }
                Collections.sort(enabled, new Comparator<ShortcutInfo>() {
                    @Override public int compare(ShortcutInfo a, ShortcutInfo b) {
                        int ra = a.isDeclaredInManifest() ? 0 : 1;
                        int rb = b.isDeclaredInManifest() ? 0 : 1;
                        if (ra != rb) return Integer.compare(ra, rb);
                        return Integer.compare(a.getRank(), b.getRank());
                    }
                });

                int limit = Math.min(MAX_SHORTCUTS, enabled.size());
                for (int i = 0; i < limit; i++) {
                    if (detached) return;
                    ShortcutInfo s = enabled.get(i);
                    CharSequence label = s.getShortLabel();
                    if (TextUtils.isEmpty(label)) label = s.getLongLabel();
                    Drawable icon = null;
                    try {
                        icon = la.getShortcutIconDrawable(s, dpi);
                    } catch (Exception ignored) {
                    }
                    items.add(new ShortcutItem(s, label.toString(), icon));
                }
            } catch (SecurityException | IllegalStateException ignored) {
                return;
            }

            if (detached || items.isEmpty()) return;
            post(() -> {
                if (detached) return;
                bindShortcuts(getContext(), la, items);
            });
        }, "AppMenuShortcuts");
        worker.setDaemon(true);
        worker.start();
    }

    private void bindShortcuts(Context c, LauncherApps la, List<ShortcutItem> items) {
        shortcutsBox.removeAllViews();
        for (int i = 0; i < items.size(); i++) {
            final ShortcutItem item = items.get(i);
            Drawable icon = item.icon != null ? item.icon : new Glyph("bolt", T.CRIMSON);
            shortcutsBox.addView(actionRow(c, item.label, icon, T.INK, () -> {
                host.dismiss();
                try {
                    la.startShortcut(item.info, null, null);
                } catch (Exception e) {
                    host.toast("Could not open shortcut");
                }
            }));
            if (i < items.size() - 1) {
                shortcutsBox.addView(divider(c, T.alpha(T.LINE, 0.65f)));
            }
        }
        // Stronger separator between app shortcuts and launcher actions.
        View sep = divider(c, T.alpha(T.CRIMSON, 0.35f));
        sep.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(2, T.dp(1))));
        shortcutsBox.addView(sep);
        shortcutsBox.setVisibility(View.VISIBLE);
        schedulePosition(false);
    }

    private void schedulePosition(final boolean animateEntrance) {
        clearPendingPreDraw();
        final ViewTreeObserver vto = getViewTreeObserver();
        pendingPreDraw = new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (detached) {
                    clearPendingPreDraw();
                    return true;
                }
                if (!positionAndAnimate(animateEntrance)) {
                    return false;
                }
                clearPendingPreDraw();
                return true;
            }
        };
        vto.addOnPreDrawListener(pendingPreDraw);
    }

    private boolean positionAndAnimate(boolean animateEntrance) {
        int viewW = getWidth();
        int viewH = getHeight();
        if (viewW <= 0 || viewH <= 0) return true;

        int padX = T.dp(16);
        int topBound = host.insetTop() + T.dp(12);
        int bottomBound = viewH - host.insetBottom() - T.dp(12);

        int[] loc = new int[2];
        getLocationOnScreen(loc);

        float iconCx;
        float iconCy;
        if (!anchorScreen.isEmpty()) {
            iconCx = anchorScreen.exactCenterX() - loc[0];
            if (anchorScreen.height() > anchorScreen.width() * 1.15f) {
                iconCy = (anchorScreen.top - loc[1]) + iconSize / 2f;
            } else {
                iconCy = anchorScreen.exactCenterY() - loc[1];
            }
        } else {
            iconCx = viewW / 2f;
            iconCy = viewH / 3f;
        }

        float scaledHalf = (iconSize * ICON_SCALE) / 2f;
        iconCx = clamp(iconCx, padX + scaledHalf, viewW - padX - scaledHalf);
        iconCy = clamp(iconCy, topBound + scaledHalf, bottomBound - scaledHalf);

        int gap = T.dp(12);
        float iconTop = iconCy - scaledHalf;
        float iconBottom = iconCy + scaledHalf;
        float spaceBelow = bottomBound - (iconBottom + gap);
        float spaceAbove = (iconTop - gap) - topBound;

        int maxMenuH = Math.max(T.dp(160), (int) Math.floor(Math.max(spaceBelow, spaceAbove)));
        maxMenuH = Math.min(maxMenuH, Math.max(T.dp(160), bottomBound - topBound));
        if (scrollView.getMaxHeight() != maxMenuH) {
            scrollView.setMaxHeight(maxMenuH);
            return false;
        }

        iconView.setTranslationX(iconCx - iconSize / 2f);
        iconView.setTranslationY(iconCy - iconSize / 2f);
        iconView.setPivotX(iconSize / 2f);
        iconView.setPivotY(iconSize / 2f);

        int menuW = menuCard.getWidth() > 0 ? menuCard.getWidth() : menuCard.getMeasuredWidth();
        int menuH = menuCard.getHeight() > 0 ? menuCard.getHeight() : menuCard.getMeasuredHeight();

        boolean below = spaceBelow >= menuH || spaceBelow >= spaceAbove;
        float menuY = below ? (iconBottom + gap) : (iconTop - gap - menuH);
        menuY = clamp(menuY, topBound, Math.max(topBound, bottomBound - menuH));

        float menuX = (iconCx <= viewW / 2f)
                ? (iconCx - scaledHalf)
                : (iconCx + scaledHalf - menuW);
        menuX = clamp(menuX, padX, Math.max(padX, viewW - padX - menuW));

        menuCard.setTranslationX(menuX);
        menuCard.setTranslationY(menuY);
        menuCard.setPivotX(clamp(iconCx - menuX, 0f, menuW));
        menuCard.setPivotY(below ? 0f : menuH);

        if (animateEntrance && !animatedIn) {
            animatedIn = true;
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(200).setInterpolator(T.OUT).start();

            iconView.setScaleX(1f);
            iconView.setScaleY(1f);
            iconView.animate().scaleX(ICON_SCALE).scaleY(ICON_SCALE).setDuration(240).setInterpolator(T.OUT).start();

            menuCard.setScaleX(0.25f);
            menuCard.setScaleY(0.25f);
            menuCard.setAlpha(0f);
            menuCard.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(260)
                    .setInterpolator(T.OUT)
                    .start();
        }
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        detached = true;
        clearPendingPreDraw();
        scrim.animate().cancel();
        iconView.animate().cancel();
        menuCard.animate().cancel();
        super.onDetachedFromWindow();
    }

    private void clearPendingPreDraw() {
        if (pendingPreDraw != null) {
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto.isAlive()) vto.removeOnPreDrawListener(pendingPreDraw);
            pendingPreDraw = null;
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Whether an app has its own icon on a home page; one inside a folder doesn't count. */
    private static boolean onHome(JSONArray pages, String key) {
        for (int p = 0; p < pages.length(); p++) {
            JSONArray page = pages.optJSONArray(p);
            for (int i = 0; page != null && i < page.length(); i++) {
                JSONObject o = page.optJSONObject(i);
                if (o != null && key.equals(o.optString("app"))) return true;
            }
        }
        return false;
    }

    private static boolean containsKey(JSONArray arr, String key) {
        for (int i = 0; i < arr.length(); i++) {
            if (key.equals(arr.optString(i))) return true;
        }
        return false;
    }

    private static JSONArray removeKey(JSONArray arr, String key) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i);
            if (!key.equals(s)) out.put(s);
        }
        return out;
    }

    private static final class ShortcutItem {
        final ShortcutInfo info;
        final String label;
        final Drawable icon;

        ShortcutItem(ShortcutInfo info, String label, Drawable icon) {
            this.info = info;
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class BoundedScroll extends ScrollView {
        private int maxHeight = Integer.MAX_VALUE;

        BoundedScroll(Context c) {
            super(c);
        }

        int getMaxHeight() {
            return maxHeight;
        }

        void setMaxHeight(int h) {
            if (maxHeight != h) {
                maxHeight = h;
                requestLayout();
            }
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (maxHeight < Integer.MAX_VALUE) {
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                int clamped = (mode == MeasureSpec.UNSPECIFIED) ? maxHeight : Math.min(size, maxHeight);
                heightMeasureSpec = MeasureSpec.makeMeasureSpec(clamped, MeasureSpec.AT_MOST);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }
}
