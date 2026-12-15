package com.sith.os;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Listens to system notifications, tracks per-package badge counts (excluding
 * group summaries and ongoing notifications), and supplies safe snapshots to NoticeCenter.
 */
public class NoticeService extends NotificationListenerService {
    static final class Entry {
        final StatusBarNotification sbn;
        final String key;
        final String pkg;
        final long postTime;
        final long when;
        final boolean secret;
        final boolean clearable;
        final boolean ongoing;
        final boolean groupSummary;
        final String groupKey;

        Entry(StatusBarNotification sbn, boolean secret, boolean ongoing, boolean groupSummary) {
            this.sbn = sbn;
            this.key = sbn.getKey();
            this.pkg = sbn.getPackageName();
            this.postTime = sbn.getPostTime();
            Notification n = sbn.getNotification();
            long w = n != null ? n.when : 0L;
            long now = System.currentTimeMillis();
            this.when = (w > 0L && w <= now + 60_000L) ? w : this.postTime;
            this.secret = secret;
            this.clearable = sbn.isClearable();
            this.ongoing = ongoing;
            this.groupSummary = groupSummary;
            this.groupKey = sbn.isGroup() ? sbn.getGroupKey() : null;
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final CopyOnWriteArrayList<Runnable> WATCHERS = new CopyOnWriteArrayList<>();
    private static final AtomicLong GEN = new AtomicLong();

    private static volatile NoticeService instance;
    private static volatile Map<String, Integer> counts = Collections.emptyMap();
    private static volatile List<Entry> entries = Collections.emptyList();

    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            loadAsync();
        }
    };

    public NoticeService() {}

    static NoticeService live() {
        return instance;
    }

    static void watch(Runnable r) {
        if (r != null && !WATCHERS.contains(r)) {
            WATCHERS.add(r);
        }
    }

    static void unwatch(Runnable r) {
        if (r != null) {
            WATCHERS.remove(r);
        }
    }

    static int count(String pkg) {
        if (pkg == null) return 0;
        Integer n = counts.get(pkg);
        return n == null ? 0 : n;
    }

    static List<Entry> snapshot() {
        return entries;
    }

    static boolean hasAccess(Context c) {
        if (c == null) return false;
        ComponentName cn = new ComponentName(c.getApplicationContext(), NoticeService.class);
        if (Build.VERSION.SDK_INT >= 27) {
            try {
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                if (nm != null) {
                    return nm.isNotificationListenerAccessGranted(cn);
                }
            } catch (RuntimeException ignored) {}
        }
        try {
            String flat = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            if (flat == null || flat.isEmpty()) return false;
            String[] names = flat.split(":");
            for (String s : names) {
                ComponentName parsed = ComponentName.unflattenFromString(s);
                if (cn.equals(parsed)) return true;
            }
        } catch (RuntimeException ignored) {}
        return false;
    }

    static void tryRebind(Context c) {
        if (c == null || instance != null) return;
        try {
            requestRebind(new ComponentName(c.getApplicationContext(), NoticeService.class));
        } catch (RuntimeException ignored) {}
    }

    @Override public void onListenerConnected() {
        instance = this;
        MAIN.removeCallbacks(refreshTask);
        loadAsync();
    }

    @Override public void onListenerDisconnected() {
        clearIfCurrent();
    }

    @Override public void onDestroy() {
        clearIfCurrent();
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        scheduleRefresh();
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        scheduleRefresh();
    }

    @Override public void onNotificationRankingUpdate(RankingMap rankingMap) {
        scheduleRefresh();
    }

    void dismiss(final String key) {
        if (key == null) return;
        GEN.incrementAndGet();
        List<Entry> current = entries;
        List<Entry> next = new ArrayList<>(current.size());
        for (Entry e : current) {
            if (!key.equals(e.key)) next.add(e);
        }
        applySnapshot(next);
        EXEC.execute(new Runnable() {
            @Override public void run() {
                try {
                    cancelNotification(key);
                } catch (RuntimeException ignored) {}
                scheduleRefresh();
            }
        });
    }

    void dismissAll() {
        GEN.incrementAndGet();
        List<Entry> current = entries;
        List<Entry> next = new ArrayList<>(current.size());
        for (Entry e : current) {
            if (!e.clearable) next.add(e);
        }
        applySnapshot(next);
        EXEC.execute(new Runnable() {
            @Override public void run() {
                try {
                    cancelAllNotifications();
                } catch (RuntimeException ignored) {}
                scheduleRefresh();
            }
        });
    }

    private void clearIfCurrent() {
        MAIN.removeCallbacks(refreshTask);
        if (instance == this) {
            GEN.incrementAndGet();
            instance = null;
            counts = Collections.emptyMap();
            entries = Collections.emptyList();
            notifyWatchers();
        }
    }

    private void scheduleRefresh() {
        MAIN.removeCallbacks(refreshTask);
        MAIN.postDelayed(refreshTask, 40L);
    }

    private void loadAsync() {
        final NoticeService self = this;
        EXEC.execute(new Runnable() {
            @Override public void run() {
                if (instance != self) return;
                long startGen = GEN.get();
                StatusBarNotification[] raw;
                RankingMap rankingMap = null;
                try {
                    raw = self.getActiveNotifications();
                    rankingMap = self.getCurrentRanking();
                } catch (RuntimeException e) {
                    return;
                }
                if (instance != self || GEN.get() != startGen) return;
                if (raw == null || raw.length == 0) {
                    applySnapshot(Collections.<Entry>emptyList());
                    return;
                }
                List<Entry> list = new ArrayList<>(raw.length);
                Ranking ranking = new Ranking();
                for (StatusBarNotification sbn : raw) {
                    if (sbn == null) continue;
                    Notification n = sbn.getNotification();
                    if (n == null) continue;
                    boolean secret = isSecret(sbn, n, rankingMap, ranking);
                    boolean ongoing = sbn.isOngoing()
                            || (n.flags & (Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0;
                    boolean summary = (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                    list.add(new Entry(sbn, secret, ongoing, summary));
                }
                if (instance != self || GEN.get() != startGen) return;
                applySnapshot(list);
            }
        });
    }

    private static boolean isSecret(StatusBarNotification sbn, Notification n, RankingMap map, Ranking tmp) {
        if (n.visibility == Notification.VISIBILITY_SECRET) return true;
        if (map != null && map.getRanking(sbn.getKey(), tmp)) {
            NotificationChannel ch = tmp.getChannel();
            if (ch != null && ch.getLockscreenVisibility() == Notification.VISIBILITY_SECRET) {
                return true;
            }
        }
        return false;
    }

    private static void applySnapshot(List<Entry> list) {
        Map<String, Integer> nextCounts = new HashMap<>();
        for (Entry e : list) {
            if (e.groupSummary || e.ongoing || e.pkg == null) continue;
            Integer prev = nextCounts.get(e.pkg);
            nextCounts.put(e.pkg, prev == null ? 1 : prev + 1);
        }
        entries = Collections.unmodifiableList(list);
        counts = Collections.unmodifiableMap(nextCounts);
        notifyWatchers();
    }

    private static void notifyWatchers() {
        MAIN.post(new Runnable() {
            @Override public void run() {
                for (Runnable r : WATCHERS) {
                    r.run();
                }
            }
        });
    }
}
