package com.sith.os;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;
import java.util.Locale;

/** Now playing card: cover, title, artist, seek line, and transport controls via MediaSessionManager. */
final class MediaCard extends FrameLayout implements Live {
    private static final String SITH_MUSIC_PKG = "com.sith.music";

    private final Host host;
    private final MediaSessionManager manager;
    private final ComponentName listenerComponent;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final LinearLayout mediaBox;
    private final LinearLayout emptyBox;

    private final ImageView coverView;
    private final TextView titleView;
    private final TextView artistView;
    private final SeekLine seekLine;
    private final LinearLayout timeRow;
    private final TextView posView;
    private final TextView durView;
    private final FrameLayout playBtn;
    private final ImageView playIcon;
    private final Drawable playGlyph;
    private final Drawable pauseGlyph;
    private final Drawable coverFallbackGlyph;
    private final Drawable coverBg;

    private final TextView emptySub;
    private final TextView accessBtn;
    private final FrameLayout openMusicBtn;

    private MediaController active;
    private boolean shown, square;
    private boolean sessionsRegistered;
    private boolean noAccess;
    private long durationMs;
    private boolean playing;
    private boolean ticking;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!shown || !ticking) return;
            updateProgress();
            handler.postDelayed(this, 1000L);
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                @Override public void onActiveSessionsChanged(List<MediaController> controllers) {
                    if (!shown) return;
                    noAccess = false;
                    bindBest(controllers);
                }
            };

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            if (!shown) return;
            if (state == null || state.getState() != PlaybackState.STATE_PLAYING) {
                refreshSessions();
            } else {
                renderActive();
            }
        }

        @Override public void onMetadataChanged(MediaMetadata metadata) {
            if (!shown) return;
            renderActive();
        }

        @Override public void onSessionDestroyed() {
            if (!shown) return;
            detachController();
            refreshSessions();
        }
    };

    MediaCard(Context c, Host h) {
        super(c);
        this.host = h;
        this.manager = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        this.listenerComponent = new ComponentName(c, NoticeService.class);

        setBackground(T.plate(26));
        int pad = T.dp(16);
        setPadding(pad, pad, pad, pad);

        playGlyph = new Glyph("play", T.INK);
        pauseGlyph = new Glyph("pause", T.INK);
        coverFallbackGlyph = new Glyph("play", T.CRIMSON);
        coverBg = T.round(T.RAISED, 14, T.LINE);

        // --- Active media layout ---
        mediaBox = new LinearLayout(c);
        mediaBox.setOrientation(LinearLayout.VERTICAL);
        mediaBox.setVisibility(GONE);
        mediaBox.setOnClickListener(v -> openPlayer());

        LinearLayout topRow = new LinearLayout(c);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        T.tap(topRow, this::openPlayer);

        coverView = new ImageView(c);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setBackground(coverBg);
        coverView.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), T.dp(14));
            }
        });
        coverView.setClipToOutline(true);
        coverView.setContentDescription("Album cover");
        int coverSize = T.dp(56);
        LinearLayout.LayoutParams coverLp = new LinearLayout.LayoutParams(coverSize, coverSize);
        coverLp.rightMargin = T.dp(14);
        topRow.addView(coverView, coverLp);

        LinearLayout metaCol = new LinearLayout(c);
        metaCol.setOrientation(LinearLayout.VERTICAL);
        titleView = T.text(c, "", 15, T.INK);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        metaCol.addView(titleView, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        artistView = T.text(c, "", 12, T.DIM);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams artistLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        artistLp.topMargin = T.dp(4);
        metaCol.addView(artistView, artistLp);

        topRow.addView(metaCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mediaBox.addView(topRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        seekLine = new SeekLine(c, new SeekLine.Listener() {
            @Override public void onPreview(long ms) {
                posView.setText(formatTime(ms));
            }

            @Override public void onSeek(long ms) {
                if (active != null) {
                    try {
                        active.getTransportControls().seekTo(ms);
                    } catch (RuntimeException ignored) {
                    }
                }
                posView.setText(formatTime(ms));
            }

            @Override public void onCancel() {
                updateProgress();
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(32));
        seekLp.topMargin = T.dp(6);
        mediaBox.addView(seekLine, seekLp);

        timeRow = new LinearLayout(c);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        posView = T.text(c, "0:00", 11, T.DIM);
        posView.setTypeface(T.mono());
        posView.setGravity(Gravity.START);
        durView = T.text(c, "0:00", 11, T.DIM);
        durView.setTypeface(T.mono());
        durView.setGravity(Gravity.END);
        timeRow.addView(posView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        timeRow.addView(durView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        mediaBox.addView(timeRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ctrlLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ctrlLp.topMargin = T.dp(10);

        FrameLayout prevBtn = iconButton(c, new Glyph("previous", T.INK), T.round(T.RAISED, 18, T.LINE), "Previous track", () -> {
            if (active != null) {
                try { active.getTransportControls().skipToPrevious(); } catch (RuntimeException ignored) {}
            }
        });
        controls.addView(prevBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        playBtn = new FrameLayout(c);
        playBtn.setBackground(T.hot(18));
        playBtn.setContentDescription("Play");
        playIcon = new ImageView(c);
        playIcon.setImageDrawable(playGlyph);
        playIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams playIconLp = new FrameLayout.LayoutParams(T.dp(22), T.dp(22), Gravity.CENTER);
        playBtn.addView(playIcon, playIconLp);
        T.tap(playBtn, this::togglePlayPause);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(T.dp(60), T.dp(48));
        playLp.leftMargin = T.dp(16);
        playLp.rightMargin = T.dp(16);
        controls.addView(playBtn, playLp);

        FrameLayout nextBtn = iconButton(c, new Glyph("next", T.INK), T.round(T.RAISED, 18, T.LINE), "Next track", () -> {
            if (active != null) {
                try { active.getTransportControls().skipToNext(); } catch (RuntimeException ignored) {}
            }
        });
        controls.addView(nextBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        mediaBox.addView(controls, ctrlLp);
        addView(mediaBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // --- Calm empty / no-access layout ---
        emptyBox = new LinearLayout(c);
        emptyBox.setOrientation(LinearLayout.HORIZONTAL);
        emptyBox.setGravity(Gravity.CENTER_VERTICAL);
        T.tap(emptyBox, this::openSithMusic);

        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(T.round(T.RAISED, 16, T.LINE));
        ImageView badgeIcon = new ImageView(c);
        badgeIcon.setImageDrawable(new Glyph("play", T.CRIMSON));
        badgeIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        badge.addView(badgeIcon, new FrameLayout.LayoutParams(T.dp(22), T.dp(22), Gravity.CENTER));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        badgeLp.rightMargin = T.dp(14);
        emptyBox.addView(badge, badgeLp);

        LinearLayout emptyTextCol = new LinearLayout(c);
        emptyTextCol.setOrientation(LinearLayout.VERTICAL);
        TextView emptyTitle = T.text(c, "Sith Music", 15, T.INK);
        emptyTitle.setSingleLine(true);
        emptyTitle.setEllipsize(TextUtils.TruncateAt.END);
        emptyTextCol.addView(emptyTitle, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        emptySub = T.text(c, "Nothing playing", 12, T.DIM);
        emptySub.setSingleLine(true);
        emptySub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        subLp.topMargin = T.dp(4);
        emptyTextCol.addView(emptySub, subLp);
        emptyBox.addView(emptyTextCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        accessBtn = T.text(c, "Allow", 12, T.INK);
        accessBtn.setGravity(Gravity.CENTER);
        accessBtn.setBackground(T.round(T.RAISED, 24, T.CRIMSON));
        accessBtn.setPadding(T.dp(16), 0, T.dp(16), 0);
        accessBtn.setMinHeight(T.dp(48));
        accessBtn.setMinimumWidth(T.dp(48));
        accessBtn.setVisibility(GONE);
        T.tap(accessBtn, this::openNoticeSettings);
        LinearLayout.LayoutParams accessLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48));
        accessLp.leftMargin = T.dp(8);
        emptyBox.addView(accessBtn, accessLp);

        openMusicBtn = iconButton(c, new Glyph("play", T.INK), T.hot(18), "Open Sith Music", this::openSithMusic);
        LinearLayout.LayoutParams openLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
        openLp.leftMargin = T.dp(8);
        emptyBox.addView(openMusicBtn, openLp);

        addView(emptyBox, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    /** The square form for the control center: fits a box about 140 dp wide and 130 dp high inside. */
    void square() {
        square = true;
        LinearLayout top = (LinearLayout) coverView.getParent();
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) coverView.getLayoutParams();
        p.width = p.height = T.dp(40); p.rightMargin = T.dp(10);
        top.setMinimumHeight(T.dp(40));
        ((LinearLayout.LayoutParams) artistView.getLayoutParams()).topMargin = T.dp(2);
        p = (LinearLayout.LayoutParams) seekLine.getLayoutParams(); p.height = T.dp(28); p.topMargin = T.dp(4);
        timeRow.setVisibility(GONE);
        LinearLayout controls = (LinearLayout) playBtn.getParent();
        ((LinearLayout.LayoutParams) controls.getLayoutParams()).topMargin = T.dp(6);
        for (int n = 0; n < controls.getChildCount(); n++) {
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, T.dp(48), 1);
            if (n > 0) q.leftMargin = T.dp(4);
            controls.getChildAt(n).setLayoutParams(q);
        }
        // Nothing playing: the name on top, one wide button at the bottom.
        emptyBox.setOrientation(LinearLayout.VERTICAL); emptyBox.setGravity(Gravity.START);
        emptyBox.getLayoutParams().height = LayoutParams.MATCH_PARENT;
        emptyBox.getChildAt(0).setVisibility(GONE);
        emptyBox.getChildAt(1).setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        emptySub.setSingleLine(false); emptySub.setMaxLines(2);
        accessBtn.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48)));
        openMusicBtn.setLayoutParams(new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48)));
    }

    private FrameLayout iconButton(Context c, Drawable glyph, Drawable bg, String desc, Runnable action) {
        FrameLayout btn = new FrameLayout(c);
        btn.setBackground(bg);
        btn.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(glyph);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btn.addView(iv, new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
        T.tap(btn, action);
        return btn;
    }

    @Override public void onShow() {
        if (shown) return;
        shown = true;
        registerSessions();
        refreshSessions();
    }

    @Override public void onHide() {
        if (!shown) return;
        shown = false;
        stopTick();
        detachController();
        unregisterSessions();
    }

    @Override public void onApps() {
        if (shown && active != null) {
            renderActive();
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        onHide();
    }

    private void registerSessions() {
        if (manager == null || sessionsRegistered) return;
        try {
            manager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler);
            sessionsRegistered = true;
            noAccess = false;
        } catch (SecurityException e) {
            noAccess = true;
            sessionsRegistered = false;
        } catch (RuntimeException e) {
            sessionsRegistered = false;
        }
    }

    private void unregisterSessions() {
        if (manager == null || !sessionsRegistered) return;
        try {
            manager.removeOnActiveSessionsChangedListener(sessionsListener);
        } catch (RuntimeException ignored) {
        }
        sessionsRegistered = false;
    }

    private void refreshSessions() {
        if (manager == null) {
            noAccess = false;
            bindBest(null);
            return;
        }
        try {
            List<MediaController> list = manager.getActiveSessions(listenerComponent);
            noAccess = false;
            if (!sessionsRegistered && shown) registerSessions();
            bindBest(list);
        } catch (SecurityException e) {
            noAccess = true;
            detachController();
            renderEmpty();
        } catch (RuntimeException e) {
            detachController();
            renderEmpty();
        }
    }

    private void bindBest(List<MediaController> controllers) {
        MediaController best = pickBest(controllers);
        if (best == null) {
            detachController();
            renderEmpty();
            return;
        }
        if (active == null || !sameSession(active, best)) {
            detachController();
            active = best;
            try {
                active.registerCallback(controllerCallback, handler);
            } catch (RuntimeException ignored) {
            }
        }
        renderActive();
    }

    private MediaController pickBest(List<MediaController> controllers) {
        if (controllers == null || controllers.isEmpty()) return null;
        MediaController buffering = null;
        MediaController paused = null;
        MediaController withMeta = null;
        for (MediaController mc : controllers) {
            if (mc == null) continue;
            PlaybackState ps = mc.getPlaybackState();
            int st = ps != null ? ps.getState() : PlaybackState.STATE_NONE;
            if (st == PlaybackState.STATE_PLAYING) return mc;
            if (st == PlaybackState.STATE_BUFFERING && buffering == null) buffering = mc;
            if (st == PlaybackState.STATE_PAUSED && paused == null) paused = mc;
            if (mc.getMetadata() != null && withMeta == null) withMeta = mc;
        }
        if (buffering != null) return buffering;
        if (paused != null) return paused;
        if (withMeta != null) return withMeta;
        return controllers.get(0);
    }

    private static boolean sameSession(MediaController a, MediaController b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        return a.getSessionToken() != null && a.getSessionToken().equals(b.getSessionToken());
    }

    private void detachController() {
        stopTick();
        playing = false;
        ticking = false;
        if (active != null) {
            try {
                active.unregisterCallback(controllerCallback);
            } catch (RuntimeException ignored) {
            }
            active = null;
        }
    }

    private void renderActive() {
        if (active == null) {
            renderEmpty();
            return;
        }
        emptyBox.setVisibility(GONE);
        mediaBox.setVisibility(VISIBLE);

        MediaMetadata meta = active.getMetadata();
        PlaybackState state = active.getPlaybackState();

        String title = null;
        String artist = null;
        Bitmap art = null;
        durationMs = 0L;

        if (meta != null) {
            title = firstNonEmpty(
                    meta.getString(MediaMetadata.METADATA_KEY_TITLE),
                    meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            artist = firstNonEmpty(
                    meta.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                    meta.getString(MediaMetadata.METADATA_KEY_ALBUM));
            art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
            if (durationMs < 0) durationMs = 0L;
        }

        App playerApp = findAppByPkg(active.getPackageName());
        if (TextUtils.isEmpty(title)) {
            title = playerApp != null ? playerApp.label : "Now playing";
        }
        if (TextUtils.isEmpty(artist) && playerApp != null && !playerApp.label.equals(title)) {
            artist = playerApp.label;
        }

        titleView.setText(title);
        artistView.setText(artist != null ? artist : "");
        artistView.setVisibility(TextUtils.isEmpty(artist) ? GONE : VISIBLE);

        if (art != null) {
            coverView.setPadding(0, 0, 0, 0);
            coverView.setBackground(coverBg);
            coverView.setClipToOutline(true);
            coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            coverView.setImageBitmap(art);
        } else if (playerApp != null && playerApp.icon != null) {
            coverView.setPadding(0, 0, 0, 0);
            coverView.setBackground(null);
            coverView.setClipToOutline(false);
            coverView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            coverView.setImageDrawable(playerApp.icon);
        } else {
            int p = T.dp(15);
            coverView.setPadding(p, p, p, p);
            coverView.setBackground(coverBg);
            coverView.setClipToOutline(false);
            coverView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            coverView.setImageDrawable(coverFallbackGlyph);
        }

        int st = state != null ? state.getState() : PlaybackState.STATE_NONE;
        playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING;
        ticking = st == PlaybackState.STATE_PLAYING && durationMs > 0;
        playIcon.setImageDrawable(playing ? pauseGlyph : playGlyph);
        playBtn.setContentDescription(playing ? "Pause" : "Play");

        boolean seekable = durationMs > 0 && state != null && (state.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
        seekLine.configure(durationMs, seekable);
        if (durationMs > 0) {
            timeRow.setVisibility(square ? GONE : VISIBLE);
            durView.setText(formatTime(durationMs));
        } else {
            timeRow.setVisibility(GONE);
        }

        updateProgress();
        if (shown && ticking) {
            startTick();
        } else {
            stopTick();
        }
    }

    private void renderEmpty() {
        stopTick();
        playing = false;
        ticking = false;
        mediaBox.setVisibility(GONE);
        emptyBox.setVisibility(VISIBLE);
        if (noAccess) {
            emptySub.setText("Allow media access or open Sith Music");
            accessBtn.setVisibility(VISIBLE);
            openMusicBtn.setVisibility(GONE);
        } else {
            emptySub.setText("Nothing playing");
            accessBtn.setVisibility(GONE);
            openMusicBtn.setVisibility(VISIBLE);
        }
    }

    private void updateProgress() {
        if (active == null || seekLine.isDragging()) return;
        PlaybackState state = active.getPlaybackState();
        long pos = 0L;
        if (state != null) {
            pos = state.getPosition();
            if (state.getState() == PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime() > 0) {
                long elapsed = SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime();
                float speed = state.getPlaybackSpeed();
                if (speed <= 0f) speed = 1f;
                pos += (long) (elapsed * speed);
            }
        }
        if (pos < 0) pos = 0L;
        if (durationMs > 0 && pos > durationMs) pos = durationMs;
        seekLine.setPosition(pos);
        if (durationMs > 0) {
            posView.setText(formatTime(pos));
        }
    }

    private void startTick() {
        handler.removeCallbacks(tick);
        if (shown && ticking) {
            handler.postDelayed(tick, 1000L);
        }
    }

    private void stopTick() {
        handler.removeCallbacks(tick);
    }

    private void togglePlayPause() {
        if (active == null) return;
        try {
            MediaController.TransportControls tc = active.getTransportControls();
            if (playing) tc.pause();
            else tc.play();
        } catch (RuntimeException ignored) {
        }
    }

    private void openPlayer() {
        if (active == null) {
            openSithMusic();
            return;
        }
        PendingIntent pi = active.getSessionActivity();
        if (pi != null) {
            try {
                pi.send();
                return;
            } catch (PendingIntent.CanceledException | RuntimeException ignored) {
            }
        }
        String pkg = active.getPackageName();
        if (!TextUtils.isEmpty(pkg)) {
            App app = findAppByPkg(pkg);
            if (app != null) {
                host.launch(app, this);
                return;
            }
            Intent launch = getContext().getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                host.start(launch);
                return;
            }
        }
        openSithMusic();
    }

    private void openSithMusic() {
        App app = findAppByPkg(SITH_MUSIC_PKG);
        if (app != null) {
            host.launch(app, this);
            return;
        }
        Intent launch = getContext().getPackageManager().getLaunchIntentForPackage(SITH_MUSIC_PKG);
        if (launch != null) {
            host.start(launch);
        } else {
            host.toast("Sith Music is not installed");
        }
    }

    private void openNoticeSettings() {
        host.start(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    private App findAppByPkg(String pkg) {
        if (TextUtils.isEmpty(pkg)) return null;
        List<App> apps = host.apps();
        for (int i = 0, n = apps.size(); i < n; i++) {
            App a = apps.get(i);
            if (pkg.equals(a.pkg)) return a;
        }
        return null;
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    private static String formatTime(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        long hours = sec / 3600L;
        long mins = (sec % 3600L) / 60L;
        long rem = sec % 60L;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, mins, rem);
        }
        return String.format(Locale.US, "%d:%02d", mins, rem);
    }

    /** Minimal crimson progress and seek bar with zero allocations in onDraw. */
    private static final class SeekLine extends View {
        interface Listener {
            void onPreview(long ms);
            void onSeek(long ms);
            void onCancel();
        }

        private final Listener listener;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private long durationMs;
        private float fraction;
        private boolean seekable;
        private boolean dragging;

        SeekLine(Context c, Listener l) {
            super(c);
            this.listener = l;
            trackPaint.setStyle(Paint.Style.FILL);
            trackPaint.setColor(T.LINE);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(T.CRIMSON);
            thumbPaint.setStyle(Paint.Style.FILL);
            thumbPaint.setColor(T.EMBER);
            setContentDescription("Playback progress");
        }

        void configure(long durationMs, boolean seekable) {
            this.durationMs = Math.max(0L, durationMs);
            this.seekable = seekable && this.durationMs > 0;
            if (this.durationMs == 0) fraction = 0f;
            invalidate();
        }

        void setPosition(long posMs) {
            if (dragging) return;
            float next = durationMs > 0 ? Math.max(0f, Math.min(1f, (float) posMs / (float) durationMs)) : 0f;
            if (Math.abs(next - fraction) > 0.0005f || next == 0f || next == 1f) {
                fraction = next;
                invalidate();
            }
        }

        boolean isDragging() {
            return dragging;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!seekable || durationMs <= 0) return false;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                updateFromTouch(e.getX(), false);
                return true;
            } else if (action == MotionEvent.ACTION_MOVE && dragging) {
                updateFromTouch(e.getX(), false);
                return true;
            } else if (action == MotionEvent.ACTION_UP && dragging) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                T.tick(this);
                updateFromTouch(e.getX(), true);
                return true;
            } else if (action == MotionEvent.ACTION_CANCEL && dragging) {
                dragging = false;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                listener.onCancel();
                return true;
            }
            return super.onTouchEvent(e);
        }

        private void updateFromTouch(float x, boolean commit) {
            float pad = T.dp(6);
            float span = Math.max(1f, getWidth() - pad * 2f);
            fraction = Math.max(0f, Math.min(1f, (x - pad) / span));
            invalidate();
            long target = (long) (fraction * durationMs);
            if (commit) listener.onSeek(target);
            else listener.onPreview(target);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float pad = T.dp(6);
            float trackH = T.dp(4);
            float r = trackH * 0.5f;
            float cy = h * 0.5f;
            float left = pad;
            float right = Math.max(left, w - pad);

            rect.set(left, cy - r, right, cy + r);
            c.drawRoundRect(rect, r, r, trackPaint);

            float fillEnd = left + (right - left) * fraction;
            if (fraction > 0f && fillEnd > left) {
                rect.set(left, cy - r, fillEnd, cy + r);
                c.drawRoundRect(rect, r, r, fillPaint);
            }

            if (seekable) {
                thumbPaint.setColor(dragging ? T.INK : T.EMBER);
                float thumbR = dragging ? T.dp(6) : T.dp(4.5f);
                c.drawCircle(fillEnd, cy, thumbR, thumbPaint);
            }
        }
    }
}
