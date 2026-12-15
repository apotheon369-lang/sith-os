package com.sith.os;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The row of buttons that takes you from one Sith menu to another. */
final class SithBar extends LinearLayout {
    private static final String[][] PLACES = {{"home", "Home", "grid"}, {"library", "Apps", "folder"}, {"search", "Search", "search"}, {"notices", "Alerts", "bell"}, {"controls", "Control", "bolt"}, {"synthia", "Synthia", "play"}};

    /** here: the menu the bar stands in, shown lit; "" for none. */
    SithBar(Context c, final Host h, String here) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL); setBackground(T.plate(26)); setPadding(T.dp(4), T.dp(4), T.dp(4), T.dp(4));
        for (final String[] p : PLACES) {
            boolean on = p[0].equals(here);
            LinearLayout b = new LinearLayout(c); b.setOrientation(VERTICAL); b.setGravity(Gravity.CENTER); b.setContentDescription(p[1]); b.setSelected(on);
            if (on) b.setBackground(T.hot(22));
            ImageView i = new ImageView(c); i.setImageDrawable(new Glyph(p[2], on ? T.INK : T.EMBER)); b.addView(i, new LayoutParams(T.dp(22), T.dp(22)));
            TextView t = T.text(c, p[1], 11, on ? T.INK : T.DIM); t.setMaxLines(1); LayoutParams tl = new LayoutParams(-2, -2); tl.topMargin = T.dp(4); b.addView(t, tl);
            T.tap(b, () -> { if (!on && h.activity() instanceof MainActivity) ((MainActivity) h.activity()).go(p[0]); });
            addView(b, new LayoutParams(0, T.dp(54), 1));
        }
    }
}
