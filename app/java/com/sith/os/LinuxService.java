package com.sith.os;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/** Keeps Android from closing Linux while a terminal runs and another app is in front. */
public class LinuxService extends Service {
    private static int open;
    /** Counts running terminals; the service lives while there are any. Main thread. */
    static void count(Context c, int by) {
        int was = open; open = Math.max(0, open + by); Intent i = new Intent(c, LinuxService.class);
        try { if (was == 0 && open > 0) c.startForegroundService(i); else if (was > 0 && open == 0) c.stopService(i); } catch (RuntimeException ignored) {} // not allowed from the background: Linux still runs, only less protected
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager m = getSystemService(NotificationManager.class); m.createNotificationChannel(new NotificationChannel("linux", "Linux", NotificationManager.IMPORTANCE_LOW));
        PendingIntent go = PendingIntent.getActivity(this, 0, TermWindow.busy() ? new Intent(this, TermWindow.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) : new Intent(this, MainActivity.class).putExtra("open", "terminal"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(7, new Notification.Builder(this, "linux").setSmallIcon(0x7F010003).setContentTitle("Linux is running").setContentText("Tap to open your terminal").setContentIntent(go).setOngoing(true).build());
        if (open == 0) stopSelf(); return START_NOT_STICKY;
    }
}
