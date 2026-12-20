package com.sith.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Home screen pager: TodayView on page 0, then 4x5 grids like iOS: icons and widgets in order, each in the first place it fits. Page 1 starts under the clock. */
final class HomePager extends FrameLayout implements Live {
    private static final int COLS = WidgetGrid.COLS;
    private static final int ROWS = 5;
    private static final int PAGE1_START_ROW = 2;
    private static final int PAGE1_CAP = COLS * (ROWS - PAGE1_START_ROW);
    private static final int PAGE_CAP = COLS * ROWS;
    private static final String PREF_SEEN = "home_seen";

    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_PAGING = 1;
    private static final int GESTURE_VERTICAL = 2;
    private static final int GESTURE_DRAGGING = 3;

    private static final long LONG_PRESS_MS = 400L;
    private static final long DWELL_MS = 130L;
    private static final long EDGE_TURN_MS = 550L;
    private static final long EDGE_COOLDOWN_MS = 650L;

    private final Host host;
    private final TodayView todayView;
    private final WidgetKit kit;
    private final GhostView ghost;
    private final ClockWidget clockWidget;
    private final VitalsWidget vitalsWidget;
    private final PageDotsView dotsView;
    private final View mergeHalo;
    private final ItemView dragOverlay;
    private PageGrid spareGrid;
    private boolean spareActive;

    private final ArrayList<ArrayList<Item>> pages = new ArrayList<>();
    private final ArrayList<PageGrid> gridViews = new ArrayList<>();

    private final int touchSlop;
    private final int dragSlop;
    private final int edgeZone;
    private final float flingVelThreshold;
    private final int dotsHeight;
    private final int padX;
    private final int padTop;
    private final int widgetGap;

    private boolean shown;
    private boolean editing;
    private boolean showLabels = true;
    private boolean motionEnabled = true;
    private boolean initialLayoutDone;

    // Paging & spring physics
    private int currentPage = 1;
    private float scrollX;
    private float targetScrollX;
    private float springVel;
    private long lastSpringNs;
    private boolean springing;
    private boolean positionedOnce;

    // Touch & gesture state
    private int gesture = GESTURE_NONE;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float downX, downY, lastX, lastY;
    private int dragStartPage;
    private VelocityTracker velocity;

    // Press & long-press state
    private ItemView pressedItem;
    private boolean longPressFired;

    // Drag-and-drop state
    private Item draggedItem;
    private ItemView draggedOriginView;
    private int dragOriginPage = -1;
    private int dragOriginSlot = -1;
    private int holePage = -1;
    private int holeSlot = -1;
    private float dragOffsetX, dragOffsetY;
    private Item mergeTarget;
    private int mergeTargetPage = -1;
    private int pendingEdgeDir;
    private boolean pendingRebuildAfterDrag;
    private int dwellPage = -1;
    private int dwellSlot = -1;
    private boolean dwellMerge;

    // Tremble loop state
    private boolean trembling;
    private long trembleStartNs;

    private final Runnable springFrame = new Runnable() {
        @Override public void run() {
            if (!springing) return;
            long now = System.nanoTime();
            float dt = (now - lastSpringNs) / 1_000_000_000f;
            lastSpringNs = now;
            if (dt <= 0f || dt > 0.05f) dt = 0.016f;
            // Critically-damped crisp spring (~240 ms settle)
            float stiffness = 320f;
            float damping = 35f;
            float disp = scrollX - targetScrollX;
            float acc = -stiffness * disp - damping * springVel;
            springVel += acc * dt;
            scrollX += springVel * dt;
            if (Math.abs(scrollX - targetScrollX) < 0.5f && Math.abs(springVel) < 12f) {
                scrollX = targetScrollX;
                springVel = 0f;
                springing = false;
                applyPageTransforms();
                return;
            }
            applyPageTransforms();
            postOnAnimation(this);
        }
    };

    private final Runnable trembleFrame = new Runnable() {
        @Override public void run() {
            if (!trembling || !editing || !shown || !motionEnabled) {
                trembling = false;
                return;
            }
            double t = (System.nanoTime() - trembleStartNs) / 1_000_000_000.0;
            for (int i = 0; i < gridViews.size(); i++) {
                PageGrid g = gridViews.get(i);
                if (g.getVisibility() == VISIBLE) {
                    g.applyTremble(t);
                }
            }
            postOnAnimation(this);
        }
    };

    private final Runnable longPressTask = new Runnable() {
        @Override public void run() {
            if (pressedItem == null || gesture != GESTURE_NONE || editing) return;
            longPressFired = true;
            float up = pressedItem.item.big() ? 1.03f : 1.08f;
            pressedItem.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            pressedItem.animate().scaleX(up).scaleY(up).alpha(1f).setDuration(180).setInterpolator(T.OUT).start();
            ViewParent p = getParent();
            if (p != null) p.requestDisallowInterceptTouchEvent(true);
        }
    };

    /** Held on an empty spot. */
    private final Runnable emptyTask = new Runnable() {
        @Override public void run() {
            if (gesture != GESTURE_NONE || editing || currentPage < 1 || activePointerId == MotionEvent.INVALID_POINTER_ID) return;
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            host.show(new WidgetMenu(getContext(), host, "Home screen")
                    .row("Add a widget", "plus", false, () -> host.show(new WidgetPicker(getContext(), host), 'b'))
                    .row("Move or remove things", "edit", false, () -> startEditing()), 'f');
        }
    };

    private final Runnable dwellTask = new Runnable() {
        @Override public void run() {
            if (gesture != GESTURE_DRAGGING || draggedItem == null) return;
            applyDwellAction();
        }
    };

    private final Runnable edgeTurnTask = new Runnable() {
        @Override public void run() {
            if (gesture != GESTURE_DRAGGING || draggedItem == null || pendingEdgeDir == 0) return;
            performEdgeTurn(pendingEdgeDir);
        }
    };

    private final Runnable badgeRefreshUi = new Runnable() {
        @Override public void run() {
            if (shown) refreshBadges();
        }
    };

    private final Runnable noticeWatcher = new Runnable() {
        @Override public void run() {
            removeCallbacks(badgeRefreshUi);
            post(badgeRefreshUi);
        }
    };

    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                    if (WidgetKit.QUEUE.equals(key)) post(() -> takeQueue());
                    if (Store.LABELS.equals(key) || Store.MOTION.equals(key)) {
                        readPrefs();
                        refreshItemBindings();
                        updateTrembleState();
                    }
                }
            };

    HomePager(Context c, Host h) {
        super(c);
        this.host = h;
        setClipChildren(false);
        setClipToPadding(false);

        ViewConfiguration vc = ViewConfiguration.get(c);
        this.touchSlop = vc.getScaledTouchSlop();
        this.dragSlop = Math.max(touchSlop, T.dp(8));
        this.edgeZone = T.dp(34);
        this.flingVelThreshold = T.dp(360);
        this.dotsHeight = T.dp(24);
        this.padX = T.dp(16);
        this.padTop = T.dp(8);
        this.widgetGap = T.dp(12);

        readPrefs();

        this.kit = new WidgetKit(c, h);
        this.todayView = new TodayView(c, h);
        addView(todayView);

        this.clockWidget = new ClockWidget(c, h);
        this.vitalsWidget = new VitalsWidget(c, h);
        clockWidget.setDefaultFocusHighlightEnabled(false); vitalsWidget.setDefaultFocusHighlightEnabled(false);

        this.spareGrid = new PageGrid(c, 1);
        spareGrid.setVisibility(INVISIBLE);
        addView(spareGrid);

        this.mergeHalo = new View(c);
        mergeHalo.setBackground(T.round(T.alpha(T.CRIMSON, 0.22f), 20, T.CRIMSON));
        mergeHalo.setVisibility(INVISIBLE);
        mergeHalo.setClickable(false);
        mergeHalo.setFocusable(false);
        addView(mergeHalo);

        this.dotsView = new PageDotsView(c);
        addView(dotsView);

        this.dragOverlay = new ItemView(c, true);
        dragOverlay.setVisibility(INVISIBLE);
        dragOverlay.setClickable(false);
        dragOverlay.setFocusable(false);
        addView(dragOverlay);

        this.ghost = new GhostView(c);
        ghost.setVisibility(INVISIBLE);
        addView(ghost);

        loadPagesFromStore();
        if (pages.isEmpty()) pages.add(new ArrayList<Item>());
        if (!host.apps().isEmpty()) {
            syncAppsInternal();
        }
        rebuildPageViews();
        Set<Integer> ids = new HashSet<>();
        for (ArrayList<Item> l : pages) for (Item it : l) if (it.widget != 0) ids.add(it.widget);
        JSONArray q = h.store().array(WidgetKit.QUEUE);
        for (int i = 0; i < q.length(); i++) if (q.optJSONObject(i) != null) ids.add(q.optJSONObject(i).optInt("widget"));
        kit.sweep(ids);
    }

    // ---- Widgets on the grid ----

    /** Places what the picker, or another app's Add button, left for us. */
    private void takeQueue() {
        if (gesture == GESTURE_DRAGGING) { postDelayed(() -> takeQueue(), 500); return; }
        JSONArray q = host.store().array(WidgetKit.QUEUE);
        if (q.length() == 0) return;
        host.store().put(WidgetKit.QUEUE, new JSONArray());
        int page = -1;
        for (int i = 0; i < q.length(); i++) {
            JSONObject o = q.optJSONObject(i);
            String app = o == null ? "" : o.optString("app");
            Item it = o == null ? null : app.isEmpty() ? Item.widget(o) : hasIcon(app) ? null : Item.app(app);
            if (it != null) page = placeWidget(it);
        }
        if (page < 0) return;
        savePages();
        rebuildPageViews();
        springToPage(page + 1, 0f);
    }

    /** The app has its own icon on a page, not just a place in a folder. */
    private boolean hasIcon(String key) {
        for (ArrayList<Item> l : pages) for (Item it : l) if (key.equals(it.key)) return true;
        return false;
    }

    /** On the page being looked at if there is room, else on the next one with room. */
    private int placeWidget(Item it) {
        for (int p = Math.max(0, currentPage - 1); p < pages.size(); p++) {
            if (fits(p, it)) { pages.get(p).add(it); return p; }
        }
        ArrayList<Item> np = new ArrayList<>();
        np.add(it);
        pages.add(np);
        return pages.size() - 1;
    }

    private static int rows(int dataPage) { return dataPage == 0 ? ROWS - PAGE1_START_ROW : ROWS; }

    private static int[] pack(List<Item> l, int rows) {
        int n = l.size(); int[] w = new int[n], h = new int[n];
        for (int i = 0; i < n; i++) { w[i] = l.get(i).w(); h[i] = l.get(i).h(); }
        return WidgetGrid.pack(w, h, n, rows);
    }

    /** Whether everything on a page has a place, with one more item if it isn't null. */
    private boolean fits(int dataPage, Item more) {
        ArrayList<Item> l = new ArrayList<>(pages.get(dataPage));
        if (more != null) l.add(more);
        for (int at : pack(l, rows(dataPage))) if (at < 0) return false;
        return true;
    }

    /** Moves what no longer fits on a page to the start of the next one. */
    private void settle(int dataPage) {
        for (int p = dataPage; p < pages.size(); p++) {
            ArrayList<Item> l = pages.get(p), over = new ArrayList<>();
            for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).h() > rows(p)) over.add(0, l.remove(i));
            while (!fits(p, null)) over.add(0, l.remove(l.size() - 1));
            if (over.isEmpty()) return;
            if (p + 1 >= pages.size()) pages.add(new ArrayList<Item>());
            pages.get(p + 1).addAll(0, over);
        }
    }

    private void widgetMenu(final Item it) {
        WidgetMenu m = new WidgetMenu(getContext(), host, kit.name(it.widget, it.card));
        for (int s = 0; s < WidgetGrid.SIZES.length; s++) {
            final int size = s;
            m.row(WidgetGrid.NAMES[s], "grid", s == it.size, () -> resize(it, size));
        }
        m.row("Move or remove things", "edit", false, () -> startEditing());
        m.row("Remove widget", "trash", false, () -> removeFromHome(it));
        host.show(m, 'f');
    }

    private void resize(Item it, int size) {
        if (it.size == size) return;
        int p = pageOf(it);
        if (p < 0) return;
        it.size = size;
        settle(p);
        pruneEmptyPages();
        savePages();
        rebuildPageViews();
        springToPage(pageOf(it) + 1, 0f);
    }

    private int pageOf(Item it) {
        for (int p = 0; p < pages.size(); p++) if (pages.get(p).contains(it)) return p;
        return -1;
    }

    // ---- Required API ----

    /** The left page is showing. */
    boolean onToday() { return currentPage == 0; }
    boolean todayAtTop() { return todayView.getScrollY() == 0; }
    void goHome() {
        if (editing) stopEditing();
        if (todayView.getScrollY() != 0) todayView.scrollTo(0, 0);
        int target = Math.min(1, pageCount() - 1);
        springToPage(target, 0f);
    }

    boolean editing() {
        return editing;
    }

    void stopEditing() {
        if (!editing) return;
        if (gesture == GESTURE_DRAGGING) cancelDrag();
        editing = false;
        updateTrembleState();
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).setEditingUi(false);
        }
        if (pruneEmptyPages()) {
            rebuildPageViews();
        }
        savePages();
    }

    void addApp(String key) {
        if (key == null || key.isEmpty() || host.app(key) == null) return;
        for (int p = 0; p < pages.size(); p++) {
            ArrayList<Item> list = pages.get(p);
            for (int i = 0; i < list.size(); i++) {
                Item it = list.get(i);
                if (key.equals(it.key)) {
                    springToPage(p + 1, 0f);
                    return;
                }
            }
        }
        int targetDataPage = appendItemToPages(Item.app(key));
        savePages();
        rebuildPageViews();
        springToPage(targetDataPage + 1, 0f);
    }

    // ---- Live ----

    @Override public void onShow() {
        if (shown) {
            refreshBadges();
            refreshItemBindings();
            return;
        }
        shown = true;
        readPrefs();
        NoticeService.watch(noticeWatcher);
        host.store().onChange(prefListener);
        kit.show();
        takeQueue();
        todayView.onShow();
        clockWidget.onShow();
        vitalsWidget.onShow();
        refreshBadges();
        refreshItemBindings();
        updateTrembleState();
    }

    @Override public void onHide() {
        if (!shown) return;
        shown = false;
        NoticeService.unwatch(noticeWatcher);
        host.store().off(prefListener);
        removeCallbacks(badgeRefreshUi);
        removeCallbacks(longPressTask);
        removeCallbacks(emptyTask);
        removeCallbacks(dwellTask);
        removeCallbacks(edgeTurnTask);
        if (gesture == GESTURE_DRAGGING) cancelDrag();
        if (springing) {
            springing = false;
            removeCallbacks(springFrame);
            if (getWidth() > 0) {
                scrollX = currentPage * (float) getWidth();
                applyPageTransforms();
            }
        }
        stopTrembleLoop();
        recycleVelocity();
        pressedItem = null;
        longPressFired = false;
        gesture = GESTURE_NONE;
        kit.hide();
        todayView.onHide();
        clockWidget.onHide();
        vitalsWidget.onHide();
    }

    @Override public void onApps() {
        todayView.onApps();
        clockWidget.onApps();
        vitalsWidget.onApps();
        if (host.apps().isEmpty()) return;
        if (gesture == GESTURE_DRAGGING) {
            pendingRebuildAfterDrag = true;
            refreshItemBindings();
            return;
        }
        boolean structuralChange = syncAppsInternal();
        if (structuralChange) {
            rebuildPageViews();
        } else {
            refreshItemBindings();
            refreshBadges();
        }
    }

    /** Home wears the bar from here: the released MainActivity is newer than the one in this source. */
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); TopBar.wear(host.activity()); }

    @Override protected void onDetachedFromWindow() {
        if (shown) onHide();
        super.onDetachedFromWindow();
    }

    // ---- Preferences ----

    private void readPrefs() {
        Store s = host.store();
        try {
            showLabels = s.get(Store.LABELS, true);
        } catch (ClassCastException e) {
            showLabels = true;
        }
        try {
            motionEnabled = s.get(Store.MOTION, true);
        } catch (ClassCastException e) {
            motionEnabled = true;
        }
    }

    // ---- Data Persistence & Initial Layout ----

    private void loadPagesFromStore() {
        pages.clear();
        JSONArray arr = host.store().array(Store.PAGES);
        if (arr.length() == 0) return;
        for (int p = 0; p < arr.length(); p++) {
            JSONArray pageArr = arr.optJSONArray(p);
            if (pageArr == null) continue;
            ArrayList<Item> list = new ArrayList<>();
            for (int i = 0; i < pageArr.length(); i++) {
                JSONObject obj = pageArr.optJSONObject(i);
                if (obj == null) continue;
                String appKey = obj.optString("app", null);
                if (appKey != null && !appKey.isEmpty()) {
                    list.add(Item.app(appKey));
                    continue;
                }
                Item placed = Item.widget(obj);
                if (placed != null) {
                    list.add(placed);
                    continue;
                }
                if (obj.has("folder")) {
                    String fname = obj.optString("folder", "Folder");
                    if (fname.trim().isEmpty()) fname = "Folder";
                    JSONArray fApps = obj.optJSONArray("apps");
                    ArrayList<String> keys = new ArrayList<>();
                    if (fApps != null) {
                        for (int k = 0; k < fApps.length(); k++) {
                            String ak = fApps.optString(k, null);
                            if (ak != null && !ak.isEmpty()) keys.add(ak);
                        }
                    }
                    if (!keys.isEmpty()) {
                        list.add(Item.folder(fname, keys));
                    }
                }
            }
            pages.add(list);
        }
        if (pages.isEmpty()) {
            pages.add(new ArrayList<Item>());
        } else {
            initialLayoutDone = hasAnyItem();
        }
    }

    private void savePages() {
        JSONArray root = new JSONArray();
        for (int p = 0; p < pages.size(); p++) {
            ArrayList<Item> list = pages.get(p);
            JSONArray pArr = new JSONArray();
            for (int i = 0; i < list.size(); i++) {
                Item it = list.get(i);
                JSONObject obj = new JSONObject();
                try {
                    if (it.big()) {
                        if (it.card != null) obj.put("card", it.card); else obj.put("widget", it.widget);
                        obj.put("size", it.size);
                    } else if (it.isFolder) {
                        obj.put("folder", it.name);
                        JSONArray fArr = new JSONArray();
                        for (int k = 0; k < it.apps.size(); k++) {
                            fArr.put(it.apps.get(k));
                        }
                        obj.put("apps", fArr);
                    } else {
                        obj.put("app", it.key);
                    }
                    pArr.put(obj);
                } catch (JSONException ignored) {
                }
            }
            root.put(pArr);
        }
        host.store().put(Store.PAGES, root);
    }

    private boolean hasAnyItem() {
        for (int p = 0; p < pages.size(); p++) {
            if (!pages.get(p).isEmpty()) return true;
        }
        return false;
    }

    /** Syncs pages with installed apps; returns true if page/item structure changed. */
    private boolean syncAppsInternal() {
        List<App> all = host.apps();
        if (all.isEmpty()) return false;

        Set<String> installed = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            installed.add(all.get(i).key());
        }

        if (!initialLayoutDone && !hasAnyItem()) {
            buildFirstLayout(all);
            initialLayoutDone = true;
            saveSeenApps(installed);
            savePages();
            return true;
        }

        boolean changed = false;
        Set<String> presentOnHome = new HashSet<>();

        // Drop uninstalled apps and empty folders
        for (int p = 0; p < pages.size(); p++) {
            ArrayList<Item> list = pages.get(p);
            for (int i = list.size() - 1; i >= 0; i--) {
                Item it = list.get(i);
                if (it.big()) continue;
                if (it.isFolder) {
                    for (int k = it.apps.size() - 1; k >= 0; k--) {
                        String ak = it.apps.get(k);
                        if (!installed.contains(ak)) {
                            it.apps.remove(k);
                            changed = true;
                        } else {
                            presentOnHome.add(ak);
                        }
                    }
                    if (it.apps.isEmpty()) {
                        list.remove(i);
                        changed = true;
                    }
                } else {
                    if (!installed.contains(it.key)) {
                        list.remove(i);
                        changed = true;
                    } else {
                        presentOnHome.add(it.key);
                    }
                }
            }
        }

        // Detect newly installed apps compared to previously seen set
        Set<String> seen = loadSeenApps();
        if (seen.isEmpty()) {
            saveSeenApps(installed);
        } else {
            for (int i = 0; i < all.size(); i++) {
                String k = all.get(i).key();
                if (!seen.contains(k) && !presentOnHome.contains(k)) {
                    appendItemToPages(Item.app(k));
                    presentOnHome.add(k);
                    changed = true;
                }
            }
            if (!seen.equals(installed)) {
                saveSeenApps(installed);
            }
        }

        if (pruneEmptyPages()) changed = true;
        if (changed) savePages();
        return changed;
    }

    private void buildFirstLayout(List<App> all) {
        pages.clear();
        pages.add(new ArrayList<Item>());

        Set<String> used = new HashSet<>();
        ArrayList<Item> ordered = new ArrayList<>();

        // 1. Sith apps first
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            if (a.sith) {
                ordered.add(Item.app(a.key()));
                used.add(a.key());
            }
        }

        // 2. Essentials: phone, messages, camera, gallery, settings, browser
        for (int cat = 0; cat < 6; cat++) {
            App match = findEssential(all, used, cat);
            if (match != null) {
                ordered.add(Item.app(match.key()));
                used.add(match.key());
            }
        }

        // 3. The rest in System and More folders
        ArrayList<String> sys = new ArrayList<>();
        ArrayList<String> more = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            if (used.contains(a.key())) continue;
            if (a.system) sys.add(a.key());
            else more.add(a.key());
        }
        if (!sys.isEmpty()) ordered.add(Item.folder("System", sys));
        if (!more.isEmpty()) ordered.add(Item.folder("More", more));

        // 4. Pack into pages (page 0 = View Page 1 has capacity 12; later pages have 20)
        for (int i = 0; i < ordered.size(); i++) {
            appendItemToPages(ordered.get(i));
        }
    }

    private App findEssential(List<App> all, Set<String> used, int category) {
        App best = null;
        int bestScore = 0;
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            if (used.contains(a.key())) continue;
            int score = scoreEssential(a, category);
            if (score > bestScore) {
                bestScore = score;
                best = a;
            }
        }
        return best;
    }

    private int scoreEssential(App a, int category) {
        String p = a.pkg == null ? "" : a.pkg.toLowerCase();
        String l = a.label == null ? "" : a.label.toLowerCase().trim();
        switch (category) {
            case 0: // phone
                if (p.equals("com.samsung.android.dialer") || p.equals("com.google.android.dialer") || p.equals("com.android.dialer")) return 100;
                if (p.equals("com.android.phone") || p.equals("com.samsung.android.incallui")) return 80;
                if (p.contains("dialer")) return 70;
                if (l.equals("phone") || l.equals("dialer")) return 60;
                return 0;
            case 1: // messages
                if (p.equals("com.google.android.apps.messaging") || p.equals("com.samsung.android.messaging") || p.equals("com.android.mms")) return 100;
                if (p.contains("messaging") || p.endsWith(".mms") || p.endsWith(".sms")) return 70;
                if (l.equals("messages") || l.equals("messaging")) return 60;
                return 0;
            case 2: // camera
                if (p.equals("com.sec.android.app.camera") || p.equals("com.google.android.googlecamera") || p.equals("com.android.camera") || p.equals("com.android.camera2")) return 100;
                if (p.endsWith(".camera")) return 80;
                if (l.equals("camera")) return 65;
                return 0;
            case 3: // gallery
                if (p.equals("com.sec.android.gallery3d") || p.equals("com.android.gallery3d")) return 100;
                if (p.equals("com.google.android.apps.photos")) return 90;
                if (p.contains("gallery")) return 70;
                if (l.equals("gallery") || l.equals("photos")) return 60;
                return 0;
            case 4: // settings
                if (p.equals("com.android.settings")) return 100;
                if (l.equals("settings")) return 60;
                return 0;
            case 5: // browser
                if (p.equals("com.sec.android.app.sbrowser") || p.equals("com.android.chrome")) return 100;
                if (p.equals("org.mozilla.firefox") || p.equals("com.brave.browser") || p.equals("com.opera.browser")) return 90;
                if (p.contains("browser") || p.contains("chrome") || p.contains("firefox")) return 70;
                if (l.equals("internet") || l.equals("browser") || l.equals("chrome")) return 60;
                return 0;
            default:
                return 0;
        }
    }

    private Set<String> loadSeenApps() {
        Set<String> set = new HashSet<>();
        JSONArray arr = host.store().array(PREF_SEEN);
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, null);
            if (s != null && !s.isEmpty()) set.add(s);
        }
        return set;
    }

    private void saveSeenApps(Set<String> keys) {
        JSONArray arr = new JSONArray();
        for (String k : keys) arr.put(k);
        host.store().put(PREF_SEEN, arr);
    }

    private int pageCapacity(int dataPage) {
        return dataPage == 0 ? PAGE1_CAP : PAGE_CAP;
    }

    private int appendItemToPages(Item item) {
        if (pages.isEmpty()) pages.add(new ArrayList<Item>());
        int last = pages.size() - 1;
        if (fits(last, item)) {
            pages.get(last).add(item);
            return last;
        }
        ArrayList<Item> np = new ArrayList<>();
        np.add(item);
        pages.add(np);
        return pages.size() - 1;
    }

    private void insertItemWithOverflow(int dataPage, int slot, Item item) {
        while (dataPage >= pages.size()) pages.add(new ArrayList<Item>());
        ArrayList<Item> list = pages.get(dataPage);
        int clamped = Math.max(0, Math.min(slot, list.size()));
        list.add(clamped, item);
        settle(dataPage);
    }

    private boolean pruneEmptyPages() {
        boolean removed = false;
        while (pages.size() > 1 && pages.get(pages.size() - 1).isEmpty()) {
            pages.remove(pages.size() - 1);
            removed = true;
        }
        if (pages.isEmpty()) pages.add(new ArrayList<Item>());
        if (currentPage >= pageCount()) {
            currentPage = pageCount() - 1;
            if (getWidth() > 0) springToPage(currentPage, 0f);
        }
        return removed;
    }

    private void removeItem(Item target) {
        for (int p = 0; p < pages.size(); p++) {
            if (pages.get(p).remove(target)) break;
        }
    }

    // ---- View Hierarchy Construction ----

    private int pageCount() {
        return 1 + pages.size();
    }

    private void rebuildPageViews() {
        detachFromParent(clockWidget);
        detachFromParent(vitalsWidget);

        for (int i = 0; i < gridViews.size(); i++) {
            PageGrid g = gridViews.get(i);
            if (g != spareGrid) removeView(g);
        }
        gridViews.clear();
        pressedItem = null;
        longPressFired = false;
        spareActive = false;
        spareGrid.setVisibility(INVISIBLE);
        spareGrid.populate(new ArrayList<Item>());

        int insertIndex = indexOfChild(todayView) + 1;
        for (int p = 0; p < pages.size(); p++) {
            PageGrid grid = new PageGrid(getContext(), p);
            if (p == 0) {
                grid.attachWidgets(clockWidget, vitalsWidget);
            }
            grid.populate(pages.get(p));
            gridViews.add(grid);
            addView(grid, insertIndex + p);
        }

        if (currentPage >= pageCount()) {
            currentPage = Math.max(1, pageCount() - 1);
        }
        if (getWidth() > 0 && !springing && gesture != GESTURE_PAGING) {
            scrollX = currentPage * (float) getWidth();
        }
        dotsView.invalidate();
        applyPageTransforms();
    }

    private void detachFromParent(View v) {
        ViewParent vp = v.getParent();
        if (vp instanceof ViewGroup) ((ViewGroup) vp).removeView(v);
    }

    private void refreshItemBindings() {
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).rebindAll();
        }
    }

    private void refreshBadges() {
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).refreshBadges();
        }
    }

    // ---- Layout ----

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);

        int pageH = Math.max(0, h - dotsHeight);
        int wSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
        int pSpec = MeasureSpec.makeMeasureSpec(pageH, MeasureSpec.EXACTLY);

        todayView.measure(wSpec, pSpec);
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).measure(wSpec, pSpec);
        }
        if (!spareActive) {
            spareGrid.measure(wSpec, pSpec);
        }
        dotsView.measure(wSpec, MeasureSpec.makeMeasureSpec(dotsHeight, MeasureSpec.EXACTLY));

        int haloSize = T.dp(72);
        mergeHalo.measure(
                MeasureSpec.makeMeasureSpec(haloSize, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(haloSize, MeasureSpec.EXACTLY));

        int cellW = Math.max(1, (w - padX * 2) / COLS);
        int cellH = Math.max(1, (pageH - padTop) / ROWS);
        dragOverlay.measure(
                MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY));
        ghost.measure(wSpec, pSpec);
    }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int w = right - left;
        int h = bottom - top;
        int pageH = Math.max(0, h - dotsHeight);

        todayView.layout(0, 0, w, pageH);
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).layout(0, 0, w, pageH);
        }
        if (!spareActive) {
            spareGrid.layout(0, 0, w, pageH);
        }
        dotsView.layout(0, pageH, w, h);

        int haloSize = T.dp(72);
        mergeHalo.layout(0, 0, haloSize, haloSize);

        int cellW = Math.max(1, (w - padX * 2) / COLS);
        int cellH = Math.max(1, (pageH - padTop) / ROWS);
        dragOverlay.layout(0, 0, cellW, cellH);
        ghost.layout(0, 0, w, pageH);

        if (!positionedOnce && w > 0) {
            positionedOnce = true;
            currentPage = Math.min(1, pageCount() - 1);
            scrollX = currentPage * (float) w;
            targetScrollX = scrollX;
        } else if (changed && w > 0 && !springing && gesture != GESTURE_PAGING) {
            scrollX = currentPage * (float) w;
            targetScrollX = scrollX;
        }
        applyPageTransforms();
    }

    private void applyPageTransforms() {
        int w = getWidth();
        if (w <= 0) return;

        float tx0 = -scrollX;
        todayView.setTranslationX(tx0);
        todayView.setVisibility((tx0 > -w && tx0 < w) ? VISIBLE : INVISIBLE);

        for (int i = 0; i < gridViews.size(); i++) {
            PageGrid g = gridViews.get(i);
            float tx = (i + 1) * (float) w - scrollX;
            g.setTranslationX(tx);
            g.setVisibility((tx > -w && tx < w) ? VISIBLE : INVISIBLE);
        }
        if (!spareActive) {
            spareGrid.setVisibility(INVISIBLE);
        }
        dotsView.setProgress(scrollX / (float) w);
    }

    private void springToPage(int page, float initialVelocityPxPerSec) {
        int clamped = Math.max(0, Math.min(page, pageCount() - 1));
        currentPage = clamped;
        int w = getWidth();
        if (w <= 0) return;
        targetScrollX = clamped * (float) w;
        if (!motionEnabled) {
            springing = false;
            removeCallbacks(springFrame);
            scrollX = targetScrollX;
            applyPageTransforms();
            return;
        }
        springVel = initialVelocityPxPerSec;
        lastSpringNs = System.nanoTime();
        if (!springing) {
            springing = true;
            postOnAnimation(springFrame);
        }
    }

    // ---- Edit Mode & Tremble ----

    private void startEditing() {
        if (editing) return;
        editing = true;
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).setEditingUi(true);
        }
        updateTrembleState();
    }

    private void updateTrembleState() {
        if (editing && shown && motionEnabled) {
            if (!trembling) {
                trembling = true;
                trembleStartNs = System.nanoTime();
                postOnAnimation(trembleFrame);
            }
        } else {
            stopTrembleLoop();
        }
    }

    private void stopTrembleLoop() {
        trembling = false;
        removeCallbacks(trembleFrame);
        for (int i = 0; i < gridViews.size(); i++) {
            gridViews.get(i).resetTremble();
        }
    }

    // ---- Touch & Gesture Handling ----

    @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (springing) {
                springing = false;
                removeCallbacks(springFrame);
            }
            activePointerId = ev.getPointerId(0);
            downX = lastX = ev.getX();
            downY = lastY = ev.getY();
            gesture = GESTURE_NONE;
            longPressFired = false;
            pressedItem = null;
            initVelocity(ev);
            return false;
        }

        if (gesture == GESTURE_DRAGGING) return true;
        if (gesture == GESTURE_VERTICAL) return false;
        if (gesture == GESTURE_PAGING) return true;

        if (action == MotionEvent.ACTION_MOVE) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx < 0) return false;
            float x = ev.getX(idx);
            float y = ev.getY(idx);
            float dx = x - downX;
            float dy = y - downY;
            float adx = Math.abs(dx);
            float ady = Math.abs(dy);

            // If an icon was long-pressed (or we are already editing and touching an icon), moving lifts it
            if (pressedItem != null && (longPressFired || editing)) {
                if (Math.hypot(dx, dy) > dragSlop) {
                    removeCallbacks(longPressTask);
                    startDrag(pressedItem, x, y);
                    return true;
                }
                return false;
            }

            // Disambiguate horizontal vs vertical swipe: leave vertical swipes to parent / TodayView
            if (ady > touchSlop && ady >= adx) {
                gesture = GESTURE_VERTICAL;
                cancelPendingPress();
                return false;
            }
            if (adx > touchSlop && adx > ady * 1.2f) {
                gesture = GESTURE_PAGING;
                cancelPendingPress();
                dragStartPage = currentPage;
                lastX = x;
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
                return true;
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            cancelPendingPress();
            recycleVelocity();
            activePointerId = MotionEvent.INVALID_POINTER_ID;
            gesture = GESTURE_NONE;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (velocity != null) velocity.addMovement(ev);

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                // Touched empty background space (no clickable child consumed DOWN)
                activePointerId = ev.getPointerId(0);
                downX = lastX = ev.getX();
                downY = lastY = ev.getY();
                gesture = GESTURE_NONE;
                initVelocity(ev);
                removeCallbacks(emptyTask);
                if (!editing && currentPage >= 1) postDelayed(emptyTask, LONG_PRESS_MS);
                return true;

            case MotionEvent.ACTION_MOVE: {
                int idx = ev.findPointerIndex(activePointerId);
                if (idx < 0) return true;
                float x = ev.getX(idx);
                float y = ev.getY(idx);

                if (gesture == GESTURE_DRAGGING) {
                    updateDrag(x, y);
                    return true;
                }

                if (gesture == GESTURE_NONE) {
                    float dx = x - downX;
                    float dy = y - downY;
                    float adx = Math.abs(dx);
                    float ady = Math.abs(dy);
                    if (Math.max(adx, ady) > touchSlop) removeCallbacks(emptyTask);
                    if (ady > touchSlop && ady >= adx) {
                        gesture = GESTURE_VERTICAL;
                        return false;
                    }
                    if (adx > touchSlop && adx > ady * 1.2f) {
                        gesture = GESTURE_PAGING;
                        dragStartPage = currentPage;
                        lastX = x;
                        ViewParent p = getParent();
                        if (p != null) p.requestDisallowInterceptTouchEvent(true);
                    }
                }

                if (gesture == GESTURE_PAGING) {
                    float delta = lastX - x;
                    lastX = x;
                    float maxScroll = Math.max(0, (pageCount() - 1) * (float) getWidth());
                    float next = scrollX + delta;
                    if (next < 0f) {
                        next = scrollX + delta * 0.28f;
                        if (next > 0f) next = 0f;
                    } else if (next > maxScroll) {
                        next = scrollX + delta * 0.28f;
                        if (next < maxScroll) next = maxScroll;
                    }
                    scrollX = next;
                    applyPageTransforms();
                }
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int pIdx = ev.getActionIndex();
                if (ev.getPointerId(pIdx) == activePointerId) {
                    int newIdx = pIdx == 0 ? 1 : 0;
                    if (newIdx < ev.getPointerCount()) {
                        activePointerId = ev.getPointerId(newIdx);
                        lastX = ev.getX(newIdx);
                        lastY = ev.getY(newIdx);
                    }
                }
                return true;
            }

            case MotionEvent.ACTION_UP: {
                removeCallbacks(emptyTask);
                if (gesture == GESTURE_DRAGGING) {
                    finishDrag();
                } else if (gesture == GESTURE_PAGING) {
                    finishPageSwipe();
                } else if (gesture == GESTURE_NONE && editing) {
                    if (Math.hypot(ev.getX() - downX, ev.getY() - downY) <= touchSlop) {
                        stopEditing();
                    }
                }
                gesture = GESTURE_NONE;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleVelocity();
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                removeCallbacks(emptyTask);
                if (gesture == GESTURE_DRAGGING) {
                    cancelDrag();
                } else if (gesture == GESTURE_PAGING) {
                    springToPage(currentPage, 0f);
                }
                cancelPendingPress();
                gesture = GESTURE_NONE;
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                recycleVelocity();
                return true;
            }
        }
        return super.onTouchEvent(ev);
    }

    private void finishPageSwipe() {
        int w = getWidth();
        if (w <= 0) return;
        float vx = 0f;
        if (velocity != null) {
            velocity.computeCurrentVelocity(1000);
            vx = velocity.getXVelocity(activePointerId);
        }
        int target;
        if (Math.abs(vx) > flingVelThreshold) {
            target = vx < 0 ? dragStartPage + 1 : dragStartPage - 1;
        } else {
            target = Math.round(scrollX / (float) w);
        }
        target = Math.max(0, Math.min(target, pageCount() - 1));
        springToPage(target, -vx);
    }

    private void initVelocity(MotionEvent ev) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        else velocity.clear();
        velocity.addMovement(ev);
    }

    private void recycleVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private void cancelPendingPress() {
        removeCallbacks(longPressTask);
        if (pressedItem != null) {
            pressedItem.restorePressScale();
            pressedItem = null;
        }
        longPressFired = false;
    }

    // ---- Drag & Drop (zero requestLayout during drag) ----

    private void startDrag(ItemView sourceView, float fingerX, float fingerY) {
        int dataPage = sourceView.dataPage;
        if (dataPage < 0 || dataPage >= pages.size()) return;
        ArrayList<Item> list = pages.get(dataPage);
        int idx = list.indexOf(sourceView.item);
        if (idx < 0) return;

        gesture = GESTURE_DRAGGING;
        if (!editing) startEditing();

        ViewParent p = getParent();
        if (p != null) p.requestDisallowInterceptTouchEvent(true);

        draggedItem = list.remove(idx);
        draggedOriginView = sourceView;
        dragOriginPage = dataPage;
        dragOriginSlot = idx;
        holePage = dataPage;
        holeSlot = idx;
        mergeTarget = null;
        mergeTargetPage = -1;
        pendingEdgeDir = 0;
        dwellPage = -1;
        dwellSlot = -1;
        dwellMerge = false;

        if (draggedItem.big()) ghost.lift(sourceView);

        // Hide original cell without requestLayout
        sourceView.setVisibility(INVISIBLE);
        sourceView.setScaleX(1f);
        sourceView.setScaleY(1f);
        sourceView.setAlpha(1f);
        pressedItem = null;
        longPressFired = false;

        // Bind drag overlay once at start of drag (zero requestLayout)
        dragOverlay.bind(draggedItem, dataPage);
        dragOverlay.setVisibility(draggedItem.big() ? INVISIBLE : VISIBLE);
        ghost.setVisibility(draggedItem.big() ? VISIBLE : INVISIBLE);
        dragOverlay.setAlpha(0.94f);
        dragOverlay.setRotation(0f);

        PageGrid grid = gridViews.get(dataPage);
        float slotX = grid.slotLeft(idx);
        float slotY = grid.slotTop(idx);
        dragOffsetX = slotX - fingerX;
        dragOffsetY = slotY - fingerY;

        dragOverlay.setTranslationX(slotX);
        dragOverlay.setTranslationY(slotY);
        ghost.setTranslationX(slotX);
        ghost.setTranslationY(slotY);
        dragOverlay.setScaleX(1.06f);
        dragOverlay.setScaleY(1.06f);
        dragOverlay.animate().scaleX(1.13f).scaleY(1.13f).setDuration(180).setInterpolator(T.OUT).start();

        grid.layoutSlotsAnimated(holeSlot, draggedOriginView);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void updateDrag(float x, float y) {
        dragOverlay.setTranslationX(x + dragOffsetX);
        dragOverlay.setTranslationY(y + dragOffsetY);
        ghost.setTranslationX(x + dragOffsetX);
        ghost.setTranslationY(y + dragOffsetY);

        // Edge page-turn detection
        int w = getWidth();
        int newEdgeDir = 0;
        if (x < edgeZone && currentPage > 1) {
            newEdgeDir = -1;
        } else if (x > w - edgeZone) {
            boolean canAddNewPage = !spareActive && (currentPage == pageCount() - 1) && currentDataPageHasOtherItems();
            if (currentPage < pageCount() - 1 || canAddNewPage) {
                newEdgeDir = 1;
            }
        }
        if (newEdgeDir != pendingEdgeDir) {
            removeCallbacks(edgeTurnTask);
            pendingEdgeDir = newEdgeDir;
            if (pendingEdgeDir != 0) {
                postDelayed(edgeTurnTask, EDGE_TURN_MS);
            }
        }

        // Compute slot under dragged icon center
        int dataPage = currentPage - 1;
        if (dataPage < 0 || dataPage >= gridViews.size()) return;
        PageGrid grid = gridViews.get(dataPage);

        float centerX = dragOverlay.getTranslationX() + dragOverlay.getWidth() * 0.5f;
        float centerY = dragOverlay.getTranslationY() + grid.iconCenterOffsetY();
        int vSlot = grid.slotAt(centerX, centerY);

        // Hover over center of an existing item to create/add to a folder
        boolean wantMerge = false;
        if (draggedItem.key != null) {
            Item candidate = itemAtVisualSlot(dataPage, vSlot);
            if (candidate != null && !candidate.big()) {
                float ix = grid.slotLeft(vSlot) + grid.cellW * 0.5f;
                float iy = grid.slotTop(vSlot) + grid.iconCenterOffsetY();
                double dist = Math.hypot(centerX - ix, centerY - iy);
                if (dist < T.dp(24)) {
                    wantMerge = true;
                }
            }
        }

        if (dataPage != dwellPage || vSlot != dwellSlot || wantMerge != dwellMerge) {
            dwellPage = dataPage;
            dwellSlot = vSlot;
            dwellMerge = wantMerge;
            removeCallbacks(dwellTask);
            if (!wantMerge && mergeTarget != null) {
                clearMergeTarget();
            }
            postDelayed(dwellTask, DWELL_MS);
        }
    }

    private boolean currentDataPageHasOtherItems() {
        int dp = currentPage - 1;
        return dp >= 0 && dp < pages.size() && !pages.get(dp).isEmpty();
    }

    private Item itemAtVisualSlot(int dataPage, int visualSlot) {
        if (dataPage < 0 || dataPage >= pages.size()) return null;
        ArrayList<Item> list = pages.get(dataPage);
        int idx;
        if (dataPage == holePage) {
            if (visualSlot == holeSlot) return null;
            idx = visualSlot > holeSlot ? visualSlot - 1 : visualSlot;
        } else {
            idx = visualSlot;
        }
        if (idx < 0 || idx >= list.size()) return null;
        return list.get(idx);
    }

    private void applyDwellAction() {
        int dataPage = dwellPage;
        if (dataPage < 0 || dataPage >= pages.size() || dataPage >= gridViews.size()) return;
        PageGrid grid = gridViews.get(dataPage);

        if (dwellMerge && draggedItem.key != null) {
            Item candidate = itemAtVisualSlot(dataPage, dwellSlot);
            if (candidate != null) {
                mergeTarget = candidate;
                mergeTargetPage = dataPage;
                showMergeHalo(grid, dwellSlot);
                return;
            }
        }

        clearMergeTarget();

        int oldHolePage = holePage;
        int listSize = pages.get(dataPage).size();
        int maxSlot = Math.min(listSize, pageCapacity(dataPage) - 1);
        int newHoleSlot = Math.max(0, Math.min(dwellSlot, maxSlot));

        if (oldHolePage == dataPage && holeSlot == newHoleSlot) return;

        holePage = dataPage;
        holeSlot = newHoleSlot;

        if (oldHolePage != dataPage && oldHolePage >= 0 && oldHolePage < gridViews.size()) {
            gridViews.get(oldHolePage).layoutSlotsAnimated(-1, draggedOriginView);
        }
        grid.layoutSlotsAnimated(holeSlot, draggedOriginView);
    }

    private void showMergeHalo(PageGrid grid, int visualSlot) {
        float cx = grid.getTranslationX() + grid.slotLeft(visualSlot) + grid.cellW * 0.5f;
        float cy = grid.slotTop(visualSlot) + grid.iconCenterOffsetY();
        float half = mergeHalo.getWidth() * 0.5f;
        mergeHalo.setTranslationX(cx - half);
        mergeHalo.setTranslationY(cy - half);
        if (mergeHalo.getVisibility() != VISIBLE) {
            mergeHalo.setVisibility(VISIBLE);
            mergeHalo.setAlpha(0f);
            mergeHalo.setScaleX(0.85f);
            mergeHalo.setScaleY(0.85f);
        }
        mergeHalo.animate().alpha(1f).scaleX(1.08f).scaleY(1.08f).setDuration(180).setInterpolator(T.OUT).start();
    }

    private void clearMergeTarget() {
        mergeTarget = null;
        mergeTargetPage = -1;
        if (mergeHalo.getVisibility() == VISIBLE) {
            mergeHalo.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(160).setInterpolator(T.OUT)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (mergeTarget == null) mergeHalo.setVisibility(INVISIBLE);
                        }
                    }).start();
        }
    }

    private void performEdgeTurn(int dir) {
        if (dir < 0 && currentPage > 1) {
            springToPage(currentPage - 1, 0f);
            T.tick(this);
        } else if (dir > 0) {
            if (!spareActive && currentPage == pageCount() - 1 && currentDataPageHasOtherItems()) {
                // Activate pre-laid-out spare page without calling addView or requestLayout
                spareActive = true;
                pages.add(new ArrayList<Item>());
                spareGrid.dataPage = pages.size() - 1;
                gridViews.add(spareGrid);
                dotsView.invalidate();
            }
            if (currentPage < pageCount() - 1) {
                springToPage(currentPage + 1, 0f);
                T.tick(this);
            }
        }

        clearMergeTarget();
        int newDataPage = currentPage - 1;
        if (newDataPage >= 0 && newDataPage < gridViews.size()) {
            int oldHolePage = holePage;
            holePage = newDataPage;
            holeSlot = Math.min(pages.get(newDataPage).size(), pageCapacity(newDataPage) - 1);
            if (oldHolePage >= 0 && oldHolePage < gridViews.size() && oldHolePage != holePage) {
                gridViews.get(oldHolePage).layoutSlotsAnimated(-1, draggedOriginView);
            }
            gridViews.get(holePage).layoutSlotsAnimated(holeSlot, draggedOriginView);
        }

        if (pendingEdgeDir != 0) {
            postDelayed(edgeTurnTask, EDGE_COOLDOWN_MS);
        }
    }

    private void finishDrag() {
        removeCallbacks(dwellTask);
        removeCallbacks(edgeTurnTask);
        pendingEdgeDir = 0;

        if (draggedItem == null) {
            hideDragOverlay();
            return;
        }

        Item dropped = draggedItem;
        Item targetFolderHost = mergeTarget;
        int targetPage = mergeTargetPage;
        clearMergeTarget();

        if (targetFolderHost != null && !targetFolderHost.big() && dropped.key != null && targetPage >= 0 && targetPage < pages.size()) {
            ArrayList<Item> list = pages.get(targetPage);
            int hostIdx = list.indexOf(targetFolderHost);
            if (hostIdx >= 0) {
                if (targetFolderHost.isFolder) {
                    if (!targetFolderHost.apps.contains(dropped.key)) {
                        targetFolderHost.apps.add(dropped.key);
                    }
                } else {
                    ArrayList<String> keys = new ArrayList<>();
                    keys.add(targetFolderHost.key);
                    keys.add(dropped.key);
                    String fname = defaultFolderName(targetFolderHost.key, dropped.key);
                    list.set(hostIdx, Item.folder(fname, keys));
                }
                T.tick(this);
            } else {
                insertItemWithOverflow(Math.max(0, holePage), Math.max(0, holeSlot), dropped);
            }
        } else {
            int destPage = (holePage >= 0 && holePage < pages.size()) ? holePage : Math.max(0, dragOriginPage);
            int destSlot = Math.max(0, holeSlot);
            insertItemWithOverflow(destPage, destSlot, dropped);
        }

        draggedItem = null;
        draggedOriginView = null;
        dragOriginPage = -1;
        dragOriginSlot = -1;
        holePage = -1;
        holeSlot = -1;

        hideDragOverlay();
        pruneEmptyPages();
        savePages();
        if (pendingRebuildAfterDrag) {
            pendingRebuildAfterDrag = false;
            syncAppsInternal();
        }
        rebuildPageViews();
        if (editing) {
            for (int i = 0; i < gridViews.size(); i++) {
                gridViews.get(i).setEditingUi(true);
            }
        }
    }

    private void cancelDrag() {
        removeCallbacks(dwellTask);
        removeCallbacks(edgeTurnTask);
        pendingEdgeDir = 0;
        clearMergeTarget();
        if (draggedItem != null) {
            int p = Math.max(0, Math.min(dragOriginPage, pages.size() - 1));
            ArrayList<Item> list = pages.get(p);
            int s = Math.max(0, Math.min(dragOriginSlot, list.size()));
            list.add(s, draggedItem);
            draggedItem = null;
        }
        draggedOriginView = null;
        dragOriginPage = -1;
        dragOriginSlot = -1;
        holePage = -1;
        holeSlot = -1;
        hideDragOverlay();
        pruneEmptyPages();
        rebuildPageViews();
    }

    private void hideDragOverlay() {
        dragOverlay.animate().cancel();
        dragOverlay.setVisibility(INVISIBLE);
        ghost.drop();
        dragOverlay.setScaleX(1f);
        dragOverlay.setScaleY(1f);
    }

    private String defaultFolderName(String keyA, String keyB) {
        App a = host.app(keyA);
        App b = host.app(keyB);
        if (a != null && b != null) {
            if (a.sith && b.sith) return "Sith";
            if (a.system && b.system) return "System";
        }
        return "Folder";
    }

    private void openFolder(final Item folderItem) {
        if (folderItem == null || !folderItem.isFolder) return;
        FolderView fv = new FolderView(
                getContext(),
                host,
                folderItem.name,
                new ArrayList<>(folderItem.apps),
                new FolderView.Changed() {
                    @Override public void changed(String newName, List<String> newKeys) {
                        folderItem.name = (newName == null || newName.trim().isEmpty()) ? "Folder" : newName.trim();
                        folderItem.apps.clear();
                        if (newKeys != null) {
                            for (int i = 0; i < newKeys.size(); i++) {
                                String k = newKeys.get(i);
                                if (k != null && !k.isEmpty()) folderItem.apps.add(k);
                            }
                        }
                        boolean removed = false;
                        if (folderItem.apps.isEmpty()) {
                            removeItem(folderItem);
                            removed = true;
                        }
                        boolean pruned = pruneEmptyPages();
                        savePages();
                        if (removed || pruned) {
                            rebuildPageViews();
                            if (editing) {
                                for (int i = 0; i < gridViews.size(); i++) {
                                    gridViews.get(i).setEditingUi(true);
                                }
                            }
                        } else {
                            refreshItemBindings();
                            refreshBadges();
                        }
                    }
                });
        host.show(fv, 'f');
    }

    private void removeFromHome(Item item) {
        T.tick(this);
        removeItem(item);
        if (item.big()) kit.remove(item.widget, item.card);
        pruneEmptyPages();
        savePages();
        rebuildPageViews();
        if (editing) {
            for (int i = 0; i < gridViews.size(); i++) {
                gridViews.get(i).setEditingUi(true);
            }
        }
    }

    // ---- Model ----

    private static final class Item {
        final boolean isFolder;
        String key;
        String name;
        ArrayList<String> apps;
        /** A widget: Android's id of it, or the name of a ~/widgets file; and which of WidgetGrid.SIZES. */
        int widget, size;
        String card;

        boolean big() { return widget != 0 || card != null; }
        int w() { return big() ? WidgetGrid.SIZES[size][0] : 1; }
        int h() { return big() ? WidgetGrid.SIZES[size][1] : 1; }

        /** From what is stored, or null when it isn't a widget. */
        static Item widget(JSONObject o) {
            Item it = new Item(false);
            it.widget = o.optInt("widget");
            it.card = o.has("card") ? o.optString("card") : null;
            it.size = Math.max(0, Math.min(WidgetGrid.SIZES.length - 1, o.optInt("size")));
            return it.big() ? it : null;
        }

        private Item(boolean isFolder) {
            this.isFolder = isFolder;
        }

        static Item app(String key) {
            Item it = new Item(false);
            it.key = key;
            return it;
        }

        static Item folder(String name, List<String> keys) {
            Item it = new Item(true);
            it.name = (name == null || name.isEmpty()) ? "Folder" : name;
            it.apps = new ArrayList<>(keys);
            return it;
        }
    }

    // ---- One 4x5 Grid Page ----

    private final class PageGrid extends ViewGroup {
        int dataPage;
        final int startRow;
        final ArrayList<ItemView> itemViews = new ArrayList<>();
        View leftWidget, rightWidget;
        float cellW, cellH;
        /** The place kept free for what is being dragged, the view it left, and where everything shown sits. */
        int hole = -1;
        ItemView skip;
        int[] at = new int[0], ws = new int[0], hs = new int[0];

        PageGrid(Context c, int dataPage) {
            super(c);
            this.dataPage = dataPage;
            this.startRow = dataPage == 0 ? PAGE1_START_ROW : 0;
            setClipChildren(false);
            setClipToPadding(false);
        }

        void attachWidgets(View left, View right) {
            this.leftWidget = left;
            this.rightWidget = right;
            addView(left);
            addView(right);
        }

        void populate(ArrayList<Item> items) {
            for (int i = 0; i < itemViews.size(); i++) {
                removeView(itemViews.get(i));
            }
            itemViews.clear();
            hole = -1;
            skip = null;
            for (int i = 0; i < items.size(); i++) {
                ItemView iv = new ItemView(getContext(), false);
                iv.bind(items.get(i), dataPage);
                iv.setEditing(editing, false);
                itemViews.add(iv);
                addView(iv);
            }
        }

        void rebindAll() {
            for (int i = 0; i < itemViews.size(); i++) {
                ItemView iv = itemViews.get(i);
                iv.bind(iv.item, dataPage);
            }
        }

        void refreshBadges() {
            for (int i = 0; i < itemViews.size(); i++) {
                itemViews.get(i).updateBadge();
            }
        }

        void setEditingUi(boolean on) {
            for (int i = 0; i < itemViews.size(); i++) {
                itemViews.get(i).setEditing(on, true);
            }
        }

        void applyTremble(double timeSec) {
            for (int i = 0; i < itemViews.size(); i++) {
                ItemView iv = itemViews.get(i);
                if (iv.getVisibility() == VISIBLE) {
                    float angle = (float) (Math.sin(timeSec * 22.0 + i * 1.15) * (iv.item.big() ? 0.4 : 1.5));
                    iv.setRotation(angle);
                }
            }
        }

        void resetTremble() {
            for (int i = 0; i < itemViews.size(); i++) {
                itemViews.get(i).setRotation(0f);
            }
        }

        /** The cell of something shown; past the last one, the row under the page. */
        private int cellOf(int slot) { return slot >= 0 && slot < at.length && at[slot] >= 0 ? at[slot] : rows(dataPage) * COLS; }

        float slotLeft(int slot) {
            int col = cellOf(slot) % COLS;
            return padX + col * cellW;
        }

        float slotTop(int slot) {
            int row = startRow + cellOf(slot) / COLS;
            return padTop + row * cellH;
        }

        float iconCenterOffsetY() {
            float contentH = T.dp(60) + (showLabels ? T.dp(24) : 0);
            float topOffset = Math.max(T.dp(4), (cellH - contentH) * 0.5f);
            return topOffset + T.dp(30);
        }

        int slotAt(float x, float y) {
            if (cellW <= 0 || cellH <= 0) return 0;
            int col = (int) ((x - padX) / cellW);
            col = Math.max(0, Math.min(COLS - 1, col));
            int row = (int) ((y - padTop) / cellH);
            row = Math.max(startRow, Math.min(ROWS - 1, row));
            return WidgetGrid.indexAt((row - startRow) * COLS + col, at, ws, hs, at.length);
        }

        /** Moves item views via translation only (zero requestLayout during drag). */
        void layoutSlotsAnimated(int reservedHoleSlot, ItemView skipView) {
            hole = reservedHoleSlot;
            skip = skipView;
            arrange(motionEnabled);
        }

        private void arrange(boolean smooth) {
            ArrayList<Item> order = new ArrayList<>();
            for (int i = 0; i < itemViews.size(); i++) if (itemViews.get(i) != skip) order.add(itemViews.get(i).item);
            boolean kept = hole >= 0 && draggedItem != null;
            if (kept) order.add(Math.min(hole, order.size()), draggedItem);
            at = pack(order, rows(dataPage));
            ws = new int[at.length];
            hs = new int[at.length];
            for (int i = 0; i < at.length; i++) { ws[i] = order.get(i).w(); hs[i] = order.get(i).h(); }
            int visual = 0;
            for (int i = 0; i < itemViews.size(); i++) {
                ItemView iv = itemViews.get(i);
                if (iv == skip) continue;
                if (kept && visual == hole) {
                    visual++;
                }
                float tx = slotLeft(visual);
                float ty = slotTop(visual);
                if (smooth) {
                    iv.animate().translationX(tx).translationY(ty).setDuration(200).setInterpolator(T.OUT).start();
                } else {
                    iv.setTranslationX(tx);
                    iv.setTranslationY(ty);
                }
                visual++;
            }
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            setMeasuredDimension(w, h);

            cellW = Math.max(1f, (w - padX * 2f) / COLS);
            cellH = Math.max(1f, (h - padTop) / (float) ROWS);

            if (leftWidget != null && rightWidget != null) {
                int wW = Math.max(1, (w - padX * 2 - widgetGap) / 2);
                int wH = Math.max(1, Math.round(cellH * 2f) - T.dp(12));
                int ws = MeasureSpec.makeMeasureSpec(wW, MeasureSpec.EXACTLY);
                int hs = MeasureSpec.makeMeasureSpec(wH, MeasureSpec.EXACTLY);
                leftWidget.measure(ws, hs);
                rightWidget.measure(ws, hs);
            }

            for (int i = 0; i < itemViews.size(); i++) {
                Item it = itemViews.get(i).item;
                itemViews.get(i).measure(MeasureSpec.makeMeasureSpec(Math.round(cellW * it.w()), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(cellH * it.h()), MeasureSpec.EXACTLY));
            }
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            cellW = Math.max(1f, (w - padX * 2f) / COLS);
            cellH = Math.max(1f, (h - padTop) / (float) ROWS);

            if (leftWidget != null && rightWidget != null) {
                int wW = Math.max(1, (w - padX * 2 - widgetGap) / 2);
                int wH = Math.max(1, Math.round(cellH * 2f) - T.dp(12));
                leftWidget.layout(padX, padTop, padX + wW, padTop + wH);
                int rx = padX + wW + widgetGap;
                rightWidget.layout(rx, padTop, rx + wW, padTop + wH);
            }

            for (int i = 0; i < itemViews.size(); i++) {
                ItemView iv = itemViews.get(i);
                iv.layout(0, 0, iv.getMeasuredWidth(), iv.getMeasuredHeight());
            }
            arrange(false); // widgets ask for a layout whenever they change, also during a drag
        }
    }

    // ---- A picture of the widget being dragged ----

    private static final class GhostView extends View {
        private android.graphics.Bitmap pic;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        GhostView(Context c) {
            super(c);
            paint.setAlpha(235);
        }

        void lift(View v) {
            pic = null;
            try {
                pic = android.graphics.Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), android.graphics.Bitmap.Config.ARGB_8888);
                v.draw(new Canvas(pic));
            } catch (RuntimeException | OutOfMemoryError e) { // pictures in graphics memory can't be drawn here
                if (pic != null) {
                    Drawable d = T.plate(26);
                    d.setBounds(T.dp(6), T.dp(6), pic.getWidth() - T.dp(6), pic.getHeight() - T.dp(6));
                    d.draw(new Canvas(pic));
                }
            }
            invalidate();
        }

        void drop() {
            pic = null;
            setVisibility(INVISIBLE);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (pic != null) canvas.drawBitmap(pic, 0, 0, paint);
        }
    }

    // ---- One App or Folder Cell ----

    private final class ItemView extends FrameLayout {
        final boolean isOverlay;
        final FrameLayout iconFrame;
        final IconView appIcon;
        final FolderPreviewView folderPreview;
        final TextView label;
        final TextView badge;
        final FrameLayout minusTarget;
        final View minusCircle;
        final ImageView minusGlyph;

        Item item;
        int dataPage = -1;
        private float cellDownX, cellDownY;
        private View big;

        ItemView(Context c, boolean isOverlay) {
            super(c);
            this.isOverlay = isOverlay;
            setClipChildren(false);
            setClipToPadding(false);

            int iconPx = T.dp(60);

            this.iconFrame = new FrameLayout(c);
            iconFrame.setClipChildren(false);
            iconFrame.setClipToPadding(false);
            addView(iconFrame, new LayoutParams(iconPx, iconPx));

            this.appIcon = new IconView(c);
            iconFrame.addView(appIcon, new LayoutParams(iconPx, iconPx));

            this.folderPreview = new FolderPreviewView(c);
            folderPreview.setVisibility(INVISIBLE);
            iconFrame.addView(folderPreview, new LayoutParams(iconPx, iconPx));

            this.label = T.text(c, "", 12, T.INK);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setShadowLayer(T.dp(2), 0, T.dp(1), T.alpha(T.VOID, 0.85f));
            LayoutParams lbLp = new LayoutParams(LayoutParams.MATCH_PARENT, T.dp(18));
            lbLp.leftMargin = T.dp(2);
            lbLp.rightMargin = T.dp(2);
            addView(label, lbLp);

            // Notification count pill at top-right of icon (direct child of cell so never clipped)
            this.badge = T.text(c, "", 11, T.INK);
            badge.setBackground(T.hot(10));
            badge.setGravity(Gravity.CENTER);
            badge.setMinWidth(T.dp(20));
            badge.setPadding(T.dp(5), 0, T.dp(5), 0);
            badge.setVisibility(INVISIBLE);
            addView(badge, new LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(20)));

            // Minus remove button (48 dp touch target inside cell, visible 24 dp badge at top-left of icon)
            int hitPx = T.dp(48);
            int circlePx = T.dp(24);
            this.minusTarget = new FrameLayout(c);
            minusTarget.setVisibility(INVISIBLE);
            addView(minusTarget, new LayoutParams(hitPx, hitPx));

            this.minusCircle = new View(c);
            minusCircle.setBackground(T.round(T.BLOOD, 12, T.CRIMSON));
            LayoutParams mcLp = new LayoutParams(circlePx, circlePx);
            mcLp.gravity = Gravity.TOP | Gravity.START;
            mcLp.leftMargin = T.dp(6);
            mcLp.topMargin = T.dp(6);
            minusTarget.addView(minusCircle, mcLp);

            this.minusGlyph = new ImageView(c);
            minusGlyph.setImageDrawable(new Glyph("minus", T.INK));
            LayoutParams mgLp = new LayoutParams(T.dp(14), T.dp(14));
            mgLp.gravity = Gravity.TOP | Gravity.START;
            mgLp.leftMargin = T.dp(11);
            mgLp.topMargin = T.dp(11);
            minusTarget.addView(minusGlyph, mgLp);

            if (!isOverlay) {
                minusTarget.setClickable(true);
                minusTarget.setOnTouchListener(new OnTouchListener() {
                    @Override public boolean onTouch(View v, MotionEvent event) {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && editing) {
                            // Allow dragging the icon even if touch begins near top-left; quick tap still clicks minus
                            pressedItem = ItemView.this;
                        }
                        return false;
                    }
                });
                minusTarget.setOnClickListener(new OnClickListener() {
                    @Override public void onClick(View v) {
                        if (editing && item != null) {
                            removeFromHome(item);
                        }
                    }
                });
            }
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (big != null) big.measure(MeasureSpec.makeMeasureSpec(Math.max(1, getMeasuredWidth() - T.dp(12)), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(1, getMeasuredHeight() - T.dp(12)), MeasureSpec.EXACTLY));
        }

        /** A list inside the widget scrolls: then this isn't a long press. */
        @Override public void requestDisallowInterceptTouchEvent(boolean no) {
            if (no && item != null && item.big()) HomePager.this.removeCallbacks(longPressTask);
            super.requestDisallowInterceptTouchEvent(no);
        }

        /** A widget handles its own taps, so its long press is noticed here, over its buttons too. */
        @Override public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (isOverlay || item == null || !item.big()) return false;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (editing) return !(ev.getX() < minusTarget.getRight() && ev.getY() < minusTarget.getBottom());
                    cellDownX = ev.getX();
                    cellDownY = ev.getY();
                    pressedItem = this;
                    longPressFired = false;
                    HomePager.this.removeCallbacks(longPressTask);
                    HomePager.this.postDelayed(longPressTask, LONG_PRESS_MS);
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (longPressFired) return true;
                    if (Math.hypot(ev.getX() - cellDownX, ev.getY() - cellDownY) > touchSlop) HomePager.this.removeCallbacks(longPressTask);
                    return false;
                case MotionEvent.ACTION_UP:
                    HomePager.this.removeCallbacks(longPressTask);
                    boolean held = longPressFired;
                    longPressFired = false;
                    if (pressedItem == this) pressedItem = null;
                    if (held) {
                        restorePressScale();
                        widgetMenu(item);
                    }
                    return held;
                case MotionEvent.ACTION_CANCEL:
                    HomePager.this.removeCallbacks(longPressTask);
                    return false;
            }
            return false;
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int cw = r - l;
            int ch = b - t;
            if (big != null) {
                int in = T.dp(6);
                big.layout(in, in, in + big.getMeasuredWidth(), in + big.getMeasuredHeight());
                minusTarget.layout(0, 0, T.dp(48), T.dp(48));
                if (item.widget != 0) {
                    final int id = item.widget, bw = big.getMeasuredWidth(), bh = big.getMeasuredHeight();
                    post(() -> kit.sized(id, bw, bh));
                }
                return;
            }
            int iconPx = T.dp(60);
            int gap = T.dp(6);
            int labelH = showLabels ? T.dp(18) : 0;
            int totalH = iconPx + (showLabels ? (gap + labelH) : 0);
            int topY = Math.max(T.dp(4), (ch - totalH) / 2);
            int iconL = (cw - iconPx) / 2;

            iconFrame.layout(iconL, topY, iconL + iconPx, topY + iconPx);

            int lbTop = topY + iconPx + gap;
            label.layout(T.dp(2), lbTop, cw - T.dp(2), lbTop + T.dp(18));

            int bw = badge.getMeasuredWidth();
            int bh = badge.getMeasuredHeight();
            int bRight = Math.min(cw, iconL + iconPx + T.dp(6));
            int bTop = Math.max(0, topY - T.dp(5));
            badge.layout(bRight - bw, bTop, bRight, bTop + bh);

            int hitPx = T.dp(48);
            int mLeft = Math.max(0, iconL - T.dp(10));
            int mTop = Math.max(0, topY - T.dp(10));
            minusTarget.layout(mLeft, mTop, Math.min(cw, mLeft + hitPx), Math.min(ch, mTop + hitPx));
        }

        void bind(Item it, int dataPage) {
            this.item = it;
            this.dataPage = dataPage;
            if (it == null) return;

            if (it.big()) {
                iconFrame.setVisibility(INVISIBLE);
                label.setVisibility(INVISIBLE);
                badge.setVisibility(INVISIBLE);
                String name = kit.name(it.widget, it.card);
                setContentDescription(name);
                minusTarget.setContentDescription("Remove " + name);
                View v = isOverlay ? null : kit.view(it.widget, it.card);
                if (v != big) {
                    if (big != null) removeView(big);
                    big = v;
                    detachFromParent(v);
                    addView(v, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
                    if (it.card != null) kit.revive(it.card);
                }
                return;
            }
            iconFrame.setVisibility(VISIBLE);

            if (it.isFolder) {
                appIcon.setVisibility(INVISIBLE);
                folderPreview.setVisibility(VISIBLE);
                folderPreview.setApps(it.apps);
                label.setText(it.name);
                setContentDescription(it.name);
                minusTarget.setContentDescription("Remove " + it.name);
            } else {
                folderPreview.setVisibility(INVISIBLE);
                appIcon.setVisibility(VISIBLE);
                App app = host.app(it.key);
                appIcon.setIcon(app != null ? app.icon : null);
                String title = app != null ? app.label : "";
                label.setText(title);
                setContentDescription(title);
                minusTarget.setContentDescription("Remove " + title);
            }

            label.setVisibility(showLabels ? VISIBLE : INVISIBLE);
            if (isOverlay) {
                badge.setVisibility(INVISIBLE);
                minusTarget.setVisibility(INVISIBLE);
            } else {
                updateBadge();
            }
        }

        void updateBadge() {
            if (isOverlay || item == null || item.big()) return;
            int count = 0;
            if (item.isFolder) {
                Set<String> pkgs = new HashSet<>();
                for (int i = 0; i < item.apps.size(); i++) {
                    App a = host.app(item.apps.get(i));
                    if (a != null && pkgs.add(a.pkg)) {
                        count += Math.max(0, NoticeService.count(a.pkg));
                    }
                }
            } else {
                App a = host.app(item.key);
                if (a != null) count = Math.max(0, NoticeService.count(a.pkg));
            }
            if (count > 0) {
                badge.setText(count > 99 ? "99+" : String.valueOf(count));
                badge.setVisibility(VISIBLE);
            } else {
                badge.setVisibility(INVISIBLE);
            }
        }

        void setEditing(boolean on, boolean animate) {
            if (isOverlay) return;
            if (on) {
                minusTarget.setVisibility(VISIBLE);
                minusTarget.setClickable(true);
                if (animate && motionEnabled) {
                    minusTarget.setScaleX(0.5f);
                    minusTarget.setScaleY(0.5f);
                    minusTarget.setAlpha(0f);
                    minusTarget.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).setInterpolator(T.OUT).start();
                } else {
                    minusTarget.setScaleX(1f);
                    minusTarget.setScaleY(1f);
                    minusTarget.setAlpha(1f);
                }
            } else {
                minusTarget.setClickable(false);
                if (animate && motionEnabled && minusTarget.getVisibility() == VISIBLE) {
                    minusTarget.animate().scaleX(0.5f).scaleY(0.5f).alpha(0f).setDuration(180).setInterpolator(T.OUT)
                            .withEndAction(new Runnable() {
                                @Override public void run() {
                                    if (!editing) minusTarget.setVisibility(INVISIBLE);
                                }
                            }).start();
                } else {
                    minusTarget.setVisibility(INVISIBLE);
                }
            }
        }

        void restorePressScale() {
            animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).setInterpolator(T.OUT).start();
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (isOverlay || item == null) return false;
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    cellDownX = ev.getX();
                    cellDownY = ev.getY();
                    pressedItem = this;
                    longPressFired = false;
                    if (!editing) {
                        if (!item.big()) animate().scaleX(0.94f).scaleY(0.94f).alpha(0.84f).setDuration(90).setInterpolator(T.OUT).start();
                        HomePager.this.removeCallbacks(longPressTask);
                        HomePager.this.postDelayed(longPressTask, LONG_PRESS_MS);
                    }
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (!longPressFired && !editing) {
                        if (Math.hypot(ev.getX() - cellDownX, ev.getY() - cellDownY) > touchSlop) {
                            HomePager.this.removeCallbacks(longPressTask);
                            restorePressScale();
                        }
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                    HomePager.this.removeCallbacks(longPressTask);
                    boolean wasLong = longPressFired;
                    longPressFired = false;
                    if (pressedItem == this) pressedItem = null;
                    restorePressScale();

                    if (item.big()) {
                        if (wasLong || editing && Math.hypot(ev.getX() - cellDownX, ev.getY() - cellDownY) <= touchSlop) widgetMenu(item);
                        return true;
                    }
                    if (wasLong) {
                        if (!item.isFolder) {
                            App app = host.app(item.key);
                            if (app != null) host.menu(app, this);
                        } else {
                            startEditing();
                        }
                    } else if (Math.hypot(ev.getX() - cellDownX, ev.getY() - cellDownY) <= touchSlop) {
                        if (item.isFolder) {
                            T.tick(this);
                            openFolder(item);
                        } else if (!editing) {
                            App app = host.app(item.key);
                            if (app != null) {
                                T.tick(this);
                                host.launch(app, this);
                            }
                        }
                    }
                    return true;

                case MotionEvent.ACTION_CANCEL:
                    HomePager.this.removeCallbacks(longPressTask);
                    if (pressedItem == this) pressedItem = null;
                    longPressFired = false;
                    if (gesture != GESTURE_DRAGGING || draggedOriginView != this) {
                        restorePressScale();
                    }
                    return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    // ---- Lightweight App Icon View (zero requestLayout on bind, zero allocation in onDraw) ----

    private static final class IconView extends View {
        private Drawable icon;
        private final Drawable placeholder;
        private final Rect savedBounds = new Rect();
        private final Rect drawRect = new Rect();

        IconView(Context c) {
            super(c);
            this.placeholder = T.plate(16);
        }

        void setIcon(Drawable d) {
            if (icon != d) {
                icon = d;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            Drawable d = icon != null ? icon : placeholder;
            d.copyBounds(savedBounds);
            drawRect.set(0, 0, w, h);
            d.setBounds(drawRect);
            d.draw(canvas);
            d.setBounds(savedBounds);
        }
    }

    // ---- 3x3 Folder Mini-Icon Preview (zero allocation in onDraw) ----

    private final class FolderPreviewView extends View {
        private List<String> keys;
        private final Rect savedBounds = new Rect();
        private final Rect drawRect = new Rect();
        private final RectF fallbackRect = new RectF();
        private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float fallbackRadius;

        FolderPreviewView(Context c) {
            super(c);
            setBackground(T.plate(16));
            fallbackPaint.setColor(T.RAISED);
            fallbackRadius = T.dp(3);
        }

        void setApps(List<String> keys) {
            this.keys = keys;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (keys == null || keys.isEmpty()) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            int pad = T.dp(6);
            int gap = T.dp(3);
            int innerW = w - pad * 2;
            int innerH = h - pad * 2;
            int miniW = Math.max(1, (innerW - gap * 2) / 3);
            int miniH = Math.max(1, (innerH - gap * 2) / 3);
            int count = Math.min(9, keys.size());

            for (int i = 0; i < count; i++) {
                int col = i % 3;
                int row = i / 3;
                int left = pad + col * (miniW + gap);
                int top = pad + row * (miniH + gap);
                App a = host.app(keys.get(i));
                Drawable d = a != null ? a.icon : null;
                if (d != null) {
                    d.copyBounds(savedBounds);
                    drawRect.set(left, top, left + miniW, top + miniH);
                    d.setBounds(drawRect);
                    d.draw(canvas);
                    d.setBounds(savedBounds);
                } else {
                    fallbackRect.set(left, top, left + miniW, top + miniH);
                    canvas.drawRoundRect(fallbackRect, fallbackRadius, fallbackRadius, fallbackPaint);
                }
            }
        }
    }

    // ---- Page Dots Indicator (zero allocation in onDraw) ----

    private final class PageDotsView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pill = new RectF();
        private final float dotDia;
        private final float activeW;
        private final float gap;
        private float progress = 1f;

        PageDotsView(Context c) {
            super(c);
            this.dotDia = T.dp(6);
            this.activeW = T.dp(18);
            this.gap = T.dp(7);
            setContentDescription("Pages");
        }

        void setProgress(float p) {
            if (Math.abs(p - progress) > 0.001f) {
                progress = p;
                invalidate();
            }
        }

        @Override public boolean onTouchEvent(MotionEvent ev) {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP && gesture == GESTURE_NONE) {
                int n = pageCount();
                if (n > 1) {
                    float mid = getWidth() * 0.5f;
                    int next = ev.getX() < mid ? Math.max(0, currentPage - 1) : Math.min(n - 1, currentPage + 1);
                    if (next != currentPage) {
                        T.tick(this);
                        springToPage(next, 0f);
                    }
                }
                return true;
            }
            return ev.getActionMasked() == MotionEvent.ACTION_DOWN;
        }

        @Override protected void onDraw(Canvas canvas) {
            int n = pageCount();
            if (n <= 0) return;
            float clamped = Math.max(0f, Math.min(n - 1, progress));

            float totalW = (n - 1) * dotDia + activeW + Math.max(0, n - 1) * gap;
            float x = (getWidth() - totalW) * 0.5f;
            float cy = getHeight() * 0.5f;
            float r = dotDia * 0.5f;

            for (int i = 0; i < n; i++) {
                float dist = Math.abs(i - clamped);
                float t = Math.max(0f, 1f - dist);
                float w = dotDia + (activeW - dotDia) * t;
                paint.setColor(blendColor(T.alpha(T.DIM, 0.42f), T.CRIMSON, t));
                pill.set(x, cy - r, x + w, cy + r);
                canvas.drawRoundRect(pill, r, r, paint);
                x += w + gap;
            }
        }

        private int blendColor(int c0, int c1, float t) {
            int a0 = (c0 >>> 24) & 0xFF, r0 = (c0 >>> 16) & 0xFF, g0 = (c0 >>> 8) & 0xFF, b0 = c0 & 0xFF;
            int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
            int a = Math.round(a0 + (a1 - a0) * t);
            int r = Math.round(r0 + (r1 - r0) * t);
            int g = Math.round(g0 + (g1 - g0) * t);
            int b = Math.round(b0 + (b1 - b0) * t);
            return (a << 24) | (r << 16) | (g << 8) | b;
        }
    }
}
