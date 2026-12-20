package com.sith.os;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;

/** The terminal as an app of its own: its own card in Recents, so it can stand beside another app in split screen. */
public class TermWindow extends Activity implements Host {
    private static TermWindow here; private Store store; private TermSheet term;
    /** True while this window has running sessions; the "Linux is running" notification then leads here. */
    static boolean busy() { return here != null && here.term.alive() > 0; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); T.init(this); store = new Store(this); here = this;
        getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 29) { getWindow().setNavigationBarContrastEnforced(false); getWindow().setStatusBarContrastEnforced(false); }
        getWindow().getDecorView().setBackgroundColor(T.VOID); setTaskDescription(new ActivityManager.TaskDescription("Terminal", Apps.asset(this, "terminal")));
        FrameLayout root = new FrameLayout(this); root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        term = new TermSheet(this, this); root.addView(term, new FrameLayout.LayoutParams(-1, -1)); setContentView(root); TopBar.wear(this); term.open("Shell", "");
    }
    @Override protected void onStart() { super.onStart(); term.onShow(); }
    @Override protected void onStop() { term.onHide(); super.onStop(); }
    @Override protected void onDestroy() { term.closeAll(); if (here == this) here = null; super.onDestroy(); }
    /** Back puts it away; what runs in it goes on. */
    @Override public void onBackPressed() { if (!term.back()) dismiss(); }

    @Override public Activity activity() { return this; }
    @Override public Store store() { return store; }
    @Override public List<App> apps() { return Collections.emptyList(); }
    @Override public App app(String key) { return null; }
    @Override public void launch(App a, View from) {}
    @Override public void start(Intent i) { try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { toast("Nothing on this phone opens that"); } }
    @Override public void show(View sheet, char from) {}
    @Override public void dismiss() { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(term.getWindowToken(), 0); moveTaskToBack(true); }
    @Override public void menu(App a, View v) {}
    @Override public void terminal(String title, String command) { term.open(title, command); }
    @Override public void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }
    /** The terminal reads the window's own insets, which are none along a split. */
    @Override public int insetTop() { return 0; }
    @Override public int insetBottom() { return 0; }
}
