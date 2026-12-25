package com.sith.os;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Sith Empire on the page left of home: Claude, agy and Codex behind one door. */
final class EmpireCard extends LinearLayout {
    /** Opens the throne, with a command or without; says what to do where the Empire isn't set up. */
    static String open(String command) {
        String c = command.isEmpty() ? "" : " open " + command;
        return "if type sith-empire >/dev/null 2>&1; then sith-empire" + c + "; else echo 'Sith Empire is not set up in Sith Linux yet.'; fi";
    }

    private final Blades blades;

    EmpireCard(Context c, final Host h) {
        super(c);
        setOrientation(VERTICAL); setBackground(T.plate(26)); setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(10));
        blades = new Blades(c); blades.setContentDescription("Sith Empire: command Claude, agy and Codex together");
        T.tap(blades, new Runnable() { @Override public void run() { h.terminal("Sith Empire", open("")); } });
        addView(blades, new LayoutParams(LayoutParams.MATCH_PARENT, T.dp(148)));
        LinearLayout row = new LinearLayout(c);
        row.addView(key(c, h, "grid", "Map", open("malgus")), new LayoutParams(0, T.dp(60), 1));
        row.addView(key(c, h, "edit", "Skills", open("nihilus super")), new LayoutParams(0, T.dp(60), 1));
        row.addView(key(c, h, "gear", "Models", open("malak")), new LayoutParams(0, T.dp(60), 1));
        row.addView(key(c, h, "check", "Sign in", open("krayt")), new LayoutParams(0, T.dp(60), 1));
        row.addView(key(c, h, "terminal", "Shell", ""), new LayoutParams(0, T.dp(60), 1));
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); lp.topMargin = T.dp(6);
        addView(row, lp);
    }

    private static View key(Context c, final Host h, String glyph, final String name, final String command) {
        LinearLayout k = new LinearLayout(c); k.setOrientation(VERTICAL); k.setGravity(Gravity.CENTER); k.setContentDescription(name);
        ImageView i = new ImageView(c); i.setImageDrawable(new Glyph(glyph, T.CRIMSON)); k.addView(i, new LayoutParams(T.dp(20), T.dp(20)));
        TextView t = T.text(c, name, 11, T.DIM); t.setSingleLine(true);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT); lp.topMargin = T.dp(6); k.addView(t, lp);
        T.tap(k, new Runnable() { @Override public void run() { h.terminal(command.isEmpty() ? "Shell" : "Sith Empire", command); } });
        return k;
    }

    void show() { blades.ignite(); }
    void hide() { blades.rest(); }

    /** The title over three blades that come out when the page opens, then hold still and cost nothing. */
    static final class Blades extends View {
        private static final String[] LORDS = {"Vader", "Maul", "Dooku"};
        private final int[] glow = {T.CRIMSON, 0xFFFFA62B, 0xFF9A8CFF};
        private final Paint back = new Paint(1), name = new Paint(1), sub = new Paint(1), metal = new Paint(1), blade = new Paint(1);
        private float out = 1;
        private ValueAnimator run;

        Blades(Context c) {
            super(c);
            name.setTypeface(T.title()); name.setTextSize(T.dp(23)); name.setColor(T.INK);
            sub.setTypeface(T.body()); sub.setTextSize(T.dp(12)); sub.setColor(T.DIM);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            back.setShader(new LinearGradient(0, 0, w, h, T.alpha(T.CRIMSON, .30f), T.alpha(T.VOID, .10f), Shader.TileMode.CLAMP));
            name.setShader(new LinearGradient(0, 0, w * .8f, 0, T.INK, T.CRIMSON, Shader.TileMode.CLAMP));
        }

        void ignite() {
            rest(); if (!ValueAnimator.areAnimatorsEnabled()) return;
            out = 0; run = ValueAnimator.ofFloat(0, 1); run.setDuration(900); run.setInterpolator(new LinearInterpolator());
            run.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) { out = (Float) a.getAnimatedValue(); invalidate(); }
            });
            run.start();
        }
        void rest() { if (run != null) { run.cancel(); run = null; } out = 1; invalidate(); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); rest(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight(), p = T.dp(14); float r = T.dp(18);
            c.drawRoundRect(0, 0, w, h, r, r, back);
            c.drawText("SITH EMPIRE", p, T.dp(34), name);
            c.drawText("Three lords, one command", p, T.dp(54), sub);
            for (int i = 0; i < 3; i++) saber(c, i, p, T.dp(80 + 24 * i), w - p);
        }

        private void saber(Canvas c, int i, float x, float y, float end) {
            float t = Math.max(0, Math.min(1, out * 1.7f - i * .35f)), u = T.dp(1); t = 1 - (1 - t) * (1 - t);
            sub.setColor(glow[i]); c.drawText(LORDS[i], x, y + 4 * u, sub); sub.setColor(T.DIM);
            float a = x + 50 * u, b = a + 34 * u;
            if (i == 1) { a = (x + 50 * u + end) / 2 - 20 * u; b = a + 40 * u; } // Maul's staff: a blade on each side
            metal.setColor(0xFF8D8A90); c.drawRoundRect(a, y - 3.5f * u, b, y + 3.5f * u, 2 * u, 2 * u, metal);
            metal.setColor(0xFF2A2730); for (int k = 0; k < 4; k++) c.drawRect(a + (7 + 5 * k) * u, y - 3.5f * u, a + (9 + 5 * k) * u, y + 3.5f * u, metal);
            if (t <= 0) return;
            beam(c, b, b + (end - b) * t, y, glow[i], u);
            if (i == 1) beam(c, a - (a - x - 50 * u) * t, a, y, glow[i], u);
        }

        private void beam(Canvas c, float a, float b, float y, int color, float u) {
            for (int k = 3; k > 0; k--) { blade.setColor(T.alpha(color, .13f * (4 - k))); c.drawRoundRect(a, y - (1.5f + k * 1.6f) * u, b, y + (1.5f + k * 1.6f) * u, 6 * u, 6 * u, blade); }
            blade.setColor(color); c.drawRoundRect(a, y - 2.2f * u, b, y + 2.2f * u, 2 * u, 2 * u, blade);
            blade.setColor(Color.WHITE); c.drawRoundRect(a, y - u, b - u, y + u, u, u, blade);
        }
    }
}
