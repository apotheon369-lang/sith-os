package com.sith.os;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Ticks apps to put in a folder of the library. Nothing changes until Done. */
final class AppLibraryPicker extends FrameLayout {
    interface Done { void done(Set<String> ticked); }
    private final List<App> items;
    private final Set<String> ticked;

    AppLibraryPicker(Context c, Host host, String folder, List<App> items, Set<String> already, Done cb) {
        super(c);
        this.items = items; this.ticked = new HashSet<>(already);
        setBackgroundColor(T.alpha(T.VOID, 0.97f));
        setClickable(true);

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(T.dp(16), host.insetTop() + T.dp(16), T.dp(16), host.insetBottom() + T.dp(16));
        addView(panel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(c);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(T.dp(4), 0, 0, T.dp(12));
        panel.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout titles = new LinearLayout(c);
        titles.setOrientation(LinearLayout.VERTICAL);
        header.addView(titles, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView title = T.heading(c, "Add to " + folder, 22);
        title.setSingleLine(true); title.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(title);
        TextView hint = T.text(c, items.isEmpty() ? "Every app is already here" : "Tap the apps you want here", 12, T.DIM);
        hint.setPadding(0, T.dp(2), T.dp(8), 0);
        titles.addView(hint);

        TextView cancel = T.text(c, "Cancel", 14, T.DIM);
        cancel.setGravity(Gravity.CENTER); cancel.setPadding(T.dp(12), 0, T.dp(12), 0);
        T.tap(cancel, host::dismiss);
        header.addView(cancel, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48)));
        TextView done = T.text(c, "Done", 14, T.INK);
        done.setGravity(Gravity.CENTER); done.setPadding(T.dp(18), 0, T.dp(18), 0); done.setBackground(T.hot(24));
        // closes first, so saving can refresh the folder underneath; a second tap during the fade does nothing
        T.tap(done, () -> { if (!done.isEnabled()) return; done.setEnabled(false); cancel.setEnabled(false); host.dismiss(); cb.done(ticked); });
        header.addView(done, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48)));

        GridView grid = new GridView(c);
        grid.setBackground(T.plate(26));
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(T.dp(8)); grid.setVerticalSpacing(T.dp(16));
        grid.setPadding(T.dp(14), T.dp(18), T.dp(14), T.dp(18));
        grid.setClipToPadding(false); grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(new ColorDrawable(0));
        grid.setAdapter(new Cells());
        panel.addView(grid, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private static final class Cell { ImageView icon, badge; TextView label; App app; }

    private void mark(View cell, Cell h) {
        boolean on = ticked.contains(h.app.key());
        h.badge.setVisibility(on ? VISIBLE : GONE);
        h.label.setTextColor(on ? T.CRIMSON : T.INK);
        cell.setSelected(on);
        cell.setContentDescription(h.app.label + (on ? ", ticked" : ", not ticked"));
    }

    private final class Cells extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public App getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            Cell h;
            if (old == null) {
                Context c = getContext();
                LinearLayout cell = new LinearLayout(c);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(T.dp(2), T.dp(4), T.dp(2), T.dp(4));
                h = new Cell();
                FrameLayout wrap = new FrameLayout(c);
                cell.addView(wrap, new LinearLayout.LayoutParams(T.dp(64), T.dp(60)));
                h.icon = new ImageView(c);
                wrap.addView(h.icon, new LayoutParams(T.dp(56), T.dp(56), Gravity.CENTER));
                h.badge = new ImageView(c);
                h.badge.setBackground(T.hot(12));
                h.badge.setImageDrawable(new Glyph("check", T.INK));
                int p = T.dp(5); h.badge.setPadding(p, p, p, p);
                wrap.addView(h.badge, new LayoutParams(T.dp(24), T.dp(24), Gravity.TOP | Gravity.END));
                h.label = T.text(c, "", 12, T.INK);
                h.label.setGravity(Gravity.CENTER); h.label.setSingleLine(true); h.label.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                lp.topMargin = T.dp(6);
                cell.addView(h.label, lp);
                final Cell own = h;
                T.tap(cell, () -> { String k = own.app.key(); if (!ticked.remove(k)) ticked.add(k); mark(cell, own); });
                cell.setTag(h); old = cell;
            } else {
                h = (Cell) old.getTag();
                old.animate().cancel(); old.setScaleX(1f); old.setScaleY(1f); old.setAlpha(1f);
            }
            h.app = items.get(i);
            h.icon.setImageDrawable(h.app.icon);
            h.label.setText(h.app.label);
            mark(old, h);
            return old;
        }
    }
}
