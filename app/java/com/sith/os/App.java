package com.sith.os;

import android.content.ComponentName;
import android.graphics.drawable.Drawable;

/** One launchable app. */
final class App {
    final String pkg, cls, label;
    final boolean sith, system;
    /** 288 px squircle, already drawn in the Sith style; never mask or tint it. */
    Drawable icon;
    App(String pkg, String cls, String label, boolean sith, boolean system) {
        this.pkg = pkg; this.cls = cls; this.label = label; this.sith = sith; this.system = system;
    }
    /** Stable id, as Store keeps it: "pkg/cls". */
    String key() { return pkg + "/" + cls; }
    ComponentName component() { return new ComponentName(pkg, cls); }
}
