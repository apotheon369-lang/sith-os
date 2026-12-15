package com.sith.os;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Notification center sheet: notifications grouped by app in rounded plates, newest first. */
final class NoticeCenter extends FrameLayout implements Live {
    private static final class AppMeta {
        final String label;
        final Drawable icon;

        AppMeta(String label, Drawable icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final class AppGroup {
        final String pkg;
        final List<NoticeService.Entry> items = new ArrayList<>();
        long newestTime;

        AppGroup(String pkg) {
            this.pkg = pkg;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService ICON_EXEC = Executors.newSingleThreadExecutor();
    static final LruCache<String, AppMeta> META_CACHE = new LruCache<>(64);
    private static final SimpleDateFormat SHORT_DATE = new SimpleDateFormat("MMM d", Locale.getDefault());

    private final Host host;
    private final LinearLayout header;
    private final TextView countBadge;
    private final ScrollView scroll;
    private final LinearLayout listBox;
    private final LinearLayout stateBox;
    private final LinearLayout bottomBar;
    private final LinearLayout clearAllBtn;

    private final Map<String, App> appsByPkg = new HashMap<>();
    private final Map<String, String> drafts = new HashMap<>();
    private final Set<String> loadingMeta = new HashSet<>();
    private final Map<String, ImageView> pendingIcons = new HashMap<>();
    private final Map<String, TextView> pendingLabels = new HashMap<>();

    private boolean shown;
    private boolean clearing;
    private boolean typingReply;
    private boolean pendingRefresh;
    private String replyingKey;
    private int replyingAction = -1;
    private LinearLayout activeReplyHost;
    private SwipeRow activeReplyRow;
    private int clearableCount;

    private final Runnable onNoticeChange = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            if (clearing) return;
            if (typingReply) {
                if (replyingKey != null && !containsKey(NoticeService.snapshot(), replyingKey)) {
                    closeReplyState();
                    refresh();
                } else {
                    pendingRefresh = true;
                    updateHeaderCounts(NoticeService.snapshot());
                }
                return;
            }
            refresh();
        }
    };

    private final Runnable finishClearAll = new Runnable() {
        @Override public void run() {
            if (!clearing) return;
            clearing = false;
            NoticeService svc = NoticeService.live();
            if (svc != null) {
                svc.dismissAll();
            } else if (shown) {
                refresh();
            }
        }
    };

    NoticeCenter(Context c, Host h) {
        super(c);
        this.host = h;
        setBackgroundColor(T.alpha(T.VOID, 0.96f));
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top header
        header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = T.heading(c, "Notifications", 22);
        header.addView(title);

        TextView rune = T.text(c, "SIGNAL", 11, T.alpha(T.CRIMSON, 0.78f));
        rune.setTypeface(T.rune());
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        runeLp.leftMargin = T.dp(10);
        header.addView(rune, runeLp);

        View headerSpacer = new View(c);
        header.addView(headerSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        countBadge = T.text(c, "", 12, T.INK);
        countBadge.setBackground(T.hot(999));
        countBadge.setPadding(T.dp(10), T.dp(4), T.dp(10), T.dp(4));
        countBadge.setVisibility(GONE);
        header.addView(countBadge);
        root.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Middle area: scroll list + centered state view
        FrameLayout middle = new FrameLayout(c);
        root.addView(middle, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_ALWAYS);
        scroll.setFillViewport(false);
        listBox = new LinearLayout(c);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(T.dp(16), T.dp(4), T.dp(16), T.dp(16));
        scroll.addView(listBox, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        middle.addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        stateBox = new LinearLayout(c);
        stateBox.setOrientation(LinearLayout.VERTICAL);
        stateBox.setGravity(Gravity.CENTER);
        stateBox.setPadding(T.dp(16), T.dp(24), T.dp(16), T.dp(24));
        stateBox.setVisibility(GONE);
        middle.addView(stateBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Bottom bar (low for one-handed reach)
        bottomBar = new LinearLayout(c);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);

        clearAllBtn = new LinearLayout(c);
        clearAllBtn.setOrientation(LinearLayout.HORIZONTAL);
        clearAllBtn.setGravity(Gravity.CENTER_VERTICAL);
        clearAllBtn.setMinimumHeight(T.dp(48));
        clearAllBtn.setPadding(T.dp(18), T.dp(10), T.dp(20), T.dp(10));
        clearAllBtn.setBackground(T.round(T.alpha(T.CRIMSON, 0.16f), 999, T.alpha(T.CRIMSON, 0.52f)));
        ImageView clearIcon = new ImageView(c);
        clearIcon.setImageDrawable(new Glyph("trash", T.EMBER));
        clearAllBtn.addView(clearIcon, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));
        TextView clearLabel = T.text(c, "Clear all", 14, T.INK);
        LinearLayout.LayoutParams clearLblLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        clearLblLp.leftMargin = T.dp(8);
        clearAllBtn.addView(clearLabel, clearLblLp);
        T.tap(clearAllBtn, new Runnable() {
            @Override public void run() {
                performClearAll();
            }
        });
        bottomBar.addView(clearAllBtn);

        View bottomSpacer = new View(c);
        bottomBar.addView(bottomSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        FrameLayout closeBtn = new FrameLayout(c);
        closeBtn.setBackground(T.plate(999));
        closeBtn.setContentDescription("Close notifications");
        ImageView closeIcon = new ImageView(c);
        closeIcon.setImageDrawable(new Glyph("close", T.INK));
        FrameLayout.LayoutParams closeIconLp = new FrameLayout.LayoutParams(T.dp(20), T.dp(20));
        closeIconLp.gravity = Gravity.CENTER;
        closeBtn.addView(closeIcon, closeIconLp);
        T.tap(closeBtn, new Runnable() {
            @Override public void run() {
                host.dismiss();
            }
        });
        bottomBar.addView(closeBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        navLp.leftMargin = navLp.rightMargin = T.dp(16);
        root.addView(new SithBar(c, h, "notices"), navLp);
        root.addView(bottomBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        applyInsets();
    }

    @Override public void onShow() {
        shown = true;
        applyInsets();
        indexApps();
        NoticeService.watch(onNoticeChange);
        if (NoticeService.hasAccess(getContext()) && NoticeService.live() == null) {
            NoticeService.tryRebind(getContext());
        }
        refresh();
    }

    @Override public void onHide() {
        shown = false;
        NoticeService.unwatch(onNoticeChange);
        if (clearing) {
            MAIN.removeCallbacks(finishClearAll);
            clearing = false;
            NoticeService svc = NoticeService.live();
            if (svc != null) svc.dismissAll();
        }
        hideKeyboard();
        closeReplyState();
        pendingRefresh = false;
        pendingIcons.clear();
        pendingLabels.clear();
        cancelChildAnimations(listBox);
    }

    @Override public void onApps() {
        indexApps();
        if (shown && !typingReply) {
            refresh();
        }
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && shown && !typingReply) {
            if (NoticeService.hasAccess(getContext()) && NoticeService.live() == null) {
                NoticeService.tryRebind(getContext());
            }
            refresh();
        }
    }

    @Override protected void onDetachedFromWindow() {
        NoticeService.unwatch(onNoticeChange);
        MAIN.removeCallbacks(finishClearAll);
        hideKeyboard();
        super.onDetachedFromWindow();
    }

    private void applyInsets() {
        int top = host.insetTop();
        int bottom = host.insetBottom();
        header.setPadding(T.dp(16), top + T.dp(12), T.dp(16), T.dp(12));
        bottomBar.setPadding(T.dp(16), T.dp(10), T.dp(16), bottom + T.dp(12));
    }

    private void indexApps() {
        appsByPkg.clear();
        List<App> all = host.apps();
        if (all == null) return;
        for (App a : all) {
            if (a != null && a.pkg != null && !a.ours() && !appsByPkg.containsKey(a.pkg)) {
                appsByPkg.put(a.pkg, a);
            }
        }
    }

    private void refresh() {
        Context c = getContext();
        pendingRefresh = false;
        pendingIcons.clear();
        pendingLabels.clear();
        activeReplyHost = null;
        activeReplyRow = null;

        if (!NoticeService.hasAccess(c)) {
            showCount(0, 0);
            showMissingAccessState();
            return;
        }
        if (NoticeService.live() == null) {
            NoticeService.tryRebind(c);
            showCount(0, 0);
            showConnectingState();
            return;
        }

        List<NoticeService.Entry> visible = filterDisplayEntries(NoticeService.snapshot());
        int clearable = 0;
        for (NoticeService.Entry e : visible) {
            if (e.clearable) clearable++;
        }
        showCount(visible.size(), clearable);

        if (visible.isEmpty()) {
            showEmptyState();
            return;
        }

        stateBox.setVisibility(GONE);
        scroll.setVisibility(VISIBLE);
        listBox.removeAllViews();

        List<AppGroup> groups = groupByApp(visible);
        long now = System.currentTimeMillis();
        for (int i = 0; i < groups.size(); i++) {
            View plate = buildGroupPlate(groups.get(i), now);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = T.dp(12);
            listBox.addView(plate, lp);
        }
    }

    private void updateHeaderCounts(List<NoticeService.Entry> all) {
        List<NoticeService.Entry> visible = filterDisplayEntries(all);
        int clearable = 0;
        for (NoticeService.Entry e : visible) {
            if (e.clearable) clearable++;
        }
        showCount(visible.size(), clearable);
    }

    private void showCount(int total, int clearable) {
        clearableCount = clearable;
        if (total > 0) {
            countBadge.setText(String.valueOf(total));
            countBadge.setVisibility(VISIBLE);
        } else {
            countBadge.setVisibility(GONE);
        }
        clearAllBtn.setVisibility(clearable > 0 ? VISIBLE : INVISIBLE);
        clearAllBtn.setEnabled(clearable > 0);
    }

    private void showMissingAccessState() {
        scroll.setVisibility(GONE);
        listBox.removeAllViews();
        stateBox.removeAllViews();
        stateBox.setVisibility(VISIBLE);

        Context c = getContext();
        LinearLayout card = buildStatePlate(c, T.CRIMSON, T.alpha(T.CRIMSON, 0.16f), T.alpha(T.CRIMSON, 0.42f),
                "Notification access",
                "Allow Sith OS to read notifications so they appear here with quick replies and app badges.");

        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(T.dp(48));
        btn.setPadding(T.dp(20), T.dp(12), T.dp(20), T.dp(12));
        btn.setBackground(T.hot(18));

        ImageView gear = new ImageView(c);
        gear.setImageDrawable(new Glyph("gear", T.INK));
        btn.addView(gear, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));

        TextView label = T.text(c, "Open settings", 14, T.INK);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lblLp.leftMargin = T.dp(8);
        btn.addView(label, lblLp);

        T.tap(btn, new Runnable() {
            @Override public void run() {
                openNoticeSettings();
            }
        });

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = T.dp(20);
        card.addView(btn, btnLp);

        stateBox.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void showConnectingState() {
        scroll.setVisibility(GONE);
        listBox.removeAllViews();
        stateBox.removeAllViews();
        stateBox.setVisibility(VISIBLE);

        Context c = getContext();
        LinearLayout card = buildStatePlate(c, T.EMBER, T.RAISED, T.LINE,
                "Connecting",
                "Waiting for Android to connect the notification service. If it stays off, toggle Sith OS in notification access.");

        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        btn.setMinimumHeight(T.dp(48));
        btn.setPadding(T.dp(20), T.dp(12), T.dp(20), T.dp(12));
        btn.setBackground(T.round(T.RAISED, 18, T.LINE));

        ImageView gear = new ImageView(c);
        gear.setImageDrawable(new Glyph("gear", T.EMBER));
        btn.addView(gear, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));

        TextView label = T.text(c, "Notification settings", 14, T.INK);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lblLp.leftMargin = T.dp(8);
        btn.addView(label, lblLp);

        T.tap(btn, new Runnable() {
            @Override public void run() {
                openNoticeSettings();
            }
        });

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        btnLp.topMargin = T.dp(20);
        card.addView(btn, btnLp);

        stateBox.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void showEmptyState() {
        scroll.setVisibility(GONE);
        listBox.removeAllViews();
        stateBox.removeAllViews();
        stateBox.setVisibility(VISIBLE);

        LinearLayout card = buildStatePlate(getContext(), T.DIM, T.RAISED, T.LINE,
                "All clear",
                "No notifications right now.");
        stateBox.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout buildStatePlate(Context c, int iconColor, int badgeFill, int badgeLine,
                                         String headingText, String bodyText) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(24), T.dp(28), T.dp(24), T.dp(24));

        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(T.round(badgeFill, 18, badgeLine));
        ImageView bell = new ImageView(c);
        bell.setImageDrawable(new Glyph("bell", iconColor));
        FrameLayout.LayoutParams bellLp = new FrameLayout.LayoutParams(T.dp(26), T.dp(26));
        bellLp.gravity = Gravity.CENTER;
        badge.addView(bell, bellLp);
        card.addView(badge, new LinearLayout.LayoutParams(T.dp(56), T.dp(56)));

        TextView heading = T.heading(c, headingText, 20);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        hLp.topMargin = T.dp(16);
        card.addView(heading, hLp);

        TextView body = T.text(c, bodyText, 14, T.DIM);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(0f, 1.2f);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = T.dp(8);
        card.addView(body, bLp);

        return card;
    }

    private void openNoticeSettings() {
        Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            host.start(i);
        } catch (SecurityException e) {
            host.toast("Could not open notification settings");
        }
    }

    private void performClearAll() {
        if (clearing || clearableCount <= 0) return;
        final NoticeService svc = NoticeService.live();
        if (svc == null) return;
        clearing = true;
        hideKeyboard();
        closeReplyState();

        int slideDist = Math.max(getWidth(), T.dp(360));
        int count = listBox.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = listBox.getChildAt(i);
            if (Boolean.TRUE.equals(child.getTag())) {
                child.animate()
                        .translationX(slideDist * 0.35f)
                        .alpha(0f)
                        .setDuration(190)
                        .setInterpolator(T.OUT)
                        .start();
            } else if (child instanceof ViewGroup) {
                animateClearableRows((ViewGroup) child, slideDist * 0.35f);
            }
        }
        MAIN.removeCallbacks(finishClearAll);
        MAIN.postDelayed(finishClearAll, 195L);
    }

    private static void animateClearableRows(ViewGroup group, float dx) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View v = group.getChildAt(i);
            if (v instanceof SwipeRow && ((SwipeRow) v).isClearable()) {
                v.animate().translationX(dx).alpha(0f).setDuration(190).setInterpolator(T.OUT).start();
            }
        }
    }

    private View buildGroupPlate(AppGroup group, long now) {
        Context c = getContext();
        LinearLayout plate = new LinearLayout(c);
        plate.setOrientation(LinearLayout.VERTICAL);
        plate.setBackground(T.plate(26));
        plate.setClipToOutline(true);

        // App group header
        LinearLayout hdr = new LinearLayout(c);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(10));

        final ImageView iconView = new ImageView(c);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hdr.addView(iconView, new LinearLayout.LayoutParams(T.dp(28), T.dp(28)));

        final TextView appNameView = T.text(c, fallbackPkgName(group.pkg), 14, T.INK);
        appNameView.setSingleLine(true);
        appNameView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        nameLp.leftMargin = T.dp(10);
        nameLp.rightMargin = T.dp(8);
        hdr.addView(appNameView, nameLp);

        bindAppMeta(group.pkg, iconView, appNameView);

        if (group.items.size() > 1) {
            TextView groupCount = T.text(c, String.valueOf(group.items.size()), 12, T.EMBER);
            groupCount.setBackground(T.round(T.alpha(T.CRIMSON, 0.16f), 999, T.alpha(T.CRIMSON, 0.42f)));
            groupCount.setPadding(T.dp(8), T.dp(2), T.dp(8), T.dp(2));
            LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            cntLp.rightMargin = T.dp(8);
            hdr.addView(groupCount, cntLp);
        }

        TextView ageView = T.text(c, formatAge(group.items.get(0).when, now), 12, T.DIM);
        hdr.addView(ageView);

        plate.addView(hdr, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        boolean allClearable = true;
        boolean showRowAge = group.items.size() > 1;
        for (int i = 0; i < group.items.size(); i++) {
            NoticeService.Entry item = group.items.get(i);
            if (!item.clearable) allClearable = false;
            View div = new View(c);
            div.setBackgroundColor(T.alpha(T.LINE, 0.55f));
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1)));
            divLp.leftMargin = T.dp(16);
            divLp.rightMargin = T.dp(16);
            plate.addView(div, divLp);

            SwipeRow row = buildNoticeRow(item, showRowAge, now, appNameView.getText().toString());
            plate.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
        plate.setTag(allClearable ? Boolean.TRUE : Boolean.FALSE);

        return plate;
    }

    private SwipeRow buildNoticeRow(final NoticeService.Entry entry, boolean showAge, long now, String fallbackTitle) {
        final Context c = getContext();
        final StatusBarNotification sbn = entry.sbn;
        final Notification n = sbn.getNotification();

        final LinearLayout fg = new LinearLayout(c);
        fg.setOrientation(LinearLayout.VERTICAL);
        fg.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));
        fg.setMinimumHeight(T.dp(48));

        // Top line: title + optional ongoing tag + optional age
        LinearLayout titleRow = new LinearLayout(c);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        String titleText;
        String bodyText;
        if (entry.secret) {
            titleText = "Sensitive notification";
            bodyText = "Content hidden";
        } else {
            titleText = extractTitle(n, fallbackTitle);
            bodyText = extractBody(n, titleText);
        }

        TextView titleView = T.text(c, titleText, 14, T.INK);
        titleView.setPaintFlags(titleView.getPaintFlags() | Paint.FAKE_BOLD_TEXT_FLAG);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        titleRow.addView(titleView, tLp);

        if (entry.ongoing) {
            TextView ongoingPill = T.text(c, "Ongoing", 11, T.DIM);
            ongoingPill.setBackground(T.round(T.RAISED, 999, T.LINE));
            ongoingPill.setPadding(T.dp(8), T.dp(2), T.dp(8), T.dp(2));
            LinearLayout.LayoutParams oLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            oLp.leftMargin = T.dp(8);
            titleRow.addView(ongoingPill, oLp);
        }

        if (showAge) {
            TextView ageView = T.text(c, formatAge(entry.when, now), 12, T.DIM);
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            aLp.leftMargin = T.dp(8);
            titleRow.addView(ageView, aLp);
        }

        fg.addView(titleRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (!TextUtils.isEmpty(bodyText)) {
            TextView bodyView = T.text(c, bodyText, 14, T.DIM);
            bodyView.setMaxLines(4);
            bodyView.setEllipsize(TextUtils.TruncateAt.END);
            bodyView.setLineSpacing(0f, 1.15f);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            bLp.topMargin = T.dp(4);
            fg.addView(bodyView, bLp);
        }

        final SwipeRow swipeRow = new SwipeRow(c, fg, entry.clearable, new Runnable() {
            @Override public void run() {
                if (entry.key.equals(replyingKey)) {
                    hideKeyboard();
                    closeReplyState();
                }
                NoticeService svc = NoticeService.live();
                if (svc != null) {
                    svc.dismiss(entry.key);
                }
            }
        }, new Runnable() {
            @Override public void run() {
                openNotification(entry, fg);
            }
        });

        // Actions and inline reply (strictly skipped for secret notifications)
        if (!entry.secret && n != null && n.actions != null && n.actions.length > 0) {
            final LinearLayout replyHost = new LinearLayout(c);
            replyHost.setOrientation(LinearLayout.VERTICAL);
            replyHost.setVisibility(GONE);

            HorizontalScrollView actionScroll = new HorizontalScrollView(c);
            actionScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout actionsRow = new LinearLayout(c);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setGravity(Gravity.CENTER_VERTICAL);

            int addedActions = 0;
            for (int idx = 0; idx < n.actions.length; idx++) {
                final Notification.Action act = n.actions[idx];
                if (act == null || act.actionIntent == null) continue;
                CharSequence rawLabel = act.title;
                String label = rawLabel != null ? rawLabel.toString().trim() : "";
                if (label.isEmpty()) continue;

                final RemoteInput replyInput = findReplyInput(act.getRemoteInputs());
                final boolean isReply = replyInput != null;
                final int actionIndex = idx;

                FrameLayout touchWrap = new FrameLayout(c);
                touchWrap.setMinimumHeight(T.dp(48));

                TextView pill = T.text(c, label, 13, isReply ? T.EMBER : T.INK);
                pill.setSingleLine(true);
                pill.setGravity(Gravity.CENTER);
                pill.setPadding(T.dp(14), T.dp(8), T.dp(14), T.dp(8));
                pill.setBackground(isReply
                        ? T.round(T.alpha(T.CRIMSON, 0.16f), 18, T.alpha(T.CRIMSON, 0.55f))
                        : T.round(T.RAISED, 18, T.LINE));

                FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                pillLp.gravity = Gravity.CENTER_VERTICAL;
                touchWrap.addView(pill, pillLp);

                T.tap(touchWrap, new Runnable() {
                    @Override public void run() {
                        if (isReply) {
                            toggleInlineReply(entry, act, replyInput, actionIndex, replyHost, swipeRow);
                        } else {
                            fireAction(act);
                        }
                    }
                });

                LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                if (addedActions > 0) wrapLp.leftMargin = T.dp(8);
                actionsRow.addView(touchWrap, wrapLp);
                addedActions++;
            }

            if (addedActions > 0) {
                actionScroll.addView(actionsRow, new FrameLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                scLp.topMargin = T.dp(6);
                fg.addView(actionScroll, scLp);
                swipeRow.setHorizontalChild(actionScroll);

                LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                rhLp.topMargin = T.dp(6);
                fg.addView(replyHost, rhLp);

                if (entry.key.equals(replyingKey) && replyingAction >= 0 && replyingAction < n.actions.length) {
                    Notification.Action act = n.actions[replyingAction];
                    RemoteInput ri = act != null ? findReplyInput(act.getRemoteInputs()) : null;
                    if (act != null && ri != null) {
                        openInlineReply(entry, act, ri, replyingAction, replyHost, swipeRow, false);
                    }
                }
            }
        }

        return swipeRow;
    }

    private void toggleInlineReply(NoticeService.Entry entry, Notification.Action act, RemoteInput ri,
                                   int actionIndex, LinearLayout replyHost, SwipeRow swipeRow) {
        if (replyHost.getVisibility() == VISIBLE && entry.key.equals(replyingKey) && replyingAction == actionIndex) {
            closeInlineReply(replyHost, swipeRow);
            return;
        }
        openInlineReply(entry, act, ri, actionIndex, replyHost, swipeRow, true);
    }

    private void openInlineReply(final NoticeService.Entry entry, final Notification.Action act,
                                 final RemoteInput ri, int actionIndex,
                                 final LinearLayout replyHost, final SwipeRow swipeRow, boolean requestFocus) {
        if (activeReplyHost != null && activeReplyHost != replyHost) {
            activeReplyHost.removeAllViews();
            activeReplyHost.setVisibility(GONE);
            if (activeReplyRow != null) activeReplyRow.setSwipeLocked(false);
        }
        Context c = getContext();
        replyingKey = entry.key;
        replyingAction = actionIndex;
        typingReply = true;
        activeReplyHost = replyHost;
        activeReplyRow = swipeRow;
        swipeRow.setSwipeLocked(true);

        replyHost.removeAllViews();
        replyHost.setVisibility(VISIBLE);
        replyHost.setAlpha(0f);
        replyHost.animate().alpha(1f).setDuration(200).setInterpolator(T.OUT).start();

        // Quick reply choices if supplied by the app
        CharSequence[] choices = ri.getChoices();
        if (choices != null && choices.length > 0) {
            HorizontalScrollView choiceScroll = new HorizontalScrollView(c);
            choiceScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout choiceRow = new LinearLayout(c);
            choiceRow.setOrientation(LinearLayout.HORIZONTAL);
            int added = 0;
            for (CharSequence ch : choices) {
                if (TextUtils.isEmpty(ch)) continue;
                final String choiceText = ch.toString();
                FrameLayout wrap = new FrameLayout(c);
                wrap.setMinimumHeight(T.dp(48));
                TextView chip = T.text(c, choiceText, 12, T.INK);
                chip.setPadding(T.dp(12), T.dp(6), T.dp(12), T.dp(6));
                chip.setBackground(T.round(T.CARD, 999, T.LINE));
                FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                cLp.gravity = Gravity.CENTER_VERTICAL;
                wrap.addView(chip, cLp);
                T.tap(wrap, new Runnable() {
                    @Override public void run() {
                        sendRemoteReply(entry, act, ri, choiceText, true, replyHost, swipeRow);
                    }
                });
                LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                if (added > 0) wLp.leftMargin = T.dp(8);
                choiceRow.addView(wrap, wLp);
                added++;
            }
            if (added > 0) {
                choiceScroll.addView(choiceRow);
                LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                csLp.bottomMargin = T.dp(6);
                replyHost.addView(choiceScroll, csLp);
            }
        }

        if (!ri.getAllowFreeFormInput()) {
            FrameLayout cancelBtn = new FrameLayout(c);
            cancelBtn.setBackground(T.round(T.RAISED, 18, T.LINE));
            cancelBtn.setContentDescription("Cancel reply");
            ImageView cancelIcon = new ImageView(c);
            cancelIcon.setImageDrawable(new Glyph("close", T.DIM));
            FrameLayout.LayoutParams cIconLp = new FrameLayout.LayoutParams(T.dp(18), T.dp(18));
            cIconLp.gravity = Gravity.CENTER;
            cancelBtn.addView(cancelIcon, cIconLp);
            T.tap(cancelBtn, new Runnable() {
                @Override public void run() {
                    closeInlineReply(replyHost, swipeRow);
                }
            });
            LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
            cancelLp.gravity = Gravity.END;
            replyHost.addView(cancelBtn, cancelLp);
            return;
        }

        LinearLayout inputRow = new LinearLayout(c);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText edit = new EditText(c);
        edit.setTypeface(T.body());
        edit.setTextSize(14);
        edit.setTextColor(T.INK);
        edit.setHintTextColor(T.DIM);
        CharSequence hint = ri.getLabel();
        edit.setHint(!TextUtils.isEmpty(hint) ? hint : "Write a reply");
        edit.setBackground(T.round(T.VOID, 18, T.CRIMSON));
        edit.setPadding(T.dp(14), T.dp(10), T.dp(14), T.dp(10));
        edit.setMinHeight(T.dp(48));
        edit.setMaxLines(3);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        edit.setImeOptions(EditorInfo.IME_ACTION_SEND);

        String saved = drafts.get(entry.key);
        if (saved != null) {
            edit.setText(saved);
            edit.setSelection(saved.length());
        }
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                drafts.put(entry.key, s != null ? s.toString() : "");
            }
        });
        edit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendRemoteReply(entry, act, ri, edit.getText().toString(), false, replyHost, swipeRow);
                    return true;
                }
                return false;
            }
        });

        inputRow.addView(edit, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout sendBtn = new FrameLayout(c);
        sendBtn.setBackground(T.hot(18));
        sendBtn.setContentDescription("Send reply");
        ImageView sendIcon = new ImageView(c);
        sendIcon.setImageDrawable(new Glyph("check", T.INK));
        FrameLayout.LayoutParams sIconLp = new FrameLayout.LayoutParams(T.dp(20), T.dp(20));
        sIconLp.gravity = Gravity.CENTER;
        sendBtn.addView(sendIcon, sIconLp);
        T.tap(sendBtn, new Runnable() {
            @Override public void run() {
                sendRemoteReply(entry, act, ri, edit.getText().toString(), false, replyHost, swipeRow);
            }
        });
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        sendLp.leftMargin = T.dp(8);
        inputRow.addView(sendBtn, sendLp);

        FrameLayout cancelBtn = new FrameLayout(c);
        cancelBtn.setBackground(T.round(T.RAISED, 18, T.LINE));
        cancelBtn.setContentDescription("Cancel reply");
        ImageView cancelIcon = new ImageView(c);
        cancelIcon.setImageDrawable(new Glyph("close", T.DIM));
        FrameLayout.LayoutParams cIconLp = new FrameLayout.LayoutParams(T.dp(18), T.dp(18));
        cIconLp.gravity = Gravity.CENTER;
        cancelBtn.addView(cancelIcon, cIconLp);
        T.tap(cancelBtn, new Runnable() {
            @Override public void run() {
                closeInlineReply(replyHost, swipeRow);
            }
        });
        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        cancelLp.leftMargin = T.dp(6);
        inputRow.addView(cancelBtn, cancelLp);

        replyHost.addView(inputRow, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (requestFocus) {
            edit.post(new Runnable() {
                @Override public void run() {
                    edit.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
        }
    }

    private void closeInlineReply(LinearLayout replyHost, SwipeRow swipeRow) {
        hideKeyboard();
        clearFocus();
        replyHost.removeAllViews();
        replyHost.setVisibility(GONE);
        swipeRow.setSwipeLocked(false);
        closeReplyState();
        if (pendingRefresh && shown) {
            refresh();
        }
    }

    private void closeReplyState() {
        typingReply = false;
        replyingKey = null;
        replyingAction = -1;
        activeReplyHost = null;
        activeReplyRow = null;
    }

    private void sendRemoteReply(NoticeService.Entry entry, Notification.Action act, RemoteInput ri,
                                 String rawText, boolean fromChoice, LinearLayout replyHost, SwipeRow swipeRow) {
        String text = rawText != null ? rawText.trim() : "";
        if (text.isEmpty()) {
            host.toast("Type a reply first");
            return;
        }
        Intent fill = new Intent();
        Bundle results = new Bundle();
        results.putCharSequence(ri.getResultKey(), text);
        RemoteInput[] allInputs = act.getRemoteInputs();
        RemoteInput.addResultsToIntent(allInputs != null ? allInputs : new RemoteInput[]{ri}, fill, results);
        if (Build.VERSION.SDK_INT >= 28) {
            RemoteInput.setResultsSource(fill,
                    fromChoice ? RemoteInput.SOURCE_CHOICE : RemoteInput.SOURCE_FREE_FORM_INPUT);
        }
        try {
            act.actionIntent.send(getContext(), 0, fill);
            drafts.remove(entry.key);
            closeInlineReply(replyHost, swipeRow);
            host.toast("Reply sent");
        } catch (PendingIntent.CanceledException | SecurityException e) {
            host.toast("Could not send reply");
        }
    }

    private void fireAction(Notification.Action act) {
        try {
            act.actionIntent.send();
        } catch (PendingIntent.CanceledException | SecurityException e) {
            host.toast("Action unavailable");
        }
    }

    private void openNotification(NoticeService.Entry entry, View from) {
        Notification n = entry.sbn.getNotification();
        if (n != null && n.contentIntent != null) {
            try {
                n.contentIntent.send();
                if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0 && entry.clearable) {
                    NoticeService svc = NoticeService.live();
                    if (svc != null) svc.dismiss(entry.key);
                }
                host.dismiss();
                return;
            } catch (PendingIntent.CanceledException | SecurityException ignored) {}
        }
        App app = appsByPkg.get(entry.pkg);
        if (app != null) {
            host.dismiss();
            host.launch(app, from);
        } else {
            host.toast("App unavailable");
        }
    }

    private void bindAppMeta(final String pkg, final ImageView iconView, final TextView labelView) {
        App app = appsByPkg.get(pkg);
        if (app != null) {
            labelView.setText(app.label);
            if (app.icon != null) {
                iconView.setImageDrawable(app.icon);
                return;
            }
        }
        AppMeta cached = META_CACHE.get(pkg);
        if (cached != null) {
            if (app == null && !TextUtils.isEmpty(cached.label)) {
                labelView.setText(cached.label);
            }
            iconView.setImageDrawable(cached.icon != null ? cached.icon : new Glyph("bell", T.CRIMSON));
            return;
        }
        iconView.setImageDrawable(new Glyph("bell", T.CRIMSON));
        if (pkg == null) return;

        pendingIcons.put(pkg, iconView);
        pendingLabels.put(pkg, labelView);
        if (!loadingMeta.add(pkg)) return;

        final Context appCtx = getContext().getApplicationContext();
        ICON_EXEC.execute(new Runnable() {
            @Override public void run() {
                String label = fallbackPkgName(pkg);
                Drawable icon = null;
                try {
                    PackageManager pm = appCtx.getPackageManager();
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    CharSequence lbl = pm.getApplicationLabel(ai);
                    if (!TextUtils.isEmpty(lbl)) label = lbl.toString();
                    icon = pm.getApplicationIcon(ai);
                } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {}

                final AppMeta meta = new AppMeta(label, icon);
                META_CACHE.put(pkg, meta);
                MAIN.post(new Runnable() {
                    @Override public void run() {
                        loadingMeta.remove(pkg);
                        ImageView targetIcon = pendingIcons.remove(pkg);
                        TextView targetLabel = pendingLabels.remove(pkg);
                        if (!shown) return;
                        if (targetIcon != null) {
                            targetIcon.setImageDrawable(meta.icon != null ? meta.icon : new Glyph("bell", T.CRIMSON));
                        }
                        if (targetLabel != null && !appsByPkg.containsKey(pkg)) {
                            targetLabel.setText(meta.label);
                        }
                    }
                });
            }
        });
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && getWindowToken() != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
    }

    private static void cancelChildAnimations(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            child.animate().cancel();
            if (child instanceof ViewGroup) {
                cancelChildAnimations((ViewGroup) child);
            }
        }
    }

    private static boolean containsKey(List<NoticeService.Entry> list, String key) {
        for (NoticeService.Entry e : list) {
            if (key.equals(e.key)) return true;
        }
        return false;
    }

    private static List<NoticeService.Entry> filterDisplayEntries(List<NoticeService.Entry> all) {
        if (all == null || all.isEmpty()) return Collections.emptyList();
        Set<String> populatedGroups = new HashSet<>();
        for (NoticeService.Entry e : all) {
            if (!e.groupSummary && e.groupKey != null) {
                populatedGroups.add(e.groupKey);
            }
        }
        List<NoticeService.Entry> out = new ArrayList<>(all.size());
        for (NoticeService.Entry e : all) {
            if (e.groupSummary && e.groupKey != null && populatedGroups.contains(e.groupKey)) {
                continue;
            }
            out.add(e);
        }
        return out;
    }

    private static List<AppGroup> groupByApp(List<NoticeService.Entry> list) {
        Map<String, AppGroup> byPkg = new HashMap<>();
        for (NoticeService.Entry e : list) {
            String pkg = e.pkg != null ? e.pkg : "";
            AppGroup g = byPkg.get(pkg);
            if (g == null) {
                g = new AppGroup(pkg);
                byPkg.put(pkg, g);
            }
            g.items.add(e);
        }
        Comparator<NoticeService.Entry> newestFirst = new Comparator<NoticeService.Entry>() {
            @Override public int compare(NoticeService.Entry a, NoticeService.Entry b) {
                return Long.compare(b.postTime, a.postTime);
            }
        };
        List<AppGroup> groups = new ArrayList<>(byPkg.values());
        for (AppGroup g : groups) {
            Collections.sort(g.items, newestFirst);
            g.newestTime = g.items.get(0).postTime;
        }
        Collections.sort(groups, new Comparator<AppGroup>() {
            @Override public int compare(AppGroup a, AppGroup b) {
                return Long.compare(b.newestTime, a.newestTime);
            }
        });
        return groups;
    }

    private static RemoteInput findReplyInput(RemoteInput[] inputs) {
        if (inputs == null) return null;
        RemoteInput fallback = null;
        for (RemoteInput ri : inputs) {
            if (ri == null) continue;
            if (ri.getAllowFreeFormInput()) return ri;
            if (fallback == null && ri.getChoices() != null && ri.getChoices().length > 0) {
                fallback = ri;
            }
        }
        return fallback;
    }

    private static String extractTitle(Notification n, String fallback) {
        if (n == null || n.extras == null) return fallback;
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE_BIG);
        if (TextUtils.isEmpty(t)) t = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        if (TextUtils.isEmpty(t)) t = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
        return TextUtils.isEmpty(t) ? fallback : t.toString().trim();
    }

    @SuppressWarnings("deprecation")
    private static String extractBody(Notification n, String title) {
        if (n == null || n.extras == null) return "";
        Bundle extras = n.extras;

        Parcelable[] msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0) {
            StringBuilder sb = new StringBuilder();
            int start = Math.max(0, msgs.length - 2);
            for (int i = start; i < msgs.length; i++) {
                if (!(msgs[i] instanceof Bundle)) continue;
                Bundle mb = (Bundle) msgs[i];
                CharSequence text = mb.getCharSequence("text");
                if (TextUtils.isEmpty(text)) continue;
                CharSequence sender = null;
                if (Build.VERSION.SDK_INT >= 28) {
                    sender = personName(mb.getParcelable("sender_person"));
                }
                if (TextUtils.isEmpty(sender)) sender = mb.getCharSequence("sender");
                if (sb.length() > 0) sb.append('\n');
                if (!TextUtils.isEmpty(sender) && !sender.toString().equals(title)) {
                    sb.append(sender).append(": ");
                }
                sb.append(text);
            }
            if (sb.length() > 0) return sb.toString().trim();
        }

        CharSequence big = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (!TextUtils.isEmpty(big)) return big.toString().trim();

        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null && lines.length > 0) {
            StringBuilder sb = new StringBuilder();
            int limit = Math.min(lines.length, 3);
            for (int i = 0; i < limit; i++) {
                if (TextUtils.isEmpty(lines[i])) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            if (sb.length() > 0) return sb.toString().trim();
        }

        CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
        if (!TextUtils.isEmpty(text)) return text.toString().trim();

        CharSequence sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
        if (!TextUtils.isEmpty(sub)) return sub.toString().trim();

        CharSequence summary = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT);
        return !TextUtils.isEmpty(summary) ? summary.toString().trim() : "";
    }

    private static CharSequence personName(Parcelable p) {
        if (Build.VERSION.SDK_INT >= 28 && p instanceof Person) {
            return ((Person) p).getName();
        }
        return null;
    }

    private static String formatAge(long timeMs, long nowMs) {
        long diff = Math.max(0L, nowMs - timeMs);
        if (diff < 60_000L) return "Now";
        if (diff < 3_600_000L) return (diff / 60_000L) + "m";
        if (diff < 86_400_000L) return (diff / 3_600_000L) + "h";
        if (diff < 7L * 86_400_000L) return (diff / 86_400_000L) + "d";
        synchronized (SHORT_DATE) {
            return SHORT_DATE.format(new Date(timeMs));
        }
    }

    private static String fallbackPkgName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "System";
        int dot = pkg.lastIndexOf('.');
        String tail = dot >= 0 && dot + 1 < pkg.length() ? pkg.substring(dot + 1) : pkg;
        if (tail.isEmpty()) return pkg;
        return Character.toUpperCase(tail.charAt(0)) + tail.substring(1);
    }

    /**
     * Swipeable notification row: slides horizontally with the finger using only
     * translationX and alpha (zero requestLayout during drag).
     */
    private static final class SwipeRow extends FrameLayout {
        private final View bg;
        private final View leftTrash;
        private final View rightTrash;
        private final View fg;
        private final boolean clearable;
        private final Runnable onDismiss;
        private final Runnable onTap;
        private final int touchSlop;
        private final int minFlingVel;

        private HorizontalScrollView horizontalChild;
        private boolean swipeLocked;
        private boolean dismissed;
        private boolean decided;
        private boolean dragging;
        private boolean crossedThreshold;
        private float downX;
        private float downY;
        private VelocityTracker velocity;

        SwipeRow(Context c, View foreground, boolean clearable, Runnable onDismiss, Runnable onTap) {
            super(c);
            this.fg = foreground;
            this.clearable = clearable;
            this.onDismiss = onDismiss;
            this.onTap = onTap;

            ViewConfiguration vc = ViewConfiguration.get(c);
            this.touchSlop = vc.getScaledTouchSlop();
            this.minFlingVel = Math.max(vc.getScaledMinimumFlingVelocity() * 4, T.dp(600));

            FrameLayout reveal = new FrameLayout(c);
            reveal.setBackgroundColor(T.alpha(T.CRIMSON, 0.2f));
            reveal.setAlpha(0f);

            ImageView lt = new ImageView(c);
            lt.setImageDrawable(new Glyph("trash", T.EMBER));
            lt.setAlpha(0f);
            LayoutParams lLp = new LayoutParams(T.dp(20), T.dp(20));
            lLp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
            lLp.leftMargin = T.dp(20);
            reveal.addView(lt, lLp);
            this.leftTrash = lt;

            ImageView rt = new ImageView(c);
            rt.setImageDrawable(new Glyph("trash", T.EMBER));
            rt.setAlpha(0f);
            LayoutParams rLp = new LayoutParams(T.dp(20), T.dp(20));
            rLp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
            rLp.rightMargin = T.dp(20);
            reveal.addView(rt, rLp);
            this.rightTrash = rt;

            this.bg = reveal;
            addView(bg, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            addView(fg, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            setClickable(true);
        }

        boolean isClearable() {
            return clearable;
        }

        void setHorizontalChild(HorizontalScrollView child) {
            this.horizontalChild = child;
        }

        void setSwipeLocked(boolean locked) {
            this.swipeLocked = locked;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (dismissed || swipeLocked) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                decided = false;
                dragging = false;
                crossedThreshold = false;
                initVelocity(ev);
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (velocity != null) velocity.addMovement(ev);
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (!decided) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        if (isInScrollableChild(ev, dx)) {
                            decided = true;
                            dragging = false;
                            return false;
                        }
                        decided = true;
                        dragging = true;
                        fg.animate().cancel();
                        fg.setScaleX(1f);
                        fg.setScaleY(1f);
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    } else if (Math.abs(dy) > touchSlop) {
                        decided = true;
                        dragging = false;
                    }
                }
                return dragging;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                recycleVelocity();
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (dismissed) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getRawX();
                downY = ev.getRawY();
                decided = false;
                dragging = false;
                crossedThreshold = false;
                initVelocity(ev);
                fg.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).setInterpolator(T.OUT).start();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (velocity != null) velocity.addMovement(ev);
                float dx = ev.getRawX() - downX;
                float dy = ev.getRawY() - downY;
                if (!dragging && !decided && !swipeLocked) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        decided = true;
                        dragging = true;
                        fg.animate().cancel();
                        fg.setScaleX(1f);
                        fg.setScaleY(1f);
                        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (Math.abs(dy) > touchSlop) {
                        decided = true;
                        fg.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(T.OUT).start();
                        return false;
                    }
                }
                if (dragging) {
                    applyDrag(dx);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                float dx = ev.getRawX() - downX;
                float vx = 0f;
                if (velocity != null) {
                    velocity.addMovement(ev);
                    velocity.computeCurrentVelocity(1000);
                    vx = velocity.getXVelocity();
                    recycleVelocity();
                }
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);

                if (dragging) {
                    int w = Math.max(getWidth(), T.dp(320));
                    boolean fling = action == MotionEvent.ACTION_UP
                            && Math.abs(vx) > minFlingVel
                            && Math.signum(vx) == Math.signum(dx)
                            && Math.abs(dx) > T.dp(24);
                    boolean farEnough = action == MotionEvent.ACTION_UP && Math.abs(dx) > w * 0.35f;
                    if (clearable && (fling || farEnough)) {
                        dismissed = true;
                        float targetX = dx >= 0 ? w : -w;
                        fg.animate().translationX(targetX).alpha(0f)
                                .setDuration(200).setInterpolator(T.OUT)
                                .withEndAction(onDismiss).start();
                        bg.animate().alpha(0f).setDuration(200).setInterpolator(T.OUT).start();
                    } else {
                        fg.animate().translationX(0f).alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(220).setInterpolator(T.OUT).start();
                        bg.animate().alpha(0f).setDuration(180).setInterpolator(T.OUT).start();
                    }
                } else {
                    fg.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(T.OUT).start();
                    if (action == MotionEvent.ACTION_UP && !decided) {
                        T.tick(this);
                        if (onTap != null) onTap.run();
                    }
                }
                dragging = false;
                decided = false;
                return true;
            }
            return super.onTouchEvent(ev);
        }

        @Override protected void onDetachedFromWindow() {
            recycleVelocity();
            fg.animate().cancel();
            bg.animate().cancel();
            super.onDetachedFromWindow();
        }

        private void applyDrag(float dx) {
            int w = Math.max(getWidth(), T.dp(320));
            if (clearable) {
                fg.setTranslationX(dx);
                float progress = Math.min(1f, Math.abs(dx) / (w * 0.35f));
                fg.setAlpha(1f - 0.5f * progress);
                bg.setAlpha(progress);
                int revealGap = T.dp(24);
                leftTrash.setAlpha(dx > revealGap ? progress : 0f);
                rightTrash.setAlpha(dx < -revealGap ? progress : 0f);
                boolean nowCrossed = Math.abs(dx) > w * 0.35f;
                if (nowCrossed && !crossedThreshold) {
                    crossedThreshold = true;
                    T.tick(this);
                } else if (!nowCrossed) {
                    crossedThreshold = false;
                }
            } else {
                float resisted = Math.signum(dx) * Math.min(T.dp(36), Math.abs(dx) * 0.22f);
                fg.setTranslationX(resisted);
                bg.setAlpha(0f);
                leftTrash.setAlpha(0f);
                rightTrash.setAlpha(0f);
            }
        }

        private boolean isInScrollableChild(MotionEvent ev, float dx) {
            if (horizontalChild == null || horizontalChild.getVisibility() != VISIBLE) return false;
            int[] loc = new int[2];
            horizontalChild.getLocationOnScreen(loc);
            float rx = ev.getRawX();
            float ry = ev.getRawY();
            if (rx >= loc[0] && rx <= loc[0] + horizontalChild.getWidth()
                    && ry >= loc[1] && ry <= loc[1] + horizontalChild.getHeight()) {
                return horizontalChild.canScrollHorizontally(dx > 0 ? -1 : 1);
            }
            return false;
        }

        private void initVelocity(MotionEvent ev) {
            recycleVelocity();
            velocity = VelocityTracker.obtain();
            velocity.addMovement(ev);
        }

        private void recycleVelocity() {
            if (velocity != null) {
                velocity.recycle();
                velocity = null;
            }
        }
    }
}
