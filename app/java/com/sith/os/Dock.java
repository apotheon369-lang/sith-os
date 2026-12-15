package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;

/** Floating rounded dark glass dock with up to 4 pinned apps. */
final class Dock extends LinearLayout implements Live {
    static final String TERMINAL_KEY = "sith:terminal";
    private static final int MAX_ITEMS = 4;
    private static final int BAR_HEIGHT_DP = 84;
    private static final int ICON_SIZE_DP = 60;

    private static final String[] PHONE_PKGS = {
            "com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer", "com.android.phone"
    };
    private static final String[] PHONE_WORDS = {"phone", "dialer"};
    private static final String[] MSG_PKGS = {
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
            "org.thoughtcrime.securesms"
    };
    private static final String[] MSG_WORDS = {"messages", "messaging", "sms"};
    private static final String[] BROWSER_PKGS = {
            "com.sec.android.app.sbrowser", "com.android.chrome", "org.mozilla.firefox",
            "com.brave.browser", "com.opera.browser", "com.microsoft.emmx", "com.duckduckgo.mobile.android"
    };
    private static final String[] BROWSER_WORDS = {"browser", "chrome", "firefox", "internet"};

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Slot> slots = new ArrayList<>();
    private final SharedPreferences.OnSharedPreferenceChangeListener storeListener;
    private final Runnable noticeListener;
    private final Runnable rebuildTask;
    private final Runnable badgeTask;

    private List<String> cachedDefaults;
    private Drawable terminalIcon;
    private boolean terminalIconAttempted;
    private boolean showing;

    Dock(Context c, Host h) {
        super(c);
        this.host = h;

        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(T.dp(BAR_HEIGHT_DP));
        setPadding(T.dp(10), 0, T.dp(10), 0);
        setClipChildren(false);
        setClipToPadding(false);
        setElevation(T.dp(10));

        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{T.alpha(T.RAISED, 0.88f), T.alpha(T.CARD, 0.84f), T.alpha(T.VOID, 0.92f)});
        bg.setCornerRadius(T.dp(26));
        bg.setStroke(Math.max(1, T.dp(1)), T.LINE);
        setBackground(bg);

        rebuildTask = new Runnable() {
            @Override public void run() {
                if (showing) rebuild();
            }
        };
        badgeTask = new Runnable() {
            @Override public void run() {
                if (showing) updateBadges();
            }
        };
        storeListener = new SharedPreferences.OnSharedPreferenceChangeListener() {
            @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
                if (key == null || Store.DOCK.equals(key)) {
                    main.removeCallbacks(rebuildTask);
                    main.post(rebuildTask);
                }
            }
        };
        noticeListener = new Runnable() {
            @Override public void run() {
                main.removeCallbacks(badgeTask);
                main.post(badgeTask);
            }
        };

        rebuild();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(T.dp(BAR_HEIGHT_DP), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    @Override public void onShow() {
        if (!showing) {
            showing = true;
            host.store().onChange(storeListener);
            NoticeService.watch(noticeListener);
        }
        if (!terminalIconAttempted) loadTerminalIcon();
        rebuild();
    }

    @Override public void onHide() {
        if (showing) {
            showing = false;
            host.store().off(storeListener);
            NoticeService.unwatch(noticeListener);
            main.removeCallbacks(rebuildTask);
            main.removeCallbacks(badgeTask);
        }
    }

    @Override public void onApps() {
        cachedDefaults = null;
        rebuild();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onHide();
    }

    private void loadTerminalIcon() {
        if (terminalIconAttempted) return;
        terminalIconAttempted = true;
        final Context appCtx = getContext().getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                Drawable loaded = null;
                try (InputStream in = appCtx.getAssets().open("icons/terminal.png")) {
                    Bitmap bmp = BitmapFactory.decodeStream(in);
                    if (bmp != null) loaded = new BitmapDrawable(appCtx.getResources(), bmp);
                } catch (Exception ignored) {
                }
                final Drawable result = loaded;
                if (result != null) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            terminalIcon = result;
                            updateTerminalIcon();
                        }
                    });
                }
            }
        }, "sith-dock-icon").start();
    }

    private void rebuild() {
        removeAllViews();
        slots.clear();

        List<String> keys = resolveKeys();
        int count = 0;
        for (int i = 0; i < keys.size() && count < MAX_ITEMS; i++) {
            String key = keys.get(i);
            if (key == null || key.isEmpty()) continue;
            if (TERMINAL_KEY.equals(key)) {
                addSlot(null, true);
                count++;
            } else {
                App app = host.app(key);
                if (app == null) continue;
                addSlot(app, false);
                count++;
            }
        }
        updateBadges();
    }

    private List<String> resolveKeys() {
        List<String> keys = new ArrayList<>(MAX_ITEMS);
        JSONArray stored = host.store().array(Store.DOCK);
        if (stored.length() > 0) {
            for (int i = 0; i < stored.length(); i++) {
                String k = stored.optString(i, "");
                if (!k.isEmpty()) keys.add(k);
            }
            return keys;
        }

        if (cachedDefaults != null) return cachedDefaults;
        List<App> apps = host.apps();
        Set<String> used = new HashSet<>();
        String phone = findApp(apps, new Intent(Intent.ACTION_DIAL), PHONE_PKGS, PHONE_WORDS, used);
        if (phone != null) {
            keys.add(phone);
            used.add(phone);
        }
        String messages = findApp(apps, new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), MSG_PKGS, MSG_WORDS, used);
        if (messages != null) {
            keys.add(messages);
            used.add(messages);
        }
        keys.add(TERMINAL_KEY);
        String browser = findApp(apps, new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), BROWSER_PKGS, BROWSER_WORDS, used);
        if (browser != null) {
            keys.add(browser);
            used.add(browser);
        }
        if (!apps.isEmpty()) cachedDefaults = keys;
        return keys;
    }

    private String findApp(List<App> apps, Intent intent, String[] preferredPkgs, String[] words, Set<String> used) {
        if (apps == null || apps.isEmpty()) return null;
        PackageManager pm = getContext().getPackageManager();
        try {
            ResolveInfo ri = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && !"android".equals(ri.activityInfo.packageName)) {
                String key = keyForPackage(apps, ri.activityInfo.packageName, used);
                if (key != null) return key;
            }
            List<ResolveInfo> matches = pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (matches != null) {
                for (int i = 0; i < matches.size(); i++) {
                    ResolveInfo m = matches.get(i);
                    if (m.activityInfo == null) continue;
                    String key = keyForPackage(apps, m.activityInfo.packageName, used);
                    if (key != null) return key;
                }
            }
        } catch (Exception ignored) {
        }
        for (int i = 0; i < preferredPkgs.length; i++) {
            String key = keyForPackage(apps, preferredPkgs[i], used);
            if (key != null) return key;
        }
        for (int i = 0; i < apps.size(); i++) {
            App a = apps.get(i);
            String key = a.key();
            if (used.contains(key)) continue;
            String label = a.label != null ? a.label.toLowerCase(Locale.US) : "";
            String pkg = a.pkg != null ? a.pkg.toLowerCase(Locale.US) : "";
            for (int w = 0; w < words.length; w++) {
                if (label.contains(words[w]) || pkg.contains(words[w])) return key;
            }
        }
        return null;
    }

    private static String keyForPackage(List<App> apps, String pkg, Set<String> used) {
        if (pkg == null) return null;
        for (int i = 0; i < apps.size(); i++) {
            App a = apps.get(i);
            if (pkg.equals(a.pkg) && !used.contains(a.key())) return a.key();
        }
        return null;
    }

    private void addSlot(final App app, final boolean terminal) {
        Context c = getContext();

        final FrameLayout cell = new FrameLayout(c);
        cell.setClipChildren(false);
        cell.setClipToPadding(false);
        LayoutParams cellLp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        cellLp.gravity = Gravity.CENTER;

        int wrapSize = T.dp(ICON_SIZE_DP + 8);
        FrameLayout iconWrap = new FrameLayout(c);
        iconWrap.setClipChildren(false);
        iconWrap.setClipToPadding(false);
        FrameLayout.LayoutParams wrapLp = new FrameLayout.LayoutParams(wrapSize, wrapSize, Gravity.CENTER);

        int iconPx = T.dp(ICON_SIZE_DP);
        final ImageView icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER);

        if (terminal) {
            applyTerminalIcon(icon);
            cell.setContentDescription("Sith terminal");
        } else {
            if (app.icon != null) {
                icon.setImageDrawable(app.icon);
            } else {
                icon.setBackground(T.plate(16));
            }
            String desc = (app.label != null && !app.label.isEmpty()) ? app.label : app.pkg;
            cell.setContentDescription(desc);
        }
        iconWrap.addView(icon, iconLp);

        TextView badge = null;
        if (!terminal) {
            badge = T.text(c, "", 11, T.INK);
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            badge.setMinWidth(T.dp(20));
            badge.setMinimumWidth(T.dp(20));
            badge.setMinHeight(T.dp(20));
            badge.setMinimumHeight(T.dp(20));
            badge.setPadding(T.dp(5), 0, T.dp(5), 0);
            badge.setBackground(T.round(T.CRIMSON, 10, T.VOID));
            badge.setVisibility(GONE);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            iconWrap.addView(badge, badgeLp);
        }

        cell.addView(iconWrap, wrapLp);

        T.tap(cell, new Runnable() {
            @Override public void run() {
                if (terminal) {
                    host.terminal("Shell", "");
                } else {
                    host.launch(app, icon);
                }
            }
        });

        if (!terminal) {
            cell.setLongClickable(true);
            cell.setOnLongClickListener(new OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).setInterpolator(T.OUT).start();
                    host.menu(app, icon);
                    return true;
                }
            });
        }

        addView(cell, cellLp);
        slots.add(new Slot(terminal ? null : app.pkg, terminal, icon, badge));
    }

    private void applyTerminalIcon(ImageView icon) {
        if (terminalIcon != null) {
            icon.setBackground(null);
            icon.setPadding(0, 0, 0, 0);
            icon.setImageDrawable(terminalIcon);
        } else {
            icon.setBackground(T.plate(16));
            int pad = T.dp(14);
            icon.setPadding(pad, pad, pad, pad);
            icon.setImageDrawable(new Glyph("terminal", T.CRIMSON));
        }
    }

    private void updateTerminalIcon() {
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (s.terminal) applyTerminalIcon(s.icon);
        }
    }

    private void updateBadges() {
        for (int i = 0; i < slots.size(); i++) {
            Slot s = slots.get(i);
            if (s.badge == null || s.pkg == null) continue;
            int n = NoticeService.count(s.pkg);
            if (n > 0) {
                s.badge.setText(n > 99 ? "99+" : String.valueOf(n));
                s.badge.setVisibility(VISIBLE);
            } else {
                s.badge.setVisibility(GONE);
            }
        }
    }

    private static final class Slot {
        final String pkg;
        final boolean terminal;
        final ImageView icon;
        final TextView badge;

        Slot(String pkg, boolean terminal, ImageView icon, TextView badge) {
            this.pkg = pkg;
            this.terminal = terminal;
            this.icon = icon;
            this.badge = badge;
        }
    }
}
