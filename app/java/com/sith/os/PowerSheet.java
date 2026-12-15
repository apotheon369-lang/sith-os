package com.sith.os;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Wireless debugging, quick system switches, and honest access states. */
final class PowerSheet extends FrameLayout implements Live {
    private static final String KEY_ADB_WIFI = "adb_wifi_enabled";
    private static final String KEY_DNS_MODE = "private_dns_mode";
    private static final String KEY_DNS_SPEC = "private_dns_specifier";
    private static final String ADGUARD_HOST = "dns.adguard-dns.com";
    private static final int STAY_AWAKE_MASK = BatteryManager.BATTERY_PLUGGED_AC
            | BatteryManager.BATTERY_PLUGGED_USB
            | BatteryManager.BATTERY_PLUGGED_WIRELESS;

    private static final int ROOT_CHECKING = 0;
    private static final int ROOT_YES = 1;
    private static final int ROOT_NO = -1;

    private final Host h;
    private final Handler main = new Handler(Looper.getMainLooper());

    private LinearLayout headerBar;
    private LinearLayout scrollBody;

    private ImageView wifiAdbIcon;
    private TextView wifiAdbState;
    private TextView wifiAdbHint;
    private Switch3D wifiAdbSwitch;

    private TextView adbBadge;
    private TextView adbDetail;
    private TextView rootBadge;
    private TextView rootDetail;
    private TextView permBadge;
    private TextView permDetail;

    private LinearLayout permBanner;
    private View animRow;
    private View dnsRow;
    private View awakeRow;
    private Switch3D animSwitch;
    private Switch3D dnsSwitch;
    private Switch3D awakeSwitch;
    private TextView animDetail;
    private TextView dnsDetail;
    private TextView awakeDetail;

    private boolean shown;
    private ContentObserver observer;
    private int rootToken;
    private int rootState = ROOT_CHECKING;
    private Thread rootThread;
    private volatile Process rootProcess;

    PowerSheet(Context c, Host h) {
        super(c);
        this.h = h;
        setBackgroundColor(T.VOID);
        setClickable(true);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        root.addView(buildHeader(c), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        View headerLine = new View(c);
        headerLine.setBackgroundColor(T.LINE);
        root.addView(headerLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1))));

        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        scrollBody = new LinearLayout(c);
        scrollBody.setOrientation(LinearLayout.VERTICAL);
        scrollBody.setPadding(T.dp(16), T.dp(16), T.dp(16), h.insetBottom() + T.dp(24));
        scroll.addView(scrollBody, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        scrollBody.addView(buildWirelessCard(c), cardLp(0));
        scrollBody.addView(buildToolsCard(c), cardLp(16));
        scrollBody.addView(buildPairCard(c), cardLp(16));
        scrollBody.addView(buildAccessCard(c), cardLp(16));
        scrollBody.addView(buildSwitchesCard(c), cardLp(16));

        refreshState(false);
    }

    private View buildHeader(Context c) {
        headerBar = new LinearLayout(c);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(T.dp(16), h.insetTop() + T.dp(12), T.dp(16), T.dp(12));

        LinearLayout titleWrap = new LinearLayout(c);
        titleWrap.setOrientation(LinearLayout.HORIZONTAL);
        titleWrap.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.addView(titleWrap, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = T.heading(c, "Power", 24);
        titleWrap.addView(title);

        TextView rune = T.text(c, "POWER", 12, T.CRIMSON);
        rune.setTypeface(T.rune());
        rune.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        runeLp.leftMargin = T.dp(10);
        titleWrap.addView(rune, runeLp);

        FrameLayout closeBtn = new FrameLayout(c);
        closeBtn.setBackground(T.plate(18));
        closeBtn.setContentDescription("Close Power");
        ImageView closeIcon = new ImageView(c);
        closeIcon.setImageDrawable(new Glyph("close", T.INK));
        closeBtn.addView(closeIcon, new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
        T.tap(closeBtn, h::dismiss);
        headerBar.addView(closeBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        return headerBar;
    }

    private View buildWirelessCard(Context c) {
        LinearLayout card = card(c);

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top, matchWrap());

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = T.dp(12);
        top.addView(left, leftLp);

        LinearLayout labelRow = new LinearLayout(c);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        left.addView(labelRow, matchWrap());

        wifiAdbIcon = new ImageView(c);
        wifiAdbIcon.setImageDrawable(new Glyph("wifi", T.DIM));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        icLp.rightMargin = T.dp(8);
        labelRow.addView(wifiAdbIcon, icLp);

        TextView title = T.text(c, "Wireless debugging", 17, T.INK);
        labelRow.addView(title);

        wifiAdbState = T.text(c, "Off", 13, T.DIM);
        LinearLayout.LayoutParams stLp = matchWrap();
        stLp.topMargin = T.dp(6);
        left.addView(wifiAdbState, stLp);

        wifiAdbSwitch = new Switch3D(c, true);
        wifiAdbSwitch.setContentDescription("Wireless debugging");
        T.tap(wifiAdbSwitch, this::onToggleWirelessDebugging);
        top.addView(wifiAdbSwitch);

        LinearLayout footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footLp = matchWrap();
        footLp.topMargin = T.dp(14);
        card.addView(footer, footLp);

        wifiAdbHint = T.text(c, "", 12, T.DIM);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        hintLp.rightMargin = T.dp(8);
        footer.addView(wifiAdbHint, hintLp);

        View devBtn = compactAction(c, "gear", "Developer options", false, this::openWirelessDebugging);
        footer.addView(devBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, T.dp(48)));

        LinearLayout warn = new LinearLayout(c);
        warn.setOrientation(LinearLayout.HORIZONTAL);
        warn.setGravity(Gravity.CENTER_VERTICAL);
        warn.setBackground(T.round(T.alpha(T.BLOOD, 0.32f), 16, T.LINE));
        warn.setPadding(T.dp(12), T.dp(10), T.dp(12), T.dp(10));
        LinearLayout.LayoutParams warnLp = matchWrap();
        warnLp.topMargin = T.dp(12);
        card.addView(warn, warnLp);

        ImageView warnIcon = new ImageView(c);
        warnIcon.setImageDrawable(new Glyph("info", T.EMBER));
        LinearLayout.LayoutParams wicLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        wicLp.rightMargin = T.dp(10);
        warn.addView(warnIcon, wicLp);

        TextView warnText = T.text(c, "Keep wireless debugging off on public Wi-Fi.", 12, T.EMBER);
        warn.addView(warnText, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        return card;
    }

    private View buildToolsCard(Context c) {
        LinearLayout card = card(c);

        card.addView(T.text(c, "Bridge and shells", 16, T.INK), matchWrap());

        LinearLayout row1 = new LinearLayout(c);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = matchWrap();
        r1Lp.topMargin = T.dp(12);
        card.addView(row1, r1Lp);

        row1.addView(toolTile(c, "wifi", "Connect", "sith-bridge connect",
                () -> h.terminal("Connect", "sith-bridge connect")), gridCellLp(true));
        row1.addView(toolTile(c, "terminal", "Android shell", "adb shell",
                () -> h.terminal("Android shell", "adb shell")), gridCellLp(false));

        LinearLayout row2 = new LinearLayout(c);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r2Lp = matchWrap();
        r2Lp.topMargin = T.dp(8);
        card.addView(row2, r2Lp);

        row2.addView(toolTile(c, "play", "Start Shizuku", "sith-bridge shizuku",
                () -> h.terminal("Start Shizuku", "sith-bridge shizuku")), gridCellLp(true));
        row2.addView(toolTile(c, "info", "Phone report", "sith-bridge report",
                () -> h.terminal("Phone report", "sith-bridge report")), gridCellLp(false));

        View linuxBtn = toolWideButton(c, "terminal", "Linux root shell", "Sith Linux terminal", true,
                () -> h.terminal("Linux root shell", ""));
        LinearLayout.LayoutParams linuxLp = matchWrap();
        linuxLp.topMargin = T.dp(8);
        card.addView(linuxBtn, linuxLp);

        return card;
    }

    private View buildPairCard(Context c) {
        LinearLayout card = card(c);

        card.addView(T.text(c, "First-time pairing", 16, T.INK), matchWrap());
        TextView sub = T.text(c, "Pair this phone with Linux once so wireless ADB can reconnect.", 12, T.DIM);
        LinearLayout.LayoutParams subLp = matchWrap();
        subLp.topMargin = T.dp(4);
        card.addView(sub, subLp);

        card.addView(stepRow(c, "1", "Open Wireless debugging in Developer options and turn it on."), stepLp(12));
        card.addView(stepRow(c, "2", "Tap \"Pair device with pairing code\" to see the port and 6-digit code."), stepLp(8));
        card.addView(stepRow(c, "3", "Start Pair below and enter that port and code."), stepLp(8));

        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = matchWrap();
        actLp.topMargin = T.dp(14);
        card.addView(actions, actLp);

        View openBtn = compactAction(c, "gear", "Open settings", false, this::openWirelessDebugging);
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        openLp.rightMargin = T.dp(8);
        actions.addView(openBtn, openLp);

        View pairBtn = compactAction(c, "terminal", "Pair", true, () -> h.terminal("Pair", "sith-bridge pair"));
        actions.addView(pairBtn, new LinearLayout.LayoutParams(0, T.dp(48), 1f));

        return card;
    }

    private View buildAccessCard(Context c) {
        LinearLayout card = card(c);

        card.addView(T.text(c, "Access", 16, T.INK), matchWrap());
        TextView sub = T.text(c, "Current privileges on this device", 12, T.DIM);
        LinearLayout.LayoutParams subLp = matchWrap();
        subLp.topMargin = T.dp(4);
        card.addView(sub, subLp);

        TextView[] linuxOut = new TextView[2];
        card.addView(accessRow(c, "Linux root", "Yes", "Full root inside the local Linux environment.", linuxOut), stepLp(12));
        styleBadge(linuxOut[0], "Yes", T.GREEN);

        card.addView(divider(c), dividerLp());

        TextView[] adbOut = new TextView[2];
        card.addView(accessRow(c, "Android shell", "Off", "Turn on wireless debugging for Android shell.", adbOut), matchWrap());
        adbBadge = adbOut[0];
        adbDetail = adbOut[1];

        card.addView(divider(c), dividerLp());

        TextView[] rootOut = new TextView[2];
        card.addView(accessRow(c, "System root", "Checking", "Running su -c id…", rootOut), matchWrap());
        rootBadge = rootOut[0];
        rootDetail = rootOut[1];

        card.addView(divider(c), dividerLp());

        TextView[] permOut = new TextView[2];
        card.addView(accessRow(c, "Secure settings", "Not granted", "Grant WRITE_SECURE_SETTINGS via ADB for direct switches.", permOut), matchWrap());
        permBadge = permOut[0];
        permDetail = permOut[1];

        return card;
    }

    private View buildSwitchesCard(Context c) {
        LinearLayout card = card(c);

        card.addView(T.text(c, "System switches", 16, T.INK), matchWrap());
        TextView sub = T.text(c, "Requires WRITE_SECURE_SETTINGS", 12, T.DIM);
        LinearLayout.LayoutParams subLp = matchWrap();
        subLp.topMargin = T.dp(4);
        card.addView(sub, subLp);

        permBanner = new LinearLayout(c);
        permBanner.setOrientation(LinearLayout.VERTICAL);
        permBanner.setBackground(T.round(T.RAISED, 18, T.LINE));
        permBanner.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12));
        LinearLayout.LayoutParams banLp = matchWrap();
        banLp.topMargin = T.dp(12);
        card.addView(permBanner, banLp);

        TextView banText = T.text(c,
                "WRITE_SECURE_SETTINGS is not granted yet. Pair once, grant it via ADB, or open Android settings.",
                12, T.DIM);
        permBanner.addView(banText, matchWrap());

        LinearLayout banBtns = new LinearLayout(c);
        banBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bbLp = matchWrap();
        bbLp.topMargin = T.dp(10);
        permBanner.addView(banBtns, bbLp);

        String grantCmd = "adb shell pm grant " + c.getPackageName() + " " + Manifest.permission.WRITE_SECURE_SETTINGS;
        View grantBtn = compactAction(c, "terminal", "Grant via ADB", true,
                () -> h.terminal("Grant permission", grantCmd));
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        gLp.rightMargin = T.dp(8);
        banBtns.addView(grantBtn, gLp);

        View settingsBtn = compactAction(c, "gear", "Settings", false, this::openWirelessDebugging);
        banBtns.addView(settingsBtn, new LinearLayout.LayoutParams(0, T.dp(48), 1f));

        animSwitch = new Switch3D(c, false);
        animDetail = T.text(c, "1× animation scales", 12, T.DIM);
        animRow = switchRow(c, "Fast animations", animDetail, animSwitch, this::onToggleFastAnimations);
        card.addView(animRow, stepLp(12));

        card.addView(divider(c), dividerLp());

        dnsSwitch = new Switch3D(c, false);
        dnsDetail = T.text(c, ADGUARD_HOST, 12, T.DIM);
        dnsRow = switchRow(c, "Ad-blocking private DNS", dnsDetail, dnsSwitch, this::onTogglePrivateDns);
        card.addView(dnsRow, matchWrap());

        card.addView(divider(c), dividerLp());

        awakeSwitch = new Switch3D(c, false);
        awakeDetail = T.text(c, "Screen sleeps normally while charging", 12, T.DIM);
        awakeRow = switchRow(c, "Stay awake while charging", awakeDetail, awakeSwitch, this::onToggleStayAwake);
        card.addView(awakeRow, matchWrap());

        return card;
    }

    private LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(T.plate(26));
        l.setPadding(T.dp(16), T.dp(16), T.dp(16), T.dp(16));
        return l;
    }

    private View toolTile(Context c, String glyph, String label, String subtitle, Runnable action) {
        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.VERTICAL);
        btn.setBackground(T.plate(18));
        btn.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12));
        btn.setMinimumHeight(T.dp(76));

        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyph, T.CRIMSON));
        btn.addView(iv, new LinearLayout.LayoutParams(T.dp(20), T.dp(20)));

        TextView t = T.text(c, label, 14, T.INK);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = matchWrap();
        tLp.topMargin = T.dp(8);
        btn.addView(t, tLp);

        TextView sub = T.text(c, subtitle, 12, T.DIM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = matchWrap();
        subLp.topMargin = T.dp(2);
        btn.addView(sub, subLp);

        T.tap(btn, action);
        return btn;
    }

    private View toolWideButton(Context c, String glyph, String label, String subtitle, boolean hot, Runnable action) {
        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setBackground(hot ? T.hot(18) : T.plate(18));
        btn.setPadding(T.dp(14), T.dp(12), T.dp(14), T.dp(12));
        btn.setMinimumHeight(T.dp(56));

        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyph, hot ? T.INK : T.CRIMSON));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        ivLp.rightMargin = T.dp(10);
        btn.addView(iv, ivLp);

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        btn.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = T.text(c, label, 14, T.INK);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(t);

        TextView sub = T.text(c, subtitle, 12, hot ? T.alpha(T.INK, 0.82f) : T.DIM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = matchWrap();
        subLp.topMargin = T.dp(2);
        texts.addView(sub, subLp);

        T.tap(btn, action);
        return btn;
    }

    private View compactAction(Context c, String glyph, String label, boolean hot, Runnable action) {
        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(hot ? T.hot(18) : T.plate(18));
        btn.setPadding(T.dp(10), 0, T.dp(10), 0);
        btn.setMinimumHeight(T.dp(48));

        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyph, hot ? T.INK : T.CRIMSON));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        ivLp.rightMargin = T.dp(6);
        btn.addView(iv, ivLp);

        TextView tv = T.text(c, label, 13, T.INK);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        btn.addView(tv);

        T.tap(btn, action);
        return btn;
    }

    private View stepRow(Context c, String num, String text) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setBaselineAligned(false); // or a second line is cut off

        TextView badge = T.text(c, num, 12, T.INK);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(T.round(T.BLOOD, 12, T.CRIMSON));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(T.dp(24), T.dp(24));
        bLp.rightMargin = T.dp(10);
        row.addView(badge, bLp);

        TextView desc = T.text(c, text, 13, T.INK);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        dLp.topMargin = T.dp(2);
        row.addView(desc, dLp);

        return row;
    }

    private View accessRow(Context c, String title, String badgeText, String detailText, TextView[] out) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, T.dp(4), 0, T.dp(4));

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(top, matchWrap());

        TextView name = T.text(c, title, 14, T.INK);
        top.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = T.text(c, badgeText, 12, T.DIM);
        badge.setPadding(T.dp(10), T.dp(4), T.dp(10), T.dp(4));
        badge.setBackground(T.round(T.RAISED, 12, T.LINE));
        top.addView(badge);

        TextView detail = T.text(c, detailText, 12, T.DIM);
        LinearLayout.LayoutParams dLp = matchWrap();
        dLp.topMargin = T.dp(4);
        row.addView(detail, dLp);

        out[0] = badge;
        out[1] = detail;
        return row;
    }

    private View switchRow(Context c, String title, TextView detail, Switch3D sw, Runnable action) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(56));
        row.setPadding(0, T.dp(6), 0, T.dp(6));

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lLp.rightMargin = T.dp(12);
        row.addView(left, lLp);

        left.addView(T.text(c, title, 14, T.INK));
        LinearLayout.LayoutParams dLp = matchWrap();
        dLp.topMargin = T.dp(3);
        left.addView(detail, dLp);

        sw.setClickable(false);
        row.addView(sw);

        T.tap(row, action);
        return row;
    }

    private View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(T.LINE);
        return v;
    }

    private LinearLayout.LayoutParams cardLp(int topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = T.dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams stepLp(int topDp) {
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = T.dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams dividerLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1)));
        lp.topMargin = T.dp(8);
        lp.bottomMargin = T.dp(8);
        return lp;
    }

    private LinearLayout.LayoutParams gridCellLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (left) lp.rightMargin = T.dp(4);
        else lp.leftMargin = T.dp(4);
        return lp;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    @Override public void onShow() {
        shown = true;
        headerBar.setPadding(T.dp(16), h.insetTop() + T.dp(12), T.dp(16), T.dp(12));
        scrollBody.setPadding(T.dp(16), T.dp(16), T.dp(16), h.insetBottom() + T.dp(24));
        registerObserver();
        refreshState(false);
        startRootCheck();
    }

    @Override public void onHide() {
        shown = false;
        unregisterObserver();
        cancelRootCheck();
    }

    @Override public void onApps() {
        // Nothing app-dependent here.
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (shown && hasWindowFocus) refreshState(true);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (shown) onHide();
    }

    private void registerObserver() {
        if (observer != null) return;
        final ContentResolver cr = getContext().getContentResolver();
        observer = new ContentObserver(main) {
            @Override public void onChange(boolean selfChange) {
                if (shown) refreshState(true);
            }
        };
        String[] keys = {
                KEY_ADB_WIFI,
                Settings.Global.ADB_ENABLED,
                Settings.Global.WINDOW_ANIMATION_SCALE,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                KEY_DNS_MODE,
                KEY_DNS_SPEC,
                Settings.Global.STAY_ON_WHILE_PLUGGED_IN
        };
        for (String key : keys) {
            try {
                Uri uri = Settings.Global.getUriFor(key);
                if (uri != null) cr.registerContentObserver(uri, false, observer);
            } catch (Exception ignored) {
                // Ignore if a specific key cannot be observed on this build.
            }
        }
    }

    private void unregisterObserver() {
        if (observer == null) return;
        try {
            getContext().getContentResolver().unregisterContentObserver(observer);
        } catch (Exception ignored) {
        }
        observer = null;
    }

    private void startRootCheck() {
        cancelRootCheck();
        final int token = ++rootToken;
        rootState = ROOT_CHECKING;
        updateRootRow();

        Thread t = new Thread(() -> {
            boolean hasRoot = probeSystemRoot();
            main.post(() -> {
                if (!shown || token != rootToken) return;
                rootState = hasRoot ? ROOT_YES : ROOT_NO;
                updateRootRow();
            });
        }, "sith-root-check");
        t.setDaemon(true);
        rootThread = t;
        t.start();
    }

    private void cancelRootCheck() {
        rootToken++;
        Thread t = rootThread;
        rootThread = null;
        if (t != null) t.interrupt();
        Process p = rootProcess;
        rootProcess = null;
        if (p != null) {
            try {
                p.destroyForcibly();
            } catch (Exception ignored) {
            }
        }
    }

    /** Detects Android system root strictly by running su -c id with a 3 s timeout. */
    private boolean probeSystemRoot() {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start();
            rootProcess = p;
            if (Thread.currentThread().isInterrupted()) {
                p.destroyForcibly();
                return false;
            }
            boolean finished = p.waitFor(3, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return false;
            }
            if (p.exitValue() != 0) return false;
            String out = readSmall(p.getInputStream());
            return out.contains("uid=0(") || out.contains("uid=0 ") || "uid=0".equals(out.trim());
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (rootProcess == p) rootProcess = null;
            if (p != null) {
                try {
                    if (p.isAlive()) p.destroyForcibly();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private String readSmall(InputStream in) {
        if (in == null) return "";
        try (InputStream s = in) {
            byte[] buf = new byte[512];
            int total = 0;
            while (total < buf.length) {
                int n = s.read(buf, total, buf.length - total);
                if (n <= 0) break;
                total += n;
            }
            return new String(buf, 0, total, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private boolean hasWriteSecureSettings() {
        try {
            return getContext().checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isWirelessAdbOn() {
        return getGlobalInt(KEY_ADB_WIFI, 0) == 1;
    }

    private boolean isUsbAdbOn() {
        return getGlobalInt(Settings.Global.ADB_ENABLED, 0) == 1;
    }

    private boolean isFastAnimationsOn() {
        float w = getGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, 1f);
        float t = getGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
        float a = getGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        return w <= 0.55f && t <= 0.55f && a <= 0.55f;
    }

    private boolean isAdGuardDnsOn() {
        String mode = getGlobalString(KEY_DNS_MODE);
        String spec = getGlobalString(KEY_DNS_SPEC);
        return "hostname".equalsIgnoreCase(mode) && ADGUARD_HOST.equalsIgnoreCase(spec);
    }

    private boolean isStayAwakeOn() {
        return getGlobalInt(Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0;
    }

    private int getGlobalInt(String key, int def) {
        try {
            return Settings.Global.getInt(getContext().getContentResolver(), key, def);
        } catch (Exception e) {
            return def;
        }
    }

    private float getGlobalFloat(String key, float def) {
        try {
            return Settings.Global.getFloat(getContext().getContentResolver(), key, def);
        } catch (Exception e) {
            return def;
        }
    }

    private String getGlobalString(String key) {
        try {
            String v = Settings.Global.getString(getContext().getContentResolver(), key);
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    private void refreshState(boolean animate) {
        boolean granted = hasWriteSecureSettings();
        boolean wifiAdb = isWirelessAdbOn();
        boolean usbAdb = isUsbAdbOn();

        wifiAdbSwitch.setChecked(wifiAdb, animate);
        wifiAdbSwitch.setContentDescription(wifiAdb ? "Wireless debugging on" : "Wireless debugging off");
        wifiAdbIcon.setImageDrawable(new Glyph("wifi", wifiAdb ? T.CRIMSON : T.DIM));

        if (wifiAdb) {
            wifiAdbState.setText("On — ADB over Wi-Fi active");
            wifiAdbState.setTextColor(T.GREEN);
        } else {
            wifiAdbState.setText("Off");
            wifiAdbState.setTextColor(T.DIM);
        }
        wifiAdbHint.setText(granted
                ? "Direct switch active"
                : "Switch opens Developer options until permission is granted");

        if (wifiAdb && usbAdb) {
            styleBadge(adbBadge, "Ready", T.GREEN);
            adbDetail.setText("Wireless and USB debugging are enabled.");
        } else if (wifiAdb) {
            styleBadge(adbBadge, "Ready", T.GREEN);
            adbDetail.setText("Wireless debugging is on — Android shell available.");
        } else if (usbAdb) {
            styleBadge(adbBadge, "USB only", T.EMBER);
            adbDetail.setText("USB debugging is on; turn on wireless debugging for on-device shell.");
        } else {
            styleBadge(adbBadge, "Off", T.DIM);
            adbDetail.setText("Turn on wireless debugging for Android shell access.");
        }

        updateRootRow();

        if (granted) {
            styleBadge(permBadge, "Granted", T.GREEN);
            permDetail.setText("WRITE_SECURE_SETTINGS is granted for direct system switches.");
        } else {
            styleBadge(permBadge, "Not granted", T.DIM);
            permDetail.setText("Grant WRITE_SECURE_SETTINGS over ADB to toggle system switches directly.");
        }

        permBanner.setVisibility(granted ? View.GONE : View.VISIBLE);

        boolean fastAnim = isFastAnimationsOn();
        animSwitch.setChecked(fastAnim, animate);
        animRow.setContentDescription(fastAnim ? "Fast animations, on" : "Fast animations, off");
        float wScale = getGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, 1f);
        float tScale = getGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, 1f);
        float aScale = getGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        if (fastAnim) {
            animDetail.setText("0.5× window, transition and animator scales");
        } else if (Math.abs(wScale - tScale) < 0.05f && Math.abs(tScale - aScale) < 0.05f) {
            animDetail.setText(formatScale(wScale) + "× normal animation scales");
        } else {
            animDetail.setText("Mixed scales — tap to set 0.5×");
        }

        boolean dnsOn = isAdGuardDnsOn();
        dnsSwitch.setChecked(dnsOn, animate);
        dnsRow.setContentDescription(dnsOn ? "Ad-blocking private DNS, on" : "Ad-blocking private DNS, off");
        if (dnsOn) {
            dnsDetail.setText(ADGUARD_HOST + " active");
        } else {
            String mode = getGlobalString(KEY_DNS_MODE);
            String spec = getGlobalString(KEY_DNS_SPEC);
            if ("hostname".equalsIgnoreCase(mode) && !spec.isEmpty()) {
                dnsDetail.setText("Custom DNS: " + spec);
            } else if ("off".equalsIgnoreCase(mode)) {
                dnsDetail.setText("Private DNS is off (" + ADGUARD_HOST + " ready)");
            } else {
                dnsDetail.setText("Automatic — switch on for " + ADGUARD_HOST);
            }
        }

        boolean awake = isStayAwakeOn();
        awakeSwitch.setChecked(awake, animate);
        awakeRow.setContentDescription(awake ? "Stay awake while charging, on" : "Stay awake while charging, off");
        awakeDetail.setText(awake
                ? "Screen stays awake while plugged in"
                : "Normal screen timeout while charging");
    }

    private String formatScale(float s) {
        if (Math.abs(s - Math.round(s)) < 0.05f) return String.valueOf(Math.round(s));
        return String.format(Locale.US, "%.1f", s);
    }

    private void updateRootRow() {
        if (rootState == ROOT_YES) {
            styleBadge(rootBadge, "Yes", T.GREEN);
            rootDetail.setText("su -c id returned uid=0.");
        } else if (rootState == ROOT_NO) {
            styleBadge(rootBadge, "None", T.DIM);
            rootDetail.setText("This phone has a locked bootloader — no Android system root.");
        } else {
            styleBadge(rootBadge, "Checking", T.DIM);
            rootDetail.setText("Running su -c id…");
        }
    }

    private void styleBadge(TextView badge, String text, int color) {
        badge.setText(text);
        badge.setTextColor(color);
        int fill = color == T.DIM ? T.RAISED : T.alpha(color, 0.16f);
        int stroke = color == T.DIM ? T.LINE : T.alpha(color, 0.45f);
        badge.setBackground(T.round(fill, 12, stroke));
    }

    private void onToggleWirelessDebugging() {
        if (!hasWriteSecureSettings()) {
            h.toast("Open Wireless debugging in Developer options");
            openWirelessDebugging();
            return;
        }
        boolean next = !isWirelessAdbOn();
        try {
            Settings.Global.putInt(getContext().getContentResolver(), KEY_ADB_WIFI, next ? 1 : 0);
            refreshState(true);
        } catch (SecurityException e) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Developer options");
            openWirelessDebugging();
            refreshState(true);
        } catch (Exception e) {
            h.toast("Could not change wireless debugging");
            openWirelessDebugging();
            refreshState(true);
        }
    }

    private void onToggleFastAnimations() {
        if (!hasWriteSecureSettings()) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Developer options");
            openWirelessDebugging();
            return;
        }
        float target = isFastAnimationsOn() ? 1.0f : 0.5f;
        try {
            ContentResolver cr = getContext().getContentResolver();
            Settings.Global.putFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, target);
            Settings.Global.putFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, target);
            Settings.Global.putFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, target);
            refreshState(true);
        } catch (SecurityException e) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Developer options");
            openWirelessDebugging();
            refreshState(true);
        } catch (Exception e) {
            h.toast("Could not update animation scales");
            refreshState(true);
        }
    }

    private void onTogglePrivateDns() {
        if (!hasWriteSecureSettings()) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Network settings");
            openPrivateDnsSettings();
            return;
        }
        boolean next = !isAdGuardDnsOn();
        try {
            ContentResolver cr = getContext().getContentResolver();
            if (next) {
                Settings.Global.putString(cr, KEY_DNS_SPEC, ADGUARD_HOST);
                Settings.Global.putString(cr, KEY_DNS_MODE, "hostname");
            } else {
                Settings.Global.putString(cr, KEY_DNS_MODE, "opportunistic");
            }
            refreshState(true);
        } catch (SecurityException e) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Network settings");
            openPrivateDnsSettings();
            refreshState(true);
        } catch (Exception e) {
            h.toast("Could not update private DNS");
            refreshState(true);
        }
    }

    private void onToggleStayAwake() {
        if (!hasWriteSecureSettings()) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Developer options");
            openWirelessDebugging();
            return;
        }
        int target = isStayAwakeOn() ? 0 : STAY_AWAKE_MASK;
        try {
            Settings.Global.putInt(getContext().getContentResolver(),
                    Settings.Global.STAY_ON_WHILE_PLUGGED_IN, target);
            refreshState(true);
        } catch (SecurityException e) {
            h.toast("Needs WRITE_SECURE_SETTINGS — opening Developer options");
            openWirelessDebugging();
            refreshState(true);
        } catch (Exception e) {
            h.toast("Could not update stay awake");
            refreshState(true);
        }
    }

    private void openWirelessDebugging() {
        Intent dev = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        dev.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        dev.putExtra(":settings:fragment_args_key", "toggle_adb_wireless");
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", "toggle_adb_wireless");
        dev.putExtra(":settings:show_fragment_args", args);
        if (tryStart(dev)) return;

        Intent info = new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS);
        info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (tryStart(info)) return;

        Intent fallback = new Intent(Settings.ACTION_SETTINGS);
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        h.start(fallback);
    }

    private void openPrivateDnsSettings() {
        Intent net = new Intent(Settings.ACTION_WIRELESS_SETTINGS);
        net.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        net.putExtra(":settings:fragment_args_key", "private_dns_settings");
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", "private_dns_settings");
        net.putExtra(":settings:show_fragment_args", args);
        if (tryStart(net)) return;

        Intent fallback = new Intent(Settings.ACTION_SETTINGS);
        fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        h.start(fallback);
    }

    private boolean tryStart(Intent intent) {
        try {
            getContext().startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** Tactile 3D crimson toggle switch animated purely with translation and alpha. */
    private static final class Switch3D extends FrameLayout {
        private final View trackOn;
        private final FrameLayout thumb;
        private final View thumbOn;
        private final View ledOn;
        private final TextView onLabel;
        private final TextView offLabel;
        private final float travelPx;
        private boolean checked;

        Switch3D(Context c, boolean big) {
            super(c);
            int wDp = big ? 96 : 56;
            int hDp = big ? 50 : 32;
            int padDp = big ? 5 : 4;
            int thumbDp = hDp - padDp * 2;
            int wPx = T.dp(wDp);
            int hPx = T.dp(hDp);
            int padPx = T.dp(padDp);
            int thumbPx = T.dp(thumbDp);
            travelPx = wPx - padPx * 2 - thumbPx;

            setLayoutParams(new LinearLayout.LayoutParams(wPx, hPx));
            setClipChildren(false);
            setClipToPadding(false);

            float radiusDp = hDp / 2f;

            View trackOff = new View(c);
            GradientDrawable offBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{T.VOID, T.CARD, T.RAISED});
            offBg.setCornerRadius(T.dp(radiusDp));
            offBg.setStroke(Math.max(1, T.dp(1)), T.LINE);
            trackOff.setBackground(offBg);
            addView(trackOff, new LayoutParams(wPx, hPx));

            trackOn = new View(c);
            GradientDrawable onBg = T.hot(radiusDp);
            onBg.setStroke(Math.max(1, T.dp(1)), T.EMBER);
            trackOn.setBackground(onBg);
            trackOn.setAlpha(0f);
            addView(trackOn, new LayoutParams(wPx, hPx));

            if (big) {
                onLabel = T.text(c, "On", 12, T.INK);
                onLabel.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                onLabel.setPadding(T.dp(14), 0, 0, 0);
                onLabel.setAlpha(0f);
                addView(onLabel, new LayoutParams(wPx, hPx));

                offLabel = T.text(c, "Off", 12, T.DIM);
                offLabel.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                offLabel.setPadding(0, 0, T.dp(13), 0);
                offLabel.setAlpha(1f);
                addView(offLabel, new LayoutParams(wPx, hPx));
            } else {
                onLabel = null;
                offLabel = null;
            }

            thumb = new FrameLayout(c);
            thumb.setElevation(T.dp(4));
            float thumbRadius = thumbDp / 2f;
            GradientDrawable tOffBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{T.RAISED, T.CARD, T.VOID});
            tOffBg.setCornerRadius(T.dp(thumbRadius));
            tOffBg.setStroke(Math.max(1, T.dp(1)), T.DIM);
            thumb.setBackground(tOffBg);
            LayoutParams tLp = new LayoutParams(thumbPx, thumbPx, Gravity.START | Gravity.CENTER_VERTICAL);
            tLp.leftMargin = padPx;
            addView(thumb, tLp);

            thumbOn = new View(c);
            GradientDrawable tOnBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{T.INK, T.alpha(T.INK, 0.88f), T.DIM});
            tOnBg.setCornerRadius(T.dp(thumbRadius));
            tOnBg.setStroke(Math.max(1, T.dp(1)), T.INK);
            thumbOn.setBackground(tOnBg);
            thumbOn.setAlpha(0f);
            thumb.addView(thumbOn, new LayoutParams(thumbPx, thumbPx));

            int ledPx = T.dp(big ? 8 : 5);
            View ledOff = new View(c);
            ledOff.setBackground(T.round(T.LINE, big ? 4 : 3, 0));
            thumb.addView(ledOff, new LayoutParams(ledPx, ledPx, Gravity.CENTER));

            ledOn = new View(c);
            ledOn.setBackground(T.round(T.CRIMSON, big ? 4 : 3, 0));
            ledOn.setAlpha(0f);
            thumb.addView(ledOn, new LayoutParams(ledPx, ledPx, Gravity.CENTER));
        }

        void setChecked(boolean on, boolean animate) {
            boolean changed = checked != on;
            checked = on;
            float tx = on ? travelPx : 0f;
            float aOn = on ? 1f : 0f;
            float aOff = on ? 0f : 1f;

            if (!animate) {
                thumb.animate().cancel();
                trackOn.animate().cancel();
                thumbOn.animate().cancel();
                ledOn.animate().cancel();
                thumb.setTranslationX(tx);
                trackOn.setAlpha(aOn);
                thumbOn.setAlpha(aOn);
                ledOn.setAlpha(aOn);
                if (onLabel != null) {
                    onLabel.animate().cancel();
                    onLabel.setAlpha(aOn);
                }
                if (offLabel != null) {
                    offLabel.animate().cancel();
                    offLabel.setAlpha(aOff);
                }
                return;
            }
            if (!changed) return;

            thumb.animate().translationX(tx).setDuration(240).setInterpolator(T.OUT).start();
            trackOn.animate().alpha(aOn).setDuration(220).setInterpolator(T.OUT).start();
            thumbOn.animate().alpha(aOn).setDuration(220).setInterpolator(T.OUT).start();
            ledOn.animate().alpha(aOn).setDuration(220).setInterpolator(T.OUT).start();
            if (onLabel != null) onLabel.animate().alpha(aOn).setDuration(200).setInterpolator(T.OUT).start();
            if (offLabel != null) offLabel.animate().alpha(aOff).setDuration(200).setInterpolator(T.OUT).start();
        }
    }
}
