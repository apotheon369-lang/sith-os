package com.sith.os;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** iOS Control Center made evil: 4-column module deck opening from the top, swipe up to close. */
final class ControlCenter extends FrameLayout implements Live {
    private static final int GAP_DP = 8;
    private static final int SIDE_DP = 16;
    private static final int BLOCK_H_DP = 176;
    private static final int CELL_H_DP = 84;
    private static final int QUICK_H_DP = 64;

    private final Host host;
    private final Toggles toggles;
    private final MediaCard mediaCard;

    private final View scrim;
    private final ScrollView scroller;
    private final LinearLayout content;
    private final List<ToggleTile> tiles = new ArrayList<ToggleTile>(10);
    private final VerticalSlider brightnessSlider;
    private final VerticalSlider volumeSlider;

    private final View noticeCard;
    private final FrameLayout noticeBadge;
    private final ImageView noticeIconView;
    private final Drawable noticeIconOn, noticeIconOff;
    private final GradientDrawable noticeBadgeOn, noticeBadgeOff;
    private final TextView noticeCountView;
    private final TextView noticeSubView;

    private final LinearLayout permBanner;
    private final TextView permText;
    private Runnable permAction;

    private final int touchSlop;
    private int appliedTopInset = -1;
    private int appliedBottomInset = -1;
    private boolean shown;

    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY, dragStartY;
    private boolean draggingClose;
    private VelocityTracker tracker;

    private final Runnable refreshTogglesTask = new Runnable() {
        @Override public void run() {
            if (shown) refreshToggles();
        }
    };
    private final Runnable refreshNoticesTask = new Runnable() {
        @Override public void run() {
            if (shown) refreshNotices();
        }
    };
    private final Runnable toggleWatcher = new Runnable() {
        @Override public void run() {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                if (shown) refreshToggles();
            } else {
                post(refreshTogglesTask);
            }
        }
    };
    private final Runnable noticeWatcher = new Runnable() {
        @Override public void run() {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                if (shown) refreshNotices();
            } else {
                post(refreshNoticesTask);
            }
        }
    };

    ControlCenter(Context c, Host h) {
        super(c);
        this.host = h;
        this.toggles = new Toggles(c, h);
        this.mediaCard = new MediaCard(c, h); mediaCard.square();
        this.touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();

        setClickable(true);
        setFocusable(true);

        scrim = new View(c);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{T.alpha(T.VOID, 0.96f), T.alpha(T.VOID, 0.92f), T.alpha(T.CARD, 0.94f)}));
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        scroller = new ScrollView(c);
        scroller.setFillViewport(true);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        addView(scroller, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        scroller.addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        content.addView(buildHeader(c));

        int gap = T.dp(GAP_DP);

        // Rows 1-2: 2x2 Connectivity block (left) + 2x2 MediaCard (right)
        LinearLayout topPair = new LinearLayout(c);
        topPair.setOrientation(LinearLayout.HORIZONTAL);
        topPair.setClipChildren(false);
        LinearLayout.LayoutParams topPairLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(BLOCK_H_DP));
        topPairLp.topMargin = T.dp(16);
        content.addView(topPair, topPairLp);

        View connCard = buildConnectivityBlock(c);
        LinearLayout.LayoutParams halfLeft = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        halfLeft.rightMargin = gap / 2;
        topPair.addView(connCard, halfLeft);

        LinearLayout.LayoutParams halfRight = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        halfRight.leftMargin = gap / 2;
        topPair.addView(mediaCard, halfRight);

        // Rows 3-4: 4 round toggles in 2x2 (left) + Brightness & Volume tall vertical sliders (right)
        LinearLayout midPair = new LinearLayout(c);
        midPair.setOrientation(LinearLayout.HORIZONTAL);
        midPair.setClipChildren(false);
        LinearLayout.LayoutParams midPairLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(BLOCK_H_DP));
        midPairLp.topMargin = gap;
        content.addView(midPair, midPairLp);

        LinearLayout toggleGrid = new LinearLayout(c);
        toggleGrid.setOrientation(LinearLayout.VERTICAL);
        toggleGrid.setClipChildren(false);
        LinearLayout.LayoutParams gridHalfLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        gridHalfLp.rightMargin = gap / 2;
        midPair.addView(toggleGrid, gridHalfLp);

        toggleGrid.addView(buildRoundTogglePair(c, "torch", "sound"),
                new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        row2Lp.topMargin = gap;
        toggleGrid.addView(buildRoundTogglePair(c, "dnd", "rotate"), row2Lp);

        LinearLayout sliders = new LinearLayout(c);
        sliders.setOrientation(LinearLayout.HORIZONTAL);
        sliders.setClipChildren(false);
        LinearLayout.LayoutParams slidersHalfLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        slidersHalfLp.leftMargin = gap / 2;
        midPair.addView(sliders, slidersHalfLp);

        brightnessSlider = new VerticalSlider(c, "sun", "Brightness", new VerticalSlider.Listener() {
            @Override public void onChanged(int percent) {
                try {
                    toggles.brightness(percent);
                } catch (SecurityException e) {
                    showPermissionBanner("Allow modifying system settings for brightness", new Runnable() {
                        @Override public void run() {
                            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                            i.setData(Uri.parse("package:" + getContext().getPackageName()));
                            host.start(i);
                        }
                    });
                }
            }
        });
        LinearLayout.LayoutParams leftSliderLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        leftSliderLp.rightMargin = gap / 2;
        sliders.addView(brightnessSlider, leftSliderLp);

        volumeSlider = new VerticalSlider(c, "sound", "Volume", new VerticalSlider.Listener() {
            @Override public void onChanged(int percent) {
                try {
                    toggles.volume(percent);
                } catch (SecurityException e) {
                    showPermissionBanner("Sound access restricted", new Runnable() {
                        @Override public void run() { toggles.details("sound"); }
                    });
                }
            }
        });
        LinearLayout.LayoutParams rightSliderLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        rightSliderLp.leftMargin = gap / 2;
        sliders.addView(volumeSlider, rightSliderLp);

        // Row 5: 2 round toggles (location, battery) on left + Notifications module (2 cols) on right
        LinearLayout row5 = new LinearLayout(c);
        row5.setOrientation(LinearLayout.HORIZONTAL);
        row5.setClipChildren(false);
        LinearLayout.LayoutParams row5Lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(CELL_H_DP));
        row5Lp.topMargin = gap;
        content.addView(row5, row5Lp);

        LinearLayout locBatLpHost = buildRoundTogglePair(c, "location", "battery");
        LinearLayout.LayoutParams row5LeftLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        row5LeftLp.rightMargin = gap / 2;
        row5.addView(locBatLpHost, row5LeftLp);

        noticeIconOn = new Glyph("bell", T.INK);
        noticeIconOff = new Glyph("bell", T.DIM);
        noticeBadgeOn = T.hot(22);
        noticeBadgeOff = T.round(T.RAISED, 22, T.LINE);
        noticeBadge = new FrameLayout(c);
        noticeIconView = new ImageView(c);
        noticeCountView = T.heading(c, "0", 20);
        noticeSubView = T.text(c, "Notifications", 12, T.DIM);

        noticeCard = buildNoticeModule(c);
        LinearLayout.LayoutParams row5RightLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        row5RightLp.leftMargin = gap / 2;
        row5.addView(noticeCard, row5RightLp);

        // Row 6: Quick actions (Terminal 2 cols, Camera 1 col, Settings 1 col)
        LinearLayout row6 = new LinearLayout(c);
        row6.setOrientation(LinearLayout.HORIZONTAL);
        row6.setClipChildren(false);
        LinearLayout.LayoutParams row6Lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(QUICK_H_DP));
        row6Lp.topMargin = gap;
        content.addView(row6, row6Lp);

        View termBtn = buildTerminalQuickButton(c);
        LinearLayout.LayoutParams termLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        termLp.rightMargin = gap / 2;
        row6.addView(termBtn, termLp);

        LinearLayout rightQuick = new LinearLayout(c);
        rightQuick.setOrientation(LinearLayout.HORIZONTAL);
        rightQuick.setClipChildren(false);
        LinearLayout.LayoutParams rightQuickLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        rightQuickLp.leftMargin = gap / 2;
        row6.addView(rightQuick, rightQuickLp);

        View camBtn = buildSquareQuickButton(c, new CameraGlyph(T.INK), "Camera", "Open camera", new Runnable() {
            @Override public void run() { openCamera(); }
        });
        LinearLayout.LayoutParams camLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        camLp.rightMargin = gap / 2;
        rightQuick.addView(camBtn, camLp);

        View setBtn = buildSquareQuickButton(c, new Glyph("gear", T.INK), "Settings", "Open settings", new Runnable() {
            @Override public void run() {
                host.dismiss();
                host.show(new SettingsSheet(getContext(), host), 'b');
            }
        });
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        setLp.leftMargin = gap / 2;
        rightQuick.addView(setBtn, setLp);

        // Calm permission fallback banner (hidden unless a SecurityException occurs)
        permBanner = new LinearLayout(c);
        permBanner.setOrientation(LinearLayout.HORIZONTAL);
        permBanner.setGravity(Gravity.CENTER_VERTICAL);
        permBanner.setBackground(T.round(T.CARD, 18, T.LINE));
        permBanner.setPadding(T.dp(16), T.dp(8), T.dp(8), T.dp(8));
        permBanner.setVisibility(GONE);

        permText = T.text(c, "", 12, T.DIM);
        permText.setMaxLines(2);
        permText.setEllipsize(TextUtils.TruncateAt.END);
        permBanner.addView(permText, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView permBtn = T.text(c, "Settings", 12, T.INK);
        permBtn.setGravity(Gravity.CENTER);
        permBtn.setBackground(T.hot(14));
        permBtn.setPadding(T.dp(16), T.dp(8), T.dp(16), T.dp(8));
        permBtn.setMinWidth(T.dp(48));
        permBtn.setMinHeight(T.dp(48));
        T.tap(permBtn, new Runnable() {
            @Override public void run() {
                permBanner.setVisibility(GONE);
                if (permAction != null) permAction.run();
            }
        });
        LinearLayout.LayoutParams permBtnLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        permBtnLp.leftMargin = T.dp(8);
        permBanner.addView(permBtn, permBtnLp);

        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bannerLp.topMargin = gap;
        content.addView(permBanner, bannerLp);

        // Bottom swipe-up handle
        content.addView(buildSwipeHandle(c));

        // The space left over is below the controls; a tap there closes them.
        View rest = new View(c);
        rest.setOnClickListener(v -> host.dismiss());
        content.addView(rest, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(8), 1f));
        content.addView(new SithBar(c, host, "controls"), new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        applyInsets();
    }

    private View buildHeader(Context c) {
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleWrap = new LinearLayout(c);
        titleWrap.setOrientation(LinearLayout.HORIZONTAL);
        titleWrap.setGravity(Gravity.BOTTOM);

        TextView title = T.heading(c, "Control", 22);
        titleWrap.addView(title);

        TextView rune = T.text(c, "CONTROL", 12, T.alpha(T.CRIMSON, 0.8f));
        rune.setTypeface(T.rune());
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        runeLp.leftMargin = T.dp(8);
        runeLp.bottomMargin = T.dp(2);
        titleWrap.addView(rune, runeLp);

        bar.addView(titleWrap, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout closeHit = new FrameLayout(c);
        closeHit.setContentDescription("Close control center");
        FrameLayout closeCircle = new FrameLayout(c);
        closeCircle.setBackground(T.plate(18));
        ImageView closeIcon = new ImageView(c);
        closeIcon.setImageDrawable(new Glyph("close", T.DIM));
        closeIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        closeCircle.addView(closeIcon, new FrameLayout.LayoutParams(T.dp(18), T.dp(18), Gravity.CENTER));
        closeHit.addView(closeCircle, new FrameLayout.LayoutParams(T.dp(36), T.dp(36), Gravity.CENTER));
        T.tap(closeHit, new Runnable() {
            @Override public void run() { host.dismiss(); }
        });
        bar.addView(closeHit, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        return bar;
    }

    private View buildConnectivityBlock(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        int pad = T.dp(8);
        card.setPadding(pad, pad, pad, pad);
        card.setClipChildren(false);

        LinearLayout r1 = new LinearLayout(c);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.addView(createTile(c, "wifi", true), new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        r1.addView(createTile(c, "bluetooth", true), new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        card.addView(r1, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout r2 = new LinearLayout(c);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.addView(createTile(c, "data", true), new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        r2.addView(createTile(c, "airplane", true), new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        card.addView(r2, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        return card;
    }

    private LinearLayout buildRoundTogglePair(Context c, String leftId, String rightId) {
        LinearLayout pair = new LinearLayout(c);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        pair.setClipChildren(false);
        int halfGap = T.dp(GAP_DP) / 2;

        View left = createTile(c, leftId, false);
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        lpL.rightMargin = halfGap;
        pair.addView(left, lpL);

        View right = createTile(c, rightId, false);
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        lpR.leftMargin = halfGap;
        pair.addView(right, lpR);

        return pair;
    }

    private View createTile(Context c, final String id, boolean compact) {
        ToggleTile tile = new ToggleTile(c, id, compact);
        T.tap(tile.root, new Runnable() {
            @Override public void run() {
                try {
                    toggles.toggle(id);
                } catch (SecurityException e) {
                    showPermissionBanner("Permission needed for " + labelFor(id).toLowerCase(Locale.US), new Runnable() {
                        @Override public void run() { toggles.details(id); }
                    });
                }
                refreshToggles();
            }
        });
        tile.root.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                T.tick(v);
                try {
                    toggles.details(id);
                } catch (SecurityException e) {
                    host.toast("Unable to open settings");
                }
                return true;
            }
        });
        tiles.add(tile);
        return tile.root;
    }

    private View buildNoticeModule(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(14), T.dp(12), T.dp(12), T.dp(12));
        card.setContentDescription("Notifications");

        noticeIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        noticeBadge.addView(noticeIconView, new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
        card.addView(noticeBadge, new LinearLayout.LayoutParams(T.dp(44), T.dp(44)));

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = T.dp(12);
        colLp.rightMargin = T.dp(4);

        noticeCountView.setSingleLine(true);
        textCol.addView(noticeCountView);

        noticeSubView.setSingleLine(true);
        noticeSubView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        subLp.topMargin = T.dp(2);
        textCol.addView(noticeSubView, subLp);
        card.addView(textCol, colLp);

        ImageView chev = new ImageView(c);
        chev.setImageDrawable(new Glyph("chevron", T.DIM));
        chev.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(chev, new LinearLayout.LayoutParams(T.dp(16), T.dp(16)));

        T.tap(card, new Runnable() {
            @Override public void run() {
                host.dismiss();
                host.show(new NoticeCenter(getContext(), host), 't');
            }
        });
        return card;
    }

    private View buildTerminalQuickButton(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(T.plate(18));
        card.setPadding(T.dp(12), T.dp(8), T.dp(12), T.dp(8));
        card.setContentDescription("Open terminal");

        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(T.hot(14));
        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph("terminal", T.INK));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.addView(icon, new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
        card.addView(badge, new LinearLayout.LayoutParams(T.dp(40), T.dp(40)));

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = T.dp(10);

        TextView title = T.text(c, "Terminal", 14, T.INK);
        title.setSingleLine(true);
        textCol.addView(title);

        TextView sub = T.text(c, "Linux shell", 12, T.DIM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        subLp.topMargin = T.dp(2);
        textCol.addView(sub, subLp);
        card.addView(textCol, colLp);

        T.tap(card, new Runnable() {
            @Override public void run() {
                host.dismiss();
                host.terminal("Shell", "");
            }
        });
        return card;
    }

    private View buildSquareQuickButton(Context c, Drawable iconDrawable, String label, String desc, Runnable action) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(T.plate(18));
        card.setPadding(T.dp(6), T.dp(8), T.dp(6), T.dp(8));
        card.setContentDescription(desc);

        ImageView icon = new ImageView(c);
        icon.setImageDrawable(iconDrawable);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(T.dp(22), T.dp(22)));

        TextView text = T.text(c, label, 12, T.DIM);
        text.setSingleLine(true);
        text.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        textLp.topMargin = T.dp(4);
        card.addView(text, textLp);

        T.tap(card, action);
        return card;
    }

    private View buildSwipeHandle(Context c) {
        FrameLayout wrap = new FrameLayout(c);
        wrap.setContentDescription("Swipe up to close");
        View pill = new View(c);
        pill.setBackground(T.round(T.alpha(T.DIM, 0.55f), 3, 0));
        wrap.addView(pill, new FrameLayout.LayoutParams(T.dp(44), T.dp(4), Gravity.CENTER));
        T.tap(wrap, new Runnable() {
            @Override public void run() { host.dismiss(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48));
        lp.topMargin = T.dp(8);
        wrap.setLayoutParams(lp);
        return wrap;
    }

    private void openCamera() {
        Intent cam = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        cam.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PackageManager pm = getContext().getPackageManager();
        if (pm != null && pm.resolveActivity(cam, 0) != null) {
            host.start(cam);
            host.dismiss();
            return;
        }
        List<App> all = host.apps();
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            String l = a.label != null ? a.label.toLowerCase(Locale.US) : "";
            String p = a.pkg != null ? a.pkg.toLowerCase(Locale.US) : "";
            if (l.contains("camera") || p.contains("camera")) {
                host.dismiss();
                host.launch(a, null);
                return;
            }
        }
        host.start(cam);
        host.dismiss();
    }

    private void showPermissionBanner(String message, Runnable action) {
        permText.setText(message);
        permAction = action;
        permBanner.setVisibility(VISIBLE);
    }

    private void applyInsets() {
        int top = host.insetTop();
        int bot = host.insetBottom();
        if (top == appliedTopInset && bot == appliedBottomInset) return;
        appliedTopInset = top;
        appliedBottomInset = bot;
        int side = T.dp(SIDE_DP);
        content.setPadding(side, top + T.dp(8), side, bot + T.dp(8));
    }

    private String labelFor(String id) {
        String n = toggles.name(id);
        if (n != null && !n.isEmpty()) return n;
        if ("wifi".equals(id)) return "Wi-Fi";
        if ("bluetooth".equals(id)) return "Bluetooth";
        if ("data".equals(id)) return "Data";
        if ("airplane".equals(id)) return "Airplane";
        if ("torch".equals(id)) return "Torch";
        if ("sound".equals(id)) return "Sound";
        if ("dnd".equals(id)) return "DND";
        if ("rotate".equals(id)) return "Rotate";
        if ("location".equals(id)) return "Location";
        if ("battery".equals(id)) return "Battery";
        return id;
    }

    private void refreshToggles() {
        for (int i = 0; i < tiles.size(); i++) {
            ToggleTile t = tiles.get(i);
            boolean active = toggles.on(t.id);
            String name = labelFor(t.id);
            String state = toggles.state(t.id);
            t.bind(active, name, state);
        }
        brightnessSlider.setExternalValue(toggles.brightness());
        volumeSlider.setExternalValue(toggles.volume());
    }

    private void refreshNotices() {
        int count = readNotificationCount();
        boolean active = count > 0;
        noticeBadge.setBackground(active ? noticeBadgeOn : noticeBadgeOff);
        noticeIconView.setImageDrawable(active ? noticeIconOn : noticeIconOff);
        if (count < 0) {
            noticeCountView.setText("0");
            noticeCountView.setTextColor(T.DIM);
            noticeSubView.setText("Allow alerts");
            noticeSubView.setTextColor(T.DIM);
            noticeCard.setContentDescription("Notifications, allow access");
        } else {
            noticeCountView.setText(String.valueOf(count));
            noticeCountView.setTextColor(active ? T.INK : T.DIM);
            noticeSubView.setText(count == 1 ? "Notification" : "Notifications");
            noticeSubView.setTextColor(active ? T.EMBER : T.DIM);
            noticeCard.setContentDescription(
                    count + (count == 1 ? " notification" : " notifications"));
        }
    }

    private int readNotificationCount() {
        NoticeService s = NoticeService.live();
        if (s == null) return -1;
        try {
            StatusBarNotification[] list = s.getActiveNotifications();
            if (list == null) return 0;
            int count = 0;
            for (int i = 0; i < list.length; i++) {
                StatusBarNotification sbn = list[i];
                if (sbn == null) continue;
                Notification n = sbn.getNotification();
                if (n != null && (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                count++;
            }
            return count == 0 && list.length > 0 ? list.length : count;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    @Override public void onShow() {
        applyInsets();
        content.animate().cancel();
        scrim.animate().cancel();
        content.setTranslationY(0f);
        content.setAlpha(1f);
        scrim.setAlpha(1f);
        permBanner.setVisibility(GONE);
        draggingClose = false;
        releaseTracker();
        brightnessSlider.resetDrag();
        volumeSlider.resetDrag();

        if (!shown) {
            shown = true;
            toggles.watch(toggleWatcher);
            NoticeService.watch(noticeWatcher);
            mediaCard.onShow();
        }
        refreshToggles();
        refreshNotices();
    }

    @Override public void onHide() {
        removeCallbacks(refreshTogglesTask);
        removeCallbacks(refreshNoticesTask);
        content.animate().cancel();
        scrim.animate().cancel();
        draggingClose = false;
        releaseTracker();
        brightnessSlider.resetDrag();
        volumeSlider.resetDrag();
        if (!shown) return;
        shown = false;
        toggles.unwatch();
        NoticeService.unwatch(noticeWatcher);
        mediaCard.onHide();
    }

    @Override public void onApps() {
        mediaCard.onApps();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onHide();
    }

    @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
        if (disallowIntercept) {
            draggingClose = false;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            releaseTracker();
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            activePointerId = ev.getPointerId(0);
            downX = ev.getX();
            downY = ev.getY();
            draggingClose = false;
            initTracker(ev);
            return false;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            int ptrIdx = ev.getActionIndex();
            if (ev.getPointerId(ptrIdx) == activePointerId) {
                int newIdx = ptrIdx == 0 ? 1 : 0;
                if (newIdx < ev.getPointerCount()) {
                    downX = ev.getX(newIdx);
                    downY = ev.getY(newIdx);
                    activePointerId = ev.getPointerId(newIdx);
                }
            }
            return false;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) return false;
            if (tracker != null) tracker.addMovement(ev);
            float dx = ev.getX(idx) - downX;
            float dy = ev.getY(idx) - downY;
            if (dy < -touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f && !scroller.canScrollVertically(1)) {
                draggingClose = true;
                dragStartY = ev.getY(idx);
                return true;
            }
            return false;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            if (!draggingClose) releaseTracker();
            return false;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                activePointerId = ev.getPointerId(0);
                downX = ev.getX();
                downY = ev.getY();
                draggingClose = false;
                initTracker(ev);
                return true;
            case MotionEvent.ACTION_MOVE: {
                int idx = ev.findPointerIndex(activePointerId);
                if (idx < 0) return true;
                if (tracker != null) tracker.addMovement(ev);
                float x = ev.getX(idx);
                float y = ev.getY(idx);
                if (!draggingClose) {
                    float dx = x - downX;
                    float dy = y - downY;
                    if (dy < -touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f && !scroller.canScrollVertically(1)) {
                        draggingClose = true;
                        dragStartY = y;
                    }
                }
                if (draggingClose) {
                    float offset = y - dragStartY;
                    if (offset > 0f) offset *= 0.15f;
                    content.setTranslationY(offset);
                    float denom = Math.max(1f, getHeight() * 0.45f);
                    float p = Math.min(1f, Math.max(0f, -offset / denom));
                    scrim.setAlpha(1f - p * 0.65f);
                    content.setAlpha(1f - p * 0.25f);
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: {
                int ptrIdx = ev.getActionIndex();
                if (ev.getPointerId(ptrIdx) == activePointerId) {
                    int newIdx = ptrIdx == 0 ? 1 : 0;
                    if (newIdx < ev.getPointerCount()) {
                        float prevY = ev.getY(ptrIdx);
                        float nextY = ev.getY(newIdx);
                        dragStartY += (nextY - prevY);
                        downY += (nextY - prevY);
                        activePointerId = ev.getPointerId(newIdx);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float vy = 0f;
                if (tracker != null) {
                    tracker.addMovement(ev);
                    tracker.computeCurrentVelocity(1000);
                    vy = tracker.getYVelocity(activePointerId);
                }
                releaseTracker();
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                if (draggingClose) {
                    draggingClose = false;
                    float offset = content.getTranslationY();
                    boolean dismiss = action == MotionEvent.ACTION_UP
                            && (-offset > T.dp(88) || vy < -T.dp(550));
                    if (dismiss) {
                        T.tick(this);
                        host.dismiss();
                    } else {
                        content.animate().translationY(0f).alpha(1f).setDuration(220).setInterpolator(T.OUT).start();
                        scrim.animate().alpha(1f).setDuration(220).setInterpolator(T.OUT).start();
                    }
                }
                return true;
            }
            default:
                return super.onTouchEvent(ev);
        }
    }

    private void initTracker(MotionEvent ev) {
        releaseTracker();
        tracker = VelocityTracker.obtain();
        tracker.addMovement(ev);
    }

    private void releaseTracker() {
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }

    /** Round toggle tile: used both inside the 2x2 connectivity card and as standalone round toggles. */
    private static final class ToggleTile {
        final String id;
        final LinearLayout root;
        final FrameLayout circle;
        final ImageView icon;
        final TextView label;
        final Drawable onIcon, offIcon;
        final GradientDrawable onBg, offBg;

        ToggleTile(Context c, String id, boolean compact) {
            this.id = id;
            int circleDp = compact ? 44 : 52;
            int radiusDp = circleDp / 2;
            int iconDp = compact ? 20 : 22;

            onIcon = new Glyph(id, T.INK);
            offIcon = new Glyph(id, T.DIM);
            onBg = T.hot(radiusDp);
            offBg = compact ? T.round(T.RAISED, radiusDp, T.LINE) : T.plate(radiusDp);

            root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setGravity(Gravity.CENTER);
            root.setPadding(T.dp(2), 0, T.dp(2), 0);

            circle = new FrameLayout(c);
            circle.setBackground(offBg);
            icon = new ImageView(c);
            icon.setImageDrawable(offIcon);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            circle.addView(icon, new FrameLayout.LayoutParams(T.dp(iconDp), T.dp(iconDp), Gravity.CENTER));
            root.addView(circle, new LinearLayout.LayoutParams(T.dp(circleDp), T.dp(circleDp)));

            label = T.text(c, "", compact ? 11 : 12, T.DIM);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = T.dp(4);
            root.addView(label, labelLp);
        }

        void bind(boolean active, String name, String state) {
            circle.setBackground(active ? onBg : offBg);
            icon.setImageDrawable(active ? onIcon : offIcon);
            label.setText(name);
            label.setTextColor(active ? T.INK : T.DIM);
            String st = state != null && !state.isEmpty() ? state : (active ? "On" : "Off");
            root.setContentDescription(name + ", " + st);
        }
    }

    /** Tall vertical crimson-filled slider with direct finger drag and zero allocations in onDraw. */
    private static final class VerticalSlider extends View {
        interface Listener {
            void onChanged(int percent);
        }

        private static final String[] PCT = new String[101];
        static {
            for (int i = 0; i <= 100; i++) PCT[i] = i + "%";
        }

        private final String label;
        private final Listener listener;
        private final Drawable icon;
        private final Path clipPath = new Path();
        private final RectF bounds = new RectF();
        private final RectF fillRect = new RectF();
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint lipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        private final float cornerRadius;
        private final float edgePad;
        private final float lipH;
        private final int iconSize;
        private final int iconBottomMargin;
        private final float textTopY;

        private int value = 50;
        private boolean dragging;

        VerticalSlider(Context c, String glyphId, String label, Listener listener) {
            super(c);
            this.label = label;
            this.listener = listener;
            this.icon = new Glyph(glyphId, T.INK);
            this.cornerRadius = T.dp(26);
            this.edgePad = T.dp(10);
            this.lipH = Math.max(2f, T.dp(2));
            this.iconSize = T.dp(22);
            this.iconBottomMargin = T.dp(16);

            lipPaint.setColor(T.EMBER);

            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1f, T.dp(1)));
            borderPaint.setColor(T.LINE);

            textPaint.setTypeface(T.body());
            textPaint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 12f, c.getResources().getDisplayMetrics()));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(T.INK);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            textTopY = T.dp(14) - fm.ascent;

            setClickable(true);
            updateContentDescription();
        }

        void resetDrag() {
            animate().cancel();
            setScaleX(1f);
            setScaleY(1f);
            if (dragging) {
                dragging = false;
                invalidate();
            }
        }

        void setExternalValue(int percent) {
            if (dragging) return;
            int clamped = clamp(percent);
            if (clamped != value) {
                value = clamped;
                updateContentDescription();
                invalidate();
            }
        }

        private static int clamp(int p) {
            return p < 0 ? 0 : (p > 100 ? 100 : p);
        }

        private void updateContentDescription() {
            setContentDescription(label + ", " + PCT[value]);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            float inset = borderPaint.getStrokeWidth() * 0.5f;
            bounds.set(inset, inset, w - inset, h - inset);
            clipPath.reset();
            clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);

            bgPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{T.VOID, T.CARD, T.RAISED},
                    null,
                    Shader.TileMode.CLAMP));
            fillPaint.setShader(new LinearGradient(
                    0f, 0f, 0f, h,
                    new int[]{T.EMBER, T.CRIMSON, T.BLOOD},
                    null,
                    Shader.TileMode.CLAMP));

            int left = (w - iconSize) / 2;
            int bottom = h - iconBottomMargin;
            icon.setBounds(left, bottom - iconSize, left + iconSize, bottom);
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            int save = canvas.save();
            canvas.clipPath(clipPath);

            canvas.drawRect(0f, 0f, w, h, bgPaint);

            if (value > 0) {
                float fillTop = h * (1f - (value / 100f));
                fillRect.set(0f, fillTop, w, h);
                canvas.drawRect(fillRect, fillPaint);
                if (value < 100) {
                    canvas.drawRect(0f, fillTop, w, fillTop + lipH, lipPaint);
                }
            }

            textPaint.setColor(value >= 82 ? T.INK : T.DIM);
            canvas.drawText(PCT[value], w * 0.5f, textTopY, textPaint);
            icon.draw(canvas);

            canvas.restoreToCount(save);

            borderPaint.setColor(dragging ? T.alpha(T.CRIMSON, 0.85f) : T.LINE);
            canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, borderPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                T.tick(this);
                animate().scaleX(1.03f).scaleY(1.02f).setDuration(180).setInterpolator(T.OUT).start();
                updateFromY(ev.getY(), false);
                invalidate();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && dragging) {
                updateFromY(ev.getY(), true);
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(T.OUT).start();
                invalidate();
                return true;
            }
            return super.onTouchEvent(ev);
        }

        private void updateFromY(float y, boolean hapticEdges) {
            float span = Math.max(1f, getHeight() - edgePad * 2f);
            float frac = 1f - ((y - edgePad) / span);
            int next = clamp(Math.round(frac * 100f));
            if (next != value) {
                boolean hitEdge = hapticEdges && (next == 0 || next == 100) && (value != 0 && value != 100);
                value = next;
                updateContentDescription();
                invalidate();
                if (hitEdge) T.tick(this);
                if (listener != null) listener.onChanged(value);
            }
        }
    }

    /** Crisp 24-unit line-art camera drawable matching Glyph's visual weight, zero allocations in draw. */
    private static final class CameraGlyph extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path base = new Path();
        private final Path scaled = new Path();
        private final Matrix matrix = new Matrix();

        CameraGlyph(int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);

            // Body outline with top prism bump on a 24x24 grid
            base.moveTo(4f, 7f);
            base.lineTo(7.5f, 7f);
            base.lineTo(9.2f, 4.5f);
            base.lineTo(14.8f, 4.5f);
            base.lineTo(16.5f, 7f);
            base.lineTo(20f, 7f);
            base.quadTo(21.5f, 7f, 21.5f, 8.5f);
            base.lineTo(21.5f, 18f);
            base.quadTo(21.5f, 19.5f, 20f, 19.5f);
            base.lineTo(4f, 19.5f);
            base.quadTo(2.5f, 19.5f, 2.5f, 18f);
            base.lineTo(2.5f, 8.5f);
            base.quadTo(2.5f, 7f, 4f, 7f);
            base.close();
            base.addCircle(12f, 13f, 3.6f, Path.Direction.CW);
        }

        @Override protected void onBoundsChange(Rect b) {
            super.onBoundsChange(b);
            float sx = b.width() / 24f;
            float sy = b.height() / 24f;
            float s = Math.min(sx, sy);
            float dx = b.left + (b.width() - 24f * s) * 0.5f;
            float dy = b.top + (b.height() - 24f * s) * 0.5f;
            matrix.reset();
            matrix.setScale(s, s);
            matrix.postTranslate(dx, dy);
            base.transform(matrix, scaled);
            paint.setStrokeWidth(Math.max(1.5f, 1.8f * s));
        }

        @Override public void draw(Canvas canvas) {
            canvas.drawPath(scaled, paint);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override public void setColorFilter(ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @SuppressWarnings("deprecation")
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
