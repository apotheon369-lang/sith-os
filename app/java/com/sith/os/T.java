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
    /** Set by init from the theme; CRIMSON is the accent whatever its color. Never copy one into a static. */
    static int VOID, CARD, RAISED, LINE, CRIMSON, EMBER, BLOOD, INK, DIM;
    static final int GREEN = 0xFF4FD08A;
    static Forge.Theme theme = Forge.THEMES[0];
    static { wear(theme); }
    private static void wear(Forge.Theme t) {
        theme = t; VOID = t.dark; CARD = t.card; RAISED = t.raised; LINE = t.line; CRIMSON = t.accent; EMBER = t.ember; BLOOD = t.blood; INK = t.ink; DIM = t.dim;
    }
    /** iOS-like ease out. */
    static final TimeInterpolator OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private static Typeface title, head, body, rune, mono;
    private static float density = 1;

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        Store s = new Store(c); wear(Forge.theme(s.get(Forge.THEME, "")));
        title = Forge.face(c, s.get(Forge.SLOTS[0], ""), font(c, "orbitron-700.ttf"));
        head = Forge.face(c, s.get(Forge.SLOTS[1], ""), font(c, "orbitron-700.ttf"));
        body = Forge.face(c, s.get(Forge.SLOTS[2], ""), font(c, "chakrapetch-400.ttf"));
        mono = Forge.face(c, s.get(Forge.SLOTS[3], ""), font(c, "mono.ttf")); rune = font(c, "ulkrim-runes.ttf");
    }
    static Typeface font(Context c, String f) {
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
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, theme.plate);
        g.setCornerRadius(dp(radiusDp)); g.setStroke(Math.max(1, dp(1)), LINE);
        return g;
    }
    /** The active, crimson plate. */
    static GradientDrawable hot(float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, theme.hot);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }
    static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(body); t.setIncludeFontPadding(false);
        return t;
    }
    static TextView heading(Context c, String s, float sp) {
        TextView t = text(c, s, sp, INK); t.setTypeface(sp >= 24 ? title : head); // page titles, then section headings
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
