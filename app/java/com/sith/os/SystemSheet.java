package com.sith.os;

import android.app.NotificationManager;
import android.app.UiModeManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.Formatter;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** Sith Settings: the phone's full settings app in the Sith OS look, iOS grouped style. */
final class SystemSheet extends FrameLayout implements Live {
    private static final String ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String PERM_WRITE_SECURE = "android.permission.WRITE_SECURE_SETTINGS";
    private static final String ADGUARD_DNS = "dns.adguard-dns.com";

    private final Context c;
    private final Host h;
    private final Toggles toggles;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Page> stack = new ArrayList<>();
    private final List<SearchItem> searchIndex = new ArrayList<>();
    private final LruCache<String, Drawable> iconCache = new LruCache<>(64);
    private final Map<String, String> sizeCache = new HashMap<>();

    private ExecutorService bg;
    private volatile boolean shown;
    private volatile int bgGen;

    private BroadcastReceiver sysReceiver;
    private ContentObserver settingsObserver;
    private final Runnable debouncedRefresh = new Runnable() {
        @Override public void run() {
            if (shown) refreshAll();
        }
    };

    // Root views
    private LinearLayout rootView;
    private EditText searchInput;
    private View searchClear;
    private LinearLayout rootContent;
    private LinearLayout searchResultsBox;
    private LinearLayout searchResultsList;
    private TextView searchEmpty;

    // Device card views
    private TextView devBattery;
    private TextView devStorageText;
    private View devStorageFill;

    // Root row summaries
    private TextView sumDisplay, sumSound, sumBattery, sumMotion, sumNetwork, sumStorage, sumApps, sumDeveloper;
    private TextView sumWifi, sumBt, sumLocation;

    // Live cached device stats
    private int batteryPct = -1;
    private String batteryStatusText = "Unknown";
    private String batteryPlugText = "";
    private float batteryTempC = Float.NaN;
    private String batteryHealthText = "Unknown";
    private int batteryVoltageMv = 0;

    private boolean storageLoaded;
    private long storageUsed;
    private long storageTotal;
    private long storageAvail;
    private int installedAppCount = -1;

    // Active apps page hook so onApps() refreshes it cleanly
    private AppsPageState activeAppsPage;

    SystemSheet(Context c, Host h) {
        super(c);
        this.c = c;
        this.h = h;
        this.toggles = new Toggles(c, h);
        setBackgroundColor(T.VOID);
        setClickable(true);
        setFocusable(true);
        buildRoot();
        buildSearchIndex();
        addView(rootView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @Override public void onShow() {
        if (shown) {
            refreshAll();
            return;
        }
        shown = true;
        bgGen++;
        bg = Executors.newSingleThreadExecutor();
        toggles.watch(new Runnable() {
            @Override public void run() { scheduleRefresh(); }
        });
        registerReceivers();
        readStickyBattery();
        loadStorageAsync();
        loadAppCountAsync();
        refreshAll();
    }

    @Override public void onHide() {
        if (!shown) return;
        shown = false;
        bgGen++;
        hideKeyboard();
        main.removeCallbacksAndMessages(null);
        toggles.unwatch();
        unregisterReceivers();
        if (bg != null) {
            bg.shutdownNow();
            bg = null;
        }
    }

    @Override public void onApps() {
        sizeCache.clear();
        if (!shown) return;
        loadAppCountAsync();
        if (activeAppsPage != null) activeAppsPage.reload();
        refreshRoot();
    }

    /** Closes the top inner page with a slide-out animation; returns true if a page was closed. */
    boolean back() {
        if (stack.isEmpty()) return false;
        popPage();
        return true;
    }

    private void runBg(final Runnable task) {
        final ExecutorService exec = bg;
        final int gen = bgGen;
        if (exec == null || exec.isShutdown() || !shown) return;
        try {
            exec.execute(new Runnable() {
                @Override public void run() {
                    if (gen != bgGen || !shown) return;
                    task.run();
                }
            });
        } catch (RejectedExecutionException ignored) {}
    }

    private void postMain(final int gen, final Runnable r) {
        main.post(new Runnable() {
            @Override public void run() {
                if (gen != bgGen || !shown) return;
                r.run();
            }
        });
    }

    private void scheduleRefresh() {
        if (!shown) return;
        main.removeCallbacks(debouncedRefresh);
        main.postDelayed(debouncedRefresh, 90);
    }

    private void registerReceivers() {
        sysReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                if (!shown || intent == null) return;
                if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                    parseBatteryIntent(intent);
                }
                scheduleRefresh();
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(ACTION_VOLUME_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                c.registerReceiver(sysReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                c.registerReceiver(sysReceiver, f);
            }
        } catch (RuntimeException ignored) {}

        settingsObserver = new ContentObserver(main) {
            @Override public void onChange(boolean selfChange) {
                scheduleRefresh();
            }
        };
        ContentResolver cr = c.getContentResolver();
        try {
            cr.registerContentObserver(Settings.System.CONTENT_URI, true, settingsObserver);
            cr.registerContentObserver(Settings.Global.CONTENT_URI, true, settingsObserver);
            cr.registerContentObserver(Settings.Secure.CONTENT_URI, true, settingsObserver);
        } catch (RuntimeException ignored) {}
    }

    private void unregisterReceivers() {
        if (sysReceiver != null) {
            try { c.unregisterReceiver(sysReceiver); } catch (IllegalArgumentException ignored) {}
            sysReceiver = null;
        }
        if (settingsObserver != null) {
            try { c.getContentResolver().unregisterContentObserver(settingsObserver); } catch (RuntimeException ignored) {}
            settingsObserver = null;
        }
    }

    private void readStickyBattery() {
        try {
            Intent bi = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) parseBatteryIntent(bi);
        } catch (RuntimeException ignored) {}
    }

    private void parseBatteryIntent(Intent bi) {
        int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) batteryPct = Math.round(level * 100f / scale);

        int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN);
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING: batteryStatusText = "Charging"; break;
            case BatteryManager.BATTERY_STATUS_FULL: batteryStatusText = "Full"; break;
            case BatteryManager.BATTERY_STATUS_DISCHARGING: batteryStatusText = "On battery"; break;
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: batteryStatusText = "Not charging"; break;
            default: batteryStatusText = "Unknown"; break;
        }

        int plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if ((plugged & BatteryManager.BATTERY_PLUGGED_AC) != 0) batteryPlugText = "AC";
        else if ((plugged & BatteryManager.BATTERY_PLUGGED_USB) != 0) batteryPlugText = "USB";
        else if ((plugged & BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) batteryPlugText = "Wireless";
        else batteryPlugText = "";

        int temp = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
        batteryTempC = temp != Integer.MIN_VALUE ? temp / 10f : Float.NaN;

        int health = bi.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN);
        switch (health) {
            case BatteryManager.BATTERY_HEALTH_GOOD: batteryHealthText = "Good"; break;
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: batteryHealthText = "Overheat"; break;
            case BatteryManager.BATTERY_HEALTH_DEAD: batteryHealthText = "Dead"; break;
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: batteryHealthText = "Over voltage"; break;
            case BatteryManager.BATTERY_HEALTH_COLD: batteryHealthText = "Cold"; break;
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE: batteryHealthText = "Failure"; break;
            default: batteryHealthText = "Unknown"; break;
        }

        batteryVoltageMv = bi.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
    }

    private void loadStorageAsync() {
        final int gen = bgGen;
        runBg(new Runnable() {
            @Override public void run() {
                try {
                    StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
                    final long total = sf.getTotalBytes();
                    final long avail = sf.getAvailableBytes();
                    final long used = Math.max(0L, total - avail);
                    postMain(gen, new Runnable() {
                        @Override public void run() {
                            storageTotal = total;
                            storageAvail = avail;
                            storageUsed = used;
                            storageLoaded = true;
                            refreshAll();
                        }
                    });
                } catch (RuntimeException ignored) {}
            }
        });
    }

    private void loadAppCountAsync() {
        final int gen = bgGen;
        runBg(new Runnable() {
            @Override public void run() {
                try {
                    List<ApplicationInfo> list = c.getPackageManager().getInstalledApplications(0);
                    final int count = list != null ? list.size() : 0;
                    postMain(gen, new Runnable() {
                        @Override public void run() {
                            installedAppCount = count;
                            refreshRoot();
                        }
                    });
                } catch (RuntimeException ignored) {}
            }
        });
    }

    private void refreshAll() {
        refreshRoot();
        if (!stack.isEmpty()) {
            stack.get(stack.size() - 1).refresh();
        }
    }

    // -------------------------------------------------------------------------
    // Root Page
    // -------------------------------------------------------------------------

    private void buildRoot() {
        rootView = new LinearLayout(c);
        rootView.setOrientation(LinearLayout.VERTICAL);
        rootView.setBackgroundColor(T.VOID);
        rootView.setPadding(0, h.insetTop(), 0, 0);

        // Header bar: large T.heading "Settings" + close button
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(T.dp(16), T.dp(12), T.dp(8), T.dp(8));

        TextView title = T.heading(c, "Settings", 26);
        header.addView(title, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        View closeBtn = iconButton("close", T.DIM, "Close settings", new Runnable() {
            @Override public void run() {
                hideKeyboard();
                h.dismiss();
            }
        });
        header.addView(closeBtn);
        rootView.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Search bar
        LinearLayout searchBar = new LinearLayout(c);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackground(T.round(T.CARD, 18, T.LINE));
        searchBar.setMinimumHeight(T.dp(48));
        searchBar.setPadding(T.dp(14), 0, T.dp(4), 0);

        ImageView searchIcon = new ImageView(c);
        searchIcon.setImageDrawable(new Glyph("search", T.DIM));
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        siLp.rightMargin = T.dp(10);
        searchBar.addView(searchIcon, siLp);

        searchInput = new EditText(c);
        searchInput.setBackground(null);
        searchInput.setTypeface(T.body());
        searchInput.setTextSize(14);
        searchInput.setTextColor(T.INK);
        searchInput.setHint("Search settings");
        searchInput.setHintTextColor(T.DIM);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setPadding(0, T.dp(10), 0, T.dp(10));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                applySearch(s == null ? "" : s.toString());
            }
        });
        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    hideKeyboard();
                    return true;
                }
                return false;
            }
        });
        searchBar.addView(searchInput, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        searchClear = iconButton("close", T.DIM, "Clear search", new Runnable() {
            @Override public void run() {
                searchInput.setText("");
                hideKeyboard();
            }
        });
        searchClear.setVisibility(View.GONE);
        searchBar.addView(searchClear);

        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sbLp.setMargins(T.dp(16), T.dp(4), T.dp(16), T.dp(12));
        rootView.addView(searchBar, sbLp);

        // Scrollable body
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);

        LinearLayout scrollInner = new LinearLayout(c);
        scrollInner.setOrientation(LinearLayout.VERTICAL);
        scrollInner.setPadding(T.dp(16), T.dp(4), T.dp(16), h.insetBottom() + T.dp(28));

        // Search results container (hidden when query is empty)
        searchResultsBox = new LinearLayout(c);
        searchResultsBox.setOrientation(LinearLayout.VERTICAL);
        searchResultsBox.setVisibility(View.GONE);

        LinearLayout searchCard = makeGroupCard();
        searchResultsList = searchCard;
        searchResultsBox.addView(searchCard, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        searchEmpty = T.text(c, "No matching settings", 14, T.DIM);
        searchEmpty.setGravity(Gravity.CENTER);
        searchEmpty.setPadding(T.dp(16), T.dp(32), T.dp(16), T.dp(32));
        searchEmpty.setVisibility(View.GONE);
        searchResultsBox.addView(searchEmpty, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scrollInner.addView(searchResultsBox, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Normal root content
        rootContent = new LinearLayout(c);
        rootContent.setOrientation(LinearLayout.VERTICAL);

        // Device card
        rootContent.addView(buildDeviceCard());

        // Group 1: Sith OS controls (inner pages)
        addSectionHeader(rootContent, "Device");
        LinearLayout gDevice = makeGroupCard();
        sumDisplay = addPageRow(gDevice, "sun", "Display", "", new Runnable() {
            @Override public void run() { openPage(buildDisplayPage()); }
        });
        addGroupDivider(gDevice);
        sumSound = addPageRow(gDevice, "sound", "Sound", "", new Runnable() {
            @Override public void run() { openPage(buildSoundPage()); }
        });
        addGroupDivider(gDevice);
        sumBattery = addPageRow(gDevice, "battery", "Battery", "", new Runnable() {
            @Override public void run() { openPage(buildBatteryPage()); }
        });
        addGroupDivider(gDevice);
        sumMotion = addPageRow(gDevice, "bolt", "Motion", "", new Runnable() {
            @Override public void run() { openPage(buildMotionPage()); }
        });
        addGroupDivider(gDevice);
        sumNetwork = addPageRow(gDevice, "wifi", "Network", "", new Runnable() {
            @Override public void run() { openPage(buildNetworkPage()); }
        });
        addGroupDivider(gDevice);
        sumStorage = addPageRow(gDevice, "folder", "Storage", "", new Runnable() {
            @Override public void run() { openPage(buildStoragePage()); }
        });
        addGroupDivider(gDevice);
        sumApps = addPageRow(gDevice, "grid", "Apps", "", new Runnable() {
            @Override public void run() { openPage(buildAppsPage()); }
        });
        addGroupDivider(gDevice);
        sumDeveloper = addPageRow(gDevice, "terminal", "Developer", "", new Runnable() {
            @Override public void run() { openPage(buildDeveloperPage()); }
        });
        rootContent.addView(gDevice);

        // Group 2: Sith OS launcher settings
        addSectionHeader(rootContent, "Launcher");
        LinearLayout gSith = makeGroupCard();
        addPageRow(gSith, "edit", "Sith Forge", "Themes, fonts & lock", new Runnable() {
            @Override public void run() { h.show(new ForgeSheet(c, h), 'b'); }
        });
        addPageRow(gSith, "gear", "Sith OS", "Home, wallpaper & dock", new Runnable() {
            @Override public void run() { h.show(new SettingsSheet(c, h), 'b'); }
        });
        rootContent.addView(gSith);

        // Group 3: Connections (Android)
        addSectionHeader(rootContent, "Connections");
        LinearLayout gConn = makeGroupCard();
        sumWifi = addExternalRow(gConn, "wifi", "Wi-Fi passwords", "", Settings.ACTION_WIFI_SETTINGS);
        addGroupDivider(gConn);
        sumBt = addExternalRow(gConn, "bluetooth", "Bluetooth pairing", "", Settings.ACTION_BLUETOOTH_SETTINGS);
        addGroupDivider(gConn);
        sumLocation = addExternalRow(gConn, "location", "Location", "", Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        rootContent.addView(gConn);

        // Group 4: Security & privacy (Android)
        addSectionHeader(rootContent, "Security & privacy");
        LinearLayout gSec = makeGroupCard();
        addExternalRow(gSec, "pin", "Lock screen & fingerprints", "", biometricActions());
        addGroupDivider(gSec);
        addExternalRow(gSec, "check", "Security", "", Settings.ACTION_SECURITY_SETTINGS);
        addGroupDivider(gSec);
        addExternalRow(gSec, "info", "Permissions & privacy", "", Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS);
        addGroupDivider(gSec);
        addExternalRow(gSec, "edit", "Accounts", "", Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_ADD_ACCOUNT);
        rootContent.addView(gSec);

        // Group 5: System (Android)
        addSectionHeader(rootContent, "System");
        LinearLayout gSys = makeGroupCard();
        addExternalRow(gSys, "plus", "Accessibility", "", Settings.ACTION_ACCESSIBILITY_SETTINGS);
        addGroupDivider(gSys);
        addExternalRow(gSys, "calendar", "Date & time", "", Settings.ACTION_DATE_SETTINGS);
        addGroupDivider(gSys);
        addExternalRow(gSys, "keyboard", "Language & input", "", Settings.ACTION_LOCALE_SETTINGS, Settings.ACTION_INPUT_METHOD_SETTINGS);
        addGroupDivider(gSys);
        addExternalRow(gSys, "bolt", "Software update", "", "android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS);
        addGroupDivider(gSys);
        addExternalRow(gSys, "bell", "Emergency", "", "android.settings.EMERGENCY_SETTINGS", "android.settings.SAFETY_CENTER", Settings.ACTION_SETTINGS);
        addGroupDivider(gSys);
        addExternalRow(gSys, "info", "About phone", deviceModelName(), Settings.ACTION_DEVICE_INFO_SETTINGS);
        rootContent.addView(gSys);

        // Final group: All Android settings (must be the last row)
        addSectionHeader(rootContent, "More");
        LinearLayout gAll = makeGroupCard();
        addExternalRow(gAll, "gear", "All Android settings", "", Settings.ACTION_SETTINGS);
        rootContent.addView(gAll);

        scrollInner.addView(rootContent, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroll.addView(scrollInner, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        rootView.addView(scroll, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
    }

    private View buildDeviceCard() {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(18), T.dp(16), T.dp(18), T.dp(16));

        // Top row: model + battery pill
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView model = T.text(c, deviceModelName(), 17, T.INK);
        left.addView(model);

        String androidLine = "Android " + Build.VERSION.RELEASE;
        if (!TextUtils.isEmpty(Build.VERSION.SECURITY_PATCH)) {
            androidLine += " · Patch " + Build.VERSION.SECURITY_PATCH;
        }
        TextView ver = T.text(c, androidLine, 12, T.DIM);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        vLp.topMargin = T.dp(3);
        left.addView(ver, vLp);

        top.addView(left, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        // Battery pill
        LinearLayout batPill = new LinearLayout(c);
        batPill.setOrientation(LinearLayout.HORIZONTAL);
        batPill.setGravity(Gravity.CENTER_VERTICAL);
        batPill.setBackground(T.round(T.RAISED, 14, T.LINE));
        batPill.setPadding(T.dp(10), T.dp(6), T.dp(10), T.dp(6));

        ImageView batIcon = new ImageView(c);
        batIcon.setImageDrawable(new Glyph("battery", T.CRIMSON));
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(T.dp(15), T.dp(15));
        biLp.rightMargin = T.dp(6);
        batPill.addView(batIcon, biLp);

        devBattery = T.text(c, "--%", 12, T.INK);
        batPill.addView(devBattery);
        T.tap(batPill, new Runnable() {
            @Override public void run() { openPage(buildBatteryPage()); }
        });
        top.addView(batPill);
        card.addView(top);

        // Storage bar
        devStorageText = T.text(c, "Checking storage...", 12, T.DIM);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stLp.topMargin = T.dp(14);
        card.addView(devStorageText, stLp);

        FrameLayout track = new FrameLayout(c);
        track.setBackground(T.round(T.RAISED, 4, T.LINE));
        devStorageFill = new View(c);
        devStorageFill.setBackground(T.hot(4));
        devStorageFill.setPivotX(0f);
        devStorageFill.setScaleX(0f);
        track.addView(devStorageFill, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(7));
        trLp.topMargin = T.dp(6);
        card.addView(track, trLp);

        T.tap(card, new Runnable() {
            @Override public void run() { openPage(buildStoragePage()); }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = T.dp(4);
        card.setLayoutParams(lp);
        return card;
    }

    private void refreshRoot() {
        // Device card battery
        if (devBattery != null) {
            String bat = batteryPct >= 0 ? (batteryPct + "%") : "--%";
            if ("Charging".equals(batteryStatusText)) bat += " · Charging";
            devBattery.setText(bat);
        }
        // Device card storage
        if (devStorageText != null) {
            if (storageLoaded && storageTotal > 0) {
                String used = Formatter.formatShortFileSize(c, storageUsed);
                String total = Formatter.formatShortFileSize(c, storageTotal);
                devStorageText.setText(used + " of " + total + " used");
                float frac = Math.max(0.02f, Math.min(1f, (float) storageUsed / (float) storageTotal));
                devStorageFill.setScaleX(frac);
            } else {
                devStorageText.setText("Calculating storage...");
            }
        }

        // Summaries
        if (sumDisplay != null) {
            int br = toggles.brightness();
            boolean auto = isAdaptiveBrightness();
            sumDisplay.setText(br + "%" + (auto ? " · Auto" : ""));
        }
        if (sumSound != null) {
            if (isDndOn()) sumSound.setText("Do Not Disturb");
            else sumSound.setText(ringerModeLabel(getRingerMode()));
        }
        if (sumBattery != null) {
            String s = batteryPct >= 0 ? (batteryPct + "%") : "";
            if (isPowerSaveMode()) s = s.isEmpty() ? "Saver on" : (s + " · Saver");
            sumBattery.setText(s);
        }
        if (sumMotion != null) {
            sumMotion.setText(motionSummary());
        }
        if (sumNetwork != null) {
            String ws = toggles.state("wifi");
            String dns = privateDnsShortLabel();
            sumNetwork.setText(TextUtils.isEmpty(ws) ? dns : (ws + " · " + dns));
        }
        if (sumStorage != null) {
            if (storageLoaded && storageTotal > 0) {
                sumStorage.setText(Formatter.formatShortFileSize(c, storageAvail) + " free");
            } else {
                sumStorage.setText("");
            }
        }
        if (sumApps != null) {
            int count = installedAppCount > 0 ? installedAppCount : h.apps().size();
            sumApps.setText(count > 0 ? (count + " installed") : "");
        }
        if (sumDeveloper != null) {
            sumDeveloper.setText(isWirelessAdbOn() ? "ADB on" : "ADB off");
        }
        if (sumWifi != null) sumWifi.setText(toggles.state("wifi"));
        if (sumBt != null) sumBt.setText(toggles.state("bluetooth"));
        if (sumLocation != null) sumLocation.setText(toggles.state("location"));
    }

    // -------------------------------------------------------------------------
    // Search Index & Filtering
    // -------------------------------------------------------------------------

    private void buildSearchIndex() {
        searchIndex.clear();
        final Runnable openDisplay = new Runnable() { @Override public void run() { openPage(buildDisplayPage()); } };
        final Runnable openSound = new Runnable() { @Override public void run() { openPage(buildSoundPage()); } };
        final Runnable openBattery = new Runnable() { @Override public void run() { openPage(buildBatteryPage()); } };
        final Runnable openMotion = new Runnable() { @Override public void run() { openPage(buildMotionPage()); } };
        final Runnable openNetwork = new Runnable() { @Override public void run() { openPage(buildNetworkPage()); } };
        final Runnable openDeveloper = new Runnable() { @Override public void run() { openPage(buildDeveloperPage()); } };
        final Runnable openApps = new Runnable() { @Override public void run() { openPage(buildAppsPage()); } };
        final Runnable openStorage = new Runnable() { @Override public void run() { openPage(buildStoragePage()); } };
        final Runnable openSith = new Runnable() { @Override public void run() { h.show(new SettingsSheet(c, h), 'b'); } };

        // Display & its controls
        addSearch("Display", "Page", "sun", "screen brightness light theme font timeout rotate saver", false, openDisplay);
        addSearch("Brightness", "Display", "sun", "screen light dim nits backlight luminance", false, openDisplay);
        addSearch("Adaptive brightness", "Display", "sun", "auto brightness automatic ambient light sensor", false, openDisplay);
        addSearch("Screen timeout", "Display", "sun", "sleep lock off delay idle seconds minutes", false, openDisplay);
        addSearch("Auto-rotate", "Display", "rotate", "rotation orientation portrait landscape screen", false, openDisplay);
        addSearch("Dark theme", "Display", "moon", "dark mode night theme black appearance ui", false, openDisplay);
        addSearch("Font scale", "Display", "edit", "text size font size large small reading zoom", false, openDisplay);
        addSearch("Screen saver", "Display", "moon", "dream daydream clock charging screensaver", true,
                actionRunnable(Settings.ACTION_DREAM_SETTINGS));

        // Sound & its controls
        addSearch("Sound", "Page", "sound", "audio volume ringtone mute silent vibrate dnd", false, openSound);
        addSearch("Media volume", "Sound", "sound", "music video audio speaker slider loudness", false, openSound);
        addSearch("Ring volume", "Sound", "sound", "ringtone call phone ringer slider", false, openSound);
        addSearch("Alarm volume", "Sound", "bell", "clock wake timer alarm loudness", false, openSound);
        addSearch("Notification volume", "Sound", "bell", "alerts messages ping chimes", false, openSound);
        addSearch("Ring mode", "Sound", "sound", "silent vibrate mute normal ringer sound profile", false, openSound);
        addSearch("Do not disturb", "Sound", "dnd", "dnd focus quiet silence zen interruptions", false, openSound);
        addSearch("Vibrate on touch", "Sound", "sound", "haptics haptic feedback touch vibration", false, openSound);

        // Battery & its controls
        addSearch("Battery", "Page", "battery", "power charge percentage health temperature saver", false, openBattery);
        addSearch("Battery level & health", "Battery", "battery", "temperature celsius voltage charging status", false, openBattery);
        addSearch("Battery saver", "Battery", "battery", "low power mode saving extend endurance", false, openBattery);
        addSearch("Battery usage", "Battery", "battery", "drain screen on time apps power consumption", true,
                actionRunnable(Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS));

        // Motion & its controls
        addSearch("Motion", "Page", "bolt", "animations speed fast smooth transition window animator", false, openMotion);
        addSearch("Window animation scale", "Motion", "bolt", "speed motion fast off normal transitions", false, openMotion);
        addSearch("Transition animation scale", "Motion", "bolt", "speed motion fast off normal pages", false, openMotion);
        addSearch("Animator duration scale", "Motion", "bolt", "speed motion fast off normal developer", false, openMotion);

        // Network & its controls
        addSearch("Network", "Page", "wifi", "internet wifi dns adblock adguard panel wireless", false, openNetwork);
        addSearch("Wi-Fi state & panel", "Network", "wifi", "wireless lan hotspot signal internet", false, openNetwork);
        addSearch("Internet panel", "Network", "data", "quick panel mobile data wifi switch", true, new Runnable() {
            @Override public void run() { openInternetPanel(); }
        });
        addSearch("Private DNS", "Network", "wifi", "dns adguard adblock ad-blocking blocker doh hostname privacy", false, openNetwork);
        addSearch("VPN", "Network", "wifi", "virtual private network tunnel proxy", true,
                actionRunnable(Settings.ACTION_VPN_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS));
        addSearch("Airplane mode", "Network", "airplane", "flight offline radio cellular", true,
                actionRunnable(Settings.ACTION_AIRPLANE_MODE_SETTINGS));

        // Developer & its controls
        addSearch("Developer", "Page", "terminal", "adb wireless debugging stay awake charging", false, openDeveloper);
        addSearch("Wireless debugging", "Developer", "terminal", "adb wifi debugging port pair wireless", false, openDeveloper);
        addSearch("Stay awake while charging", "Developer", "bolt", "screen on plugged usb ac keep awake", false, openDeveloper);
        addSearch("Wireless debugging pairing", "Developer", "terminal", "sith power adb pair code", false, new Runnable() {
            @Override public void run() { h.show(new PowerSheet(c, h), 'b'); }
        });
        addSearch("Android developer options", "Developer", "terminal", "usb debugging oem unlock dev", true,
                actionRunnable(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));

        // Apps & Storage & Sith OS
        addSearch("Apps", "Page", "grid", "applications installed packages app info uninstall size permissions", false, openApps);
        addSearch("Default apps", "Apps", "grid", "browser launcher home sms phone assistant", true,
                actionRunnable(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS));
        addSearch("Storage", "Page", "folder", "space memory disk free used gigabytes files", false, openStorage);
        addSearch("Sith OS", "Launcher", "gear", "launcher home screen wallpaper dock icons theme terminal", false, openSith);

        // External Android pages
        addSearch("Wi-Fi passwords", "Android", "wifi", "wifi networks saved passwords connect ssid", true,
                actionRunnable(Settings.ACTION_WIFI_SETTINGS));
        addSearch("Bluetooth pairing", "Android", "bluetooth", "pair headphones earbuds speaker watch devices", true,
                actionRunnable(Settings.ACTION_BLUETOOTH_SETTINGS));
        addSearch("Location", "Android", "location", "gps positioning maps accuracy", true,
                actionRunnable(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        addSearch("Lock screen & fingerprints", "Android", "pin", "biometrics fingerprint face unlock pin pattern password screen lock", true,
                actionRunnable(biometricActions()));
        addSearch("Security", "Android", "check", "lock screen encryption find my device play protect", true,
                actionRunnable(Settings.ACTION_SECURITY_SETTINGS));
        addSearch("Permissions & privacy", "Android", "info", "camera microphone contacts permission manager privacy", true,
                actionRunnable(Settings.ACTION_PRIVACY_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS));
        addSearch("Accounts", "Android", "edit", "google samsung sync email passwords backup", true,
                actionRunnable(Settings.ACTION_SYNC_SETTINGS, Settings.ACTION_ADD_ACCOUNT));
        addSearch("Accessibility", "Android", "plus", "talkback captions magnification color contrast hearing vision", true,
                actionRunnable(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        addSearch("Date & time", "Android", "calendar", "clock timezone 24-hour automatic time", true,
                actionRunnable(Settings.ACTION_DATE_SETTINGS));
        addSearch("Language & input", "Android", "keyboard", "locale keyboard typing spellcheck region", true,
                actionRunnable(Settings.ACTION_LOCALE_SETTINGS, Settings.ACTION_INPUT_METHOD_SETTINGS));
        addSearch("Software update", "Android", "bolt", "system update firmware ota android version patch", true,
                actionRunnable("android.settings.SYSTEM_UPDATE_SETTINGS", Settings.ACTION_DEVICE_INFO_SETTINGS));
        addSearch("Emergency", "Android", "bell", "sos medical info safety alerts emergency contacts", true,
                actionRunnable("android.settings.EMERGENCY_SETTINGS", "android.settings.SAFETY_CENTER", Settings.ACTION_SETTINGS));
        addSearch("About phone", "Android", "info", "model imei build number serial hardware android version", true,
                actionRunnable(Settings.ACTION_DEVICE_INFO_SETTINGS));
        addSearch("All Android settings", "Android", "gear", "system settings samsung android full", true,
                actionRunnable(Settings.ACTION_SETTINGS));
    }

    private void addSearch(String title, String sub, String icon, String keywords, boolean external, Runnable action) {
        searchIndex.add(new SearchItem(title, sub, icon, keywords, external, action));
    }

    private void applySearch(String raw) {
        String q = raw.trim().toLowerCase(Locale.ROOT);
        searchClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
        if (q.isEmpty()) {
            searchResultsBox.setVisibility(View.GONE);
            rootContent.setVisibility(View.VISIBLE);
            return;
        }
        rootContent.setVisibility(View.GONE);
        searchResultsBox.setVisibility(View.VISIBLE);
        searchResultsList.removeAllViews();

        String[] tokens = q.split("\\s+");
        List<SearchItem> hits = new ArrayList<>();
        for (int i = 0; i < searchIndex.size(); i++) {
            SearchItem item = searchIndex.get(i);
            boolean match = true;
            for (int t = 0; t < tokens.length; t++) {
                if (!item.haystack.contains(tokens[t])) {
                    match = false;
                    break;
                }
            }
            if (match) hits.add(item);
        }

        if (hits.isEmpty()) {
            searchResultsList.setVisibility(View.GONE);
            searchEmpty.setVisibility(View.VISIBLE);
            return;
        }
        searchResultsList.setVisibility(View.VISIBLE);
        searchEmpty.setVisibility(View.GONE);

        for (int i = 0; i < hits.size(); i++) {
            if (i > 0) addGroupDivider(searchResultsList);
            final SearchItem item = hits.get(i);
            addRow(searchResultsList, item.icon, item.title, item.subtitle, item.external, new Runnable() {
                @Override public void run() {
                    hideKeyboard();
                    item.action.run();
                }
            });
        }
    }

    // -------------------------------------------------------------------------
    // Inner Page Navigation
    // -------------------------------------------------------------------------

    private void openPage(Page page) {
        hideKeyboard();
        final View prev = stack.isEmpty() ? rootView : stack.get(stack.size() - 1).view;
        stack.add(page);
        addView(page.view, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        float w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        page.view.setTranslationX(w);
        page.view.setAlpha(1f);
        page.view.animate().translationX(0f).setDuration(250).setInterpolator(T.OUT).start();
        prev.animate().translationX(-w * 0.22f).alpha(0.72f).setDuration(250).setInterpolator(T.OUT).start();
        page.refresh();
    }

    private void popPage() {
        if (stack.isEmpty()) return;
        hideKeyboard();
        final Page closing = stack.remove(stack.size() - 1);
        final View prev = stack.isEmpty() ? rootView : stack.get(stack.size() - 1).view;
        float w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;

        prev.animate().translationX(0f).alpha(1f).setDuration(220).setInterpolator(T.OUT).start();
        closing.view.animate().translationX(w).setDuration(220).setInterpolator(T.OUT).withEndAction(new Runnable() {
            @Override public void run() {
                removeView(closing.view);
                closing.onClosed();
            }
        }).start();
        refreshRoot();
    }

    private LinearLayout buildPageShell(String title, LinearLayout[] contentOut) {
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(T.VOID);
        page.setClickable(true);
        page.setFocusable(true);
        page.setPadding(0, h.insetTop(), 0, 0);

        // Top bar with back chevron and title
        LinearLayout topBar = new LinearLayout(c);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setMinimumHeight(T.dp(56));
        topBar.setPadding(T.dp(4), T.dp(4), T.dp(16), T.dp(4));

        View backBtn = iconButton("back", T.INK, "Back", new Runnable() {
            @Override public void run() { popPage(); }
        });
        topBar.addView(backBtn);

        TextView heading = T.heading(c, title, 20);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        hLp.leftMargin = T.dp(4);
        topBar.addView(heading, hLp);

        page.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        if (contentOut != null) {
            ScrollView sv = new ScrollView(c);
            sv.setVerticalScrollBarEnabled(false);
            sv.setClipToPadding(false);

            LinearLayout body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(T.dp(16), T.dp(8), T.dp(16), h.insetBottom() + T.dp(28));
            sv.addView(body, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            page.addView(sv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
            contentOut[0] = body;
        }
        return page;
    }

    // -------------------------------------------------------------------------
    // Page 1: Display
    // -------------------------------------------------------------------------

    private Page buildDisplayPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Display", out);
        LinearLayout body = out[0];

        final View writePermBanner = buildWriteSettingsBanner();
        body.addView(writePermBanner);

        // Brightness group
        addSectionHeader(body, "Brightness");
        LinearLayout gBright = makeGroupCard();

        final TextView brightVal = T.text(c, "0%", 13, T.DIM);
        final SithSlider brightSlider = new SithSlider(c, 0, 100);
        brightSlider.setOnSlideListener(new SithSlider.Listener() {
            @Override public void onSlide(int value, boolean fromUser, boolean finished) {
                if (!fromUser) return;
                if (!canWriteSettings()) {
                    if (finished) {
                        h.toast("Grant Modify system settings to change brightness");
                        openWriteSettingsPermission();
                    }
                    int real = toggles.brightness();
                    brightSlider.setValue(real, true);
                    brightVal.setText(real + "%");
                    return;
                }
                toggles.brightness(value);
                int real = toggles.brightness();
                brightVal.setText(real + "%");
                if (finished) brightSlider.setValue(real, true);
            }
        });
        gBright.addView(buildSliderRow("sun", "Screen brightness", brightVal, brightSlider));
        addGroupDivider(gBright);

        final SithSwitch adaptiveSw = new SithSwitch(c, "Adaptive brightness");
        final TextView adaptiveSub = T.text(c, "", 12, T.DIM);
        gBright.addView(buildSwitchRow("Adaptive brightness", adaptiveSub, adaptiveSw, new Runnable() {
            @Override public void run() {
                boolean target = !isAdaptiveBrightness();
                writeSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE,
                        target ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                boolean real = isAdaptiveBrightness();
                adaptiveSw.setChecked(real, true);
                adaptiveSub.setText(real ? "Adjusts to ambient light" : "Manual brightness");
            }
        }));
        body.addView(gBright);

        // Screen group: timeout, auto-rotate, dark theme
        addSectionHeader(body, "Screen");
        LinearLayout gScreen = makeGroupCard();

        final TextView timeoutVal = T.text(c, "", 12, T.DIM);
        final int[] timeoutMs = {15000, 30000, 60000, 120000, 300000, 600000, 1800000};
        final String[] timeoutLabels = {"15s", "30s", "1m", "2m", "5m", "10m", "30m"};
        final PillGroup timeoutPills = new PillGroup(c, timeoutLabels, new PillGroup.OnPick() {
            @Override public void onPick(int index) {
                writeSystemInt(Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs[index]);
                refreshAll();
            }
        });
        gScreen.addView(buildPillsRow("Screen timeout", timeoutVal, timeoutPills));
        addGroupDivider(gScreen);

        final SithSwitch rotateSw = new SithSwitch(c, "Auto-rotate");
        final TextView rotateSub = T.text(c, "", 12, T.DIM);
        gScreen.addView(buildSwitchRow("Auto-rotate screen", rotateSub, rotateSw, new Runnable() {
            @Override public void run() {
                if (!canWriteSettings()) {
                    h.toast("Grant Modify system settings to change rotation");
                    openWriteSettingsPermission();
                    rotateSw.setChecked(isAutoRotate(), true);
                    return;
                }
                toggles.toggle("rotate");
                boolean real = isAutoRotate();
                rotateSw.setChecked(real, true);
                rotateSub.setText(real ? "Rotates with phone" : "Locked to current orientation");
            }
        }));
        addGroupDivider(gScreen);

        final SithSwitch darkSw = new SithSwitch(c, "Dark theme");
        final TextView darkSub = T.text(c, "", 12, T.DIM);
        gScreen.addView(buildSwitchRow("Dark theme", darkSub, darkSw, new Runnable() {
            @Override public void run() {
                UiModeManager umm = (UiModeManager) c.getSystemService(Context.UI_MODE_SERVICE);
                boolean currentDark = isDarkTheme();
                int target = currentDark ? UiModeManager.MODE_NIGHT_NO : UiModeManager.MODE_NIGHT_YES;
                boolean worked = false;
                if (umm != null) {
                    try {
                        umm.setNightMode(target);
                        worked = (umm.getNightMode() == target);
                    } catch (RuntimeException ignored) {
                        worked = false;
                    }
                }
                boolean real = isDarkTheme();
                darkSw.setChecked(real, true);
                darkSub.setText(real ? "Dark appearance active" : "Light appearance active");
                if (!worked) {
                    h.toast("System dark theme is managed by Android");
                    openFirstAction("android.settings.DARK_THEME_SETTINGS", Settings.ACTION_DISPLAY_SETTINGS);
                }
            }
        }));
        body.addView(gScreen);

        // Text & Screen saver
        addSectionHeader(body, "Text & saver");
        LinearLayout gText = makeGroupCard();

        final TextView fontVal = T.text(c, "", 12, T.DIM);
        final float[] fontScales = {0.85f, 1.0f, 1.15f, 1.30f, 1.45f};
        final String[] fontLabels = {"Small", "Default", "Large", "Larger", "XL"};
        final PillGroup fontPills = new PillGroup(c, fontLabels, new PillGroup.OnPick() {
            @Override public void onPick(int index) {
                writeSystemFloat(Settings.System.FONT_SCALE, fontScales[index]);
                refreshAll();
            }
        });
        gText.addView(buildPillsRow("Font size", fontVal, fontPills));
        addGroupDivider(gText);

        addExternalRow(gText, "moon", "Screen saver", "", Settings.ACTION_DREAM_SETTINGS);
        addGroupDivider(gText);
        addExternalRow(gText, "sun", "Android display settings", "", Settings.ACTION_DISPLAY_SETTINGS);
        body.addView(gText);

        return new Page(page) {
            @Override void refresh() {
                writePermBanner.setVisibility(canWriteSettings() ? View.GONE : View.VISIBLE);

                int br = toggles.brightness();
                brightSlider.setValue(br, false);
                brightVal.setText(br + "%");

                boolean auto = isAdaptiveBrightness();
                adaptiveSw.setChecked(auto, false);
                adaptiveSub.setText(auto ? "Adjusts to ambient light" : "Manual brightness");

                int to = readSystemInt(Settings.System.SCREEN_OFF_TIMEOUT, 60000);
                timeoutVal.setText(formatTimeout(to));
                int matchTo = -1;
                for (int i = 0; i < timeoutMs.length; i++) {
                    if (timeoutMs[i] == to) { matchTo = i; break; }
                }
                timeoutPills.setSelected(matchTo);

                boolean rot = isAutoRotate();
                rotateSw.setChecked(rot, false);
                rotateSub.setText(rot ? "Rotates with phone" : "Locked to current orientation");

                boolean dark = isDarkTheme();
                darkSw.setChecked(dark, false);
                darkSub.setText(dark ? "Dark appearance active" : "Light appearance active");

                float fs = readSystemFloat(Settings.System.FONT_SCALE, 1.0f);
                fontVal.setText(Math.round(fs * 100f) + "%");
                int matchFs = -1;
                for (int i = 0; i < fontScales.length; i++) {
                    if (Math.abs(fontScales[i] - fs) < 0.04f) { matchFs = i; break; }
                }
                fontPills.setSelected(matchFs);
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 2: Sound
    // -------------------------------------------------------------------------

    private Page buildSoundPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Sound", out);
        LinearLayout body = out[0];

        final AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);

        addSectionHeader(body, "Volume");
        LinearLayout gVol = makeGroupCard();

        final int[] streams = {
                AudioManager.STREAM_MUSIC,
                AudioManager.STREAM_RING,
                AudioManager.STREAM_ALARM,
                AudioManager.STREAM_NOTIFICATION
        };
        final String[] names = {"Media", "Ring", "Alarm", "Notification"};
        final String[] icons = {"play", "sound", "bell", "bell"};
        final TextView[] valTexts = new TextView[4];
        final SithSlider[] sliders = new SithSlider[4];

        final Runnable syncVolumes = new Runnable() {
            @Override public void run() {
                if (am == null) return;
                for (int i = 0; i < 4; i++) {
                    int min = streamMin(am, streams[i]);
                    int max = Math.max(min + 1, am.getStreamMaxVolume(streams[i]));
                    int cur = am.getStreamVolume(streams[i]);
                    sliders[i].setRange(min, max);
                    sliders[i].setValue(cur, false);
                    int pct = Math.round((cur - min) * 100f / (max - min));
                    valTexts[i].setText(pct + "%");
                }
            }
        };

        for (int i = 0; i < 4; i++) {
            if (i > 0) addGroupDivider(gVol);
            final int idx = i;
            valTexts[i] = T.text(c, "0%", 13, T.DIM);
            int min = am != null ? streamMin(am, streams[i]) : 0;
            int max = am != null ? Math.max(min + 1, am.getStreamMaxVolume(streams[i])) : 15;
            sliders[i] = new SithSlider(c, min, max);
            sliders[i].setOnSlideListener(new SithSlider.Listener() {
                @Override public void onSlide(int value, boolean fromUser, boolean finished) {
                    if (!fromUser || am == null) return;
                    try {
                        am.setStreamVolume(streams[idx], value, 0);
                    } catch (SecurityException e) {
                        if (finished) {
                            h.toast("Allow Do Not Disturb access to change this volume");
                            openFirstAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, Settings.ACTION_SOUND_SETTINGS);
                        }
                    }
                    // Read back live values for all streams (ring/notification may be linked)
                    int cur = am.getStreamVolume(streams[idx]);
                    int sMin = streamMin(am, streams[idx]);
                    int sMax = Math.max(sMin + 1, am.getStreamMaxVolume(streams[idx]));
                    valTexts[idx].setText(Math.round((cur - sMin) * 100f / (sMax - sMin)) + "%");
                    if (finished) {
                        syncVolumes.run();
                        refreshRoot();
                    }
                }
            });
            gVol.addView(buildSliderRow(icons[i], names[i], valTexts[i], sliders[i]));
        }
        body.addView(gVol);

        // Mode & Focus
        addSectionHeader(body, "Mode & haptics");
        LinearLayout gMode = makeGroupCard();

        final TextView ringVal = T.text(c, "", 12, T.DIM);
        final int[] modes = {AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT};
        final PillGroup ringPills = new PillGroup(c, new String[]{"Ring", "Vibrate", "Silent"}, new PillGroup.OnPick() {
            @Override public void onPick(int index) {
                if (am == null) return;
                int target = modes[index];
                if (target == AudioManager.RINGER_MODE_SILENT && !hasDndAccess()) {
                    h.toast("Allow Do Not Disturb access for Silent mode");
                    openFirstAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, Settings.ACTION_SOUND_SETTINGS);
                    refreshAll();
                    return;
                }
                try {
                    am.setRingerMode(target);
                } catch (SecurityException e) {
                    h.toast("Allow Do Not Disturb access to change ring mode");
                    openFirstAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, Settings.ACTION_SOUND_SETTINGS);
                }
                refreshAll();
            }
        });
        gMode.addView(buildPillsRow("Ring mode", ringVal, ringPills));
        addGroupDivider(gMode);

        final SithSwitch dndSw = new SithSwitch(c, "Do Not Disturb");
        final TextView dndSub = T.text(c, "", 12, T.DIM);
        gMode.addView(buildSwitchRow("Do Not Disturb", dndSub, dndSw, new Runnable() {
            @Override public void run() {
                if (!hasDndAccess()) {
                    h.toast("Grant Do Not Disturb access first");
                    toggles.details("dnd");
                    dndSw.setChecked(isDndOn(), true);
                    return;
                }
                toggles.toggle("dnd");
                boolean real = isDndOn();
                dndSw.setChecked(real, true);
                dndSub.setText(real ? "Silencing alerts and calls" : "Off");
            }
        }));
        addGroupDivider(gMode);

        final SithSwitch vibSw = new SithSwitch(c, "Vibrate on touch");
        final TextView vibSub = T.text(c, "", 12, T.DIM);
        gMode.addView(buildSwitchRow("Vibrate on touch", vibSub, vibSw, new Runnable() {
            @Override public void run() {
                boolean target = !isHapticEnabled();
                writeSystemInt(Settings.System.HAPTIC_FEEDBACK_ENABLED, target ? 1 : 0);
                boolean real = isHapticEnabled();
                vibSw.setChecked(real, true);
                vibSub.setText(real ? "Haptic tap feedback on" : "Haptic tap feedback off");
            }
        }));
        body.addView(gMode);

        // Android sound links
        addSectionHeader(body, "More sound settings");
        LinearLayout gMore = makeGroupCard();
        addExternalRow(gMore, "dnd", "Do Not Disturb access", "", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
        addGroupDivider(gMore);
        addExternalRow(gMore, "sound", "Android sound & vibration", "", Settings.ACTION_SOUND_SETTINGS);
        body.addView(gMore);

        return new Page(page) {
            @Override void refresh() {
                syncVolumes.run();
                int mode = getRingerMode();
                ringVal.setText(ringerModeLabel(mode));
                int sel = mode == AudioManager.RINGER_MODE_NORMAL ? 0 : (mode == AudioManager.RINGER_MODE_VIBRATE ? 1 : 2);
                ringPills.setSelected(sel);

                boolean dnd = isDndOn();
                dndSw.setChecked(dnd, false);
                dndSub.setText(dnd ? "Silencing alerts and calls" : (hasDndAccess() ? "Off" : "Requires DND access"));

                boolean hap = isHapticEnabled();
                vibSw.setChecked(hap, false);
                vibSub.setText(hap ? "Haptic tap feedback on" : "Haptic tap feedback off");
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 3: Battery
    // -------------------------------------------------------------------------

    private Page buildBatteryPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Battery", out);
        LinearLayout body = out[0];

        // Big status card
        LinearLayout hero = new LinearLayout(c);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(T.plate(26));
        hero.setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18));

        LinearLayout heroTop = new LinearLayout(c);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);

        final TextView pctTitle = T.heading(c, "--%", 28);
        heroTop.addView(pctTitle, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        final TextView statusBadge = T.text(c, "", 12, T.INK);
        statusBadge.setBackground(T.round(T.RAISED, 14, T.LINE));
        statusBadge.setPadding(T.dp(10), T.dp(6), T.dp(10), T.dp(6));
        heroTop.addView(statusBadge);
        hero.addView(heroTop);

        FrameLayout track = new FrameLayout(c);
        track.setBackground(T.round(T.RAISED, 5, T.LINE));
        final View fill = new View(c);
        fill.setBackground(T.hot(5));
        fill.setPivotX(0f);
        fill.setScaleX(0f);
        track.addView(fill, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(10));
        trLp.topMargin = T.dp(12);
        hero.addView(track, trLp);
        body.addView(hero);

        // Vitals card
        addSectionHeader(body, "Vitals");
        LinearLayout gVitals = makeGroupCard();
        final TextView tempVal = addInfoRow(gVitals, "Temperature", "--");
        addGroupDivider(gVitals);
        final TextView healthVal = addInfoRow(gVitals, "Health", "--");
        addGroupDivider(gVitals);
        final TextView voltVal = addInfoRow(gVitals, "Voltage", "--");
        body.addView(gVitals);

        // Battery saver card
        addSectionHeader(body, "Power saving");
        final View secureBanner = buildSecureSettingsBanner("Toggling Battery saver directly requires WRITE_SECURE_SETTINGS.");
        body.addView(secureBanner);

        LinearLayout gSaver = makeGroupCard();
        final SithSwitch saverSw = new SithSwitch(c, "Battery saver");
        final TextView saverSub = T.text(c, "", 12, T.DIM);
        gSaver.addView(buildSwitchRow("Battery saver", saverSub, saverSw, new Runnable() {
            @Override public void run() {
                final boolean target = !isPowerSaveMode();
                if (!hasSecureSettings()) {
                    saverSw.setChecked(isPowerSaveMode(), true);
                    toggles.details("battery");
                    return;
                }
                boolean wrote = writeGlobalInt("low_power", target ? 1 : 0);
                if (!wrote) {
                    saverSw.setChecked(isPowerSaveMode(), true);
                    openFirstAction(Settings.ACTION_BATTERY_SAVER_SETTINGS, Settings.ACTION_SETTINGS);
                    return;
                }
                // PowerManager updates asynchronously after low_power changes; verify real state shortly.
                main.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!shown) return;
                        boolean real = isPowerSaveMode();
                        saverSw.setChecked(real, true);
                        saverSub.setText(real ? "Limiting background activity" : "Standard performance");
                        if (real != target) {
                            h.toast("Battery saver is managed in Android settings");
                            openFirstAction(Settings.ACTION_BATTERY_SAVER_SETTINGS, Settings.ACTION_SETTINGS);
                        }
                    }
                }, 260);
            }
        }));
        body.addView(gSaver);

        // Android battery links
        addSectionHeader(body, "Android battery");
        LinearLayout gMore = makeGroupCard();
        addExternalRow(gMore, "battery", "Battery saver settings", "", Settings.ACTION_BATTERY_SAVER_SETTINGS);
        addGroupDivider(gMore);
        addExternalRow(gMore, "bolt", "Battery usage", "", Intent.ACTION_POWER_USAGE_SUMMARY, Settings.ACTION_BATTERY_SAVER_SETTINGS);
        body.addView(gMore);

        return new Page(page) {
            @Override void refresh() {
                readStickyBattery();
                pctTitle.setText(batteryPct >= 0 ? (batteryPct + "%") : "--%");
                String st = batteryStatusText;
                if (!batteryPlugText.isEmpty()) st += " · " + batteryPlugText;
                statusBadge.setText(st);
                float frac = batteryPct >= 0 ? Math.max(0.02f, Math.min(1f, batteryPct / 100f)) : 0f;
                fill.setScaleX(frac);

                tempVal.setText(Float.isNaN(batteryTempC) ? "Unknown" : String.format(Locale.US, "%.1f °C", batteryTempC));
                healthVal.setText(batteryHealthText);
                voltVal.setText(batteryVoltageMv > 0 ? String.format(Locale.US, "%.2f V", batteryVoltageMv / 1000f) : "Unknown");

                secureBanner.setVisibility(hasSecureSettings() ? View.GONE : View.VISIBLE);
                boolean saver = isPowerSaveMode();
                saverSw.setChecked(saver, false);
                saverSub.setText(saver ? "Limiting background activity" : "Standard performance");
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 4: Motion
    // -------------------------------------------------------------------------

    private Page buildMotionPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Motion", out);
        LinearLayout body = out[0];

        final View secureBanner = buildSecureSettingsBanner("Changing system animation scales requires WRITE_SECURE_SETTINGS.");
        body.addView(secureBanner);

        final float[] vals = {0.5f, 1.0f, 0.0f};
        final String[] labels = {"Fast", "Normal", "Off"};
        final String[] keys = {
                Settings.Global.WINDOW_ANIMATION_SCALE,
                Settings.Global.TRANSITION_ANIMATION_SCALE,
                Settings.Global.ANIMATOR_DURATION_SCALE
        };
        final String[] titles = {
                "Window animation scale",
                "Transition animation scale",
                "Animator duration scale"
        };

        // Quick preset for all three
        addSectionHeader(body, "All animations");
        LinearLayout gAll = makeGroupCard();
        final TextView allVal = T.text(c, "", 12, T.DIM);
        final PillGroup allPills = new PillGroup(c, labels, new PillGroup.OnPick() {
            @Override public void onPick(int index) {
                float target = vals[index];
                boolean ok = true;
                for (int i = 0; i < keys.length; i++) {
                    if (!writeGlobalFloat(keys[i], target)) ok = false;
                }
                if (!ok) {
                    h.toast("Grant WRITE_SECURE_SETTINGS to change animation scales");
                }
                refreshAll();
            }
        });
        gAll.addView(buildPillsRow("Set all scales", allVal, allPills));
        body.addView(gAll);

        // Individual scales
        addSectionHeader(body, "Individual scales");
        LinearLayout gInd = makeGroupCard();
        final TextView[] scaleVals = new TextView[3];
        final PillGroup[] scalePills = new PillGroup[3];
        for (int i = 0; i < 3; i++) {
            if (i > 0) addGroupDivider(gInd);
            final int idx = i;
            scaleVals[i] = T.text(c, "", 12, T.DIM);
            scalePills[i] = new PillGroup(c, labels, new PillGroup.OnPick() {
                @Override public void onPick(int pick) {
                    if (!writeGlobalFloat(keys[idx], vals[pick])) {
                        h.toast("Grant WRITE_SECURE_SETTINGS to change animation scales");
                    }
                    refreshAll();
                }
            });
            gInd.addView(buildPillsRow(titles[i], scaleVals[i], scalePills[i]));
        }
        body.addView(gInd);

        return new Page(page) {
            @Override void refresh() {
                secureBanner.setVisibility(hasSecureSettings() ? View.GONE : View.VISIBLE);
                int common = -2;
                for (int i = 0; i < 3; i++) {
                    float f = readGlobalFloat(keys[i], 1.0f);
                    scaleVals[i].setText(formatScale(f));
                    int sel = scaleToIndex(f);
                    scalePills[i].setSelected(sel);
                    if (common == -2) common = sel;
                    else if (common != sel) common = -1;
                }
                allPills.setSelected(common >= 0 ? common : -1);
                allVal.setText(motionSummary());
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 5: Network
    // -------------------------------------------------------------------------

    private Page buildNetworkPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Network", out);
        LinearLayout body = out[0];

        // Wi-Fi & panels
        addSectionHeader(body, "Wi-Fi & quick panels");
        LinearLayout gWifi = makeGroupCard();

        final TextView wifiStatusVal = addInfoRow(gWifi, "Wi-Fi state", "--");
        addGroupDivider(gWifi);
        addRow(gWifi, "wifi", "Wi-Fi panel", "Quick connect & toggle", true, new Runnable() {
            @Override public void run() { openWifiPanel(); }
        });
        addGroupDivider(gWifi);
        addRow(gWifi, "data", "Internet panel", "Wi-Fi & mobile data", true, new Runnable() {
            @Override public void run() { openInternetPanel(); }
        });
        body.addView(gWifi);

        // Private DNS
        addSectionHeader(body, "Private DNS");
        final View secureBanner = buildSecureSettingsBanner("Changing Private DNS requires WRITE_SECURE_SETTINGS.");
        body.addView(secureBanner);

        LinearLayout gDns = makeGroupCard();
        final TextView dnsVal = T.text(c, "", 12, T.DIM);
        final PillGroup dnsPills = new PillGroup(c, new String[]{"Off", "Automatic", "Ad-blocking"}, new PillGroup.OnPick() {
            @Override public void onPick(int index) {
                boolean ok;
                if (index == 0) {
                    ok = writeGlobalString("private_dns_mode", "off");
                } else if (index == 1) {
                    ok = writeGlobalString("private_dns_mode", "opportunistic");
                } else {
                    boolean a = writeGlobalString("private_dns_specifier", ADGUARD_DNS);
                    boolean b = writeGlobalString("private_dns_mode", "hostname");
                    ok = a && b;
                }
                if (!ok) {
                    h.toast("Grant WRITE_SECURE_SETTINGS or open Android network settings");
                }
                refreshAll();
            }
        });
        gDns.addView(buildPillsRow("Private DNS mode", dnsVal, dnsPills));

        TextView dnsHint = T.text(c, "Ad-blocking uses " + ADGUARD_DNS + " over encrypted DNS.", 12, T.DIM);
        dnsHint.setPadding(T.dp(16), 0, T.dp(16), T.dp(14));
        gDns.addView(dnsHint);
        body.addView(gDns);

        // Android network pages
        addSectionHeader(body, "Android network settings");
        LinearLayout gMore = makeGroupCard();
        addExternalRow(gMore, "wifi", "Wi-Fi networks & passwords", "", Settings.ACTION_WIFI_SETTINGS);
        addGroupDivider(gMore);
        addExternalRow(gMore, "data", "Mobile network & SIM", "", Settings.ACTION_DATA_ROAMING_SETTINGS, Settings.ACTION_NETWORK_OPERATOR_SETTINGS);
        addGroupDivider(gMore);
        final TextView airVal = addExternalRow(gMore, "airplane", "Airplane mode", "", Settings.ACTION_AIRPLANE_MODE_SETTINGS);
        addGroupDivider(gMore);
        addExternalRow(gMore, "info", "VPN", "", Settings.ACTION_VPN_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS);
        body.addView(gMore);

        return new Page(page) {
            @Override void refresh() {
                String ws = toggles.state("wifi");
                wifiStatusVal.setText(TextUtils.isEmpty(ws) ? (toggles.on("wifi") ? "On" : "Off") : ws);
                airVal.setText(toggles.state("airplane"));
                secureBanner.setVisibility(hasSecureSettings() ? View.GONE : View.VISIBLE);

                String mode = readGlobalString("private_dns_mode");
                String host = readGlobalString("private_dns_specifier");
                if ("off".equals(mode)) {
                    dnsPills.setSelected(0);
                    dnsVal.setText("Off");
                } else if ("hostname".equals(mode)) {
                    if (ADGUARD_DNS.equalsIgnoreCase(host)) {
                        dnsPills.setSelected(2);
                        dnsVal.setText("Ad-blocking (" + ADGUARD_DNS + ")");
                    } else {
                        dnsPills.setSelected(-1);
                        dnsVal.setText(TextUtils.isEmpty(host) ? "Custom hostname" : host);
                    }
                } else {
                    dnsPills.setSelected(1);
                    dnsVal.setText("Automatic");
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 6: Developer
    // -------------------------------------------------------------------------

    private Page buildDeveloperPage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Developer", out);
        LinearLayout body = out[0];

        // Public Wi-Fi security warning
        LinearLayout warn = new LinearLayout(c);
        warn.setOrientation(LinearLayout.HORIZONTAL);
        warn.setGravity(Gravity.CENTER_VERTICAL);
        warn.setBackground(T.round(T.alpha(T.BLOOD, 0.35f), 18, T.CRIMSON));
        warn.setPadding(T.dp(14), T.dp(12), T.dp(14), T.dp(12));

        ImageView wi = new ImageView(c);
        wi.setImageDrawable(new Glyph("info", T.EMBER));
        LinearLayout.LayoutParams wiLp = new LinearLayout.LayoutParams(T.dp(18), T.dp(18));
        wiLp.rightMargin = T.dp(10);
        warn.addView(wi, wiLp);

        TextView wt = T.text(c, "Keep wireless debugging off on public or untrusted Wi-Fi networks.", 12, T.INK);
        warn.addView(wt, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        wLp.bottomMargin = T.dp(10);
        body.addView(warn, wLp);

        final View secureBanner = buildSecureSettingsBanner("Developer toggles require WRITE_SECURE_SETTINGS.");
        body.addView(secureBanner);

        addSectionHeader(body, "Debugging & power");
        LinearLayout gDev = makeGroupCard();

        final SithSwitch adbSw = new SithSwitch(c, "Wireless debugging");
        final TextView adbSub = T.text(c, "", 12, T.DIM);
        gDev.addView(buildSwitchRow("Wireless debugging", adbSub, adbSw, new Runnable() {
            @Override public void run() {
                boolean target = !isWirelessAdbOn();
                boolean ok = writeGlobalInt("adb_wifi_enabled", target ? 1 : 0);
                boolean real = isWirelessAdbOn();
                adbSw.setChecked(real, true);
                adbSub.setText(real ? "ADB over Wi-Fi enabled" : "Off");
                if (!ok) {
                    h.toast("Grant WRITE_SECURE_SETTINGS or enable in Developer options");
                } else if (real != target) {
                    h.toast("Connect to Wi-Fi to enable wireless debugging");
                }
            }
        }));
        addGroupDivider(gDev);

        final SithSwitch awakeSw = new SithSwitch(c, "Stay awake while charging");
        final TextView awakeSub = T.text(c, "", 12, T.DIM);
        gDev.addView(buildSwitchRow("Stay awake while charging", awakeSub, awakeSw, new Runnable() {
            @Override public void run() {
                boolean target = !isStayAwakeOn();
                int mask = BatteryManager.BATTERY_PLUGGED_AC
                        | BatteryManager.BATTERY_PLUGGED_USB
                        | BatteryManager.BATTERY_PLUGGED_WIRELESS;
                boolean ok = writeGlobalInt(Settings.Global.STAY_ON_WHILE_PLUGGED_IN, target ? mask : 0);
                boolean real = isStayAwakeOn();
                awakeSw.setChecked(real, true);
                awakeSub.setText(real ? "Screen stays on while plugged in" : "Screen sleeps normally");
                if (!ok) {
                    h.toast("Grant WRITE_SECURE_SETTINGS to change Stay awake");
                }
            }
        }));
        body.addView(gDev);

        addSectionHeader(body, "Tools");
        LinearLayout gTools = makeGroupCard();
        addPageRow(gTools, "terminal", "Wireless debugging & access", "Sith Power", new Runnable() {
            @Override public void run() { h.show(new PowerSheet(c, h), 'b'); }
        });
        addGroupDivider(gTools);
        addExternalRow(gTools, "gear", "Android developer options", "", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        body.addView(gTools);

        return new Page(page) {
            @Override void refresh() {
                secureBanner.setVisibility(hasSecureSettings() ? View.GONE : View.VISIBLE);
                boolean adb = isWirelessAdbOn();
                adbSw.setChecked(adb, false);
                adbSub.setText(adb ? "ADB over Wi-Fi enabled" : "Off");

                boolean awake = isStayAwakeOn();
                awakeSw.setChecked(awake, false);
                awakeSub.setText(awake ? "Screen stays on while plugged in" : "Screen sleeps normally");
            }
        };
    }

    // -------------------------------------------------------------------------
    // Page 7: Apps (Lazy ListView with off-thread icon & size loading)
    // -------------------------------------------------------------------------

    private Page buildAppsPage() {
        LinearLayout page = buildPageShell("Apps", null);

        // Filter row: inline search + Apps/All toggle
        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(T.dp(16), T.dp(4), T.dp(16), T.dp(10));

        LinearLayout filterBox = new LinearLayout(c);
        filterBox.setOrientation(LinearLayout.HORIZONTAL);
        filterBox.setGravity(Gravity.CENTER_VERTICAL);
        filterBox.setBackground(T.round(T.CARD, 16, T.LINE));
        filterBox.setMinimumHeight(T.dp(44));
        filterBox.setPadding(T.dp(12), 0, T.dp(12), 0);

        ImageView fi = new ImageView(c);
        fi.setImageDrawable(new Glyph("search", T.DIM));
        LinearLayout.LayoutParams fiLp = new LinearLayout.LayoutParams(T.dp(16), T.dp(16));
        fiLp.rightMargin = T.dp(8);
        filterBox.addView(fi, fiLp);

        final EditText filterInput = new EditText(c);
        filterInput.setBackground(null);
        filterInput.setTypeface(T.body());
        filterInput.setTextSize(14);
        filterInput.setTextColor(T.INK);
        filterInput.setHint("Filter apps");
        filterInput.setHintTextColor(T.DIM);
        filterInput.setSingleLine(true);
        filterBox.addView(filterInput, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(filterBox, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        final TextView sysToggle = T.text(c, "System", 12, T.DIM);
        sysToggle.setGravity(Gravity.CENTER);
        sysToggle.setMinimumHeight(T.dp(44));
        sysToggle.setPadding(T.dp(14), 0, T.dp(14), 0);
        sysToggle.setBackground(T.round(T.RAISED, 16, T.LINE));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        stLp.leftMargin = T.dp(8);
        bar.addView(sysToggle, stLp);
        page.addView(bar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        final TextView statusLine = T.text(c, "Loading installed apps...", 12, T.DIM);
        statusLine.setPadding(T.dp(20), 0, T.dp(20), T.dp(8));
        page.addView(statusLine);

        // Lazy ListView
        ListView list = new ListView(c);
        list.setDivider(T.round(T.LINE, 0, 0));
        list.setDividerHeight(Math.max(1, T.dp(1)));
        list.setVerticalScrollBarEnabled(false);
        list.setClipToPadding(false);
        list.setPadding(0, 0, 0, h.insetBottom() + T.dp(20));

        // Footer links
        LinearLayout footer = new LinearLayout(c);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(8));
        LinearLayout gFoot = makeGroupCard();
        addExternalRow(gFoot, "grid", "Default apps", "", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_APPLICATION_SETTINGS);
        addGroupDivider(gFoot);
        addExternalRow(gFoot, "gear", "All apps in Android", "", Settings.ACTION_APPLICATION_SETTINGS);
        footer.addView(gFoot);
        list.addFooterView(footer, null, false);

        final AppsPageState state = new AppsPageState(statusLine, sysToggle, filterInput);
        list.setAdapter(state.adapter);
        page.addView(list, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        T.tap(sysToggle, new Runnable() {
            @Override public void run() {
                state.showSystem = !state.showSystem;
                sysToggle.setBackground(state.showSystem ? T.hot(16) : T.round(T.RAISED, 16, T.LINE));
                sysToggle.setTextColor(state.showSystem ? T.INK : T.DIM);
                state.applyFilter();
            }
        });
        filterInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                state.query = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                state.applyFilter();
            }
        });

        activeAppsPage = state;
        return new Page(page) {
            @Override void refresh() {
                if (!state.loaded) state.reload();
            }
            @Override void onClosed() {
                if (activeAppsPage == state) activeAppsPage = null;
            }
        };
    }

    private final class AppsPageState {
        final TextView statusLine;
        final TextView sysToggle;
        final EditText filterInput;
        final List<AppEntry> all = new ArrayList<>();
        final List<AppEntry> visible = new ArrayList<>();
        final Set<String> pendingIcons = new HashSet<>();
        final Set<String> pendingSizes = new HashSet<>();
        boolean showSystem;
        boolean loaded;
        String query = "";

        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public Object getItem(int pos) { return visible.get(pos); }
            @Override public long getItemId(int pos) { return pos; }

            @Override public View getView(int pos, View convertView, ViewGroup parent) {
                AppHolder vh;
                if (convertView == null) {
                    LinearLayout row = new LinearLayout(c);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(T.dp(62));
                    row.setPadding(T.dp(16), T.dp(9), T.dp(16), T.dp(9));

                    ImageView icon = new ImageView(c);
                    icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(T.dp(40), T.dp(40));
                    iLp.rightMargin = T.dp(12);
                    row.addView(icon, iLp);

                    LinearLayout mid = new LinearLayout(c);
                    mid.setOrientation(LinearLayout.VERTICAL);
                    TextView name = T.text(c, "", 14, T.INK);
                    name.setSingleLine(true);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    mid.addView(name);

                    TextView pkg = T.text(c, "", 12, T.DIM);
                    pkg.setSingleLine(true);
                    pkg.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    pLp.topMargin = T.dp(2);
                    mid.addView(pkg, pLp);
                    row.addView(mid, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

                    TextView size = T.text(c, "", 12, T.DIM);
                    LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
                    sLp.leftMargin = T.dp(8);
                    sLp.rightMargin = T.dp(8);
                    row.addView(size, sLp);

                    ImageView arrow = new ImageView(c);
                    arrow.setImageDrawable(new ExternalArrow(T.DIM));
                    row.addView(arrow, new LinearLayout.LayoutParams(T.dp(15), T.dp(15)));

                    vh = new AppHolder(row, icon, name, pkg, size);
                    row.setTag(vh);
                    convertView = row;
                } else {
                    vh = (AppHolder) convertView.getTag();
                }

                final AppEntry item = visible.get(pos);
                vh.pkgTag = item.pkg;
                vh.name.setText(item.label);
                vh.pkg.setText(item.pkg);

                // Icon: prefer Sith styled icon untouched if available, else cache/load lazily off main thread
                Drawable d = item.sithIcon != null ? item.sithIcon : iconCache.get(item.pkg);
                if (d != null) {
                    vh.icon.setImageDrawable(d);
                } else {
                    vh.icon.setImageDrawable(new Glyph("grid", T.DIM));
                    loadIconAsync(item);
                }

                // Size: lazy off-thread lookup
                String sz = sizeCache.get(item.pkg);
                if (sz != null) {
                    vh.size.setText(sz);
                } else {
                    vh.size.setText("");
                    loadSizeAsync(item);
                }

                T.tap(convertView, new Runnable() {
                    @Override public void run() {
                        openAppInfo(item.pkg);
                    }
                });
                return convertView;
            }
        };

        AppsPageState(TextView statusLine, TextView sysToggle, EditText filterInput) {
            this.statusLine = statusLine;
            this.sysToggle = sysToggle;
            this.filterInput = filterInput;
        }

        void reload() {
            loaded = true;
            statusLine.setText("Loading installed apps...");
            final int gen = bgGen;
            // Snapshot launcher apps on main thread so bg never calls Host
            final Map<String, Drawable> sithIcons = new HashMap<>();
            final Set<String> launchablePkgs = new HashSet<>();
            List<App> launcherApps = h.apps();
            for (int i = 0; i < launcherApps.size(); i++) {
                App a = launcherApps.get(i);
                launchablePkgs.add(a.pkg);
                if (a.icon != null && !a.ours() && !sithIcons.containsKey(a.pkg)) {
                    sithIcons.put(a.pkg, a.icon);
                }
            }
            runBg(new Runnable() {
                @Override public void run() {
                    PackageManager pm = c.getPackageManager();
                    List<ApplicationInfo> infos;
                    try {
                        infos = pm.getInstalledApplications(0);
                    } catch (RuntimeException e) {
                        infos = Collections.emptyList();
                    }
                    final List<AppEntry> result = new ArrayList<>(infos.size());
                    for (int i = 0; i < infos.size(); i++) {
                        if (gen != bgGen || !shown) return;
                        ApplicationInfo ai = infos.get(i);
                        CharSequence lbl = pm.getApplicationLabel(ai);
                        String label = lbl != null ? lbl.toString() : ai.packageName;
                        boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                        boolean launchable = launchablePkgs.contains(ai.packageName);
                        result.add(new AppEntry(ai, label, isSys, launchable, sithIcons.get(ai.packageName)));
                    }
                    Collections.sort(result, new Comparator<AppEntry>() {
                        @Override public int compare(AppEntry a, AppEntry b) {
                            return a.label.compareToIgnoreCase(b.label);
                        }
                    });
                    postMain(gen, new Runnable() {
                        @Override public void run() {
                            all.clear();
                            all.addAll(result);
                            installedAppCount = result.size();
                            applyFilter();
                            refreshRoot();
                        }
                    });
                }
            });
        }

        void applyFilter() {
            visible.clear();
            for (int i = 0; i < all.size(); i++) {
                AppEntry e = all.get(i);
                if (!showSystem && e.system && !e.launchable) continue;
                if (!query.isEmpty() && !e.searchKey.contains(query)) continue;
                visible.add(e);
            }
            statusLine.setText(visible.size() + (showSystem ? " total packages" : " apps"));
            adapter.notifyDataSetChanged();
        }

        void loadIconAsync(final AppEntry item) {
            if (!pendingIcons.add(item.pkg)) return;
            final int gen = bgGen;
            runBg(new Runnable() {
                @Override public void run() {
                    Drawable icon = null;
                    try {
                        icon = item.info.loadIcon(c.getPackageManager());
                    } catch (RuntimeException ignored) {}
                    final Drawable loadedIcon = icon;
                    postMain(gen, new Runnable() {
                        @Override public void run() {
                            pendingIcons.remove(item.pkg);
                            if (loadedIcon != null) {
                                iconCache.put(item.pkg, loadedIcon);
                                adapter.notifyDataSetChanged();
                            }
                        }
                    });
                }
            });
        }

        void loadSizeAsync(final AppEntry item) {
            if (!pendingSizes.add(item.pkg)) return;
            final int gen = bgGen;
            runBg(new Runnable() {
                @Override public void run() {
                    long bytes = queryPackageSizeBytes(item.info);
                    final String text = bytes > 0 ? Formatter.formatShortFileSize(c, bytes) : "";
                    postMain(gen, new Runnable() {
                        @Override public void run() {
                            pendingSizes.remove(item.pkg);
                            sizeCache.put(item.pkg, text);
                            adapter.notifyDataSetChanged();
                        }
                    });
                }
            });
        }
    }

    private long queryPackageSizeBytes(ApplicationInfo ai) {
        // Prefer real total size via StorageStatsManager if permitted (API 26+)
        try {
            StorageStatsManager ssm = (StorageStatsManager) c.getSystemService(Context.STORAGE_STATS_SERVICE);
            if (ssm != null) {
                StorageStats stats = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, ai.packageName, Process.myUserHandle());
                long total = stats.getAppBytes() + stats.getDataBytes() + stats.getCacheBytes();
                if (total > 0) return total;
            }
        } catch (PackageManager.NameNotFoundException | IOException | RuntimeException ignored) {}

        // Clean fallback without special permission: APK + split APKs size on disk
        long apkBytes = 0;
        try {
            if (!TextUtils.isEmpty(ai.sourceDir)) {
                apkBytes += new File(ai.sourceDir).length();
            }
            if (ai.splitSourceDirs != null) {
                for (int i = 0; i < ai.splitSourceDirs.length; i++) {
                    if (!TextUtils.isEmpty(ai.splitSourceDirs[i])) {
                        apkBytes += new File(ai.splitSourceDirs[i]).length();
                    }
                }
            }
        } catch (RuntimeException ignored) {}
        return apkBytes;
    }

    private void openAppInfo(String pkg) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null));
        if (i.resolveActivity(c.getPackageManager()) != null) {
            h.start(i);
        } else {
            h.toast("Cannot open app info");
        }
    }

    // -------------------------------------------------------------------------
    // Page 8: Storage
    // -------------------------------------------------------------------------

    private Page buildStoragePage() {
        LinearLayout[] out = new LinearLayout[1];
        LinearLayout page = buildPageShell("Storage", out);
        LinearLayout body = out[0];

        LinearLayout hero = new LinearLayout(c);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(T.plate(26));
        hero.setPadding(T.dp(18), T.dp(18), T.dp(18), T.dp(18));

        final TextView usedHeading = T.heading(c, "Calculating...", 22);
        hero.addView(usedHeading);

        final TextView subLine = T.text(c, "", 13, T.DIM);
        LinearLayout.LayoutParams slLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        slLp.topMargin = T.dp(4);
        hero.addView(subLine, slLp);

        FrameLayout track = new FrameLayout(c);
        track.setBackground(T.round(T.RAISED, 5, T.LINE));
        final View fill = new View(c);
        fill.setBackground(T.hot(5));
        fill.setPivotX(0f);
        fill.setScaleX(0f);
        track.addView(fill, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(10));
        trLp.topMargin = T.dp(14);
        hero.addView(track, trLp);
        body.addView(hero);

        addSectionHeader(body, "Internal storage");
        LinearLayout gDetails = makeGroupCard();
        final TextView usedVal = addInfoRow(gDetails, "Used", "--");
        addGroupDivider(gDetails);
        final TextView freeVal = addInfoRow(gDetails, "Available", "--");
        addGroupDivider(gDetails);
        final TextView totalVal = addInfoRow(gDetails, "Total capacity", "--");
        body.addView(gDetails);

        addSectionHeader(body, "Manage");
        LinearLayout gManage = makeGroupCard();
        addPageRow(gManage, "grid", "Installed apps", "Inspect app sizes & info", new Runnable() {
            @Override public void run() { openPage(buildAppsPage()); }
        });
        addGroupDivider(gManage);
        addExternalRow(gManage, "folder", "Android storage settings", "",
                Settings.ACTION_INTERNAL_STORAGE_SETTINGS, Settings.ACTION_MEMORY_CARD_SETTINGS, Settings.ACTION_SETTINGS);
        body.addView(gManage);

        return new Page(page) {
            @Override void refresh() {
                if (!storageLoaded) loadStorageAsync();
                if (storageLoaded && storageTotal > 0) {
                    String u = Formatter.formatFileSize(c, storageUsed);
                    String a = Formatter.formatFileSize(c, storageAvail);
                    String t = Formatter.formatFileSize(c, storageTotal);
                    int pct = Math.round(storageUsed * 100f / storageTotal);
                    usedHeading.setText(u + " used");
                    subLine.setText(pct + "% of " + t + " · " + a + " free");
                    fill.setScaleX(Math.max(0.02f, Math.min(1f, (float) storageUsed / (float) storageTotal)));
                    usedVal.setText(u);
                    freeVal.setText(a);
                    totalVal.setText(t);
                }
            }
        };
    }

    // -------------------------------------------------------------------------
    // Settings Read / Write Helpers (always verify real live state)
    // -------------------------------------------------------------------------

    private boolean canWriteSettings() {
        return Settings.System.canWrite(c);
    }

    private boolean hasSecureSettings() {
        return c.checkSelfPermission(PERM_WRITE_SECURE) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasDndAccess() {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.isNotificationPolicyAccessGranted();
    }

    private void openWriteSettingsPermission() {
        Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + c.getPackageName()));
        if (i.resolveActivity(c.getPackageManager()) != null) {
            h.start(i);
            return;
        }
        openFirstAction(Settings.ACTION_MANAGE_WRITE_SETTINGS, Settings.ACTION_SETTINGS);
    }

    private int readSystemInt(String key, int def) {
        return Settings.System.getInt(c.getContentResolver(), key, def);
    }

    private float readSystemFloat(String key, float def) {
        return Settings.System.getFloat(c.getContentResolver(), key, def);
    }

    private boolean writeSystemInt(String key, int value) {
        if (!canWriteSettings()) {
            h.toast("Grant Modify system settings first");
            openWriteSettingsPermission();
            return false;
        }
        try {
            boolean ok = Settings.System.putInt(c.getContentResolver(), key, value);
            return ok && readSystemInt(key, value ^ 1) == value;
        } catch (SecurityException | IllegalArgumentException e) {
            openWriteSettingsPermission();
            return false;
        }
    }

    private boolean writeSystemFloat(String key, float value) {
        if (!canWriteSettings()) {
            h.toast("Grant Modify system settings first");
            openWriteSettingsPermission();
            return false;
        }
        try {
            boolean ok = Settings.System.putFloat(c.getContentResolver(), key, value);
            return ok && Math.abs(readSystemFloat(key, -99f) - value) < 0.02f;
        } catch (SecurityException | IllegalArgumentException e) {
            openWriteSettingsPermission();
            return false;
        }
    }

    private int readGlobalInt(String key, int def) {
        return Settings.Global.getInt(c.getContentResolver(), key, def);
    }

    private float readGlobalFloat(String key, float def) {
        return Settings.Global.getFloat(c.getContentResolver(), key, def);
    }

    private String readGlobalString(String key) {
        return Settings.Global.getString(c.getContentResolver(), key);
    }

    private boolean writeGlobalInt(String key, int value) {
        try {
            boolean ok = Settings.Global.putInt(c.getContentResolver(), key, value);
            return ok && readGlobalInt(key, value ^ 1) == value;
        } catch (SecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private boolean writeGlobalFloat(String key, float value) {
        try {
            boolean ok = Settings.Global.putFloat(c.getContentResolver(), key, value);
            return ok && Math.abs(readGlobalFloat(key, -99f) - value) < 0.02f;
        } catch (SecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private boolean writeGlobalString(String key, String value) {
        try {
            boolean ok = Settings.Global.putString(c.getContentResolver(), key, value);
            String real = readGlobalString(key);
            return ok && value.equals(real);
        } catch (SecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isAdaptiveBrightness() {
        return readSystemInt(Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
    }

    private boolean isAutoRotate() {
        return readSystemInt(Settings.System.ACCELEROMETER_ROTATION, 0) == 1 || toggles.on("rotate");
    }

    private boolean isDarkTheme() {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private boolean isHapticEnabled() {
        return readSystemInt(Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1;
    }

    private int getRingerMode() {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        return am != null ? am.getRingerMode() : AudioManager.RINGER_MODE_NORMAL;
    }

    private String ringerModeLabel(int mode) {
        if (mode == AudioManager.RINGER_MODE_SILENT) return "Silent";
        if (mode == AudioManager.RINGER_MODE_VIBRATE) return "Vibrate";
        return "Ring";
    }

    private int streamMin(AudioManager am, int stream) {
        if (Build.VERSION.SDK_INT >= 28) {
            try { return am.getStreamMinVolume(stream); } catch (RuntimeException ignored) {}
        }
        return 0;
    }

    private boolean isDndOn() {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            return nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
        }
        return toggles.on("dnd");
    }

    private boolean isPowerSaveMode() {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm != null ? pm.isPowerSaveMode() : toggles.on("battery");
    }

    private boolean isWirelessAdbOn() {
        return readGlobalInt("adb_wifi_enabled", 0) == 1;
    }

    private boolean isStayAwakeOn() {
        return readGlobalInt(Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) != 0;
    }

    private String privateDnsShortLabel() {
        String mode = readGlobalString("private_dns_mode");
        String host = readGlobalString("private_dns_specifier");
        if ("off".equals(mode)) return "DNS off";
        if ("hostname".equals(mode)) {
            return ADGUARD_DNS.equalsIgnoreCase(host) ? "Ad-blocking" : "Custom DNS";
        }
        return "Auto DNS";
    }

    private int scaleToIndex(float s) {
        if (s <= 0.05f) return 2; // Off
        if (Math.abs(s - 0.5f) < 0.06f) return 0; // Fast
        if (Math.abs(s - 1.0f) < 0.06f) return 1; // Normal
        return -1;
    }

    private String formatScale(float s) {
        if (s <= 0.05f) return "Off";
        if (Math.abs(s - 0.5f) < 0.06f) return "Fast (0.5×)";
        if (Math.abs(s - 1.0f) < 0.06f) return "Normal (1.0×)";
        return String.format(Locale.US, "%.2f×", s);
    }

    private String motionSummary() {
        float w = readGlobalFloat(Settings.Global.WINDOW_ANIMATION_SCALE, 1.0f);
        float t = readGlobalFloat(Settings.Global.TRANSITION_ANIMATION_SCALE, 1.0f);
        float a = readGlobalFloat(Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f);
        int iw = scaleToIndex(w), it = scaleToIndex(t), ia = scaleToIndex(a);
        if (iw == it && it == ia) {
            if (iw == 0) return "Fast";
            if (iw == 1) return "Normal";
            if (iw == 2) return "Off";
        }
        return "Custom";
    }

    private String formatTimeout(int ms) {
        if (ms < 60000) return (ms / 1000) + " seconds";
        int mins = ms / 60000;
        return mins == 1 ? "1 minute" : (mins + " minutes");
    }

    private String deviceModelName() {
        String mfg = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String mdl = Build.MODEL == null ? "Android" : Build.MODEL.trim();
        if (mfg.isEmpty() || mdl.toLowerCase(Locale.ROOT).startsWith(mfg.toLowerCase(Locale.ROOT))) {
            return mdl;
        }
        String cap = mfg.substring(0, 1).toUpperCase(Locale.ROOT) + mfg.substring(1);
        return cap + " " + mdl;
    }

    private String[] biometricActions() {
        if (Build.VERSION.SDK_INT >= 30) {
            return new String[]{Settings.ACTION_BIOMETRIC_ENROLL, Settings.ACTION_SECURITY_SETTINGS};
        }
        return new String[]{Settings.ACTION_SECURITY_SETTINGS};
    }

    private void openWifiPanel() {
        if (Build.VERSION.SDK_INT >= 29) {
            openFirstAction(Settings.Panel.ACTION_WIFI, Settings.ACTION_WIFI_SETTINGS);
        } else {
            openFirstAction(Settings.ACTION_WIFI_SETTINGS);
        }
    }

    private void openInternetPanel() {
        if (Build.VERSION.SDK_INT >= 29) {
            openFirstAction(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_WIFI_SETTINGS);
        } else {
            openFirstAction(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_WIFI_SETTINGS);
        }
    }

    private Intent resolveFirst(String... actions) {
        PackageManager pm = c.getPackageManager();
        for (int i = 0; i < actions.length; i++) {
            Intent intent = new Intent(actions[i]);
            if (intent.resolveActivity(pm) != null) return intent;
        }
        return null;
    }

    private void openFirstAction(String... actions) {
        Intent intent = resolveFirst(actions);
        if (intent != null) {
            h.start(intent);
        } else {
            h.toast("This Android settings page is unavailable");
        }
    }

    private Runnable actionRunnable(final String... actions) {
        return new Runnable() {
            @Override public void run() { openFirstAction(actions); }
        };
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && getWindowToken() != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
        if (searchInput != null) searchInput.clearFocus();
    }

    // -------------------------------------------------------------------------
    // Shared UI Builders (iOS grouped style + Sith crimson 3D)
    // -------------------------------------------------------------------------

    private void addSectionHeader(LinearLayout parent, String label) {
        TextView tv = T.text(c, label, 12, T.DIM);
        tv.setPadding(T.dp(14), T.dp(16), T.dp(14), T.dp(6));
        parent.addView(tv);
    }

    private LinearLayout makeGroupCard() {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setClipToOutline(true);
        return card;
    }

    private void addGroupDivider(LinearLayout card) {
        View d = new View(c);
        d.setBackgroundColor(T.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1)));
        lp.leftMargin = T.dp(58);
        card.addView(d, lp);
    }

    private TextView addPageRow(LinearLayout card, String glyphId, String title, String value, Runnable onTap) {
        return addRow(card, glyphId, title, value, false, onTap);
    }

    private TextView addExternalRow(LinearLayout card, String glyphId, String title, String value, final String... actions) {
        return addRow(card, glyphId, title, value, true, new Runnable() {
            @Override public void run() { openFirstAction(actions); }
        });
    }

    private TextView addRow(LinearLayout card, String glyphId, String title, String value, boolean external, Runnable onTap) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(54));
        row.setPadding(T.dp(14), T.dp(10), T.dp(14), T.dp(10));

        // Small T.hot squircle icon badge
        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(T.hot(10));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyphId, T.INK));
        LayoutParams iLp = new LayoutParams(T.dp(17), T.dp(17), Gravity.CENTER);
        badge.addView(iv, iLp);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(T.dp(32), T.dp(32));
        bLp.rightMargin = T.dp(12);
        row.addView(badge, bLp);

        TextView titleView = T.text(c, title, 14, T.INK);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(titleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView valView = T.text(c, value == null ? "" : value, 12, T.DIM);
        valView.setSingleLine(true);
        valView.setEllipsize(TextUtils.TruncateAt.END);
        valView.setMaxWidth(T.dp(130));
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        vLp.leftMargin = T.dp(8);
        vLp.rightMargin = T.dp(8);
        row.addView(valView, vLp);

        ImageView accessory = new ImageView(c);
        accessory.setImageDrawable(external ? new ExternalArrow(T.DIM) : new Glyph("chevron", T.DIM));
        row.addView(accessory, new LinearLayout.LayoutParams(T.dp(15), T.dp(15)));

        T.tap(row, onTap);
        card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        return valView;
    }

    private TextView addInfoRow(LinearLayout card, String label, String value) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(50));
        row.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));

        TextView l = T.text(c, label, 14, T.INK);
        row.addView(l, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView v = T.text(c, value, 13, T.DIM);
        row.addView(v);
        card.addView(row);
        return v;
    }

    private View buildSwitchRow(String title, TextView subtitle, SithSwitch sw, final Runnable onToggle) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(58));
        row.setPadding(T.dp(16), T.dp(10), T.dp(14), T.dp(10));

        LinearLayout textCol = new LinearLayout(c);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView t = T.text(c, title, 14, T.INK);
        textCol.addView(t);
        if (subtitle != null) {
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            sLp.topMargin = T.dp(2);
            textCol.addView(subtitle, sLp);
        }
        row.addView(textCol, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(sw);

        T.tap(row, onToggle);
        sw.setOnToggle(onToggle);
        return row;
    }

    private View buildSliderRow(String glyphId, String title, TextView valueView, SithSlider slider) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(8));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph(glyphId, T.CRIMSON));
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(T.dp(17), T.dp(17));
        iLp.rightMargin = T.dp(10);
        head.addView(icon, iLp);

        TextView t = T.text(c, title, 14, T.INK);
        head.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        head.addView(valueView);
        box.addView(head);

        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, T.dp(48));
        sLp.topMargin = T.dp(2);
        box.addView(slider, sLp);
        return box;
    }

    private View buildPillsRow(String title, TextView valueView, PillGroup pills) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(14));

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = T.text(c, title, 14, T.INK);
        head.addView(t, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        if (valueView != null) head.addView(valueView);
        box.addView(head);

        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        pLp.topMargin = T.dp(10);
        box.addView(pills, pLp);
        return box;
    }

    private View buildWriteSettingsBanner() {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(T.round(T.CARD, 18, T.LINE));
        box.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14));

        TextView msg = T.text(c, "Allow modifying system settings so Sith OS can adjust display and touch options.", 12, T.DIM);
        box.addView(msg);

        TextView btn = T.text(c, "Open permission settings", 13, T.INK);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(T.hot(16));
        btn.setMinimumHeight(T.dp(44));
        btn.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));
        T.tap(btn, new Runnable() {
            @Override public void run() { openWriteSettingsPermission(); }
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = T.dp(10);
        box.addView(btn, bLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = T.dp(8);
        box.setLayoutParams(lp);
        return box;
    }

    private View buildSecureSettingsBanner(String message) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(T.round(T.CARD, 18, T.LINE));
        box.setPadding(T.dp(16), T.dp(14), T.dp(16), T.dp(14));

        TextView msg = T.text(c, message, 12, T.DIM);
        box.addView(msg);

        TextView btn = T.text(c, "Open wireless access setup", 13, T.INK);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(T.hot(16));
        btn.setMinimumHeight(T.dp(44));
        btn.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));
        T.tap(btn, new Runnable() {
            @Override public void run() { h.show(new PowerSheet(c, h), 'b'); }
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = T.dp(10);
        box.addView(btn, bLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = T.dp(8);
        box.setLayoutParams(lp);
        return box;
    }

    private View iconButton(String glyphId, int color, String desc, Runnable action) {
        FrameLayout btn = new FrameLayout(c);
        btn.setContentDescription(desc);
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyphId, color));
        btn.addView(iv, new LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
        btn.setLayoutParams(new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        T.tap(btn, action);
        return btn;
    }

    // -------------------------------------------------------------------------
    // Helper Models & Custom Controls (zero allocations in onDraw)
    // -------------------------------------------------------------------------

    private abstract static class Page {
        final View view;
        Page(View view) { this.view = view; }
        abstract void refresh();
        void onClosed() {}
    }

    private static final class SearchItem {
        final String title, subtitle, icon, haystack;
        final boolean external;
        final Runnable action;
        SearchItem(String title, String subtitle, String icon, String keywords, boolean external, Runnable action) {
            this.title = title;
            this.subtitle = subtitle;
            this.icon = icon;
            this.external = external;
            this.action = action;
            this.haystack = (title + " " + subtitle + " " + keywords).toLowerCase(Locale.ROOT);
        }
    }

    private static final class AppEntry {
        final ApplicationInfo info;
        final String pkg;
        final String label;
        final String searchKey;
        final boolean system;
        final boolean launchable;
        final Drawable sithIcon;
        AppEntry(ApplicationInfo info, String label, boolean system, boolean launchable, Drawable sithIcon) {
            this.info = info;
            this.pkg = info.packageName;
            this.label = label;
            this.system = system;
            this.launchable = launchable;
            this.sithIcon = sithIcon;
            this.searchKey = (label + " " + pkg).toLowerCase(Locale.ROOT);
        }
    }

    private static final class AppHolder {
        final View row;
        final ImageView icon;
        final TextView name, pkg, size;
        String pkgTag;
        AppHolder(View row, ImageView icon, TextView name, TextView pkg, TextView size) {
            this.row = row;
            this.icon = icon;
            this.name = name;
            this.pkg = pkg;
            this.size = size;
        }
    }

    /** Diagonal north-east arrow showing that a row leaves Sith OS into Android Settings. */
    private static final class ExternalArrow extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        ExternalArrow(int color) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onBoundsChange(Rect b) {
            float w = b.width();
            float h = b.height();
            float s = Math.min(w, h) / 24f;
            float ox = b.left + (w - 24f * s) * 0.5f;
            float oy = b.top + (h - 24f * s) * 0.5f;
            paint.setStrokeWidth(Math.max(1.5f, 2.0f * s));
            path.reset();
            path.moveTo(ox + 7f * s, oy + 17f * s);
            path.lineTo(ox + 17f * s, oy + 7f * s);
            path.moveTo(ox + 10f * s, oy + 7f * s);
            path.lineTo(ox + 17f * s, oy + 7f * s);
            path.lineTo(ox + 17f * s, oy + 14f * s);
        }

        @Override public void draw(Canvas canvas) { canvas.drawPath(path, paint); }
        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** iOS-calm toggle switch using GPU translationX only. */
    private static final class SithSwitch extends FrameLayout {
        private final View track;
        private final View thumb;
        private final Drawable trackOn = T.hot(15);
        private final Drawable trackOff = T.round(T.RAISED, 15, T.LINE);
        private final float travelPx = T.dp(22);
        private final String label;
        private boolean checked;

        SithSwitch(Context c, String label) {
            super(c);
            this.label = label;
            setMinimumWidth(T.dp(52));
            setMinimumHeight(T.dp(48));

            track = new View(c);
            track.setBackground(trackOff);
            addView(track, new LayoutParams(T.dp(50), T.dp(28), Gravity.CENTER));

            thumb = new View(c);
            thumb.setBackground(T.round(T.INK, 12, 0));
            LayoutParams tLp = new LayoutParams(T.dp(22), T.dp(22), Gravity.CENTER_VERTICAL | Gravity.START);
            tLp.leftMargin = T.dp(4);
            addView(thumb, tLp);
            updateDesc();
        }

        void setOnToggle(Runnable action) {
            T.tap(this, action);
        }

        void setChecked(boolean on, boolean animate) {
            checked = on;
            track.setBackground(on ? trackOn : trackOff);
            float targetX = on ? travelPx : 0f;
            if (animate) {
                thumb.animate().translationX(targetX).setDuration(200).setInterpolator(T.OUT).start();
            } else {
                thumb.animate().cancel();
                thumb.setTranslationX(targetX);
            }
            updateDesc();
        }

        private void updateDesc() {
            setContentDescription(label + ", " + (checked ? "on" : "off"));
        }
    }

    /** Smooth crimson slider with zero allocations in onDraw and no requestLayout while dragging. */
    private static final class SithSlider extends View {
        interface Listener {
            void onSlide(int value, boolean fromUser, boolean finished);
        }

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbRing = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final RectF fillRect = new RectF();
        private final float trackH = T.dp(7);
        private final float thumbR = T.dp(11);
        private final float padX = T.dp(12);

        private int min, max, value;
        private boolean dragging;
        private Listener listener;

        SithSlider(Context c, int min, int max) {
            super(c);
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.value = min;

            trackPaint.setColor(T.RAISED);
            borderPaint.setColor(T.LINE);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setStrokeWidth(Math.max(1, T.dp(1)));
            fillPaint.setColor(T.CRIMSON);
            thumbPaint.setColor(T.INK);
            thumbRing.setColor(T.CRIMSON);
            thumbRing.setStyle(Paint.Style.STROKE);
            thumbRing.setStrokeWidth(T.dp(2));
        }

        void setOnSlideListener(Listener l) { this.listener = l; }

        void setRange(int min, int max) {
            this.min = min;
            this.max = Math.max(min + 1, max);
            if (value < this.min) value = this.min;
            if (value > this.max) value = this.max;
            invalidate();
        }

        void setValue(int v, boolean force) {
            if (dragging && !force) return;
            int clamped = Math.max(min, Math.min(max, v));
            if (clamped != value) {
                value = clamped;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float cy = getHeight() * 0.5f;
            float left = padX;
            float right = Math.max(left + 1f, w - padX);
            float halfH = trackH * 0.5f;
            float rad = halfH;

            trackRect.set(left, cy - halfH, right, cy + halfH);
            canvas.drawRoundRect(trackRect, rad, rad, trackPaint);
            canvas.drawRoundRect(trackRect, rad, rad, borderPaint);

            float frac = (float) (value - min) / (float) (max - min);
            float thumbX = left + frac * (right - left);

            if (thumbX > left + 1f) {
                fillRect.set(left, cy - halfH, thumbX, cy + halfH);
                canvas.drawRoundRect(fillRect, rad, rad, fillPaint);
            }

            float r = dragging ? thumbR * 1.12f : thumbR;
            canvas.drawCircle(thumbX, cy, r, thumbPaint);
            if (dragging) canvas.drawCircle(thumbX, cy, r, thumbRing);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                updateFromX(e.getX(), false);
                T.tick(this);
                invalidate();
                return true;
            } else if (act == MotionEvent.ACTION_MOVE) {
                updateFromX(e.getX(), false);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                updateFromX(e.getX(), true);
                invalidate();
                return true;
            }
            return super.onTouchEvent(e);
        }

        private void updateFromX(float x, boolean finished) {
            float left = padX;
            float right = Math.max(left + 1f, getWidth() - padX);
            float frac = Math.max(0f, Math.min(1f, (x - left) / (right - left)));
            int next = min + Math.round(frac * (max - min));
            boolean changed = next != value;
            value = next;
            if (changed) invalidate();
            if ((changed || finished) && listener != null) {
                listener.onSlide(value, true, finished);
            }
        }
    }

    /** Multi-row wrapping choice pills with T.hot active highlight and >=44dp touch height. */
    private static final class PillGroup extends LinearLayout {
        interface OnPick { void onPick(int index); }

        private final TextView[] pills;

        PillGroup(Context c, String[] labels, final OnPick onPick) {
            super(c);
            setOrientation(VERTICAL);
            pills = new TextView[labels.length];

            int perRow = labels.length <= 3 ? labels.length : (labels.length <= 5 ? 3 : 4);
            LinearLayout row = null;
            for (int i = 0; i < labels.length; i++) {
                if (i % perRow == 0) {
                    row = new LinearLayout(c);
                    row.setOrientation(HORIZONTAL);
                    LayoutParams rLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    if (i > 0) rLp.topMargin = T.dp(8);
                    addView(row, rLp);
                }
                final int idx = i;
                TextView p = T.text(c, labels[i], 13, T.DIM);
                p.setGravity(Gravity.CENTER);
                p.setMinimumHeight(T.dp(44));
                p.setSingleLine(true);
                p.setPadding(T.dp(8), T.dp(10), T.dp(8), T.dp(10));
                p.setBackground(T.round(T.RAISED, 16, T.LINE));
                T.tap(p, new Runnable() {
                    @Override public void run() { onPick.onPick(idx); }
                });
                LayoutParams pLp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                if (i % perRow > 0) pLp.leftMargin = T.dp(8);
                row.addView(p, pLp);
                pills[i] = p;
            }
        }

        void setSelected(int index) {
            for (int i = 0; i < pills.length; i++) {
                boolean on = i == index;
                pills[i].setBackground(on ? T.hot(16) : T.round(T.RAISED, 16, T.LINE));
                pills[i].setTextColor(on ? T.INK : T.DIM);
            }
        }
    }
}
