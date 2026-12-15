package com.sith.os;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.app.NotificationManager;
import android.app.role.RoleManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** First-run setup: three calm steps with 3D Canvas art, optional permissions, and RoleManager home setup. */
final class SetupSheet extends FrameLayout implements Live {
    private static final int STEP_WELCOME = 0, STEP_ACCESS = 1, STEP_HOME = 2;
    private static final int REQ_HOME_ROLE = 9104;

    private final Host host;
    private final View[] dots = new View[3];
    private final View[] pages = new View[3];
    private final View backBtn;
    private final TextView skipBtn;
    private final ArtView art;

    // Step 2 live permission widgets
    private final PermRow rowNotice, rowWrite, rowDnd;

    // Step 3 live home widgets
    private final TextView homeStatus;
    private final TextView homePrimary;
    private final TextView homeSecondary;

    private int step = STEP_WELCOME;
    private boolean shown;
    private final Runnable refreshTask = this::refreshStates;
    private Application.ActivityLifecycleCallbacks lifecycle;

    SetupSheet(Context c, Host h) {
        super(c);
        this.host = h;
        setBackgroundColor(T.VOID);
        setClickable(true);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(T.dp(16), h.insetTop() + T.dp(12), T.dp(16), h.insetBottom() + T.dp(16));
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top bar: back button, 3 progress pills, skip button
        FrameLayout top = new FrameLayout(c);
        root.addView(top, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48)));

        ImageView back = new ImageView(c);
        back.setImageDrawable(new Glyph("back", T.DIM));
        back.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        back.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12));
        back.setContentDescription("Back");
        back.setVisibility(INVISIBLE);
        T.tap(back, () -> { if (step > 0) goTo(step - 1); });
        top.addView(back, new FrameLayout.LayoutParams(T.dp(48), T.dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        this.backBtn = back;

        LinearLayout pillRow = new LinearLayout(c);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            View d = new View(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(T.dp(i == 0 ? 28 : 10), T.dp(6));
            lp.setMargins(T.dp(4), 0, T.dp(4), 0);
            d.setBackground(T.round(i == 0 ? T.CRIMSON : T.LINE, 999, 0));
            pillRow.addView(d, lp);
            dots[i] = d;
        }
        top.addView(pillRow, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView skip = T.text(c, "Skip", 14, T.DIM);
        skip.setGravity(Gravity.CENTER);
        skip.setMinWidth(T.dp(48));
        skip.setMinHeight(T.dp(48));
        skip.setPadding(T.dp(12), 0, T.dp(4), 0);
        T.tap(skip, this::skipCurrent);
        top.addView(skip, new FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
        this.skipBtn = skip;

        // Large 3D Canvas art
        art = new ArtView(c);
        LinearLayout.LayoutParams artLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        artLp.topMargin = T.dp(8);
        artLp.bottomMargin = T.dp(8);
        root.addView(art, artLp);

        // Step container anchored low for one-hand reach
        FrameLayout stage = new FrameLayout(c);
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        root.addView(stage, stageLp);

        // Step 0: Welcome
        pages[STEP_WELCOME] = buildWelcomePage(c);
        stage.addView(pages[STEP_WELCOME], new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Step 1: Optional access
        rowNotice = new PermRow(c, "bell", "Notifications", "Badges and the notification shade", this::openNotificationAccess);
        rowWrite = new PermRow(c, "sun", "Modify settings", "Screen brightness and rotation", this::openWriteSettings);
        rowDnd = new PermRow(c, "moon", "Do not disturb", "Quiet mode in Control Center", this::openDndAccess);
        pages[STEP_ACCESS] = buildAccessPage(c);
        pages[STEP_ACCESS].setVisibility(GONE);
        stage.addView(pages[STEP_ACCESS], new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Step 2: Home app
        homeStatus = T.text(c, "", 13, T.DIM);
        homePrimary = primaryButton(c, "Set as home app", this::onHomePrimary);
        homeSecondary = secondaryButton(c, "Skip for now", this::finishSetup);
        pages[STEP_HOME] = buildHomePage(c);
        pages[STEP_HOME].setVisibility(GONE);
        stage.addView(pages[STEP_HOME], new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private View buildWelcomePage(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout eyebrow = new LinearLayout(c);
        eyebrow.setOrientation(LinearLayout.HORIZONTAL);
        eyebrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView rune = T.text(c, "SITH", 12, T.CRIMSON);
        rune.setTypeface(T.rune());
        eyebrow.addView(rune);
        TextView plain = T.text(c, "  Sith OS", 12, T.DIM);
        eyebrow.addView(plain);
        box.addView(eyebrow);

        TextView title = T.heading(c, "Welcome to Sith OS", 26);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        tLp.topMargin = T.dp(8);
        box.addView(title, tLp);

        TextView body = T.text(c, "A calm, dark home screen with a real Linux terminal built in. Setup takes a moment, and every step can be skipped.", 14, T.DIM);
        body.setLineSpacing(T.dp(3), 1f);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = T.dp(10);
        bLp.bottomMargin = T.dp(24);
        box.addView(body, bLp);

        box.addView(primaryButton(c, "Continue", () -> goTo(STEP_ACCESS)));
        return box;
    }

    private View buildAccessPage(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView title = T.heading(c, "Optional access", 24);
        box.addView(title);

        TextView body = T.text(c, "Turn on only what you want. Live status updates as soon as you return.", 14, T.DIM);
        body.setLineSpacing(T.dp(2), 1f);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = T.dp(6);
        bLp.bottomMargin = T.dp(14);
        box.addView(body, bLp);

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(rowNotice, rowParams(0));
        list.addView(rowWrite, rowParams(8));
        list.addView(rowDnd, rowParams(8));
        scroll.addView(list, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sLp.bottomMargin = T.dp(16);
        box.addView(scroll, sLp);

        box.addView(primaryButton(c, "Continue", () -> goTo(STEP_HOME)));
        return box;
    }

    private View buildHomePage(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView title = T.heading(c, "Make Sith OS home", 24);
        box.addView(title);

        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stLp.topMargin = T.dp(6);
        stLp.bottomMargin = T.dp(14);
        box.addView(homeStatus, stLp);

        // Clear note card about keeping the old launcher installed
        LinearLayout note = new LinearLayout(c);
        note.setOrientation(LinearLayout.HORIZONTAL);
        note.setGravity(Gravity.TOP);
        note.setBackground(T.plate(26));
        note.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14));

        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph("info", T.EMBER));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(T.dp(22), T.dp(22));
        iLp.topMargin = T.dp(2);
        iLp.rightMargin = T.dp(12);
        note.addView(icon, iLp);

        LinearLayout noteText = new LinearLayout(c);
        noteText.setOrientation(LinearLayout.VERTICAL);
        TextView noteHead = T.text(c, "Your old launcher stays installed", 14, T.INK);
        noteText.addView(noteHead);
        TextView noteBody = T.text(c, "Keep your previous launcher installed. Linux lives inside it, so leaving it in place keeps your terminal and files intact.", 12, T.DIM);
        noteBody.setLineSpacing(T.dp(2), 1f);
        LinearLayout.LayoutParams nbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nbLp.topMargin = T.dp(4);
        noteText.addView(noteBody, nbLp);
        note.addView(noteText, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        nLp.bottomMargin = T.dp(16);
        box.addView(note, nLp);

        box.addView(homePrimary);
        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48));
        secLp.topMargin = T.dp(8);
        box.addView(homeSecondary, secLp);
        return box;
    }

    private LinearLayout.LayoutParams rowParams(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = T.dp(topDp);
        return lp;
    }

    private TextView primaryButton(Context c, String label, Runnable action) {
        TextView b = T.text(c, label, 15, T.INK);
        b.setGravity(Gravity.CENTER);
        b.setBackground(T.hot(18));
        b.setMinimumHeight(T.dp(52));
        b.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(52)));
        T.tap(b, action);
        return b;
    }

    private TextView secondaryButton(Context c, String label, Runnable action) {
        TextView b = T.text(c, label, 14, T.DIM);
        b.setGravity(Gravity.CENTER);
        b.setBackground(T.plate(18));
        b.setMinimumHeight(T.dp(48));
        T.tap(b, action);
        return b;
    }

    private void goTo(int next) {
        if (next == step || next < 0 || next > STEP_HOME) return;
        final View out = pages[step];
        final View in = pages[next];
        final float dir = next > step ? 1f : -1f;
        step = next;

        backBtn.setVisibility(step == STEP_WELCOME ? INVISIBLE : VISIBLE);
        for (int i = 0; i < dots.length; i++) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) dots[i].getLayoutParams();
            lp.width = T.dp(i == step ? 28 : 10);
            dots[i].setLayoutParams(lp);
            dots[i].setBackground(T.round(i == step ? T.CRIMSON : T.LINE, 999, 0));
        }

        float shift = T.dp(24) * dir;
        out.animate().cancel();
        out.setVisibility(GONE);
        out.setAlpha(1f);
        out.setTranslationX(0f);

        in.animate().cancel();
        in.setVisibility(VISIBLE);
        in.setAlpha(0f);
        in.setTranslationX(shift);
        in.animate().alpha(1f).translationX(0f).setDuration(240).setInterpolator(T.OUT).start();

        art.setScene(step);
        refreshStates();
    }

    private void skipCurrent() {
        if (step < STEP_HOME) goTo(step + 1);
        else finishSetup();
    }

    private void onHomePrimary() {
        if (isHomeApp(getContext())) finishSetup();
        else requestHomeRole();
    }

    private void finishSetup() {
        host.store().put("setup", true);
        host.dismiss();
    }

    private void openNotificationAccess() {
        try {
            host.start(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (SecurityException e) {
            host.toast("Open Settings to allow notification access");
        }
    }

    private void openWriteSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getContext().getPackageName()));
            host.start(i);
        } catch (SecurityException e) {
            host.start(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        }
    }

    private void openDndAccess() {
        try {
            host.start(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
        } catch (SecurityException e) {
            host.toast("Open Settings to allow Do Not Disturb access");
        }
    }

    private void requestHomeRole() {
        Context c = getContext();
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                Intent i = RoleHelper.requestHomeIntent(c);
                if (i != null) {
                    Activity act = host.activity();
                    if (act != null) {
                        act.startActivityForResult(i, REQ_HOME_ROLE);
                        return;
                    }
                    host.start(i);
                    return;
                }
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // Fall back to system home settings below.
            }
        }
        try {
            host.start(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (SecurityException e) {
            host.toast("Open Settings to pick your home app");
        }
    }

    private void refreshStates() {
        Context c = getContext();
        boolean notice = hasNotificationAccess(c);
        boolean write = hasWriteSettings(c);
        boolean dnd = hasDndAccess(c);
        boolean home = isHomeApp(c);

        rowNotice.setGranted(notice);
        rowWrite.setGranted(write);
        rowDnd.setGranted(dnd);

        if (home) {
            homeStatus.setText("Sith OS is your home app.");
            homeStatus.setTextColor(T.GREEN);
            homePrimary.setText("Start using Sith OS");
            homeSecondary.setVisibility(GONE);
        } else {
            homeStatus.setText("Choose Sith OS in the system prompt, or skip and set it later.");
            homeStatus.setTextColor(T.DIM);
            homePrimary.setText("Set as home app");
            homeSecondary.setVisibility(VISIBLE);
        }
        skipBtn.setText(step == STEP_HOME && home ? "Done" : "Skip");

        art.setStates(notice, write, dnd, home);
    }

    private static boolean hasNotificationAccess(Context c) {
        if (NoticeService.live() != null) return true;
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && nm.isNotificationListenerAccessGranted(new ComponentName(c, NoticeService.class))) {
                    return true;
                }
            }
            String enabled = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            return enabled != null && enabled.contains(c.getPackageName());
        } catch (SecurityException e) {
            return false;
        }
    }

    private static boolean hasWriteSettings(Context c) {
        try {
            return Settings.System.canWrite(c);
        } catch (SecurityException e) {
            return false;
        }
    }

    private static boolean hasDndAccess(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.isNotificationPolicyAccessGranted();
        } catch (SecurityException e) {
            return false;
        }
    }

    private static boolean isHomeApp(Context c) {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                if (RoleHelper.isHomeHeld(c)) return true;
            } catch (SecurityException ignored) {
                // Fall back to PackageManager check.
            }
        }
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = c.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && c.getPackageName().equals(ri.activityInfo.packageName);
        } catch (SecurityException e) {
            return false;
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && shown) refreshStates();
    }

    @Override
    public void onShow() {
        shown = true;
        refreshStates();
        NoticeService.watch(refreshTask);
        Activity act = host.activity();
        if (act != null && lifecycle == null) {
            final Activity target = act;
            lifecycle = new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityResumed(Activity a) { if (a == target && shown) post(refreshTask); }
                @Override public void onActivityCreated(Activity a, Bundle b) {}
                @Override public void onActivityStarted(Activity a) {}
                @Override public void onActivityPaused(Activity a) {}
                @Override public void onActivityStopped(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                @Override public void onActivityDestroyed(Activity a) {}
            };
            act.getApplication().registerActivityLifecycleCallbacks(lifecycle);
        }
    }

    @Override
    public void onHide() {
        shown = false;
        removeCallbacks(refreshTask);
        NoticeService.unwatch(refreshTask);
        art.stopAnim();
        for (View p : pages) p.animate().cancel();
        Activity act = host.activity();
        if (act != null && lifecycle != null) {
            act.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            lifecycle = null;
        }
    }

    @Override
    public void onApps() {
        if (shown) refreshStates();
    }

    /** API 29+ RoleManager helper isolated so API 26-28 devices never verify RoleManager. */
    private static final class RoleHelper {
        static boolean isHomeHeld(Context c) {
            if (Build.VERSION.SDK_INT < 29) return false;
            RoleManager rm = c.getSystemService(RoleManager.class);
            return rm != null && rm.isRoleHeld(RoleManager.ROLE_HOME);
        }

        static Intent requestHomeIntent(Context c) {
            if (Build.VERSION.SDK_INT < 29) return null;
            RoleManager rm = c.getSystemService(RoleManager.class);
            if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_HOME)) return null;
            return rm.createRequestRoleIntent(RoleManager.ROLE_HOME);
        }
    }

    /** One optional permission row with live status pill. */
    private static final class PermRow extends LinearLayout {
        private final ImageView icon;
        private final LinearLayout pill;
        private final ImageView check;
        private final TextView badge;
        private final String iconId;
        private Boolean lastGranted;

        PermRow(Context c, String iconId, String title, String desc, Runnable action) {
            super(c);
            this.iconId = iconId;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(T.plate(18));
            setPadding(T.dp(14), T.dp(12), T.dp(12), T.dp(12));
            setMinimumHeight(T.dp(60));

            icon = new ImageView(c);
            icon.setImageDrawable(new Glyph(iconId, T.EMBER));
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(T.dp(22), T.dp(22));
            iLp.rightMargin = T.dp(12);
            addView(icon, iLp);

            LinearLayout text = new LinearLayout(c);
            text.setOrientation(VERTICAL);
            text.addView(T.text(c, title, 14, T.INK));
            TextView sub = T.text(c, desc, 12, T.DIM);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            sLp.topMargin = T.dp(2);
            text.addView(sub, sLp);
            addView(text, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            pill = new LinearLayout(c);
            pill.setOrientation(HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(T.dp(12), T.dp(6), T.dp(12), T.dp(6));
            pill.setMinimumHeight(T.dp(32));

            check = new ImageView(c);
            check.setImageDrawable(new Glyph("check", T.GREEN));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(T.dp(14), T.dp(14));
            cLp.rightMargin = T.dp(4);
            pill.addView(check, cLp);

            badge = T.text(c, "Allow", 12, T.INK);
            pill.addView(badge);

            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            pLp.leftMargin = T.dp(8);
            addView(pill, pLp);

            T.tap(this, action);
            setGranted(false);
        }

        void setGranted(boolean granted) {
            if (lastGranted != null && lastGranted == granted) return;
            lastGranted = granted;
            if (granted) {
                icon.setImageDrawable(new Glyph(iconId, T.GREEN));
                check.setVisibility(VISIBLE);
                badge.setText("Allowed");
                badge.setTextColor(T.GREEN);
                pill.setBackground(T.round(T.alpha(T.GREEN, 0.14f), 999, T.alpha(T.GREEN, 0.45f)));
            } else {
                icon.setImageDrawable(new Glyph(iconId, T.EMBER));
                check.setVisibility(GONE);
                badge.setText("Allow");
                badge.setTextColor(T.INK);
                pill.setBackground(T.round(T.alpha(T.CRIMSON, 0.22f), 999, T.CRIMSON));
            }
        }
    }

    /**
     * Large 3D Canvas art for the three setup steps.
     * Static at rest (zero idle loops), gently tilts on touch drag, and settles with T.OUT.
     * Zero allocations in onDraw.
     */
    private static final class ArtView extends View {
        // Scene 0: Faceted Sith Holocron (octahedron)
        private static final float[][] OCT_V = {
                {0f, -1.25f, 0f}, {0.95f, 0f, 0f}, {0f, 0f, 0.95f},
                {-0.95f, 0f, 0f}, {0f, 0f, -0.95f}, {0f, 1.25f, 0f}
        };
        private static final int[][] OCT_F = {
                {0, 1, 2}, {0, 2, 3}, {0, 3, 4}, {0, 4, 1},
                {5, 2, 1}, {5, 3, 2}, {5, 4, 3}, {5, 1, 4}
        };

        // Scene 1: 3D Beveled Shield Prism (6-sided shield front/back)
        private static final float[][] SHD_V = {
                {0f, -1.12f, -0.22f}, {0.86f, -0.62f, -0.22f}, {0.72f, 0.46f, -0.22f},
                {0f, 1.15f, -0.22f}, {-0.72f, 0.46f, -0.22f}, {-0.86f, -0.62f, -0.22f},
                {0f, -1.12f, 0.28f}, {0.86f, -0.62f, 0.28f}, {0.72f, 0.46f, 0.28f},
                {0f, 1.15f, 0.28f}, {-0.72f, 0.46f, 0.28f}, {-0.86f, -0.62f, 0.28f},
                {0f, -0.04f, -0.46f}
        };
        private static final int[][] SHD_F = {
                {12, 1, 0}, {12, 2, 1}, {12, 3, 2}, {12, 4, 3}, {12, 5, 4}, {12, 0, 5},
                {0, 1, 7, 6}, {1, 2, 8, 7}, {2, 3, 9, 8}, {3, 4, 10, 9}, {4, 5, 11, 10}, {5, 0, 6, 11}
        };

        // Scene 2: Twin 3D Monoliths (Sith OS front monolith + preserved Linux core behind-right)
        private static final float[][] MONO_V = {
                // Main monolith (0..7)
                {-0.78f, -1.08f, -0.34f}, {0.22f, -1.08f, -0.34f}, {0.22f, 0.98f, -0.34f}, {-0.78f, 0.98f, -0.34f},
                {-0.78f, -1.08f, 0.14f}, {0.22f, -1.08f, 0.14f}, {0.22f, 0.98f, 0.14f}, {-0.78f, 0.98f, 0.14f},
                // Companion Linux cube (8..15)
                {0.44f, -0.22f, 0.08f}, {1.08f, -0.22f, 0.08f}, {1.08f, 0.62f, 0.08f}, {0.44f, 0.62f, 0.08f},
                {0.44f, -0.22f, 0.68f}, {1.08f, -0.22f, 0.68f}, {1.08f, 0.62f, 0.68f}, {0.44f, 0.62f, 0.68f}
        };
        private static final int[][] MONO_F = {
                {0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {3, 7, 6, 2}, {1, 2, 6, 5}, {0, 4, 7, 3},
                {8, 11, 10, 9}, {12, 13, 14, 15}, {8, 9, 13, 12}, {11, 15, 14, 10}, {9, 10, 14, 13}, {8, 12, 15, 11}
        };
        private static final float[] NODE_ANGLES = {-2.25f, -0.89f, 0.55f};

        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path facePath = new Path();
        private final Path ringPath = new Path();

        // Pre-allocated projection buffers
        private final float[] vx = new float[20], vy = new float[20], vz = new float[20];
        private final float[] sx = new float[20], sy = new float[20];
        private final int[] order = new int[16];
        private final float[] depth = new float[16];

        private int scene = STEP_WELCOME;
        private boolean noticeOn, writeOn, dndOn, homeOn;

        private float basePitch = 0.28f, baseYaw = 0.42f;
        private float dragPitch, dragYaw;
        private float lastX, lastY;
        private float settleScale = 1f;
        private ValueAnimator anim;
        private float cx, cy, unit;

        ArtView(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            fillPaint.setStyle(Paint.Style.FILL);
            edgePaint.setStyle(Paint.Style.STROKE);
            edgePaint.setStrokeWidth(Math.max(1.5f, T.dp(1.2f)));
            edgePaint.setStrokeJoin(Paint.Join.ROUND);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(Math.max(1.5f, T.dp(1.3f)));
            dotPaint.setStyle(Paint.Style.FILL);
        }

        void setScene(int s) {
            scene = s;
            if (s == STEP_WELCOME) { basePitch = 0.28f; baseYaw = 0.42f; }
            else if (s == STEP_ACCESS) { basePitch = 0.18f; baseYaw = -0.30f; }
            else { basePitch = 0.22f; baseYaw = -0.38f; }
            animateSettle(dragPitch, dragYaw, 0.92f);
        }

        void setStates(boolean notice, boolean write, boolean dnd, boolean home) {
            if (noticeOn != notice || writeOn != write || dndOn != dnd || homeOn != home) {
                noticeOn = notice;
                writeOn = write;
                dndOn = dnd;
                homeOn = home;
                invalidate();
            }
        }

        void stopAnim() {
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
        }

        private void animateSettle(final float fromP, final float fromY, final float fromScale) {
            stopAnim();
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(260);
            anim.setInterpolator(T.OUT);
            anim.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                dragPitch = fromP * (1f - t);
                dragYaw = fromY * (1f - t);
                settleScale = fromScale + (1f - fromScale) * t;
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            cx = w * 0.5f;
            cy = h * 0.48f;
            unit = Math.min(w, h) * 0.34f;
            if (unit < 1f) unit = 1f;
            haloPaint.setShader(new RadialGradient(cx, cy, unit * 1.65f,
                    new int[]{T.alpha(T.CRIMSON, 0.26f), T.alpha(T.BLOOD, 0.09f), T.alpha(T.VOID, 0f)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            shadowPaint.setShader(new RadialGradient(cx, cy + unit * 1.24f, unit * 1.15f,
                    new int[]{T.alpha(T.VOID, 0.72f), T.alpha(T.VOID, 0f)}, null, Shader.TileMode.CLAMP));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                stopAnim();
                lastX = e.getX();
                lastY = e.getY();
                return true;
            } else if (a == MotionEvent.ACTION_MOVE) {
                float dx = (e.getX() - lastX) / Math.max(1f, unit * 2.2f);
                float dy = (e.getY() - lastY) / Math.max(1f, unit * 2.2f);
                lastX = e.getX();
                lastY = e.getY();
                dragYaw = clamp(dragYaw + dx, -0.45f, 0.45f);
                dragPitch = clamp(dragPitch - dy, -0.38f, 0.38f);
                invalidate();
                return true;
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                animateSettle(dragPitch, dragYaw, 1f);
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (unit <= 1f) return;
            canvas.drawCircle(cx, cy, unit * 1.65f, haloPaint);
            canvas.save();
            canvas.scale(1f, 0.28f, cx, cy + unit * 1.24f);
            canvas.drawCircle(cx, cy + unit * 1.24f, unit * 1.15f, shadowPaint);
            canvas.restore();

            float pitch = basePitch + dragPitch;
            float yaw = baseYaw + dragYaw;

            if (scene == STEP_WELCOME) {
                drawOrbitalRing(canvas, 1.38f, pitch + 0.55f, yaw, T.alpha(T.CRIMSON, 0.55f), true);
                drawMesh(canvas, OCT_V, OCT_F, pitch, yaw, T.CRIMSON, T.EMBER, -1, 0);
                drawOrbitalRing(canvas, 1.38f, pitch + 0.55f, yaw, T.alpha(T.EMBER, 0.85f), false);
            } else if (scene == STEP_ACCESS) {
                drawOrbitalRing(canvas, 1.34f, pitch + 0.35f, yaw, T.alpha(T.LINE, 0.9f), true);
                drawMesh(canvas, SHD_V, SHD_F, pitch, yaw, T.CRIMSON, T.EMBER, -1, 0);
                drawAccessNodes(canvas, pitch, yaw);
            } else {
                int accent = homeOn ? T.GREEN : T.EMBER;
                drawMesh(canvas, MONO_V, MONO_F, pitch, yaw, T.CRIMSON, accent, 6, T.RAISED);
                drawBridge(canvas, pitch, yaw, accent);
            }
        }

        private void drawMesh(Canvas canvas, float[][] verts, int[][] faces,
                              float pitch, float yaw, int mainColor, int rimColor,
                              int splitFace, int secondColor) {
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
            float f = 4.2f;
            float sc = unit * settleScale;

            for (int i = 0; i < verts.length; i++) {
                float x = verts[i][0], y = verts[i][1], z = verts[i][2];
                float x1 = x * cyw - z * syw;
                float z1 = x * syw + z * cyw;
                float y2 = y * cp - z1 * sp;
                float z2 = y * sp + z1 * cp;
                vx[i] = x1; vy[i] = y2; vz[i] = z2;
                float p = f / (f + z2 + 1.4f);
                sx[i] = cx + x1 * sc * p;
                sy[i] = cy + y2 * sc * p;
            }

            int n = faces.length;
            for (int i = 0; i < n; i++) {
                int[] face = faces[i];
                float zSum = 0f;
                for (int idx : face) zSum += vz[idx];
                depth[i] = zSum / face.length;
                order[i] = i;
            }
            // Painter's sort: back (larger z) to front (smaller z)
            for (int i = 1; i < n; i++) {
                int k = order[i];
                float kd = depth[k];
                int j = i - 1;
                while (j >= 0 && depth[order[j]] < kd) {
                    order[j + 1] = order[j];
                    j--;
                }
                order[j + 1] = k;
            }

            for (int oi = 0; oi < n; oi++) {
                int fi = order[oi];
                int[] face = faces[fi];
                int i0 = face[0], i1 = face[1], i2 = face[2];
                float ax = vx[i1] - vx[i0], ay = vy[i1] - vy[i0], az = vz[i1] - vz[i0];
                float bx = vx[i2] - vx[i0], by = vy[i2] - vy[i0], bz = vz[i2] - vz[i0];
                float nx = ay * bz - az * by;
                float ny = az * bx - ax * bz;
                float nz = ax * by - ay * bx;
                float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len < 1e-5f) continue;
                nx /= len; ny /= len; nz /= len;
                if (nz > 0.15f) continue; // backface cull

                // Top-front light
                float light = clamp(nx * 0.25f - ny * 0.78f - nz * 0.56f, 0f, 1f);
                boolean secondary = splitFace >= 0 && fi >= splitFace;
                int dark = secondary ? T.VOID : T.CARD;
                int mid = secondary ? secondColor : T.RAISED;
                int lit = secondary ? T.LINE : mainColor;
                int col = light < 0.5f ? blend(dark, mid, light * 2f) : blend(mid, lit, (light - 0.5f) * 2f);

                facePath.reset();
                facePath.moveTo(sx[face[0]], sy[face[0]]);
                for (int k = 1; k < face.length; k++) facePath.lineTo(sx[face[k]], sy[face[k]]);
                facePath.close();

                fillPaint.setColor(col);
                canvas.drawPath(facePath, fillPaint);

                edgePaint.setColor(secondary ? T.alpha(T.DIM, 0.45f) : T.alpha(rimColor, 0.35f + light * 0.5f));
                canvas.drawPath(facePath, edgePaint);
            }
        }

        private void drawOrbitalRing(Canvas canvas, float radius, float pitch, float yaw, int color, boolean backHalf) {
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
            float f = 4.2f, sc = unit * settleScale;
            int segs = 36;
            boolean started = false;
            ringPath.reset();
            for (int i = 0; i <= segs; i++) {
                float a = (float) (i * Math.PI * 2.0 / segs);
                float x = (float) Math.cos(a) * radius;
                float z = (float) Math.sin(a) * radius;
                float x1 = x * cyw - z * syw;
                float z1 = x * syw + z * cyw;
                float y2 = -z1 * sp;
                float z2 = z1 * cp;
                boolean isBack = z2 >= 0f;
                if (isBack == backHalf) {
                    float p = f / (f + z2 + 1.4f);
                    float px = cx + x1 * sc * p;
                    float py = cy + y2 * sc * p;
                    if (!started) { ringPath.moveTo(px, py); started = true; }
                    else ringPath.lineTo(px, py);
                } else {
                    started = false;
                }
            }
            ringPaint.setColor(color);
            canvas.drawPath(ringPath, ringPaint);
        }

        private void drawAccessNodes(Canvas canvas, float pitch, float yaw) {
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
            float f = 4.2f, sc = unit * settleScale;
            float r = 1.34f;
            for (int i = 0; i < 3; i++) {
                float x = (float) Math.cos(NODE_ANGLES[i]) * r;
                float y = (i - 1) * 0.38f;
                float z = (float) Math.sin(NODE_ANGLES[i]) * r * 0.45f - 0.35f;
                float x1 = x * cyw - z * syw;
                float z1 = x * syw + z * cyw;
                float y2 = y * cp - z1 * sp;
                float z2 = y * sp + z1 * cp;
                float p = f / (f + z2 + 1.4f);
                float px = cx + x1 * sc * p;
                float py = cy + y2 * sc * p;
                boolean on = i == 0 ? noticeOn : (i == 1 ? writeOn : dndOn);
                int c = on ? T.GREEN : T.CRIMSON;
                dotPaint.setColor(T.alpha(c, 0.25f));
                canvas.drawCircle(px, py, T.dp(12), dotPaint);
                dotPaint.setColor(c);
                canvas.drawCircle(px, py, T.dp(5.5f), dotPaint);
            }
        }

        private void drawBridge(Canvas canvas, float pitch, float yaw, int accent) {
            // Subtle status keystone glow on the main monolith
            float x = -0.28f, y = -0.20f, z = -0.38f;
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            float cyw = (float) Math.cos(yaw), syw = (float) Math.sin(yaw);
            float x1 = x * cyw - z * syw;
            float z1 = x * syw + z * cyw;
            float y2 = y * cp - z1 * sp;
            float z2 = y * sp + z1 * cp;
            float p = 4.2f / (4.2f + z2 + 1.4f);
            float sc = unit * settleScale;
            float px = cx + x1 * sc * p;
            float py = cy + y2 * sc * p;
            dotPaint.setColor(T.alpha(accent, 0.28f));
            canvas.drawCircle(px, py, T.dp(14), dotPaint);
            dotPaint.setColor(accent);
            canvas.drawCircle(px, py, T.dp(5f), dotPaint);
        }

        private static float clamp(float v, float min, float max) {
            return v < min ? min : (v > max ? max : v);
        }

        private static int blend(int a, int b, float t) {
            int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            int r = Math.round(ar + (br - ar) * t);
            int g = Math.round(ag + (bg - ag) * t);
            int bl = Math.round(ab + (bb - ab) * t);
            return 0xFF000000 | (r << 16) | (g << 8) | bl;
        }
    }
}
