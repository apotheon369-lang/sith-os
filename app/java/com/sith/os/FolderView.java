package com.sith.os;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** An opened iOS-style folder: dimmed backdrop, editable heading, 3-column scrolling plate, and app removal. */
final class FolderView extends FrameLayout implements Live {
    interface Changed {
        void changed(String name, List<String> keys);
    }

    private static final int COLS = 3;
    private static final int MAX_NAME_LEN = 32;

    private final Host host;
    private final Changed cb;
    private final List<String> keys;
    private String name;

    private final LinearLayout content;
    private final TextView titleView;
    private final EditText titleEdit;
    private final LinearLayout grid;
    private final TextView hintView;
    private final LinearLayout editPill;
    private final ImageView editIcon;
    private final TextView editLabel;

    private boolean editing;
    private boolean editingTitle;
    private boolean shown;
    private boolean active;
    private int pendingRemovals;

    FolderView(Context c, Host h, String name, List<String> keys, Changed cb) {
        super(c);
        this.host = h;
        this.cb = cb;
        this.keys = new ArrayList<>();
        if (keys != null) this.keys.addAll(keys);
        this.name = cleanName(name);

        setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setBackgroundColor(T.alpha(T.VOID, 0.78f));
        setClickable(true);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setPadding(T.dp(24), h.insetTop() + T.dp(24), T.dp(24), h.insetBottom() + T.dp(24));

        // Tap on dimmed backdrop closes the folder (and commits any active title edit).
        setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                commitTitle();
                host.dismiss();
            }
        });

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams contentLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        addView(content, contentLp);

        // Editable folder title using T.heading.
        FrameLayout header = new FrameLayout(c);
        header.setMinimumHeight(T.dp(48));
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = T.dp(16);
        content.addView(header, headerLp);

        titleView = T.heading(c, this.name, 22);
        titleView.setGravity(Gravity.CENTER);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));
        titleView.setContentDescription("Folder name " + this.name + ", tap to rename");
        T.tap(titleView, new Runnable() {
            @Override public void run() { beginTitleEdit(); }
        });
        header.addView(titleView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        titleEdit = new EditText(c);
        titleEdit.setTextSize(22);
        titleEdit.setTextColor(T.INK);
        titleEdit.setHintTextColor(T.DIM);
        titleEdit.setHint("Folder");
        titleEdit.setTypeface(T.title());
        titleEdit.setIncludeFontPadding(false);
        titleEdit.setGravity(Gravity.CENTER);
        titleEdit.setSingleLine(true);
        titleEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        titleEdit.setImeOptions(EditorInfo.IME_ACTION_DONE);
        titleEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_NAME_LEN)});
        titleEdit.setBackground(T.round(T.RAISED, 18, T.CRIMSON));
        titleEdit.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));
        titleEdit.setVisibility(GONE);
        titleEdit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_UP)) {
                    commitTitle();
                    return true;
                }
                return false;
            }
        });
        titleEdit.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus && editingTitle) commitTitle();
            }
        });
        header.addView(titleEdit, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Rounded 3D plate containing a 3-column scrollable grid.
        FrameLayout plate = new FrameLayout(c);
        plate.setBackground(T.plate(26));
        plate.setClipToOutline(true);
        plate.setElevation(T.dp(12));
        plate.setClickable(true); // Prevent taps inside the plate from dismissing the folder.
        plate.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                if (editingTitle) commitTitle();
            }
        });
        content.addView(plate, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        MaxHeightScrollView scroll = new MaxHeightScrollView(c, T.dp(344));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_ALWAYS);
        scroll.setClipToPadding(false);
        scroll.setPadding(T.dp(12), T.dp(16), T.dp(12), T.dp(16));
        plate.addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(grid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Subtle helper caption shown while in app-removal mode (alpha-only, no layout jump).
        hintView = T.text(c, "Tap an app to take it out", 12, T.DIM);
        hintView.setGravity(Gravity.CENTER);
        hintView.setAlpha(0f);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = T.dp(12);
        content.addView(hintView, hintLp);

        // One-handed pill button below the plate to enter/exit app removal mode.
        editPill = new LinearLayout(c);
        editPill.setOrientation(LinearLayout.HORIZONTAL);
        editPill.setGravity(Gravity.CENTER);
        editPill.setMinimumHeight(T.dp(48));
        editPill.setPadding(T.dp(20), T.dp(12), T.dp(20), T.dp(12));
        editPill.setBackground(T.plate(24));
        editPill.setElevation(T.dp(6));

        editIcon = new ImageView(c);
        editIcon.setImageDrawable(new Glyph("edit", T.INK));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        iconLp.rightMargin = T.dp(8);
        editPill.addView(editIcon, iconLp);

        editLabel = T.text(c, "Edit", 14, T.INK);
        editPill.addView(editLabel);

        T.tap(editPill, new Runnable() {
            @Override public void run() {
                if (editingTitle) commitTitle();
                setEditing(!editing);
            }
        });
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pillLp.topMargin = T.dp(8);
        content.addView(editPill, pillLp);

        rebuildGrid();
    }

    @Override public void onShow() {
        active = true;
        rebuildGrid();
        if (!shown) {
            shown = true;
            content.setScaleX(0.92f);
            content.setScaleY(0.92f);
            content.setAlpha(0f);
            content.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(240).setInterpolator(T.OUT).start();
        }
    }

    @Override public void onHide() {
        active = false;
        commitTitle();
        content.animate().cancel();
        hintView.animate().cancel();
    }

    @Override public void onApps() {
        rebuildGrid();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!shown) onShow();
    }

    @Override protected void onDetachedFromWindow() {
        onHide();
        super.onDetachedFromWindow();
    }

    private void beginTitleEdit() {
        if (editingTitle) return;
        editingTitle = true;
        titleEdit.setText(name);
        titleEdit.setSelection(name.length());
        titleView.setVisibility(GONE);
        titleEdit.setVisibility(VISIBLE);
        titleEdit.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(titleEdit, InputMethodManager.SHOW_IMPLICIT);
    }

    private void commitTitle() {
        if (!editingTitle) return;
        editingTitle = false;
        String next = cleanName(titleEdit.getText() == null ? "" : titleEdit.getText().toString());
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && titleEdit.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(titleEdit.getWindowToken(), 0);
        }
        titleEdit.clearFocus();
        titleEdit.setVisibility(GONE);
        titleView.setVisibility(VISIBLE);
        if (!next.equals(name)) {
            name = next;
            titleView.setText(name);
            titleView.setContentDescription("Folder name " + name + ", tap to rename");
            notifyChanged();
        }
    }

    private void setEditing(boolean on) {
        if (editing == on) return;
        editing = on;
        editPill.setBackground(on ? T.hot(24) : T.plate(24));
        editIcon.setImageDrawable(new Glyph(on ? "check" : "edit", T.INK));
        editLabel.setText(on ? "Done" : "Edit");
        hintView.animate().alpha(on ? 1f : 0f).setDuration(200).setInterpolator(T.OUT).start();
        rebuildGrid();
    }

    private void removeApp(final String key, final View cell) {
        if (!keys.remove(key)) return;
        notifyChanged();
        cell.setClickable(false);
        cell.setOnTouchListener(null);
        pendingRemovals++;
        cell.animate().scaleX(0.7f).scaleY(0.7f).alpha(0f)
                .setDuration(180).setInterpolator(T.OUT)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        pendingRemovals--;
                        if (!active || pendingRemovals > 0) return;
                        if (keys.isEmpty()) {
                            host.dismiss();
                        } else {
                            rebuildGrid();
                        }
                    }
                }).start();
    }

    private void notifyChanged() {
        if (cb != null) cb.changed(name, new ArrayList<>(keys));
    }

    private boolean showLabels() {
        try {
            return host.store().get(Store.LABELS, true);
        } catch (ClassCastException e) {
            return true;
        }
    }

    private void rebuildGrid() {
        Context c = getContext();
        grid.removeAllViews();

        List<App> visible = new ArrayList<>();
        List<String> visibleKeys = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i);
            App a = host.app(k);
            if (a != null) {
                visible.add(a);
                visibleKeys.add(k);
            }
        }

        if (visible.isEmpty()) {
            TextView empty = T.text(c, "No apps in this folder", 14, T.DIM);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(T.dp(16), T.dp(32), T.dp(16), T.dp(32));
            grid.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            return;
        }

        boolean labels = showLabels();
        int rows = (visible.size() + COLS - 1) / COLS;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (r > 0) rowLp.topMargin = T.dp(8);
            grid.addView(row, rowLp);

            for (int col = 0; col < COLS; col++) {
                int idx = r * COLS + col;
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (idx < visible.size()) {
                    row.addView(buildCell(c, visibleKeys.get(idx), visible.get(idx), labels), cellLp);
                } else {
                    row.addView(new View(c), cellLp);
                }
            }
        }
    }

    private View buildCell(Context c, final String key, final App app, boolean showLabel) {
        final LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(T.dp(4), T.dp(8), T.dp(4), T.dp(8));
        cell.setMinimumHeight(T.dp(48));

        FrameLayout iconWrap = new FrameLayout(c);
        int wrapSize = T.dp(64);
        cell.addView(iconWrap, new LinearLayout.LayoutParams(wrapSize, wrapSize));

        final ImageView icon = new ImageView(c);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageDrawable(app.icon);
        icon.setContentDescription(app.label);
        int iconSize = T.dp(56);
        iconWrap.addView(icon, new LayoutParams(iconSize, iconSize, Gravity.CENTER));

        if (editing) {
            ImageView badge = new ImageView(c);
            badge.setBackground(T.hot(12));
            badge.setImageDrawable(new Glyph("minus", T.INK));
            int pad = T.dp(5);
            badge.setPadding(pad, pad, pad, pad);
            badge.setElevation(T.dp(4));
            badge.setContentDescription("Remove " + app.label + " from folder");
            LayoutParams badgeLp = new LayoutParams(T.dp(24), T.dp(24), Gravity.TOP | Gravity.END);
            iconWrap.addView(badge, badgeLp);
        }

        if (showLabel) {
            TextView label = T.text(c, app.label, 12, T.INK);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            labelLp.topMargin = T.dp(6);
            cell.addView(label, labelLp);
        }

        T.tap(cell, new Runnable() {
            @Override public void run() {
                if (editingTitle) commitTitle();
                if (editing) {
                    removeApp(key, cell);
                } else {
                    host.launch(app, icon);
                }
            }
        });

        cell.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (editingTitle) commitTitle();
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                host.menu(app, icon);
                return true;
            }
        });

        return cell;
    }

    private static String cleanName(String raw) {
        if (raw == null) return "Folder";
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? "Folder" : trimmed;
    }

    /** ScrollView capped at a maximum height so long folders scroll while short ones wrap cleanly. */
    private static final class MaxHeightScrollView extends ScrollView {
        private final int maxHeight;

        MaxHeightScrollView(Context c, int maxHeight) {
            super(c);
            this.maxHeight = maxHeight;
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int mode = MeasureSpec.getMode(heightMeasureSpec);
            int size = MeasureSpec.getSize(heightMeasureSpec);
            int cap = (mode == MeasureSpec.UNSPECIFIED) ? maxHeight : Math.min(size, maxHeight);
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
        }
    }
}
