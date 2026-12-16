package com.sith.os;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;

/** Home. Swipe down: left third notifications, right third controls, middle search. Swipe up: app library.
 *  The sigil over the dock opens the Holocron; held, the Tesseract. */
public class MainActivity extends Activity implements Host {
    private Store store;
    private List<App> apps = Collections.emptyList();
    private final Map<String, App> byKey = new HashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<View> sheets = new ArrayList<>();
    private final Map<View, Character> from = new HashMap<>();
    private Root root; private Wallpaper wall; private HomePager pager; private Dock dock; private ImageView sigil;
    private TermSheet term;
    private static int lastTop, lastBottom; // known before the first layout of a restarted home
    private int top = lastTop, bottom = lastBottom; private boolean seen;
    private final BroadcastReceiver packages = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { reload(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        T.init(this); store = new Store(this);
        getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 29) { getWindow().setNavigationBarContrastEnforced(false); getWindow().setStatusBarContrastEnforced(false); }
        getWindow().getDecorView().setBackgroundColor(T.VOID);
        root = new Root(this);
        wall = new Wallpaper(this, this); pager = new HomePager(this, this); dock = new Dock(this, this);
        root.addView(wall, new FrameLayout.LayoutParams(-1, -1)); root.addView(pager); root.addView(dock);
        sigil = new ImageView(this); sigil.setImageBitmap(Apps.asset(this, "blank")); sigil.setContentDescription("Open the Holocron. Hold for the Tesseract");
        int sp = T.dp(8); sigil.setPadding(sp, sp, sp, sp);
        T.tap(sigil, () -> show(new Holocron(this, this), 'b'));
        sigil.setOnLongClickListener(v -> { T.tick(v); show(new Tesseract(this, this), 'f'); return true; });
        root.addView(sigil);
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.setOnApplyWindowInsetsListener((v, in) -> { insets(in); return in; });
        IntentFilter f = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED); f.addAction(Intent.ACTION_PACKAGE_CHANGED); f.addDataScheme("package");
        registerReceiver(packages, f);
        place(); reload();
        if (!store.get("setup", false)) root.post(() -> show(new SetupSheet(this, this), 'f'));
        handle(getIntent());
    }
    private void insets(WindowInsets in) {
        int t = in.getStableInsetTop(), m = in.getStableInsetBottom();
        if (t != top || m != bottom) { top = lastTop = t; bottom = lastBottom = m; place(); }
    }
    private void place() {
        int dockH = T.dp(84), side = T.dp(14), gap = T.dp(10), sig = T.dp(48);
        FrameLayout.LayoutParams d = new FrameLayout.LayoutParams(-1, dockH, 80); d.setMargins(side, 0, side, bottom + gap); dock.setLayoutParams(d);
        FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(sig, sig, 81); s.bottomMargin = bottom + gap + dockH + T.dp(2); sigil.setLayoutParams(s);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, -1); p.setMargins(0, top, 0, bottom + gap + dockH + sig + T.dp(4)); pager.setLayoutParams(p);
    }
    private void reload() {
        if (io.isShutdown()) return;
        io.execute(() -> {
            final List<App> l = Apps.load(getApplicationContext());
            runOnUiThread(() -> {
                apps = l; byKey.clear(); for (App a : l) byKey.put(a.key(), a);
                for (View v : lives()) ((Live) v).onApps();
            });
        });
    }
    private List<View> lives() {
        List<View> l = new ArrayList<>(); l.add(pager); l.add(dock);
        for (View v : sheets) if (v instanceof Live) l.add(v);
        return l;
    }
    private void handle(Intent i) {
        if (i != null && (Intent.ACTION_ASSIST.equals(i.getAction()) || "android.intent.action.VOICE_COMMAND".equals(i.getAction()))) { i.setAction(Intent.ACTION_MAIN); open("voice"); return; }
        if (i != null && i.hasExtra("open")) open(i.getStringExtra("open"));
        if (i != null && i.getBooleanExtra("pick", false)) { i.removeExtra("pick"); pickFile(); }
    }
    /** Terminal sessions a restart of the launcher would end. */
    int sessions() { return term == null ? 0 : term.alive(); }
    /** Starts home over in the new look, back in the Forge. */
    void reforge() {
        Apps.reset(); NoticeCenter.META_CACHE.evictAll(); setIntent(new Intent(this, MainActivity.class).putExtra("open", "forge")); recreate();
    }
    interface Files { void got(List<android.net.Uri> files); }
    private static final int REQ_AUDIO = 77; private Files wanting;
    /** Lets the user pick audio files; the answer is empty when they change their mind. */
    void pickAudio(boolean many, Files f) {
        wanting = f;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "application/ogg"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many);
        try { startActivityForResult(i, REQ_AUDIO); } catch (RuntimeException e) { wanting = null; toast("No file picker on this phone"); }
    }
    /** For sith-import: one file of any kind, copied into Linux. */
    private void pickFile() {
        wanting = l -> {
            final android.net.Uri u = l.isEmpty() ? null : l.get(0); String n = null;
            if (u != null) try (android.database.Cursor q = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (q != null && q.moveToFirst()) n = q.getString(0); } catch (RuntimeException ignored) {}
            final String name = n; final Context a = getApplicationContext(); new Thread(() -> Linux.arrived(a, u, name), "linux-import").start();
        };
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_AUDIO); } catch (RuntimeException e) { wanting = null; toast("No file picker on this phone"); }
    }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d); if (req != REQ_AUDIO || wanting == null) return;
        List<android.net.Uri> l = new ArrayList<>();
        if (res == RESULT_OK && d != null) { if (d.getClipData() != null) for (int i = 0; i < d.getClipData().getItemCount(); i++) l.add(d.getClipData().getItemAt(i).getUri()); else if (d.getData() != null) l.add(d.getData()); }
        Files f = wanting; wanting = null; f.got(l);
    }
    /** From one menu to another: closes what is open first. */
    void go(String n) {
        while (sheets.size() > 1) close(sheets.get(sheets.size() - 2), false);
        dismiss(); if (n.equals("home")) pager.goHome(); else open(n);
    }
    /** Opens a part by name; the app's shortcuts and tests use it. */
    private void open(String n) {
        if (n == null) return;
        switch (n) {
            case "terminal": terminal("Shell", ""); break;
            case "controls": show(new ControlCenter(this, this), 't'); break;
            case "notices": show(new NoticeCenter(this, this), 't'); break;
            case "library": show(new AppLibrary(this, this), 'b'); break;
            case "search": show(new SearchSheet(this, this), 't'); break;
            case "settings": show(new SettingsSheet(this, this), 'b'); break;
            case "system": show(new SystemSheet(this, this), 'b'); break;
            case "forge": show(new ForgeSheet(this, this), 'b'); break;
            case "power": show(new PowerSheet(this, this), 'b'); break;
            case "albums": show(new AlbumVault(this, this), 'b'); break;
            case "more": start(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://apotheon369-lang.github.io/sith-os/#apps"))); break;
            case "voice": show(new VoiceSheet(this, this), 'b'); break;
            case "star": show(new StarSheet(this, this), 'b'); break;
            case "kylo": show(new KyloSheet(this, this), 'b'); break;
            case "synthia": show(new SynthiaSheet(this, this), 'b'); break;
            case "holocron": show(new Holocron(this, this), 'b'); break;
            case "tesseract": show(new Tesseract(this, this), 'f'); break;
            default:
        }
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i); setIntent(i);
        if (i.getBooleanExtra("pick", false)) { handle(i); return; }
        while (!sheets.isEmpty()) close(sheets.get(sheets.size() - 1), false);
        if (i.hasExtra("open") || Intent.ACTION_ASSIST.equals(i.getAction()) || "android.intent.action.VOICE_COMMAND".equals(i.getAction())) handle(i); else { pager.stopEditing(); pager.goHome(); }
    }
    @Override protected void onStart() { super.onStart(); seen = true; for (View v : lives()) ((Live) v).onShow(); }
    @Override protected void onStop() { seen = false; for (View v : lives()) ((Live) v).onHide(); super.onStop(); }
    @Override protected void onDestroy() { unregisterReceiver(packages); io.shutdown(); if (term != null) term.closeAll(); super.onDestroy(); }
    @Override public void onBackPressed() {
        if (!sheets.isEmpty()) {
            View v = sheets.get(sheets.size() - 1);
            if (v instanceof TermSheet && ((TermSheet) v).back()) return;
            if (v instanceof StarSheet && ((StarSheet) v).back()) return;
            if (v instanceof KyloSheet && ((KyloSheet) v).back()) return;
            if (v instanceof SynthiaSheet && ((SynthiaSheet) v).back()) return;
            if (v instanceof SystemSheet && ((SystemSheet) v).back()) return;
            dismiss();
        } else if (pager.editing()) pager.stopEditing(); else pager.goHome();
    }

    // Host
    @Override public Activity activity() { return this; }
    @Override public Store store() { return store; }
    @Override public List<App> apps() { return apps; }
    @Override public App app(String key) { return byKey.get(key); }
    @Override public int insetTop() { return top; }
    @Override public int insetBottom() { return bottom; }
    @Override public void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }
    @Override public void launch(App a, View v) {
        if (a == null) return;
        if (a.ours()) { open(a.cls.substring(1)); return; }
        if (a.pkg.equals("com.android.settings")) { open("system"); return; } // ours; its last row opens Android's
        Bundle o = v == null ? null : ActivityOptions.makeClipRevealAnimation(v, 0, 0, v.getWidth(), v.getHeight()).toBundle();
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.component())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED), o);
        } catch (RuntimeException e) { toast(a.label + " can't be opened"); return; }
        JSONArray old = store.array(Store.RECENT), now = new JSONArray(); now.put(a.key());
        for (int i = 0; i < old.length() && now.length() < 12; i++) if (!a.key().equals(old.optString(i))) now.put(old.optString(i));
        store.put(Store.RECENT, now);
    }
    @Override public void start(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { toast("Nothing on this phone opens that"); }
    }
    @Override public void terminal(String title, String command) {
        if (term == null) term = new TermSheet(this, this);
        term.open(title, command); // first, or showing it would add an empty tab
        if (!sheets.contains(term)) show(term, 'b');
    }
    @Override public void menu(App a, View v) {
        int[] at = new int[2]; v.getLocationOnScreen(at);
        show(new AppMenu(this, this, a, new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight())), 'f');
    }
    @Override public void show(View v, char side) {
        if (sheets.contains(v)) return;
        ViewGroup old = (ViewGroup) v.getParent(); if (old != null) { v.animate().cancel(); old.removeView(v); }
        sheets.add(v); from.put(v, side);
        v.setClickable(true); v.setOutlineProvider(null); v.setTranslationZ(T.dp(60 + sheets.size())); // over the dock, which casts a shadow
        if (side != 'f') v.setBackgroundColor(T.VOID); // solid: home under it need not be drawn
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        int h = root.getHeight() > 0 ? root.getHeight() : getResources().getDisplayMetrics().heightPixels;
        v.setAlpha(side == 'f' ? 0 : 1); v.setTranslationY(side == 't' ? -h : side == 'b' ? h : 0);
        v.animate().alpha(1).translationY(0).setDuration(side == 'f' ? 200 : 320).setInterpolator(T.OUT).withLayer().withEndAction(null).start();
        seal(); v.setFocusableInTouchMode(true); v.requestFocus();
        if (v instanceof Live && seen) ((Live) v).onShow();
    }
    /** Under a sheet home takes no keys and no screen reader; under a solid one it isn't drawn either. */
    private void seal() {
        boolean open = !sheets.isEmpty(), solid = false;
        for (View x : sheets) if (from.get(x) != 'f') solid = true;
        for (View x : new View[]{pager, dock, sigil}) {
            if (x instanceof ViewGroup) ((ViewGroup) x).setDescendantFocusability(open ? ViewGroup.FOCUS_BLOCK_DESCENDANTS : ViewGroup.FOCUS_AFTER_DESCENDANTS);
            x.setImportantForAccessibility(open ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        }
        sigil.setFocusable(!open);
        root.removeCallbacks(hide);
        if (solid) root.postDelayed(hide, 340); else for (View x : new View[]{wall, pager, dock, sigil}) x.setVisibility(View.VISIBLE);
    }
    private final Runnable hide = () -> { for (View x : new View[]{wall, pager, dock, sigil}) x.setVisibility(View.INVISIBLE); };
    @Override public void dismiss() { if (!sheets.isEmpty()) close(sheets.get(sheets.size() - 1), true); }
    private void close(final View v, boolean animate) {
        sheets.remove(v); char side = from.remove(v); seal();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        if (v instanceof Live) ((Live) v).onHide();
        if (!animate) { v.animate().cancel(); root.removeView(v); return; }
        v.animate().alpha(side == 'f' ? 0 : 1).translationY(side == 't' ? -root.getHeight() : side == 'b' ? root.getHeight() : 0)
            .setDuration(side == 'f' ? 160 : 260).setInterpolator(T.OUT).withLayer().withEndAction(() -> { if (!sheets.contains(v)) root.removeView(v); }).start();
    }

    /** Takes vertical swipes on home; everything else goes to the views. */
    private final class Root extends FrameLayout {
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private float x, y; private boolean done, today, down; private VelocityTracker vt;
        Root(Context c) { super(c); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (!sheets.isEmpty() || pager.editing()) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x = e.getX(); y = e.getY(); done = false; today = pager.onToday(); down = !today || pager.todayAtTop(); return false; }
            if (e.getActionMasked() != MotionEvent.ACTION_MOVE || e.getPointerCount() > 1) return false;
            float dx = Math.abs(e.getX() - x), dy = Math.abs(e.getY() - y);
            // the left page scrolls: there a swipe up never opens the library, and down only works from its top
            if (today && (e.getY() < y || !down)) return false;
            // the gesture bar's own strip stays Android's
            return dy > slop * 1.5f && dy > dx * 1.6f && y > top / 2f && y < getHeight() - bottom / 2f;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!sheets.isEmpty()) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !done) {
                float dy = e.getY() - y;
                if (Math.abs(dy) > T.dp(36) && !(today && (dy < 0 || !down))) {
                    done = true; T.tick(this);
                    if (dy < 0) open("library");
                    else open(x < getWidth() / 3f ? "notices" : x > getWidth() * 2 / 3f ? "controls" : "search");
                }
            }
            return true;
        }
    }
}
