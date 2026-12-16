package com.sith.os;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads the installed apps and gives each its Sith icon. Runs off the main thread. */
final class Apps {
    private static final int S = 192;
    private static final String[][] KNOWN = {
        {"com.sith.hub", "hub"}, {"com.sith.legends", "legends"}, {"com.sith.music", "music"}, {"com.sith.net", "net"},
        {"com.sith.panels", "panels"}, {"com.sith.phantom", "phantom"}, {"com.sith.sanctum", "sanctum"}, {"com.sith.xray", "xray"},
        {"com.sith.os", "empire"}, {"dev.omalauncher", "linux"}, {"com.anthropic.claude", "claude"}, {"org.mozilla.firefox", "firefox"},
        {"com.android.chrome", "browser"}, {"com.android.settings", "settings"}, {"com.android.vending", "store"},
        {"com.sec.android.app.samsungapps", "store"}, {"com.google.android.apps.messaging", "messages"}, {"com.samsung.android.messaging", "messages"},
        {"com.samsung.android.app.contacts", "contacts"}, {"com.samsung.android.dialer", "phone"}, {"com.samsung.vvm", "voicemail"},
        {"com.sec.android.app.camera", "camera"}, {"com.sec.android.gallery3d", "gallery"}, {"com.squareup.cash", "cash"},
        {"com.sec.android.app.myfiles", "files"}, {"com.incomm.spendwell", "card"}, {"com.samsung.android.app.find", "find"},
        {"com.samsung.android.app.notes", "notes"}, {"com.samsung.android.spay", "wallet"}, {"com.sec.android.app.clockpackage", "clock"},
        {"dev.redline.keyboard", "keyboard"}};
    /** Parts of Sith OS that stand among the apps: what opens it, label, icon. */
    private static final String[][] OURS = {{"synthia", "Synthia", "synthia"}, {"albums", "Album vault", "cup"}, {"voice", "Voice", "mic"}, {"star", "Death Star", "star"}, {"kylo", "Kylo", "kylo"}, {"forge", "Sith Forge", "ignite"}, {"terminal", "Terminal", "terminal"}, {"more", "More Sith apps", "store"}};
    private static final Map<String, String> ART = new HashMap<>();
    static { for (String[] k : KNOWN) ART.put(k[0], k[1]); }
    private static final Map<String, Drawable> CACHE = new HashMap<>();

    static List<App> load(Context c) {
        PackageManager pm = c.getPackageManager();
        List<App> out = new ArrayList<>();
        Bitmap plate = null;
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ApplicationInfo ai = r.activityInfo.applicationInfo;
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(c.getPackageName())) continue;
            String label = String.valueOf(r.loadLabel(pm)).trim();
            boolean sith = pkg.startsWith("com.sith.");
            if (sith) label = sentence(label);
            boolean sys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            App a = new App(pkg, r.activityInfo.name, label.isEmpty() ? pkg : label, sith, sys);
            synchronized (CACHE) { a.icon = CACHE.get(T.theme.name + a.key()); }
            if (a.icon == null) {
                Bitmap b = ART.containsKey(pkg) ? asset(c, ART.get(pkg)) : null;
                if (b == null) {
                    if (plate == null) plate = raw(c, "plate");
                    b = tint(forge(plate, r.loadIcon(pm)));
                }
                a.icon = new BitmapDrawable(c.getResources(), b);
                synchronized (CACHE) { CACHE.put(T.theme.name + a.key(), a.icon); }
            }
            out.add(a);
        }
        for (String[] o : OURS) {
            App a = new App(c.getPackageName(), "#" + o[0], o[1], true, true);
            synchronized (CACHE) { a.icon = CACHE.get(T.theme.name + a.key()); }
            if (a.icon == null) { a.icon = new BitmapDrawable(c.getResources(), asset(c, o[2])); synchronized (CACHE) { CACHE.put(T.theme.name + a.key(), a.icon); } }
            out.add(a);
        }
        Collections.sort(out, (x, y) -> x.label.compareToIgnoreCase(y.label));
        return out;
    }
    /** "SITH MUSIC" reads better as "Music" under an icon; the crown already says Sith. */
    private static String sentence(String s) {
        String t = s.replaceFirst("(?i)^sith[ -]*", "");
        if (t.isEmpty()) return s;
        return t.equals(t.toUpperCase()) && t.length() > 1 ? t.charAt(0) + t.substring(1).toLowerCase() : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
    /** Forgets the icons of the theme before. */
    static void reset() { synchronized (CACHE) { CACHE.clear(); } }
    static Bitmap asset(Context c, String name) { return tint(raw(c, name)); }
    private static Bitmap tint(Bitmap b) {
        ColorMatrixColorFilter f = Forge.icons(T.theme);
        if (b == null || f == null) return b;
        Bitmap o = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(); p.setColorFilter(f); new Canvas(o).drawBitmap(b, 0, 0, p);
        return o;
    }
    private static Bitmap raw(Context c, String name) {
        try (InputStream in = c.getAssets().open("icons/" + name + ".png")) {
            Bitmap b = BitmapFactory.decodeStream(in);
            return Bitmap.createScaledBitmap(b, S, S, true);
        } catch (Exception e) { return null; }
    }
    /** An app without drawn art: its own icon in blood tones, set into the plate. */
    private static Bitmap forge(Bitmap plate, Drawable icon) {
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        if (plate != null) k.drawBitmap(plate, 0, 0, null);
        int d = S * 56 / 100, o = (S - d) / 2;
        Bitmap i = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
        Canvas ic = new Canvas(i);
        Path p = new Path(); p.addRoundRect(0, 0, d, d, d * .28f, d * .28f, Path.Direction.CW);
        ic.clipPath(p); icon.setBounds(0, 0, d, d); icon.draw(ic);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float r = .30f, g = .55f, l = .15f;
        paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
            r * 1.05f, g * 1.05f, l * 1.05f, 0, 34,  r * .62f, g * .62f, l * .62f, 0, -26,  r * .66f, g * .66f, l * .66f, 0, -18,  0, 0, 0, 1, 0})));
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG); sh.setColor(0xB0000000); sh.setMaskFilter(new android.graphics.BlurMaskFilter(S / 16f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        k.drawRoundRect(o, o + S / 20f, o + d, o + d + S / 20f, d * .28f, d * .28f, sh);
        k.drawBitmap(i, o, o, paint);
        return b;
    }
    private Apps() {}
}
