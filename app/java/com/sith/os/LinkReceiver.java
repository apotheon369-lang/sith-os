package com.sith.os;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Linux hands over the terminal key through adb. Only the adb shell can send this: the manifest asks for DUMP. */
public class LinkReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (i.hasExtra("sign")) { setResultCode(Sentinel.sign(i.getStringExtra("sign")) ? 1 : 2); return; }
        String t = i.getStringExtra("token");
        if (t != null && t.matches("[0-9a-f]{48}")) {
            c.getSharedPreferences("term", 0).edit().putString("token", t).apply();
            setResultCode(1);
        }
    }
}
