package com.sith.os;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Process;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import rikka.shizuku.Shizuku;

/** Removes the phone's built-in apps for this user and brings them back. Only built-in apps: those can always be restored. */
final class Kylo {
    /** How risky: safe by the list, careful, expert, not in the list, and never. */
    static final int SAFE = 0, CAREFUL = 1, EXPERT = 2, UNKNOWN = 3, NEVER = 4;
    static final class Item { String pkg, label, about = ""; int risk = UNKNOWN; boolean google, gone; ApplicationInfo info; }

    private static final Set<String> CORE = new HashSet<>(Arrays.asList("android", "com.android.systemui", "com.android.settings", "com.android.phone", "com.android.server.telecom", "com.android.shell", "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller", "com.android.externalstorage", "com.android.documentsui", "com.google.android.documentsui", "com.android.keychain", "com.android.se", "com.android.nfc", "com.android.bluetooth", "com.android.networkstack",
        "com.google.android.networkstack", "com.android.networkstack.tethering", "com.google.android.networkstack.tethering", "com.android.certinstaller", "com.android.location.fused", "com.android.inputdevices", "com.android.webview", "com.google.android.webview", "com.google.android.trichromelibrary",
        "com.google.android.ext.services", "com.google.android.modulemetadata", "com.samsung.android.app.telephonyui", "com.sec.android.app.launcher", "com.samsung.android.lool", "com.sec.imsservice", "com.samsung.android.biometrics.app.setting", "moe.shizuku.privileged.api", "dev.omalauncher"));

    /** Everything built in, with what the list says about it. Off the main thread. */
    static List<Item> load(Context c) throws IOException {
        Map<String, String[]> know = new HashMap<>(8192);
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("debloat.tsv"), StandardCharsets.UTF_8))) { for (String l; (l = r.readLine()) != null; ) { String[] x = l.split("\t", 4); if (x.length == 4) know.put(x[0], x); } }
        PackageManager pm = c.getPackageManager(); Set<String> keep = inUse(c); List<Item> out = new ArrayList<>();
        for (PackageInfo p : pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)) {
            ApplicationInfo a = p.applicationInfo; if (a == null || (a.flags & ApplicationInfo.FLAG_SYSTEM) == 0) continue;
            Item i = new Item(); i.pkg = p.packageName; i.info = a; i.gone = (a.flags & ApplicationInfo.FLAG_INSTALLED) == 0; CharSequence n = a.loadLabel(pm); i.label = n == null ? i.pkg : n.toString().trim(); if (i.label.isEmpty()) i.label = i.pkg;
            String[] k = know.get(i.pkg); i.google = i.pkg.startsWith("com.google.") || k != null && k[1].equals("G") || i.pkg.equals("com.android.vending") || i.pkg.equals("com.android.chrome");
            if (k != null) { i.about = k[3]; i.risk = k[2].equals("R") ? SAFE : k[2].equals("A") ? CAREFUL : k[2].equals("E") ? EXPERT : NEVER; }
            if (keep.contains(i.pkg)) { i.risk = NEVER; i.about = "Your phone is using this right now as its home screen, keyboard, phone or messages app. Choose another one first."; }
            else if (core(i.pkg)) { i.risk = NEVER; if (i.about.isEmpty()) i.about = "The phone needs this to work."; }
            else if (i.pkg.equals("com.google.android.gms")) { i.risk = EXPERT; i.about = "Google Play services. Without it many apps lose notifications, sign-in, maps and location, some won't open, and Find My Device stops."; }
            else if (i.pkg.equals("com.android.vending")) { i.risk = Math.max(i.risk, CAREFUL); i.about = "Google Play Store. Without it your Play apps get no updates, and paid apps may refuse to open."; }
            else if (i.pkg.equals("com.google.android.gsf")) { i.risk = EXPERT; i.about = "Google Services Framework. Play services and the Play Store need it."; }
            if (i.about.isEmpty()) i.about = "Nobody has written down what this does. Leave it unless you know.";
            out.add(i);
        }
        out.sort((x, y) -> x.label.compareToIgnoreCase(y.label)); return out;
    }
    private static boolean core(String p) { return CORE.contains(p) || p.startsWith("com.android.providers.") || p.startsWith("com.android.internal.") || p.startsWith("com.android.overlay") || p.startsWith("com.sith.") || p.contains(".auto_generated_rro_"); }
    /** Apps the phone leans on at this moment. */
    private static Set<String> inUse(Context c) {
        Set<String> s = new HashSet<>(); s.add(c.getPackageName()); PackageManager pm = c.getPackageManager();
        for (Intent i : new Intent[]{new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), new Intent(Intent.ACTION_DIAL), new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:1"))}) { ResolveInfo r = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY); if (r != null && r.activityInfo != null) s.add(r.activityInfo.packageName); }
        // the last home screen on the phone must stay, whatever is picked now
        List<ResolveInfo> homes = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0); String sys = null; int n = 0; for (ResolveInfo r : homes) if ((r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && !r.activityInfo.packageName.equals("com.android.settings")) { sys = r.activityInfo.packageName; n++; } if (n == 1) s.add(sys);
        String ime = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD); ComponentName k = ime == null ? null : ComponentName.unflattenFromString(ime); if (k != null) s.add(k.getPackageName());
        return s;
    }

    /** 0 ready, 1 not installed, 2 not running, 3 not allowed yet. */
    static int access(Context c) {
        try { if (Shizuku.pingBinder()) return Shizuku.isPreV11() ? 2 : Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? 0 : 3; } catch (RuntimeException ignored) {}
        try { c.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0); return 2; } catch (PackageManager.NameNotFoundException e) { return 1; }
    }
    /** Removes or restores one app for this user. Null when it worked, else why not. Off the main thread. */
    static String set(Item i, boolean remove) {
        if (remove && i.risk == NEVER || !i.pkg.matches("[A-Za-z0-9_.]+")) return "Kylo keeps this one";
        String user = "" + Process.myUid() / 100000; String[] cmd = remove ? new String[]{"pm", "uninstall", "--user", user, i.pkg} : new String[]{"cmd", "package", "install-existing", "--user", user, i.pkg};
        try { String s = run(cmd), l = s.toLowerCase(Locale.ROOT); return remove ? l.contains("success") ? null : tidy(s) : l.contains("installed for user") || l.contains("success") ? null : tidy(s); }
        catch (Exception e) { return e.getMessage() == null ? "Shizuku didn't answer" : e.getMessage(); }
    }
    private static String tidy(String s) { s = s.trim(); return s.isEmpty() ? "Android refused" : s.length() > 120 ? s.substring(0, 120) : s; }
    private static String run(String[] cmd) throws Exception {
        Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class); m.setAccessible(true); java.lang.Process p = (java.lang.Process) m.invoke(null, cmd, null, null);
        StringBuilder s = new StringBuilder(); byte[] b = new byte[4096]; for (InputStream in : new InputStream[]{p.getInputStream(), p.getErrorStream()}) for (int n; (n = in.read(b)) > 0; ) s.append(new String(b, 0, n, StandardCharsets.UTF_8));
        p.waitFor(); p.destroy(); return s.toString();
    }
    private Kylo() {}
}
