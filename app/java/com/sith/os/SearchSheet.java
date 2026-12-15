package com.sith.os;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;

/** iOS Spotlight-style search sheet: apps, math, settings, contacts, DuckDuckGo, and AI terminal queries. */
class SearchSheet extends FrameLayout implements Live {
    private static final int MAX_APPS = 8;
    private static final int MAX_SETTINGS = 3;
    private static final int MAX_CONTACTS = 4;
    private static final long CONTACT_DEBOUNCE_MS = 120L;

    private final Host h;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger contactGen = new AtomicInteger();

    private final EditText input;
    private final ImageView clearBtn;
    private final ScrollView scroll;
    private final LinearLayout results;

    private ExecutorService bg;
    private boolean shown;
    private String currentQuery = "";
    private List<ContactHit> contactHits = Collections.emptyList();
    private boolean contactPermissionDenied;
    private Runnable topAction;
    private Runnable pendingContactTask;

    private static final SettingItem[] SETTINGS = {
        new SettingItem("Wi-Fi", "wifi wireless network internet", Settings.ACTION_WIFI_SETTINGS, "wifi"),
        new SettingItem("Bluetooth", "bluetooth devices audio pair", Settings.ACTION_BLUETOOTH_SETTINGS, "bluetooth"),
        new SettingItem("Display & brightness", "screen brightness dark theme font", Settings.ACTION_DISPLAY_SETTINGS, "sun"),
        new SettingItem("Sound & vibration", "volume audio ringtone vibrate mute", Settings.ACTION_SOUND_SETTINGS, "sound"),
        new SettingItem("Battery", "power saver charging usage", Settings.ACTION_BATTERY_SAVER_SETTINGS, "battery"),
        new SettingItem("Apps", "applications manage uninstall permissions", Settings.ACTION_APPLICATION_SETTINGS, "grid"),
        new SettingItem("Storage", "disk space memory files", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "folder"),
        new SettingItem("Location", "gps maps privacy", Settings.ACTION_LOCATION_SOURCE_SETTINGS, "location"),
        new SettingItem("Security", "lock screen fingerprint pin password", Settings.ACTION_SECURITY_SETTINGS, "gear"),
        new SettingItem("Privacy", "permissions data", Settings.ACTION_PRIVACY_SETTINGS, "info"),
        new SettingItem("Notifications", "alerts listener dnd", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "bell"),
        new SettingItem("Network & internet", "wireless mobile data sim", Settings.ACTION_WIRELESS_SETTINGS, "data"),
        new SettingItem("Mobile data & roaming", "cellular carrier sim", Settings.ACTION_DATA_ROAMING_SETTINGS, "data"),
        new SettingItem("Airplane mode", "flight offline radio", Settings.ACTION_AIRPLANE_MODE_SETTINGS, "airplane"),
        new SettingItem("Accessibility", "vision talkback captions", Settings.ACTION_ACCESSIBILITY_SETTINGS, "gear"),
        new SettingItem("Date & time", "clock timezone", Settings.ACTION_DATE_SETTINGS, "calendar"),
        new SettingItem("Language & region", "locale keyboard input", Settings.ACTION_LOCALE_SETTINGS, "keyboard"),
        new SettingItem("Developer options", "usb debugging adb", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "terminal"),
        new SettingItem("About phone", "device info android version", Settings.ACTION_DEVICE_INFO_SETTINGS, "info"),
        new SettingItem("Home & default apps", "launcher default browser", Settings.ACTION_HOME_SETTINGS, "grid"),
        new SettingItem("Default apps", "browser assistant sms phone", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "grid"),
        new SettingItem("Accounts & sync", "google backup", Settings.ACTION_SYNC_SETTINGS, "gear"),
        new SettingItem("NFC", "tap pay contactless", Settings.ACTION_NFC_SETTINGS, "bolt"),
        new SettingItem("VPN", "proxy tunnel network", Settings.ACTION_VPN_SETTINGS, "wifi"),
        new SettingItem("System settings", "preferences config", Settings.ACTION_SETTINGS, "gear")
    };

    SearchSheet(Context c, Host h) {
        super(c);
        this.h = h;
        setBackgroundColor(T.alpha(T.VOID, 0.94f));
        setClickable(true);

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(T.dp(16), h.insetTop() + T.dp(12), T.dp(16), h.insetBottom() + T.dp(8));
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top search bar row
        LinearLayout topBar = new LinearLayout(c);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topBar, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout fieldBox = new LinearLayout(c);
        fieldBox.setOrientation(LinearLayout.HORIZONTAL);
        fieldBox.setGravity(Gravity.CENTER_VERTICAL);
        fieldBox.setBackground(T.plate(18));
        fieldBox.setMinimumHeight(T.dp(48));
        fieldBox.setPadding(T.dp(12), 0, T.dp(4), 0);
        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        topBar.addView(fieldBox, fieldLp);

        ImageView searchIcon = new ImageView(c);
        searchIcon.setImageDrawable(new Glyph("search", T.CRIMSON));
        searchIcon.setContentDescription("Search");
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        iconLp.rightMargin = T.dp(10);
        fieldBox.addView(searchIcon, iconLp);

        input = new EditText(c);
        input.setHint("Search apps, math, settings...");
        input.setHintTextColor(T.DIM);
        input.setTextColor(T.INK);
        input.setTextSize(15);
        input.setTypeface(T.body());
        input.setBackground(null);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setPadding(0, T.dp(12), 0, T.dp(12));
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cursor = new GradientDrawable();
            cursor.setSize(T.dp(2), T.dp(20));
            cursor.setColor(T.CRIMSON);
            input.setTextCursorDrawable(cursor);
        }
        fieldBox.addView(input, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        clearBtn = new ImageView(c);
        clearBtn.setImageDrawable(new Glyph("close", T.DIM));
        clearBtn.setContentDescription("Clear search");
        clearBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        clearBtn.setPadding(T.dp(14), T.dp(14), T.dp(14), T.dp(14));
        clearBtn.setVisibility(GONE);
        T.tap(clearBtn, new Runnable() {
            @Override public void run() {
                input.setText("");
                input.requestFocus();
            }
        });
        fieldBox.addView(clearBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        TextView cancelBtn = T.text(c, "Cancel", 14, T.EMBER);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setMinimumHeight(T.dp(48));
        cancelBtn.setPadding(T.dp(12), 0, T.dp(4), 0);
        T.tap(cancelBtn, new Runnable() {
            @Override public void run() {
                dismissSheet();
            }
        });
        topBar.addView(cancelBtn, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48)));

        // Scrollable results area
        scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        scrollLp.topMargin = T.dp(10);
        root.addView(scroll, scrollLp);

        results = new LinearLayout(c);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setPadding(0, T.dp(2), 0, T.dp(24));
        scroll.addView(results, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s == null ? "" : s.toString();
                clearBtn.setVisibility(q.isEmpty() ? GONE : VISIBLE);
                onQueryChanged(q);
            }
        });

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_DONE) {
                    openTopHit();
                    return true;
                }
                if (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) openTopHit();
                    return true;
                }
                return false;
            }
        });
    }

    @Override public void onShow() {
        shown = true;
        if (bg == null || bg.isShutdown()) {
            bg = Executors.newSingleThreadExecutor();
        }
        contactHits = Collections.emptyList();
        contactPermissionDenied = false;
        currentQuery = "";
        if (input.getText().length() > 0) {
            input.setText("");
        } else {
            rebuild();
        }
        scroll.scrollTo(0, 0);
        input.requestFocus();
        main.post(new Runnable() {
            @Override public void run() {
                if (!shown) return;
                input.requestFocus();
                InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        });
    }

    @Override public void onHide() {
        shown = false;
        contactGen.incrementAndGet();
        main.removeCallbacksAndMessages(null);
        pendingContactTask = null;
        if (bg != null) {
            bg.shutdownNow();
            bg = null;
        }
        hideKeyboard();
        input.clearFocus();
    }

    @Override public void onApps() {
        if (shown) rebuild();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void dismissSheet() {
        hideKeyboard();
        h.dismiss();
    }

    private void openTopHit() {
        if (topAction != null) {
            T.tick(input);
            topAction.run();
        }
    }

    private void onQueryChanged(String raw) {
        currentQuery = raw;
        final String trimmed = raw.trim();
        if (pendingContactTask != null) {
            main.removeCallbacks(pendingContactTask);
            pendingContactTask = null;
        }
        contactGen.incrementAndGet();
        if (trimmed.length() < 2) {
            contactHits = Collections.emptyList();
            contactPermissionDenied = false;
            rebuild();
            return;
        }
        if (hasContactsPermission()) {
            contactPermissionDenied = false;
            final int gen = contactGen.get();
            pendingContactTask = new Runnable() {
                @Override public void run() {
                    queryContactsAsync(trimmed, gen);
                }
            };
            main.postDelayed(pendingContactTask, CONTACT_DEBOUNCE_MS);
        } else {
            contactHits = Collections.emptyList();
            contactPermissionDenied = true;
        }
        rebuild();
    }

    private boolean hasContactsPermission() {
        return getContext().checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    private void queryContactsAsync(final String query, final int gen) {
        ExecutorService exec = bg;
        if (!shown || exec == null || exec.isShutdown()) return;
        final Context appCtx = getContext().getApplicationContext();
        try {
            exec.execute(new Runnable() {
                @Override public void run() {
                    if (gen != contactGen.get()) return;
                    final List<ContactHit> hits = new ArrayList<>();
                    boolean denied = false;
                    Cursor cur = null;
                    try {
                        ContentResolver cr = appCtx.getContentResolver();
                        String[] proj = {
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                        };
                        String like = "%" + query + "%";
                        String sel = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " LIKE ? OR "
                                + ContactsContract.CommonDataKinds.Phone.NUMBER + " LIKE ?";
                        cur = cr.query(
                                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                                proj,
                                sel,
                                new String[]{like, like},
                                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " ASC");
                        if (cur != null) {
                            Set<Long> seen = new HashSet<>();
                            while (cur.moveToNext() && hits.size() < 20) {
                                if (gen != contactGen.get()) return;
                                long id = cur.getLong(0);
                                if (!seen.add(id)) continue;
                                String lookup = cur.getString(1);
                                String name = cur.getString(2);
                                String number = cur.getString(3);
                                if (TextUtils.isEmpty(name)) name = number;
                                if (TextUtils.isEmpty(name)) continue;
                                int score = Math.max(rank(query, name), number == null ? 0 : rank(query, number) / 2);
                                hits.add(new ContactHit(id, lookup, name, number == null ? "" : number, score));
                            }
                        }
                    } catch (SecurityException se) {
                        denied = true;
                    } catch (Exception ignored) {
                    } finally {
                        if (cur != null) {
                            try { cur.close(); } catch (Exception ignored) {}
                        }
                    }
                    Collections.sort(hits, new Comparator<ContactHit>() {
                        @Override public int compare(ContactHit a, ContactHit b) {
                            int d = Integer.compare(b.score, a.score);
                            return d != 0 ? d : a.name.compareToIgnoreCase(b.name);
                        }
                    });
                    final List<ContactHit> top = hits.size() > MAX_CONTACTS ? hits.subList(0, MAX_CONTACTS) : hits;
                    final boolean finalDenied = denied;
                    main.post(new Runnable() {
                        @Override public void run() {
                            if (!shown || gen != contactGen.get()) return;
                            contactPermissionDenied = finalDenied;
                            contactHits = top;
                            rebuild();
                        }
                    });
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void rebuild() {
        results.removeAllViews();
        topAction = null;

        Context c = getContext();
        String trimmed = currentQuery.trim();

        if (trimmed.isEmpty()) {
            List<App> recent = recentApps();
            if (!recent.isEmpty()) {
                addSectionHeader("Recent");
                addAppsCard(recent, false);
            }
            TextView hint = T.text(c, "Type to search apps, calculate, open settings, or ask AI.", 12, T.DIM);
            hint.setPadding(T.dp(8), T.dp(16), T.dp(8), 0);
            results.addView(hint);
            return;
        }

        // 1. Calculator
        final String calcVal = Calc.eval(trimmed);
        if (calcVal != null) {
            Runnable copyCalc = new Runnable() {
                @Override public void run() {
                    copyToClipboard(calcVal);
                    h.toast("Copied " + calcVal);
                }
            };
            topAction = copyCalc;
            addSectionHeader("Calculator");
            addCalcCard(trimmed, calcVal, copyCalc);
        }

        // 2. Apps
        List<App> matchedApps = matchApps(trimmed);
        if (!matchedApps.isEmpty()) {
            boolean appsHaveTopHit = (topAction == null);
            if (appsHaveTopHit) {
                final App first = matchedApps.get(0);
                topAction = new Runnable() {
                    @Override public void run() {
                        hideKeyboard();
                        h.launch(first, null);
                        h.dismiss();
                    }
                };
            }
            addSectionHeader("Apps");
            addAppsCard(matchedApps, appsHaveTopHit);
        }

        // 3. Contacts
        if (!contactHits.isEmpty()) {
            addSectionHeader("Contacts");
            addContactsCard(contactHits);
        } else if (contactPermissionDenied && trimmed.length() >= 2) {
            addSectionHeader("Contacts");
            addContactsPermissionCard();
        }

        // 4. Settings
        List<SettingItem> matchedSettings = matchSettings(trimmed);
        if (!matchedSettings.isEmpty()) {
            addSectionHeader("Settings");
            addSettingsCard(matchedSettings);
        }

        // 5. Web & AI
        addSectionHeader("Web & AI");
        addActionsCard(trimmed);
    }

    private void addSectionHeader(String title) {
        TextView tv = T.text(getContext(), title, 12, T.DIM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.leftMargin = T.dp(6);
        lp.topMargin = results.getChildCount() == 0 ? T.dp(2) : T.dp(14);
        lp.bottomMargin = T.dp(6);
        results.addView(tv, lp);
    }

    private void addCalcCard(String expr, String value, Runnable onTap) {
        Context c = getContext();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(14), T.dp(14), T.dp(14), T.dp(14));
        card.setMinimumHeight(T.dp(64));

        FrameLayout badge = new FrameLayout(c);
        badge.setBackground(T.hot(14));
        ImageView icon = new ImageView(c);
        icon.setImageDrawable(new Glyph("bolt", T.INK));
        icon.setContentDescription("Calculator");
        FrameLayout.LayoutParams icLp = new FrameLayout.LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER);
        badge.addView(icon, icLp);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(T.dp(40), T.dp(40));
        bLp.rightMargin = T.dp(12);
        card.addView(badge, bLp);

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView resultTv = T.heading(c, "= " + value, 22);
        resultTv.setSingleLine(true);
        resultTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(resultTv);
        TextView exprTv = T.text(c, expr + " · Tap to copy", 12, T.DIM);
        exprTv.setSingleLine(true);
        exprTv.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        eLp.topMargin = T.dp(2);
        texts.addView(exprTv, eLp);
        card.addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        ImageView copyIcon = new ImageView(c);
        copyIcon.setImageDrawable(new Glyph("copy", T.EMBER));
        copyIcon.setContentDescription("Copy result");
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        cLp.leftMargin = T.dp(8);
        card.addView(copyIcon, cLp);

        T.tap(card, onTap);
        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addAppsCard(List<App> apps, boolean highlightFirst) {
        Context c = getContext();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(10), T.dp(12), T.dp(10), T.dp(10));

        int count = Math.min(apps.size(), MAX_APPS);
        int rows = (count + 3) / 4;
        for (int r = 0; r < rows; r++) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            if (r > 0) {
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                rLp.topMargin = T.dp(8);
                card.addView(row, rLp);
            } else {
                card.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
            }
            for (int col = 0; col < 4; col++) {
                int idx = r * 4 + col;
                if (idx < count) {
                    final App app = apps.get(idx);
                    final LinearLayout cell = new LinearLayout(c);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.setPadding(T.dp(4), T.dp(6), T.dp(4), T.dp(6));
                    if (highlightFirst && idx == 0) {
                        cell.setBackground(T.round(T.alpha(T.CRIMSON, 0.16f), 16, T.CRIMSON));
                    }

                    ImageView iv = new ImageView(c);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    Drawable icon = app.icon;
                    if (icon != null) {
                        iv.setImageDrawable(icon);
                    } else {
                        iv.setBackground(T.round(T.RAISED, 14, T.LINE));
                        iv.setPadding(T.dp(12), T.dp(12), T.dp(12), T.dp(12));
                        iv.setImageDrawable(new Glyph("grid", T.DIM));
                    }
                    cell.addView(iv, new LinearLayout.LayoutParams(T.dp(50), T.dp(50)));

                    TextView lbl = T.text(c, app.label, 12, T.INK);
                    lbl.setGravity(Gravity.CENTER_HORIZONTAL);
                    lbl.setSingleLine(true);
                    lbl.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    lLp.topMargin = T.dp(5);
                    cell.addView(lbl, lLp);

                    T.tap(cell, new Runnable() {
                        @Override public void run() {
                            hideKeyboard();
                            h.launch(app, cell);
                            h.dismiss();
                        }
                    });
                    cell.setOnLongClickListener(new OnLongClickListener() {
                        @Override public boolean onLongClick(View v) {
                            T.tick(v);
                            hideKeyboard();
                            h.menu(app, v);
                            return true;
                        }
                    });
                    row.addView(cell, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
                } else {
                    View spacer = new View(c);
                    row.addView(spacer, new LinearLayout.LayoutParams(0, T.dp(1), 1f));
                }
            }
        }
        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addContactsCard(List<ContactHit> hits) {
        Context c = getContext();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(6), T.dp(6), T.dp(6), T.dp(6));

        for (int i = 0; i < hits.size(); i++) {
            final ContactHit hit = hits.get(i);
            if (i > 0) card.addView(divider());
            Runnable action = new Runnable() {
                @Override public void run() {
                    Uri uri = ContactsContract.Contacts.getLookupUri(hit.id, hit.lookupKey);
                    Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                    dismissSheet();
                    h.start(intent);
                }
            };
            boolean isTop = (topAction == null && i == 0);
            if (isTop) topAction = action;

            String initial = hit.name.isEmpty() ? "?" : hit.name.substring(0, 1).toUpperCase(Locale.ROOT);
            TextView avatar = T.text(c, initial, 14, T.EMBER);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(T.round(T.RAISED, 18, T.LINE));
            card.addView(buildRow(avatar, hit.name, hit.number, isTop, action));
        }
        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addContactsPermissionCard() {
        Context c = getContext();
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(14), T.dp(10), T.dp(12), T.dp(10));
        card.setMinimumHeight(T.dp(52));

        TextView msg = T.text(c, "Contacts permission is off", 13, T.DIM);
        card.addView(msg, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        TextView btn = T.text(c, "Settings", 12, T.EMBER);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(T.round(T.RAISED, 18, T.CRIMSON));
        btn.setPadding(T.dp(14), T.dp(8), T.dp(14), T.dp(8));
        btn.setMinimumHeight(T.dp(36));
        Runnable openPerms = new Runnable() {
            @Override public void run() {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getContext().getPackageName(), null));
                dismissSheet();
                h.start(i);
            }
        };
        T.tap(card, openPerms);
        card.addView(btn, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addSettingsCard(List<SettingItem> items) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(6), T.dp(6), T.dp(6), T.dp(6));

        for (int i = 0; i < items.size(); i++) {
            final SettingItem item = items.get(i);
            if (i > 0) card.addView(divider());
            Runnable action = new Runnable() {
                @Override public void run() {
                    dismissSheet();
                    h.start(new Intent(item.action));
                }
            };
            boolean isTop = (topAction == null && i == 0);
            if (isTop) topAction = action;
            card.addView(buildRow(glyphBadge(item.glyph, T.INK), item.name, "Settings", isTop, action));
        }
        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void addActionsCard(final String query) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(T.plate(26));
        card.setPadding(T.dp(6), T.dp(6), T.dp(6), T.dp(6));

        Runnable webAction = new Runnable() {
            @Override public void run() {
                Uri uri = Uri.parse("https://duckduckgo.com/?q=" + Uri.encode(query));
                dismissSheet();
                h.start(new Intent(Intent.ACTION_VIEW, uri));
            }
        };
        boolean webIsTop = (topAction == null);
        if (webIsTop) topAction = webAction;

        card.addView(buildRow(
                glyphBadge("search", T.CRIMSON),
                "Search web for \"" + query + "\"",
                "DuckDuckGo",
                webIsTop,
                webAction));

        card.addView(divider());
        card.addView(buildRow(
                glyphBadge("terminal", T.CRIMSON),
                "Ask Claude",
                "Terminal · claude",
                false,
                new Runnable() {
                    @Override public void run() {
                        dismissSheet();
                        h.terminal("Claude", "claude " + bashQuote(query));
                    }
                }));

        card.addView(divider());
        card.addView(buildRow(
                glyphBadge("terminal", T.CRIMSON),
                "Ask agy",
                "Terminal · agy",
                false,
                new Runnable() {
                    @Override public void run() {
                        dismissSheet();
                        h.terminal("agy", "agy " + bashQuote(query));
                    }
                }));

        results.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private View glyphBadge(String glyphId, int color) {
        Context c = getContext();
        FrameLayout box = new FrameLayout(c);
        box.setBackground(T.round(T.RAISED, 12, T.LINE));
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(glyphId, color));
        box.addView(iv, new FrameLayout.LayoutParams(T.dp(18), T.dp(18), Gravity.CENTER));
        return box;
    }

    private View buildRow(View leading, String title, String subtitle, boolean highlight, Runnable action) {
        Context c = getContext();
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(T.dp(52));
        row.setPadding(T.dp(10), T.dp(8), T.dp(10), T.dp(8));
        if (highlight) {
            row.setBackground(T.round(T.alpha(T.CRIMSON, 0.16f), 18, T.CRIMSON));
        }

        LinearLayout.LayoutParams leadLp = new LinearLayout.LayoutParams(T.dp(36), T.dp(36));
        leadLp.rightMargin = T.dp(12);
        row.addView(leading, leadLp);

        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = T.text(c, title, 14, T.INK);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleTv);

        if (!TextUtils.isEmpty(subtitle)) {
            TextView subTv = T.text(c, subtitle, 12, T.DIM);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            sLp.topMargin = T.dp(1);
            texts.addView(subTv, sLp);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(c);
        chev.setImageDrawable(new Glyph("chevron", highlight ? T.EMBER : T.DIM));
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(T.dp(16), T.dp(16));
        chLp.leftMargin = T.dp(8);
        row.addView(chev, chLp);

        T.tap(row, action);
        return row;
    }

    private View divider() {
        View d = new View(getContext());
        d.setBackgroundColor(T.alpha(T.LINE, 0.55f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, T.dp(1)));
        lp.leftMargin = T.dp(58);
        lp.rightMargin = T.dp(10);
        d.setLayoutParams(lp);
        return d;
    }

    private void copyToClipboard(String text) {
        ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Calculator", text));
        }
    }

    private List<App> recentApps() {
        List<App> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        JSONArray rec = h.store().array(Store.RECENT);
        for (int i = 0; i < rec.length() && out.size() < MAX_APPS; i++) {
            String key = rec.optString(i, "");
            if (key.isEmpty() || !seen.add(key)) continue;
            App a = h.app(key);
            if (a != null) out.add(a);
        }
        if (out.isEmpty()) {
            List<App> all = h.apps();
            for (int i = 0; i < all.size() && out.size() < MAX_APPS; i++) {
                out.add(all.get(i));
            }
        }
        return out;
    }

    private List<App> matchApps(String query) {
        List<App> all = h.apps();
        List<Scored<App>> scored = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            int s = rank(query, a.label);
            if (s > 0) scored.add(new Scored<>(a, s));
        }
        Collections.sort(scored, new Comparator<Scored<App>>() {
            @Override public int compare(Scored<App> x, Scored<App> y) {
                int d = Integer.compare(y.score, x.score);
                return d != 0 ? d : x.item.label.compareToIgnoreCase(y.item.label);
            }
        });
        List<App> out = new ArrayList<>(Math.min(MAX_APPS, scored.size()));
        for (int i = 0; i < scored.size() && out.size() < MAX_APPS; i++) {
            out.add(scored.get(i).item);
        }
        return out;
    }

    private List<SettingItem> matchSettings(String query) {
        List<Scored<SettingItem>> scored = new ArrayList<>();
        for (int i = 0; i < SETTINGS.length; i++) {
            SettingItem item = SETTINGS[i];
            int nameScore = rank(query, item.name);
            int kwScore = rank(query, item.keywords) * 3 / 4;
            int s = Math.max(nameScore, kwScore);
            if (s >= 250) scored.add(new Scored<>(item, s));
        }
        Collections.sort(scored, new Comparator<Scored<SettingItem>>() {
            @Override public int compare(Scored<SettingItem> x, Scored<SettingItem> y) {
                int d = Integer.compare(y.score, x.score);
                return d != 0 ? d : x.item.name.compareToIgnoreCase(y.item.name);
            }
        });
        List<SettingItem> out = new ArrayList<>(Math.min(MAX_SETTINGS, scored.size()));
        for (int i = 0; i < scored.size() && out.size() < MAX_SETTINGS; i++) {
            out.add(scored.get(i).item);
        }
        return out;
    }

    /** Safely single-quotes a string for bash. */
    static String bashQuote(String s) {
        if (s == null) return "''";
        String clean = s.replace("\0", "");
        return "'" + clean.replace("'", "'\\''") + "'";
    }

    /**
     * Ranks query against target: exact > prefix > word start > initials > subsequence.
     * Returns 0 if no match.
     */
    static int rank(String query, String target) {
        if (query == null || target == null) return 0;
        String q = query.trim().toLowerCase(Locale.ROOT);
        String t = target.toLowerCase(Locale.ROOT);
        if (q.isEmpty() || t.isEmpty()) return 0;

        // 1. Exact
        if (t.equals(q)) return 1000;

        // 2. Prefix
        if (t.startsWith(q)) {
            return 900 - Math.min(80, t.length() - q.length());
        }

        // 3. Word start
        int limit = Math.min(t.length(), target.length()) - q.length();
        for (int i = 1; i <= limit; i++) {
            if (isWordBoundary(target, i) && t.regionMatches(i, q, 0, q.length())) {
                return 750 - Math.min(80, i) - Math.min(40, t.length() - q.length());
            }
        }

        // 4. Initials (word starts + camelCase transitions)
        StringBuilder init = new StringBuilder();
        for (int i = 0; i < target.length(); i++) {
            char ch = target.charAt(i);
            if (Character.isLetterOrDigit(ch) && (i == 0 || isWordBoundary(target, i))) {
                init.append(Character.toLowerCase(ch));
            }
        }
        String initials = init.toString();
        if (q.length() >= 2 && !initials.isEmpty()) {
            if (initials.equals(q)) return 590;
            if (initials.startsWith(q)) return 550 - Math.min(30, initials.length() - q.length());
            if (isSubsequence(q, initials)) return 510 - Math.min(30, initials.length() - q.length());
        }

        // 5. Subsequence (prefer tighter spans and earlier starts)
        int qi = 0;
        int first = -1;
        int prev = -1;
        int gaps = 0;
        for (int ti = 0; ti < t.length() && qi < q.length(); ti++) {
            if (t.charAt(ti) == q.charAt(qi)) {
                if (first < 0) first = ti;
                if (prev >= 0) gaps += (ti - prev - 1);
                prev = ti;
                qi++;
            }
        }
        if (qi == q.length()) {
            return Math.max(100, 400 - Math.min(180, gaps * 12) - Math.min(80, first * 4));
        }
        return 0;
    }

    private static boolean isWordBoundary(String s, int i) {
        if (i <= 0) return true;
        char prev = s.charAt(i - 1);
        char cur = s.charAt(i);
        if (!Character.isLetterOrDigit(prev)) return true;
        return Character.isLowerCase(prev) && Character.isUpperCase(cur);
    }

    private static boolean isSubsequence(String q, String t) {
        int qi = 0;
        for (int ti = 0; ti < t.length() && qi < q.length(); ti++) {
            if (t.charAt(ti) == q.charAt(qi)) qi++;
        }
        return qi == q.length();
    }

    private static final class Scored<E> {
        final E item;
        final int score;
        Scored(E item, int score) { this.item = item; this.score = score; }
    }

    private static final class SettingItem {
        final String name, keywords, action, glyph;
        SettingItem(String name, String keywords, String action, String glyph) {
            this.name = name; this.keywords = keywords; this.action = action; this.glyph = glyph;
        }
    }

    private static final class ContactHit {
        final long id;
        final String lookupKey, name, number;
        final int score;
        ContactHit(long id, String lookupKey, String name, String number, int score) {
            this.id = id; this.lookupKey = lookupKey; this.name = name; this.number = number; this.score = score;
        }
    }

    /** Small, safe recursive-descent calculator parser with bounded depth. */
    static final class Calc {
        private static final int MAX_DEPTH = 32;
        private final String s;
        private int pos;
        private int depth;
        private boolean hasOp;

        private Calc(String s) { this.s = s; }

        static String eval(String raw) {
            if (raw == null) return null;
            String norm = raw.trim()
                    .replace('\u00d7', '*')
                    .replace('\u00f7', '/')
                    .replace('\u2212', '-')
                    .replace('\u2013', '-');
            if (norm.isEmpty() || norm.length() > 120) return null;
            Calc p = new Calc(norm);
            try {
                double v = p.parseExpr();
                p.skipWs();
                if (p.pos != p.s.length() || !p.hasOp) return null;
                if (Double.isNaN(v) || Double.isInfinite(v)) return null;
                return format(v);
            } catch (RuntimeException e) {
                return null;
            }
        }

        private static String format(double v) {
            if (Math.abs(v) < 1e-12) return "0";
            if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e15) {
                return Long.toString(Math.round(v));
            }
            BigDecimal bd = new BigDecimal(v, new MathContext(10)).stripTrailingZeros();
            if (Math.abs(v) >= 1e-6 && Math.abs(v) < 1e12) {
                return bd.toPlainString();
            }
            return bd.toString();
        }

        private void skipWs() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        private boolean eat(char c) {
            skipWs();
            if (pos < s.length() && s.charAt(pos) == c) {
                pos++;
                return true;
            }
            return false;
        }

        private double parseExpr() {
            if (++depth > MAX_DEPTH) throw new IllegalArgumentException();
            try {
                double x = parseTerm();
                for (;;) {
                    if (eat('+')) { hasOp = true; x += parseTerm(); }
                    else if (eat('-')) { hasOp = true; x -= parseTerm(); }
                    else return x;
                }
            } finally {
                depth--;
            }
        }

        private double parseTerm() {
            double x = parseUnary();
            for (;;) {
                skipWs();
                if (pos >= s.length()) return x;
                char c = s.charAt(pos);
                if (c == '*') { pos++; hasOp = true; x *= parseUnary(); }
                else if (c == '/') { pos++; hasOp = true; x /= parseUnary(); }
                else if (c == '%' && startsPrimaryAfterPercent()) {
                    pos++; hasOp = true; x %= parseUnary();
                } else if (c == '(') {
                    hasOp = true; x *= parseUnary();
                } else {
                    return x;
                }
            }
        }

        private boolean startsPrimaryAfterPercent() {
            int i = pos + 1;
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            if (i >= s.length()) return false;
            char n = s.charAt(i);
            return (n >= '0' && n <= '9') || n == '.' || n == '(' || Character.isLetter(n);
        }

        private double parseUnary() {
            boolean neg = false;
            for (;;) {
                if (eat('+')) continue;
                if (eat('-')) { neg = !neg; continue; }
                break;
            }
            double x = parsePower();
            return neg ? -x : x;
        }

        private double parsePower() {
            double x = parsePostfix();
            if (eat('^')) {
                if (++depth > MAX_DEPTH) throw new IllegalArgumentException();
                try {
                    hasOp = true;
                    x = Math.pow(x, parseUnary());
                } finally {
                    depth--;
                }
            }
            return x;
        }

        private double parsePostfix() {
            double x = parsePrimary();
            for (;;) {
                skipWs();
                if (pos < s.length() && s.charAt(pos) == '%' && !startsPrimaryAfterPercent()) {
                    pos++;
                    hasOp = true;
                    x /= 100.0;
                } else {
                    return x;
                }
            }
        }

        private double parsePrimary() {
            skipWs();
            if (pos >= s.length()) throw new IllegalArgumentException();
            char c = s.charAt(pos);
            if (c == '(') {
                pos++;
                double x = parseExpr();
                if (!eat(')')) throw new IllegalArgumentException();
                return x;
            }
            if ((c >= '0' && c <= '9') || c == '.') {
                int start = pos;
                boolean dot = false;
                while (pos < s.length()) {
                    char ch = s.charAt(pos);
                    if (ch >= '0' && ch <= '9') pos++;
                    else if (ch == '.' && !dot) { dot = true; pos++; }
                    else break;
                }
                if (pos == start || (pos == start + 1 && dot)) throw new IllegalArgumentException();
                return Double.parseDouble(s.substring(start, pos));
            }
            if (Character.isLetter(c)) {
                int start = pos;
                while (pos < s.length() && Character.isLetter(s.charAt(pos))) pos++;
                String name = s.substring(start, pos).toLowerCase(Locale.ROOT);
                if (name.equals("pi")) return Math.PI;
                if (name.equals("e")) return Math.E;
                if (!eat('(')) throw new IllegalArgumentException();
                double arg = parseExpr();
                if (!eat(')')) throw new IllegalArgumentException();
                hasOp = true;
                if (name.equals("sqrt")) return Math.sqrt(arg);
                if (name.equals("abs")) return Math.abs(arg);
                if (name.equals("sin")) return Math.sin(arg);
                if (name.equals("cos")) return Math.cos(arg);
                if (name.equals("tan")) return Math.tan(arg);
                if (name.equals("ln")) return Math.log(arg);
                if (name.equals("log")) return Math.log10(arg);
                if (name.equals("round")) return Math.rint(arg);
                if (name.equals("floor")) return Math.floor(arg);
                if (name.equals("ceil")) return Math.ceil(arg);
                throw new IllegalArgumentException();
            }
            throw new IllegalArgumentException();
        }
    }
}
