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
    /** The terminal keeps its old id, so it stays where the user put it, but opens as a window of its own. */
    private boolean window() { return cls.equals("#terminal"); }
    /** A part of Sith OS shown as an app; its class is "#" and the name MainActivity opens it by. */
    boolean ours() { return cls.startsWith("#") && !window(); }
    ComponentName component() { return new ComponentName(pkg, window() ? "com.sith.os.TermWindow" : cls); }
}
