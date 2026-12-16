package com.sith.os;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/** Page left of home: greeting and date, next calendar events, quick note, media, and Linux shortcuts. */
class TodayView extends ScrollView implements Live {
    private static final int REQ_CALENDAR = 4101;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "today-cal");
            t.setDaemon(true);
            return t;
        }
    });

    private final Host h;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout content;
    private final TextView dateView;
    private final TextView greetingView;
    private final LinearLayout eventsBox;
    private final EditText noteEdit;
    private final TextView noteStatus;
    private final MediaCard mediaCard;

    private boolean showing;
    private boolean receiverRegistered;
    private boolean askedCalendar;
    private boolean noteDirty;
    private boolean suppressNoteWatch;
    private int calGeneration;
    private int lastInsetTop = -1;
    private int lastInsetBottom = -1;

    private final Runnable saveNoteRunnable = new Runnable() {
        @Override public void run() {
            flushNote();
        }
    };

    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!showing) return;
            updateGreeting();
            loadCalendar();
        }
    };

    TodayView(Context c, Host h) {
        super(c);
        this.h = h;
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setClipToPadding(false);
        setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusable(true);
        content.setFocusableInTouchMode(true);
        applyInsets();
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // 1. Greeting and date header
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.VERTICAL);

        LinearLayout eyebrow = new LinearLayout(c);
        eyebrow.setOrientation(LinearLayout.HORIZONTAL);
        eyebrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView todayLabel = T.text(c, "Today", 12, T.CRIMSON);
        eyebrow.addView(todayLabel);
        TextView rune = T.text(c, "today", 12, T.alpha(T.CRIMSON, 0.45f));
        rune.setTypeface(T.rune());
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        runeLp.leftMargin = T.dp(8);
        eyebrow.addView(rune, runeLp);
        header.addView(eyebrow);

        greetingView = T.heading(c, "", 24);
        LinearLayout.LayoutParams greetLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        greetLp.topMargin = T.dp(4);
        header.addView(greetingView, greetLp);

        dateView = T.text(c, "", 14, T.DIM);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dateLp.topMargin = T.dp(4);
        header.addView(dateView, dateLp);

        content.addView(header, sectionLp(0));
        content.addView(new SithBar(c, h, ""), sectionLp(16));
        widgets = new Widgets(c, h); content.addView(widgets, sectionLp(16));

        // 2. Calendar card
        LinearLayout calCard = makeCard(c);
        ImageView calChevron = new ImageView(c);
        calChevron.setImageDrawable(new Glyph("chevron", T.DIM));
        calChevron.setLayoutParams(new LinearLayout.LayoutParams(T.dp(16), T.dp(16)));
        LinearLayout calHead = makeCardHeader(c, "calendar", "Up next", calChevron);
        calHead.setMinimumHeight(T.dp(48));
        T.tap(calHead, new Runnable() {
            @Override public void run() { openCalendarAt(System.currentTimeMillis()); }
        });
        calCard.addView(calHead);

        eventsBox = new LinearLayout(c);
        eventsBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams evBoxLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        evBoxLp.topMargin = T.dp(4);
        calCard.addView(eventsBox, evBoxLp);
        content.addView(calCard, sectionLp(16));

        // 3. Quick note card
        LinearLayout noteCard = makeCard(c);
        noteStatus = T.text(c, "", 12, T.DIM);
        noteCard.addView(makeCardHeader(c, "edit", "Quick note", noteStatus));

        noteEdit = new EditText(c);
        noteEdit.setTypeface(T.body());
        noteEdit.setTextSize(14);
        noteEdit.setTextColor(T.INK);
        noteEdit.setHintTextColor(T.DIM);
        noteEdit.setHint("Write a quick note...");
        noteEdit.setBackground(T.round(T.alpha(T.VOID, 0.55f), 18, T.LINE));
        noteEdit.setPadding(T.dp(14), T.dp(12), T.dp(14), T.dp(12));
        noteEdit.setGravity(Gravity.TOP | Gravity.START);
        noteEdit.setMinLines(3);
        noteEdit.setMaxLines(8);
        noteEdit.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        noteEdit.setIncludeFontPadding(false);
        noteEdit.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus && noteDirty) {
                    main.removeCallbacks(saveNoteRunnable);
                    flushNote();
                }
            }
        });
        noteEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressNoteWatch) return;
                noteDirty = true;
                noteStatus.setText("Saving...");
                main.removeCallbacks(saveNoteRunnable);
                main.postDelayed(saveNoteRunnable, 400);
            }
        });
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = T.dp(12);
        noteCard.addView(noteEdit, noteLp);
        content.addView(noteCard, sectionLp(16));

        // 4. MediaCard
        mediaCard = new MediaCard(c, h);
        content.addView(mediaCard, sectionLp(16));

        // 5. Linux card (kept low for one-handed reach)
        LinearLayout linuxCard = makeCard(c);
        linuxCard.addView(makeCardHeader(c, "terminal", "Linux", null));

        LinearLayout row1 = makeButtonRow(c);
        row1.addView(makeLinuxButton(c, "Claude", "claude"), buttonLp(true));
        row1.addView(makeLinuxButton(c, "agy", "agy"), buttonLp(false));
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r1Lp.topMargin = T.dp(12);
        linuxCard.addView(row1, r1Lp);

        LinearLayout row2 = makeButtonRow(c);
        row2.addView(makeLinuxButton(c, "Codex", "codex"), buttonLp(true));
        row2.addView(makeLinuxButton(c, "Sith Empire", "sith-empire"), buttonLp(false));
        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        r2Lp.topMargin = T.dp(8);
        linuxCard.addView(row2, r2Lp);

        content.addView(linuxCard, sectionLp(16));

        updateGreeting();
        syncNoteFromStore();
    }

    private final Widgets widgets;
    @Override public void onShow() {
        showing = true;
        applyInsets();
        updateGreeting();
        if (!noteEdit.hasFocus() && !noteDirty) syncNoteFromStore();
        loadCalendar();
        registerTimeReceiver();
        mediaCard.onShow(); widgets.show();
    }

    @Override public void onHide() {
        showing = false;
        calGeneration++;
        unregisterTimeReceiver();
        main.removeCallbacks(saveNoteRunnable);
        if (noteDirty) flushNote();
        if (noteEdit.hasFocus()) {
            noteEdit.clearFocus();
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
        mediaCard.onHide(); widgets.hide();
    }

    @Override public void onApps() {
        mediaCard.onApps();
    }

    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (showing && hasWindowFocus) {
            updateGreeting();
            loadCalendar();
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        unregisterTimeReceiver();
        main.removeCallbacks(saveNoteRunnable);
        if (noteDirty) flushNote();
    }

    private void applyInsets() {
        int top = h.insetTop();
        int bottom = h.insetBottom();
        if (top == lastInsetTop && bottom == lastInsetBottom) return;
        lastInsetTop = top;
        lastInsetBottom = bottom;
        content.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(24)); // the pager already stands clear of both bars
    }

    private void updateGreeting() {
        Calendar cal = Calendar.getInstance();
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        String greet;
        if (hour >= 5 && hour < 12) greet = "Good morning";
        else if (hour >= 12 && hour < 17) greet = "Good afternoon";
        else if (hour >= 17 && hour < 21) greet = "Good evening";
        else greet = "Good night";
        greetingView.setText(greet);
        SimpleDateFormat df = new SimpleDateFormat("EEEE, MMMM d", Locale.getDefault());
        dateView.setText(df.format(cal.getTime()));
    }

    private void syncNoteFromStore() {
        String saved = h.store().get(Store.NOTE, "");
        if (saved == null) saved = "";
        if (!saved.equals(noteEdit.getText().toString())) {
            suppressNoteWatch = true;
            noteEdit.setText(saved);
            noteEdit.setSelection(saved.length());
            suppressNoteWatch = false;
        }
        noteStatus.setText(saved.isEmpty() ? "" : "Saved");
    }

    private void flushNote() {
        noteDirty = false;
        String text = noteEdit.getText().toString();
        h.store().put(Store.NOTE, text);
        noteStatus.setText(text.isEmpty() ? "" : "Saved");
    }

    private boolean hasCalendarPermission() {
        return getContext().checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCalendarPermission() {
        Activity a = h.activity();
        if (a != null && (!askedCalendar || a.shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR))) {
            askedCalendar = true;
            try {
                a.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, REQ_CALENDAR);
                return;
            } catch (Exception ignored) {
                // Fall back to app settings below.
            }
        }
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getContext().getPackageName(), null));
        h.start(intent);
    }

    private void loadCalendar() {
        if (!hasCalendarPermission()) {
            calGeneration++;
            showCalendarPermissionState();
            return;
        }
        final int gen = ++calGeneration;
        final Context appCtx = getContext().getApplicationContext();
        if (eventsBox.getChildCount() == 0) {
            TextView loading = T.text(getContext(), "Checking calendar...", 14, T.DIM);
            eventsBox.addView(loading);
        }
        IO.execute(new Runnable() {
            @Override public void run() {
                final CalendarResult res = queryNextEvents(appCtx);
                main.post(new Runnable() {
                    @Override public void run() {
                        if (!showing || gen != calGeneration) return;
                        if (res.denied) {
                            showCalendarPermissionState();
                        } else {
                            showCalendarEvents(res.events);
                        }
                    }
                });
            }
        });
    }

    private void showCalendarPermissionState() {
        Context c = getContext();
        eventsBox.removeAllViews();
        TextView msg = T.text(c, "Calendar access is off. Allow access to see your next events.", 14, T.DIM);
        eventsBox.addView(msg);

        TextView allow = T.text(c, "Allow", 14, T.INK);
        allow.setGravity(Gravity.CENTER);
        allow.setBackground(T.hot(18));
        allow.setMinHeight(T.dp(48));
        allow.setMinWidth(T.dp(96));
        allow.setPadding(T.dp(20), T.dp(12), T.dp(20), T.dp(12));
        T.tap(allow, new Runnable() {
            @Override public void run() { requestCalendarPermission(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = T.dp(12);
        eventsBox.addView(allow, lp);
    }

    private void showCalendarEvents(List<CalEvent> events) {
        Context c = getContext();
        eventsBox.removeAllViews();
        if (events.isEmpty()) {
            TextView empty = T.text(c, "No upcoming events", 14, T.DIM);
            eventsBox.addView(empty);
            return;
        }
        long now = System.currentTimeMillis();
        boolean is24 = DateFormat.is24HourFormat(c);
        for (int i = 0; i < events.size(); i++) {
            final CalEvent ev = events.get(i);
            boolean active = !ev.allDay && ev.begin <= now && ev.end > now;

            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(T.dp(48));
            row.setPadding(T.dp(10), T.dp(8), T.dp(10), T.dp(8));
            row.setBackground(T.round(T.alpha(T.VOID, 0.45f), 18, active ? T.CRIMSON : T.LINE));

            View bar = new View(c);
            bar.setBackground(T.round(active || i == 0 ? T.CRIMSON : T.BLOOD, 4, 0));
            LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(T.dp(3), T.dp(32));
            barLp.rightMargin = T.dp(12);
            row.addView(bar, barLp);

            LinearLayout info = new LinearLayout(c);
            info.setOrientation(LinearLayout.VERTICAL);

            TextView title = T.text(c, ev.title, 14, T.INK);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(title);

            String sub = formatEventSub(ev, now, is24);
            TextView meta = T.text(c, sub, 12, active ? T.EMBER : T.DIM);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            metaLp.topMargin = T.dp(2);
            info.addView(meta, metaLp);

            row.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            T.tap(row, new Runnable() {
                @Override public void run() { openEvent(ev); }
            });

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) rowLp.topMargin = T.dp(8);
            eventsBox.addView(row, rowLp);
        }
    }

    private void openEvent(CalEvent ev) {
        if (ev.id > 0) {
            Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, ev.id);
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ev.begin);
            intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ev.end);
            h.start(intent);
        } else {
            openCalendarAt(ev.begin);
        }
    }

    private void openCalendarAt(long timeMs) {
        Uri.Builder ub = CalendarContract.CONTENT_URI.buildUpon();
        ub.appendPath("time");
        ContentUris.appendId(ub, timeMs);
        h.start(new Intent(Intent.ACTION_VIEW, ub.build()));
    }

    private static CalendarResult queryNextEvents(Context c) {
        List<CalEvent> list = new ArrayList<>();
        long now = System.currentTimeMillis();
        Calendar localNow = Calendar.getInstance();
        Calendar utcToday = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utcToday.clear();
        utcToday.set(localNow.get(Calendar.YEAR), localNow.get(Calendar.MONTH), localNow.get(Calendar.DAY_OF_MONTH));
        long localTodayUtcStart = utcToday.getTimeInMillis();

        Uri.Builder ub = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(ub, now - DAY_MS);
        ContentUris.appendId(ub, now + 14L * DAY_MS);

        String[] proj = new String[]{
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_LOCATION
        };

        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(
                    ub.build(),
                    proj,
                    CalendarContract.Instances.VISIBLE + " = 1",
                    null,
                    CalendarContract.Instances.BEGIN + " ASC, " + CalendarContract.Instances.END + " ASC");
            if (cur != null) {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    String title = cur.getString(1);
                    long begin = cur.getLong(2);
                    long end = cur.getLong(3);
                    boolean allDay = cur.getInt(4) != 0;
                    String loc = cur.getString(5);

                    long sortKey;
                    if (allDay) {
                        if (end <= localTodayUtcStart) continue;
                        sortKey = utcDayToLocalMidnight(Math.max(begin, localTodayUtcStart));
                    } else {
                        if (end <= now) continue;
                        sortKey = begin;
                    }
                    if (title == null || title.trim().isEmpty()) title = "Untitled event";
                    list.add(new CalEvent(id, title.trim(), begin, end, allDay, loc == null ? "" : loc.trim(), sortKey));
                }
            }
        } catch (SecurityException e) {
            return new CalendarResult(true, Collections.<CalEvent>emptyList());
        } catch (Exception e) {
            return new CalendarResult(false, Collections.<CalEvent>emptyList());
        } finally {
            if (cur != null) cur.close();
        }

        Collections.sort(list, new Comparator<CalEvent>() {
            @Override public int compare(CalEvent a, CalEvent b) {
                int cmp = Long.compare(a.sortKey, b.sortKey);
                if (cmp != 0) return cmp;
                return Long.compare(a.end, b.end);
            }
        });
        if (list.size() > 3) {
            list = new ArrayList<>(list.subList(0, 3));
        }
        return new CalendarResult(false, list);
    }

    private static long utcDayToLocalMidnight(long utcMs) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(utcMs);
        Calendar local = Calendar.getInstance();
        local.clear();
        local.set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH));
        return local.getTimeInMillis();
    }

    private static String formatEventSub(CalEvent ev, long now, boolean is24) {
        String timeStr;
        Calendar localToday = Calendar.getInstance();
        Calendar localTomorrow = Calendar.getInstance();
        localTomorrow.add(Calendar.DAY_OF_YEAR, 1);

        if (ev.allDay) {
            Calendar utcToday = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            utcToday.clear();
            utcToday.set(localToday.get(Calendar.YEAR), localToday.get(Calendar.MONTH), localToday.get(Calendar.DAY_OF_MONTH));
            long todayUtcStart = utcToday.getTimeInMillis();

            if (ev.begin <= todayUtcStart && ev.end > todayUtcStart) {
                timeStr = "Today · All day";
            } else {
                Calendar evUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
                evUtc.setTimeInMillis(ev.begin);
                if (sameYmd(evUtc, localTomorrow)) {
                    timeStr = "Tomorrow · All day";
                } else {
                    SimpleDateFormat df = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
                    df.setTimeZone(TimeZone.getTimeZone("UTC"));
                    timeStr = df.format(new Date(ev.begin)) + " · All day";
                }
            }
        } else {
            SimpleDateFormat tf = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm a", Locale.getDefault());
            if (ev.begin <= now && ev.end > now) {
                timeStr = "Now · until " + tf.format(new Date(ev.end));
            } else {
                Calendar evCal = Calendar.getInstance();
                evCal.setTimeInMillis(ev.begin);
                if (sameYmd(evCal, localToday)) {
                    timeStr = tf.format(new Date(ev.begin)) + " – " + tf.format(new Date(ev.end));
                } else if (sameYmd(evCal, localTomorrow)) {
                    timeStr = "Tomorrow · " + tf.format(new Date(ev.begin));
                } else {
                    SimpleDateFormat df = new SimpleDateFormat("EEE, MMM d", Locale.getDefault());
                    timeStr = df.format(new Date(ev.begin)) + " · " + tf.format(new Date(ev.begin));
                }
            }
        }

        if (!ev.location.isEmpty()) {
            return timeStr + " · " + ev.location;
        }
        return timeStr;
    }

    private static boolean sameYmd(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
                && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
    }

    private void registerTimeReceiver() {
        if (receiverRegistered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_DATE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                getContext().registerReceiver(timeReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                getContext().registerReceiver(timeReceiver, f);
            }
            receiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterTimeReceiver() {
        if (!receiverRegistered) return;
        receiverRegistered = false;
        try {
            getContext().unregisterReceiver(timeReceiver);
        } catch (Exception ignored) {
        }
    }

    private LinearLayout makeCard(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(16), T.dp(16), T.dp(16), T.dp(16));
        return card;
    }

    private LinearLayout makeCardHeader(Context c, String glyphId, String title, View trailing) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph(glyphId, T.CRIMSON));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        iconLp.rightMargin = T.dp(8);
        row.addView(icon, iconLp);

        TextView label = T.text(c, title, 14, T.INK);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (trailing != null) {
            row.addView(trailing);
        }
        return row;
    }

    private LinearLayout makeButtonRow(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        return row;
    }

    private LinearLayout makeLinuxButton(Context c, final String title, final String command) {
        LinearLayout btn = new LinearLayout(c);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setMinimumHeight(T.dp(56));
        btn.setPadding(T.dp(12), T.dp(10), T.dp(12), T.dp(10));
        btn.setBackground(T.plate(18));

        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph("terminal", T.CRIMSON));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        iconLp.rightMargin = T.dp(10);
        btn.addView(icon, iconLp);

        LinearLayout labels = new LinearLayout(c);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView t = T.text(c, title, 14, T.INK);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(t);

        TextView sub = T.text(c, command, 12, T.DIM);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = T.dp(2);
        labels.addView(sub, subLp);

        btn.addView(labels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        T.tap(btn, new Runnable() {
            @Override public void run() { h.terminal(title, command); }
        });
        return btn;
    }

    private static LinearLayout.LayoutParams sectionLp(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = T.dp(topDp);
        return lp;
    }

    private static LinearLayout.LayoutParams buttonLp(boolean left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (left) lp.rightMargin = T.dp(4);
        else lp.leftMargin = T.dp(4);
        return lp;
    }

    private static final class CalEvent {
        final long id;
        final String title;
        final long begin;
        final long end;
        final boolean allDay;
        final String location;
        final long sortKey;

        CalEvent(long id, String title, long begin, long end, boolean allDay, String location, long sortKey) {
            this.id = id;
            this.title = title;
            this.begin = begin;
            this.end = end;
            this.allDay = allDay;
            this.location = location;
            this.sortKey = sortKey;
        }
    }

    private static final class CalendarResult {
        final boolean denied;
        final List<CalEvent> events;

        CalendarResult(boolean denied, List<CalEvent> events) {
            this.denied = denied;
            this.events = events;
        }
    }
}
