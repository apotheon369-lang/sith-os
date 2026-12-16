package com.sith.os;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A small card of choices over home: for a widget, or for an empty spot. */
final class WidgetMenu extends FrameLayout {
    private final Host h; private final LinearLayout card;
    WidgetMenu(Context c, Host h, String title) {
        super(c); this.h = h; setBackgroundColor(T.alpha(T.VOID, .72f)); setOnClickListener(v -> h.dismiss());
        card = new LinearLayout(c); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(T.plate(26)); card.setPadding(T.dp(8), T.dp(8), T.dp(8), T.dp(8)); card.setClickable(true);
        TextView t = T.text(c, title, 12, T.DIM); t.setPadding(T.dp(12), T.dp(10), T.dp(12), T.dp(8)); card.addView(t);
        LayoutParams p = new LayoutParams(T.dp(264), -2, Gravity.CENTER); addView(card, p);
    }
    WidgetMenu row(String text, String icon, boolean on, Runnable action) {
        Context c = getContext(); LinearLayout r = new LinearLayout(c); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(T.dp(12), 0, T.dp(12), 0);
        TextView t = T.text(c, text, 15, T.INK); r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        View i = new ImageView(c); ((ImageView) i).setImageDrawable(new Glyph(on ? "check" : icon, on ? T.CRIMSON : T.INK)); r.addView(i, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));
        r.setContentDescription(on ? text + ", chosen" : text);
        T.tap(r, () -> { h.dismiss(); action.run(); }); card.addView(r, new LinearLayout.LayoutParams(-1, T.dp(48))); return this;
    }
}
