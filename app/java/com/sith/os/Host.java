package com.sith.os;

import android.app.Activity;
import android.view.View;
import java.util.List;

/** What the views may ask of the launcher. MainActivity implements it. All calls are on the main thread. */
interface Host {
    Activity activity();
    Store store();
    /** Every launchable app, by label. Empty until the first load; never null. */
    List<App> apps();
    /** An app by its key, or null once it is uninstalled. */
    App app(String key);
    /** Opens an app growing out of the tapped view (may be null). */
    void launch(App app, View from);
    /** Starts an activity safely; a toast says so if nothing can handle it. */
    void start(android.content.Intent intent);
    /** Shows a full-screen view over home, sliding from an edge: 't', 'b', or 'f' to fade. Back and swipes dismiss it. */
    void show(View sheet, char from);
    /** Dismisses the top sheet. */
    void dismiss();
    /** The long-press menu of an app, next to the view. */
    void menu(App app, View anchor);
    /** Opens a terminal tab running a command in Linux; "" is a plain shell. */
    void terminal(String title, String command);
    void toast(String text);
    /** Heights of the status bar and the gesture bar, px. */
    int insetTop();
    int insetBottom();
}
