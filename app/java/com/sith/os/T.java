package com.sith.os;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/** The look: colors, type, shapes, touch feedback. Every view uses these and nothing else. */
final class T {
    static final int VOID = 0xFF070204, CARD = 0xFF14070B, RAISED = 0xFF1F0A11, LINE = 0xFF3D101B,
            CRIMSON = 0xFFE0122F, EMBER = 0xFFFF5468, BLOOD = 0xFF7A0A1C, INK = 0xFFF8ECEE, DIM = 0xFFA98089, GREEN = 0xFF4FD08A;
    /** iOS-like ease out. */
    static final TimeInterpolator OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static Typeface title, body, rune, mono;
    private static float density = 1;

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        title = font(c, "orbitron-700.ttf"); body = font(c, "chakrapetch-400.ttf");
        rune = font(c, "ulkrim-runes.ttf"); mono = font(c, "mono.ttf");
    }
    private static Typeface font(Context c, String f) {
        try { return Typeface.createFromAsset(c.getAssets(), "fonts/" + f); } catch (Exception e) { return Typeface.MONOSPACE; }
    }
    static Typeface title() { return title; }
    static Typeface body() { return body; }
    static Typeface rune() { return rune; }
    static Typeface mono() { return mono; }

    static int dp(float v) { return Math.round(v * density); }
    static int alpha(int color, float a) { return (color & 0xFFFFFF) | (Math.round(255 * a) << 24); }

    /** Filled rounded rectangle with a 1 dp line; line 0 draws none. */
    static GradientDrawable round(int fill, float radiusDp, int line) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp(radiusDp));
        if (line != 0) g.setStroke(Math.max(1, dp(1)), line);
        return g;
    }
    /** The 3D plate: lit from above, with a thin line. */
    static GradientDrawable plate(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2B0D16, 0xFF14070B, 0xFF0D0407});
        g.setCornerRadius(dp(radiusDp)); g.setStroke(Math.max(1, dp(1)), LINE);
        return g;
    }
    /** The active, crimson plate. */
    static GradientDrawable hot(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFF52A45, 0xFFC80D28, 0xFF8E0A1E});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(body); t.setIncludeFontPadding(false);
        return t;
    }
    static TextView heading(Context c, String s, float sp) {
        TextView t = text(c, s, sp, INK); t.setTypeface(title);
        return t;
    }
    /** Shrinks a little while pressed, like iOS, then runs the action with a light tick. Keeps long clicks working. */
    static void tap(final View v, final Runnable action) {
        v.setClickable(true);
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View x, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(.94f).scaleY(.94f).alpha(.8f).setDuration(90).setInterpolator(OUT).start();
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) x.animate().scaleX(1).scaleY(1).alpha(1).setDuration(220).setInterpolator(OUT).start();
                return false;
            }
        });
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { tick(x); if (action != null) action.run(); }
        });
    }
    static void tick(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
    private T() {}
}
