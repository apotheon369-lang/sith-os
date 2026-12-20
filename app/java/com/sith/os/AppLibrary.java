package com.sith.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import org.json.JSONArray;
import org.json.JSONObject;

/** iOS-style App Library: search bar on top, two columns of 2x2 category cards, and recycled A-Z list. */
class AppLibrary extends FrameLayout implements Live {
    private static final String CAT_SITH = "Sith";
    private static final String CAT_SUGGESTIONS = "Suggestions";
    private static final String CAT_TOOLS = "Tools";
    private static final String CAT_MEDIA = "Media";
    private static final String CAT_SOCIAL = "Social";
    private static final String CAT_MONEY = "Money";
    private static final String CAT_SYSTEM = "System";
    private static final String CAT_OTHER = "Other";
    private static final String[] ORDER = {
            CAT_SITH, CAT_SUGGESTIONS, CAT_TOOLS, CAT_MEDIA, CAT_SOCIAL, CAT_MONEY, CAT_SYSTEM, CAT_OTHER
    };

    /** Store key: app key to the folder the user put it in. */
    private static final String MOVES = "libraryMoves";

    private static final String[] LETTERS = {
            "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
            "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#"
    };

    private static final Set<String> SYS_PKGS = set(
            "com.android.settings", "com.samsung.android.settings", "com.android.vending",
            "com.sec.android.app.samsungapps", "com.samsung.android.lool", "com.samsung.android.app.goodlock",
            "com.sec.android.easymover", "com.google.android.apps.wellbeing", "com.samsung.android.forest",
            "com.android.systemui", "com.google.android.gms", "com.samsung.android.fmm",
            "com.google.android.apps.adm", "com.android.stk"
    );
    private static final Set<String> SYS_TOKENS = set(
            "settings", "setupwizard", "updater", "softwareupdate", "devicecare", "wellbeing",
            "knox", "bixby", "accessibility", "systemui", "diagnostics", "launcher", "goodlock"
    );
    private static final Set<String> MONEY_TOKENS = set(
            "bank", "banking", "wallet", "cash", "cashapp", "venmo", "paypal", "zelle", "chase",
            "citi", "wellsfargo", "bofa", "capitalone", "amex", "discover", "stripe", "coinbase",
            "crypto", "binance", "robinhood", "fidelity", "schwab", "vanguard", "ynab", "credit",
            "finance", "invest", "trading", "stocks", "budget", "monzo", "revolut", "wise", "chime",
            "sofi", "klarna", "affirm", "spay", "gpay", "paisa", "usaa", "pnc", "hsbc", "barclays",
            "ally", "navyfederal", "etrade", "webull", "kraken", "metamask", "phantom", "turbotax",
            "intuit", "expensify", "splitwise", "creditkarma", "nerdwallet", "rocketmoney", "plaid",
            "pay", "payment", "payments", "money"
    );
    private static final String[] MONEY_SUBS = {
            "wallet", "paypal", "venmo", "cashapp", "coinbase", "robinhood", "banking", "turbotax",
            "creditkarma", "wellsfargo", "capitalone", "navyfederal", "squareup.cash", "bankofamerica",
            "americanexpress", "discoverfinancial"
    };
    private static final Set<String> MEDIA_TOKENS = set(
            "youtube", "spotify", "music", "audio", "podcast", "podcasts", "video", "videos", "player",
            "vlc", "mpv", "netflix", "hulu", "disney", "primevideo", "avod", "hbo", "twitch", "plex",
            "jellyfin", "emby", "kodi", "camera", "gallery", "gallery3d", "photos", "photo",
            "lightroom", "snapseed", "vsco", "soundcloud", "pandora", "tidal", "deezer", "audible",
            "kindle", "books", "book", "ebook", "reader", "tachiyomi", "mihon", "manga", "comic",
            "comics", "news", "game", "games", "gaming", "steam", "roblox", "minecraft", "supercell",
            "niantic", "xbox", "playstation", "nintendo", "radio", "fmradio", "shazam", "bandcamp",
            "mixcloud", "vimeo", "dailymotion", "crunchyroll", "stremio", "newpipe", "revanced",
            "tubi", "pluto", "peacock", "paramount", "espn", "imdb", "letterboxd", "goodreads",
            "pocketcasts", "antennapod", "poweramp", "musicolet", "capcut", "inshot", "canva",
            "pixlr", "picsart"
    );
    private static final String[] MEDIA_SUBS = {
            "youtube", "spotify", "netflix", "gallery", "camera", "podcast", "crunchyroll",
            "soundcloud", "newpipe", "revanced", "tachiyomi", "jellyfin", "primevideo"
    };
    private static final Set<String> SOCIAL_PKGS = set(
            "com.google.android.gm", "com.x.android", "com.tencent.mm", "im.vector.app",
            "com.facebook.katana", "com.facebook.orca", "com.instagram.barcelona",
            "org.thoughtcrime.securesms", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill"
    );
    private static final Set<String> SOCIAL_TOKENS = set(
            "messaging", "messages", "mms", "sms", "dialer", "contacts", "phone", "telecom",
            "whatsapp", "telegram", "messenger", "instagram", "facebook", "katana", "orca",
            "twitter", "discord", "snapchat", "reddit", "tiktok", "musically", "trill", "signal",
            "viber", "skype", "slack", "teams", "zoom", "wechat", "linkedin", "pinterest", "tumblr",
            "mastodon", "bluesky", "bsky", "threads", "tinder", "bumble", "hinge", "grindr", "chat",
            "social", "mail", "gmail", "outlook", "protonmail", "thunderbird", "k9", "meetup",
            "nextdoor", "quora", "kakao", "groupme", "element", "matrix", "irc", "bereal", "line",
            "duo", "tachyon", "meet"
    );
    private static final String[] SOCIAL_SUBS = {
            "whatsapp", "telegram", "messenger", "instagram", "facebook", "discord", "snapchat",
            "reddit", "tiktok", "messaging", "protonmail", "mastodon", "bluesky", "linkedin"
    };
    private static final Set<String> TOOLS_TOKENS = set(
            "termux", "terminal", "ssh", "shell", "console", "browser", "sbrowser", "chrome",
            "firefox", "mozilla", "fenix", "brave", "opera", "vivaldi", "edge", "duckduckgo",
            "torbrowser", "calc", "calculator", "popupcalculator", "clock", "clockpackage", "alarm",
            "timer", "calendar", "note", "notes", "keep", "obsidian", "notion", "todo", "tasks",
            "task", "file", "files", "myfiles", "explorer", "filemanager", "archive", "zarchiver",
            "zip", "pdf", "office", "docs", "sheets", "slides", "drive", "dropbox", "onedrive",
            "nextcloud", "syncthing", "maps", "waze", "navigation", "osmand", "gps", "compass",
            "weather", "translate", "dictionary", "keyboard", "gboard", "swiftkey", "vpn",
            "wireguard", "tailscale", "mullvad", "protonvpn", "openvpn", "adguard", "bitwarden",
            "keepass", "onepassword", "authenticator", "auth", "totp", "aegis", "scanner", "qr",
            "barcode", "ftp", "adb", "shizuku", "git", "code", "ide", "editor", "debug", "wifi",
            "ping", "speedtest", "measure", "torch", "flashlight", "recorder", "voicenote", "backup",
            "share", "print", "remote", "vnc", "rdp", "openai", "chatgpt", "claude", "gemini",
            "perplexity", "copilot", "wolfram", "desmos", "anki", "evernote", "onenote", "trello",
            "asana", "jira", "linear", "github", "gitlab", "utils", "utility", "tools", "tool",
            "toolbox"
    );
    private static final String[] TOOLS_SUBS = {
            "termux", "browser", "firefox", "chrome", "calculator", "calendar", "clockpackage",
            "myfiles", "bitwarden", "keepass", "tailscale", "wireguard", "obsidian", "syncthing",
            "authenticator", "translate", "weather", "speedtest", "voicenote", "zarchiver"
    };

    private static final Comparator<App> BY_LABEL = (a, b) -> {
        String la = a.label != null ? a.label : "";
        String lb = b.label != null ? b.label : "";
        int cmp = la.compareToIgnoreCase(lb);
        return cmp != 0 ? cmp : a.key().compareTo(b.key());
    };

    private static final ExecutorService BG = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "sith-applib");
            t.setDaemon(true);
            return t;
        }
    });
    private static final ConcurrentHashMap<String, Integer> CAT_CACHE = new ConcurrentHashMap<>();

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences.OnSharedPreferenceChangeListener prefListener = (sp, key) -> {
        if (Store.HIDDEN.equals(key) || Store.RECENT.equals(key) || MOVES.equals(key)) {
            if (this.shown) refresh(false);
        }
    };

    private final LinearLayout root;
    private final LinearLayout topRow;
    private final ImageView searchIcon;
    private final EditText searchEdit;
    private final FrameLayout clearBtn;
    private final TextView cancelBtn;
    private final FrameLayout content;
    private final ScrollView gridScroll;
    private final LinearLayout gridContainer;
    private final TextView emptyGrid;
    private final FrameLayout listWrap;
    private final ListView listView;
    private final TextView emptySearch;
    private final IndexBar indexBar;
    private final BubbleView indexBubble;
    private final AlphabetAdapter listAdapter;

    private final List<App> visibleApps = new ArrayList<>();
    private final List<Category> categories = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final int[] sectionPos = new int[LETTERS.length];

    private boolean shown;
    private boolean searching;
    private boolean suppressText;
    private boolean bubbleShowing;
    private int loadGen;
    private CategorySheet openSheet;

    AppLibrary(Context c, Host h) {
        super(c);
        this.host = h;
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
        Arrays.fill(sectionPos, -1);

        root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        addView(root, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        // Top search bar
        topRow = new LinearLayout(c);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(T.dp(16), T.dp(12), T.dp(16), T.dp(12));
        root.addView(topRow, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout searchPill = new LinearLayout(c);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setBackground(T.plate(24));
        searchPill.setMinimumHeight(T.dp(48));
        searchPill.setPadding(T.dp(14), 0, T.dp(4), 0);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        topRow.addView(searchPill, pillLp);

        searchIcon = new ImageView(c);
        searchIcon.setImageDrawable(new Glyph("search", T.DIM));
        searchIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams sIconLp = new LinearLayout.LayoutParams(T.dp(20), T.dp(20));
        sIconLp.rightMargin = T.dp(10);
        searchPill.addView(searchIcon, sIconLp);

        searchEdit = new EditText(c);
        searchEdit.setBackground(null);
        searchEdit.setHint("App library");
        searchEdit.setHintTextColor(T.DIM);
        searchEdit.setTextColor(T.INK);
        searchEdit.setHighlightColor(T.alpha(T.CRIMSON, 0.35f));
        searchEdit.setTextSize(14);
        searchEdit.setTypeface(T.body());
        searchEdit.setIncludeFontPadding(false);
        searchEdit.setSingleLine(true);
        searchEdit.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        searchEdit.setPadding(0, T.dp(10), 0, T.dp(10));
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable cur = new GradientDrawable();
            cur.setColor(T.CRIMSON);
            cur.setSize(Math.max(2, T.dp(2)), T.dp(18));
            searchEdit.setTextCursorDrawable(cur);
        }
        searchPill.addView(searchEdit, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));

        clearBtn = new FrameLayout(c);
        clearBtn.setContentDescription("Clear search");
        clearBtn.setVisibility(GONE);
        ImageView clearIcon = new ImageView(c);
        clearIcon.setImageDrawable(new Glyph("close", T.DIM));
        clearIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams ciLp = new FrameLayout.LayoutParams(T.dp(18), T.dp(18), Gravity.CENTER);
        clearBtn.addView(clearIcon, ciLp);
        T.tap(clearBtn, () -> {
            searchEdit.setText("");
            searchEdit.requestFocus();
            showKeyboard();
        });
        searchPill.addView(clearBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        searchPill.setOnClickListener(v -> {
            enterSearch(true);
            searchEdit.requestFocus();
            showKeyboard();
        });

        cancelBtn = T.text(c, "Cancel", 14, T.CRIMSON);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setMinimumHeight(T.dp(48));
        cancelBtn.setPadding(T.dp(12), 0, T.dp(4), 0);
        cancelBtn.setVisibility(GONE);
        T.tap(cancelBtn, () -> exitSearch(true));
        topRow.addView(cancelBtn, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, T.dp(48)));

        searchEdit.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !searching) enterSearch(true);
        });
        searchEdit.setOnClickListener(v -> {
            if (!searching) enterSearch(true);
        });
        searchEdit.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                hideKeyboard();
                return true;
            }
            return false;
        });
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (suppressText) return;
                boolean hasText = s != null && s.length() > 0;
                clearBtn.setVisibility(hasText ? VISIBLE : GONE);
                if (hasText && !searching) enterSearch(true);
                rebuildRows(s != null ? s.toString() : "");
            }
        });

        // Main content container (switches between category cards and A-Z ListView)
        content = new FrameLayout(c);
        root.addView(content, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        // 1. Category cards view
        gridScroll = new ScrollView(c);
        gridScroll.setVerticalScrollBarEnabled(false);
        gridScroll.setClipToPadding(false);
        gridScroll.setFillViewport(true);
        content.addView(gridScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        gridContainer = new LinearLayout(c);
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setPadding(T.dp(16), T.dp(4), T.dp(16), T.dp(24));
        gridScroll.addView(gridContainer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        emptyGrid = T.text(c, "No apps yet", 14, T.DIM);
        emptyGrid.setGravity(Gravity.CENTER);
        emptyGrid.setPadding(T.dp(24), T.dp(48), T.dp(24), T.dp(48));
        emptyGrid.setVisibility(GONE);
        gridContainer.addView(emptyGrid, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // 2. Alphabetical search list + right-edge letter index
        listWrap = new FrameLayout(c);
        listWrap.setVisibility(GONE);
        content.addView(listWrap, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        listView = new ListView(c);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setSelector(new ColorDrawable(0));
        listView.setVerticalScrollBarEnabled(false);
        listView.setClipToPadding(false);
        listView.setCacheColorHint(0);
        listView.setPadding(0, T.dp(4), 0, T.dp(24));
        listAdapter = new AlphabetAdapter();
        listView.setAdapter(listAdapter);
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(AbsListView view, int first, int visible, int total) {}
        });
        listWrap.addView(listView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        emptySearch = T.text(c, "No apps found", 14, T.DIM);
        emptySearch.setGravity(Gravity.CENTER);
        emptySearch.setVisibility(GONE);
        listWrap.addView(emptySearch, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        indexBar = new IndexBar(c);
        LayoutParams barLp = new LayoutParams(T.dp(48), LayoutParams.MATCH_PARENT, Gravity.END);
        barLp.topMargin = T.dp(8);
        barLp.bottomMargin = T.dp(16);
        listWrap.addView(indexBar, barLp);

        indexBubble = new BubbleView(c);
        indexBubble.setBackground(T.hot(26));
        indexBubble.setAlpha(0f);
        indexBubble.setVisibility(GONE);
        LayoutParams bubLp = new LayoutParams(T.dp(52), T.dp(52), Gravity.END | Gravity.TOP);
        bubLp.rightMargin = T.dp(52);
        listWrap.addView(indexBubble, bubLp);

        applyInsets();
    }

    @Override public void onShow() {
        applyInsets();
        if (!shown) {
            shown = true;
            host.store().onChange(prefListener);
        }
        refresh(true);
    }

    @Override public void onHide() {
        if (!shown) return;
        shown = false;
        loadGen++;
        main.removeCallbacksAndMessages(null);
        host.store().off(prefListener);
        hideKeyboard();
        hideBubbleImmediate();
        if (searching) exitSearch(false);
    }

    @Override public void onApps() {
        refresh(shown);
    }

    private void applyInsets() {
        int top = host.insetTop();
        int bottom = host.insetBottom();
        root.setPadding(0, top, 0, 0);
        gridContainer.setPadding(T.dp(16), T.dp(4), T.dp(16), bottom + T.dp(24));
        listView.setPadding(0, T.dp(4), 0, bottom + T.dp(24));
        LayoutParams barLp = (LayoutParams) indexBar.getLayoutParams();
        if (barLp != null && barLp.bottomMargin != bottom + T.dp(16)) {
            barLp.bottomMargin = bottom + T.dp(16);
            indexBar.setLayoutParams(barLp);
        }
    }

    private void enterSearch(boolean animate) {
        if (searching) return;
        searching = true;
        searchIcon.setImageDrawable(new Glyph("search", T.CRIMSON));
        rebuildRows(searchEdit.getText() != null ? searchEdit.getText().toString() : "");

        cancelBtn.animate().cancel();
        gridScroll.animate().cancel();
        listWrap.animate().cancel();

        cancelBtn.setVisibility(VISIBLE);
        listWrap.setVisibility(VISIBLE);
        if (animate) {
            cancelBtn.setAlpha(0f);
            cancelBtn.animate().alpha(1f).setDuration(200).setInterpolator(T.OUT).start();
            gridScroll.animate().alpha(0f).setDuration(180).setInterpolator(T.OUT).withEndAction(() -> {
                if (searching) gridScroll.setVisibility(GONE);
            }).start();
            listWrap.setAlpha(0f);
            listWrap.setTranslationY(T.dp(10));
            listWrap.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(T.OUT).start();
        } else {
            cancelBtn.setAlpha(1f);
            gridScroll.setAlpha(0f);
            gridScroll.setVisibility(GONE);
            listWrap.setAlpha(1f);
            listWrap.setTranslationY(0f);
        }
    }

    private void exitSearch(boolean animate) {
        if (!searching) return;
        searching = false;
        searchIcon.setImageDrawable(new Glyph("search", T.DIM));
        suppressText = true;
        searchEdit.setText("");
        suppressText = false;
        clearBtn.setVisibility(GONE);
        searchEdit.clearFocus();
        requestFocus();
        hideKeyboard();
        hideBubbleImmediate();

        cancelBtn.animate().cancel();
        gridScroll.animate().cancel();
        listWrap.animate().cancel();

        gridScroll.setVisibility(VISIBLE);
        if (animate) {
            cancelBtn.animate().alpha(0f).setDuration(180).setInterpolator(T.OUT).withEndAction(() -> {
                if (!searching) cancelBtn.setVisibility(GONE);
            }).start();
            listWrap.animate().alpha(0f).setDuration(180).setInterpolator(T.OUT).withEndAction(() -> {
                if (!searching) listWrap.setVisibility(GONE);
            }).start();
            gridScroll.setAlpha(0f);
            gridScroll.setTranslationY(T.dp(10));
            gridScroll.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(T.OUT).start();
        } else {
            cancelBtn.setAlpha(0f);
            cancelBtn.setVisibility(GONE);
            listWrap.setAlpha(0f);
            listWrap.setVisibility(GONE);
            gridScroll.setAlpha(1f);
            gridScroll.setTranslationY(0f);
        }
    }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(searchEdit, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && getWindowToken() != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
    }

    private void refresh(boolean allowBgLookup) {
        List<App> all = host.apps();
        Set<String> hidden = hiddenKeys();

        visibleApps.clear();
        Map<String, App> byKey = new HashMap<>(all.size() * 2);
        List<String> uncached = null;
        for (int i = 0; i < all.size(); i++) {
            App a = all.get(i);
            if (a == null) continue;
            String k = a.key();
            if (hidden.contains(k)) continue;
            visibleApps.add(a);
            byKey.put(k, a);
            if (allowBgLookup && a.pkg != null && !CAT_CACHE.containsKey(a.pkg)) {
                if (uncached == null) uncached = new ArrayList<>();
                uncached.add(a.pkg);
            }
        }
        Collections.sort(visibleApps, BY_LABEL);

        rebuildCategories(hidden, byKey);
        rebuildGrid();
        if (searching) {
            rebuildRows(searchEdit.getText() != null ? searchEdit.getText().toString() : "");
        }
        updateOpenSheet();

        if (allowBgLookup && uncached != null && !uncached.isEmpty()) {
            final int gen = ++loadGen;
            final List<String> toFetch = uncached;
            final PackageManager pm = getContext().getApplicationContext().getPackageManager();
            BG.execute(() -> {
                boolean anyNew = false;
                for (int i = 0; i < toFetch.size(); i++) {
                    String pkg = toFetch.get(i);
                    if (CAT_CACHE.containsKey(pkg)) continue;
                    int cat = ApplicationInfo.CATEGORY_UNDEFINED;
                    try {
                        ApplicationInfo ai;
                        if (Build.VERSION.SDK_INT >= 33) {
                            ai = pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0));
                        } else {
                            ai = pm.getApplicationInfo(pkg, 0);
                        }
                        if (ai != null) cat = ai.category;
                    } catch (Exception ignored) {
                        cat = ApplicationInfo.CATEGORY_UNDEFINED;
                    }
                    CAT_CACHE.put(pkg, cat);
                    anyNew = true;
                }
                if (anyNew) {
                    main.post(() -> {
                        if (!shown || gen != loadGen) return;
                        refresh(false);
                    });
                }
            });
        }
    }

    private Set<String> hiddenKeys() {
        JSONArray arr = host.store().array(Store.HIDDEN);
        if (arr.length() == 0) return Collections.emptySet();
        Set<String> set = new HashSet<>(arr.length() * 2);
        for (int i = 0; i < arr.length(); i++) {
            String k = arr.optString(i, "");
            if (!k.isEmpty()) set.add(k);
        }
        return set;
    }

    private List<App> recentApps(Set<String> hidden, Map<String, App> byKey) {
        JSONArray arr = host.store().array(Store.RECENT);
        if (arr.length() == 0) return Collections.emptyList();
        List<App> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            String k = arr.optString(i, "");
            if (k.isEmpty() || hidden.contains(k) || !seen.add(k)) continue;
            App a = byKey.get(k);
            if (a == null) a = host.app(k);
            if (a != null && !hidden.contains(a.key())) out.add(a);
        }
        return out;
    }

    private void rebuildCategories(Set<String> hidden, Map<String, App> byKey) {
        Map<String, List<App>> buckets = new LinkedHashMap<>();
        for (String name : ORDER) buckets.put(name, new ArrayList<App>());

        List<App> recent = recentApps(hidden, byKey);
        Map<String, Integer> recentRank = new HashMap<>(recent.size() * 2);
        for (int i = 0; i < recent.size(); i++) {
            recentRank.put(recent.get(i).key(), i);
        }
        buckets.get(CAT_SUGGESTIONS).addAll(recent);

        Map<String, String> moved = moves();
        for (int i = 0; i < visibleApps.size(); i++) {
            App a = visibleApps.get(i);
            String cat = moved.get(a.key());
            buckets.get(cat != null ? cat : autoFolder(a)).add(a);
        }

        categories.clear();
        for (String name : ORDER) {
            List<App> list = buckets.get(name);
            if (list == null || list.isEmpty()) continue;
            List<App> sheetApps = list;
            List<App> cardApps;
            if (CAT_SUGGESTIONS.equals(name) || recentRank.isEmpty()) {
                cardApps = list;
            } else {
                // Promote recently used apps to the large icon slots while keeping the expanded sheet alphabetical.
                cardApps = new ArrayList<>(list);
                Collections.sort(cardApps, (a, b) -> {
                    Integer ra = recentRank.get(a.key());
                    Integer rb = recentRank.get(b.key());
                    if (ra != null && rb != null) return Integer.compare(ra, rb);
                    if (ra != null) return -1;
                    if (rb != null) return 1;
                    return BY_LABEL.compare(a, b);
                });
            }
            categories.add(new Category(name, sheetApps, cardApps));
        }
    }

    private static String autoFolder(App a) {
        Integer cached = a.pkg != null ? CAT_CACHE.get(a.pkg) : null;
        return classify(a, cached != null ? cached : ApplicationInfo.CATEGORY_UNDEFINED);
    }

    /** The user's own choices; a folder this version doesn't know is ignored. */
    private Map<String, String> moves() {
        JSONObject o = host.store().object(MOVES);
        Map<String, String> out = new HashMap<>();
        for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next(), f = o.optString(k, "");
            if (!CAT_SUGGESTIONS.equals(f) && Arrays.asList(ORDER).contains(f)) out.put(k, f);
        }
        return out;
    }

    private Map<String, String> autoFolders() {
        Map<String, String> out = new HashMap<>();
        for (App a : visibleApps) out.put(a.key(), autoFolder(a));
        return out;
    }

    /** The plus of a folder: ticks apps to bring in. */
    private void openPicker(String folder) {
        Map<String, String> moved = moves();
        Set<String> offered = AppLibraryMoves.offered(autoFolders(), moved, folder), already = new HashSet<>();
        List<App> list = new ArrayList<>();
        for (App a : visibleApps) {
            if (!offered.contains(a.key())) continue;
            list.add(a);
            if (folder.equals(moved.get(a.key()))) already.add(a.key());
        }
        host.show(new AppLibraryPicker(getContext(), host, folder, list, already, ticked ->
                host.store().put(MOVES, new JSONObject(AppLibraryMoves.apply(autoFolders(), moves(), folder, ticked)))), 'f');
    }

    private static String classify(App app, int aiCategory) {
        String pkg = app.pkg != null ? app.pkg.toLowerCase(Locale.ROOT) : "";
        if (app.sith || pkg.startsWith("com.sith.") || pkg.contains("ulkrim")) return CAT_SITH;

        if (Build.VERSION.SDK_INT >= 31 && aiCategory == ApplicationInfo.CATEGORY_ACCESSIBILITY) {
            return CAT_SYSTEM;
        }
        if (SYS_PKGS.contains(pkg)) return CAT_SYSTEM;

        String[] parts = pkg.split("[._-]");
        if (hasToken(parts, SYS_TOKENS)) return CAT_SYSTEM;

        if (hasToken(parts, MONEY_TOKENS) || hasSub(pkg, MONEY_SUBS)) return CAT_MONEY;

        if (aiCategory == ApplicationInfo.CATEGORY_AUDIO
                || aiCategory == ApplicationInfo.CATEGORY_VIDEO
                || aiCategory == ApplicationInfo.CATEGORY_IMAGE
                || aiCategory == ApplicationInfo.CATEGORY_GAME
                || aiCategory == ApplicationInfo.CATEGORY_NEWS
                || hasToken(parts, MEDIA_TOKENS)
                || hasSub(pkg, MEDIA_SUBS)) {
            return CAT_MEDIA;
        }

        if (aiCategory == ApplicationInfo.CATEGORY_SOCIAL
                || SOCIAL_PKGS.contains(pkg)
                || hasToken(parts, SOCIAL_TOKENS)
                || hasSub(pkg, SOCIAL_SUBS)) {
            return CAT_SOCIAL;
        }

        if (aiCategory == ApplicationInfo.CATEGORY_PRODUCTIVITY
                || aiCategory == ApplicationInfo.CATEGORY_MAPS
                || hasToken(parts, TOOLS_TOKENS)
                || hasSub(pkg, TOOLS_SUBS)) {
            return CAT_TOOLS;
        }

        if (app.system) return CAT_SYSTEM;
        return CAT_OTHER;
    }

    private static boolean hasToken(String[] parts, Set<String> tokens) {
        for (int i = 0; i < parts.length; i++) {
            if (tokens.contains(parts[i])) return true;
        }
        return false;
    }

    private static boolean hasSub(String pkg, String[] subs) {
        for (int i = 0; i < subs.length; i++) {
            if (pkg.contains(subs[i])) return true;
        }
        return false;
    }

    private static Set<String> set(String... items) {
        return new HashSet<>(Arrays.asList(items));
    }

    private void rebuildGrid() {
        gridContainer.removeAllViews();
        if (categories.isEmpty()) {
            emptyGrid.setVisibility(VISIBLE);
            gridContainer.addView(emptyGrid);
            return;
        }
        emptyGrid.setVisibility(GONE);

        Context c = getContext();
        int colGap = T.dp(16);
        int rowGap = T.dp(4);
        for (int i = 0; i < categories.size(); i += 2) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) rLp.topMargin = rowGap;
            gridContainer.addView(row, rLp);

            View left = buildCategoryCard(categories.get(i));
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
            lLp.rightMargin = colGap / 2;
            row.addView(left, lLp);

            if (i + 1 < categories.size()) {
                View right = buildCategoryCard(categories.get(i + 1));
                LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                rtLp.leftMargin = colGap / 2;
                row.addView(right, rtLp);
            } else {
                View spacer = new View(c);
                LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(0, 1, 1f);
                spLp.leftMargin = colGap / 2;
                row.addView(spacer, spLp);
            }
        }
    }

    private View buildCategoryCard(final Category cat) {
        Context c = getContext();
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        SquareFrameLayout card = new SquareFrameLayout(c);
        card.setBackground(T.plate(26));
        int pad = T.dp(12);
        card.setPadding(pad, pad, pad, pad);
        card.setOnClickListener(v -> {
            T.tick(v);
            openCategory(cat);
        });
        col.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        card.addView(grid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        int gap = T.dp(10);
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        topLp.bottomMargin = gap / 2;
        grid.addView(top, topLp);

        LinearLayout bot = new LinearLayout(c);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams botLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        botLp.topMargin = gap / 2;
        grid.addView(bot, botLp);

        List<App> list = cat.gridApps;
        int n = list.size();

        addCell(top, n > 0 ? buildLargeIcon(list.get(0)) : new View(c), true, gap);
        addCell(top, n > 1 ? buildLargeIcon(list.get(1)) : new View(c), false, gap);
        addCell(bot, n > 2 ? buildLargeIcon(list.get(2)) : new View(c), true, gap);

        View fourth;
        if (n > 4) {
            fourth = buildMiniCluster(cat);
        } else if (n == 4) {
            fourth = buildLargeIcon(list.get(3));
        } else {
            fourth = new View(c);
        }
        addCell(bot, fourth, false, gap);

        TextView label = T.text(c, cat.name, 14, T.INK);
        label.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setMinimumHeight(T.dp(48));
        label.setPadding(T.dp(4), T.dp(8), T.dp(4), T.dp(8));
        T.tap(label, () -> openCategory(cat));
        col.addView(label, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        return col;
    }

    private static void addCell(LinearLayout row, View child, boolean first, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        if (first) lp.rightMargin = gap / 2;
        else lp.leftMargin = gap / 2;
        row.addView(child, lp);
    }

    private View buildLargeIcon(final App app) {
        Context c = getContext();
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setContentDescription(app.label != null ? app.label : app.pkg);
        bindIcon(iv, app, 14);
        T.tap(iv, () -> host.launch(app, iv));
        iv.setOnLongClickListener(v -> {
            T.tick(v);
            host.menu(app, v);
            return true;
        });
        return iv;
    }

    private View buildMiniCluster(final Category cat) {
        Context c = getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setContentDescription("Open " + cat.name);
        int g = T.dp(4);

        LinearLayout r0 = new LinearLayout(c);
        r0.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r0Lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        r0Lp.bottomMargin = g / 2;
        box.addView(r0, r0Lp);

        LinearLayout r1 = new LinearLayout(c);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        r1Lp.topMargin = g / 2;
        box.addView(r1, r1Lp);

        List<App> list = cat.gridApps;
        int n = list.size();
        addCell(r0, n > 3 ? buildSmallIcon(list.get(3)) : new View(c), true, g);
        addCell(r0, n > 4 ? buildSmallIcon(list.get(4)) : new View(c), false, g);
        addCell(r1, n > 5 ? buildSmallIcon(list.get(5)) : new View(c), true, g);
        addCell(r1, n > 6 ? buildSmallIcon(list.get(6)) : new View(c), false, g);

        T.tap(box, () -> openCategory(cat));
        return box;
    }

    private View buildSmallIcon(App app) {
        ImageView iv = new ImageView(getContext());
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        bindIcon(iv, app, 7);
        return iv;
    }

    private static void bindIcon(ImageView iv, App app, float placeholderRadiusDp) {
        if (app.icon != null) {
            iv.setBackground(null);
            iv.setImageDrawable(app.icon);
        } else {
            iv.setImageDrawable(null);
            iv.setBackground(T.round(T.RAISED, placeholderRadiusDp, T.LINE));
        }
    }

    private void openCategory(Category cat) {
        hideKeyboard();
        CategorySheet sheet = new CategorySheet(getContext(), cat);
        openSheet = sheet;
        host.show(sheet, 'f');
    }

    private void updateOpenSheet() {
        if (openSheet == null || !openSheet.isAttachedToWindow()) {
            openSheet = null;
            return;
        }
        String name = openSheet.categoryName;
        for (int i = 0; i < categories.size(); i++) {
            if (categories.get(i).name.equals(name)) {
                openSheet.update(categories.get(i));
                return;
            }
        }
        openSheet = null;
        host.dismiss();
    }

    private void rebuildRows(String rawQuery) {
        String q = rawQuery != null ? rawQuery.trim().toLowerCase(Locale.ROOT) : "";
        rows.clear();
        Arrays.fill(sectionPos, -1);

        int lastSection = -1;
        for (int i = 0; i < visibleApps.size(); i++) {
            App a = visibleApps.get(i);
            String label = a.label != null ? a.label : "";
            if (!q.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(q)) continue;
            int sec = sectionOf(label);
            if (sec != lastSection) {
                if (sectionPos[sec] == -1) sectionPos[sec] = rows.size();
                rows.add(Row.header(LETTERS[sec]));
                lastSection = sec;
            }
            rows.add(Row.app(a));
        }

        listAdapter.notifyDataSetChanged();
        indexBar.updatePresence(sectionPos);
        boolean empty = rows.isEmpty();
        emptySearch.setVisibility(empty ? VISIBLE : GONE);
        indexBar.setVisibility(empty ? GONE : VISIBLE);
    }

    private static int sectionOf(String label) {
        if (label != null) {
            String t = label.trim();
            if (!t.isEmpty()) {
                char c = Character.toUpperCase(t.charAt(0));
                if (c >= 'A' && c <= 'Z') return c - 'A';
            }
        }
        return LETTERS.length - 1;
    }

    private void jumpToSection(int letterIdx) {
        int target = findNearestPosition(letterIdx);
        if (target >= 0) {
            listView.setSelection(target);
        }
    }

    private int findNearestPosition(int idx) {
        if (sectionPos[idx] >= 0) return sectionPos[idx];
        for (int i = idx + 1; i < sectionPos.length; i++) {
            if (sectionPos[i] >= 0) return sectionPos[i];
        }
        for (int i = idx - 1; i >= 0; i--) {
            if (sectionPos[i] >= 0) return sectionPos[i];
        }
        return -1;
    }

    private void showBubble(String letter, float barY) {
        indexBubble.setLetter(letter);
        int bh = indexBubble.getHeight() > 0 ? indexBubble.getHeight() : T.dp(52);
        int maxY = Math.max(0, listWrap.getHeight() - bh - T.dp(16));
        float y = indexBar.getTop() + barY - bh * 0.5f;
        if (y < T.dp(8)) y = T.dp(8);
        if (y > maxY) y = maxY;
        indexBubble.setTranslationY(y);
        if (!bubbleShowing) {
            bubbleShowing = true;
            indexBubble.animate().cancel();
            indexBubble.setVisibility(VISIBLE);
            indexBubble.setScaleX(0.9f);
            indexBubble.setScaleY(0.9f);
            indexBubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(T.OUT).start();
        }
    }

    private void hideBubble() {
        if (!bubbleShowing) return;
        bubbleShowing = false;
        indexBubble.animate().cancel();
        indexBubble.animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(200).setInterpolator(T.OUT)
                .withEndAction(() -> {
                    if (!bubbleShowing) indexBubble.setVisibility(GONE);
                }).start();
    }

    private void hideBubbleImmediate() {
        bubbleShowing = false;
        indexBubble.animate().cancel();
        indexBubble.setAlpha(0f);
        indexBubble.setVisibility(GONE);
    }

    private static final class Category {
        final String name;
        final List<App> apps;
        final List<App> gridApps;

        Category(String name, List<App> apps, List<App> gridApps) {
            this.name = name;
            this.apps = apps;
            this.gridApps = gridApps;
        }
    }

    private static final class SquareFrameLayout extends FrameLayout {
        SquareFrameLayout(Context c) { super(c); }
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int exact = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
            super.onMeasure(exact, exact);
        }
    }

    private static final class Row {
        final boolean header;
        final String letter;
        final App app;

        private Row(boolean header, String letter, App app) {
            this.header = header;
            this.letter = letter;
            this.app = app;
        }
        static Row header(String letter) { return new Row(true, letter, null); }
        static Row app(App app) { return new Row(false, null, app); }
    }

    private static final class RowHolder {
        ImageView icon;
        TextView label;
        App app;
    }

    private final class AlphabetAdapter extends BaseAdapter {
        private static final int TYPE_HEADER = 0;
        private static final int TYPE_APP = 1;

        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int position) { return rows.get(position).header ? TYPE_HEADER : TYPE_APP; }
        @Override public boolean isEnabled(int position) { return !rows.get(position).header; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Row r = rows.get(position);
            Context c = getContext();
            if (r.header) {
                TextView tv;
                if (convertView == null) {
                    tv = T.text(c, "", 12, T.CRIMSON);
                    tv.setPadding(T.dp(16), T.dp(14), T.dp(48), T.dp(6));
                    tv.setLayoutParams(new AbsListView.LayoutParams(
                            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
                } else {
                    tv = (TextView) convertView;
                }
                tv.setText(r.letter);
                return tv;
            }

            RowHolder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(c);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(T.dp(56));
                row.setPadding(T.dp(16), T.dp(6), T.dp(48), T.dp(6));
                row.setLayoutParams(new AbsListView.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

                h = new RowHolder();
                h.icon = new ImageView(c);
                h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                h.icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(T.dp(44), T.dp(44));
                iLp.rightMargin = T.dp(14);
                row.addView(h.icon, iLp);

                h.label = T.text(c, "", 14, T.INK);
                h.label.setSingleLine(true);
                h.label.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(h.label, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

                final RowHolder holder = h;
                T.tap(row, () -> {
                    if (holder.app != null) host.launch(holder.app, holder.icon);
                });
                row.setOnLongClickListener(v -> {
                    if (holder.app != null) {
                        T.tick(v);
                        host.menu(holder.app, holder.icon);
                        return true;
                    }
                    return false;
                });

                row.setTag(h);
                convertView = row;
            } else {
                h = (RowHolder) convertView.getTag();
                convertView.animate().cancel();
                convertView.setScaleX(1f);
                convertView.setScaleY(1f);
                convertView.setAlpha(1f);
            }

            h.app = r.app;
            h.label.setText(r.app.label != null ? r.app.label : r.app.pkg);
            bindIcon(h.icon, r.app, 10);
            return convertView;
        }
    }

    /** Right-edge A-Z# scrubber; zero allocations in onDraw. */
    private final class IndexBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint.FontMetrics fm = new Paint.FontMetrics();
        private final boolean[] present = new boolean[LETTERS.length];
        private final int colorAbsent = T.alpha(T.DIM, 0.32f);
        private final float textHeight;
        private final int rightStripPx;
        private int active = -1;

        IndexBar(Context c) {
            super(c);
            paint.setTypeface(T.body());
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 11, c.getResources().getDisplayMetrics()));
            paint.getFontMetrics(fm);
            textHeight = fm.descent - fm.ascent;
            rightStripPx = T.dp(24);
            setContentDescription("Alphabetical index");
        }

        void updatePresence(int[] positions) {
            for (int i = 0; i < LETTERS.length; i++) {
                present[i] = positions[i] >= 0;
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            int h = getHeight();
            int w = getWidth();
            if (h <= 0 || w <= 0) return;

            int count = LETTERS.length;
            float step = (float) h / count;
            int stride = step < textHeight ? 2 : 1;
            float cx = w - rightStripPx * 0.5f;
            float baselineOffset = -(fm.ascent + fm.descent) * 0.5f;

            for (int i = 0; i < count; i += stride) {
                float cy = step * (i + 0.5f);
                if (i == active) paint.setColor(T.CRIMSON);
                else if (present[i]) paint.setColor(T.DIM);
                else paint.setColor(colorAbsent);
                canvas.drawText(LETTERS[i], cx, cy + baselineOffset, paint);
            }
            if (stride > 1 && (count - 1) % stride != 0) {
                int last = count - 1;
                float cy = step * (last + 0.5f);
                paint.setColor(last == active ? T.CRIMSON : (present[last] ? T.DIM : colorAbsent));
                canvas.drawText(LETTERS[last], cx, cy + baselineOffset, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int h = getHeight();
            if (h <= 0) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                if (a == MotionEvent.ACTION_DOWN) {
                    hideKeyboard();
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                int idx = (int) ((e.getY() / h) * LETTERS.length);
                if (idx < 0) idx = 0;
                if (idx >= LETTERS.length) idx = LETTERS.length - 1;
                if (idx != active) {
                    active = idx;
                    T.tick(this);
                    invalidate();
                    jumpToSection(idx);
                }
                showBubble(LETTERS[idx], e.getY());
                return true;
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                active = -1;
                invalidate();
                hideBubble();
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(false);
                return true;
            }
            return super.onTouchEvent(e);
        }
    }

    /** Floating crimson letter badge; draws directly to avoid requestLayout while dragging. */
    private static final class BubbleView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint.FontMetrics fm = new Paint.FontMetrics();
        private String letter = "";

        BubbleView(Context c) {
            super(c);
            paint.setTypeface(T.title());
            paint.setColor(T.INK);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 22, c.getResources().getDisplayMetrics()));
            paint.getFontMetrics(fm);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setLetter(String s) {
            if (!letter.equals(s)) {
                letter = s;
                invalidate();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            if (letter.isEmpty()) return;
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f - (fm.ascent + fm.descent) * 0.5f;
            canvas.drawText(letter, cx, cy, paint);
        }
    }

    private static final class GridHolder {
        ImageView icon;
        TextView label;
        App app;
    }

    /** Full-screen overlay sheet displaying every app in a category with recycled GridView cells. */
    private final class CategorySheet extends FrameLayout {
        final String categoryName;
        private final List<App> items = new ArrayList<>();
        private final TextView countView;
        private final GridAdapter adapter;

        CategorySheet(Context c, Category cat) {
            super(c);
            this.categoryName = cat.name;
            items.addAll(cat.apps);

            setBackgroundColor(T.alpha(T.VOID, 0.92f));
            setOnClickListener(v -> host.dismiss());

            LinearLayout panel = new LinearLayout(c);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(T.dp(16), host.insetTop() + T.dp(16), T.dp(16), host.insetBottom() + T.dp(16));
            addView(panel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            LinearLayout header = new LinearLayout(c);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(T.dp(4), 0, 0, T.dp(12));
            panel.addView(header, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            LinearLayout titles = new LinearLayout(c);
            titles.setOrientation(LinearLayout.VERTICAL);
            header.addView(titles, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            TextView title = T.heading(c, cat.name, 22);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            titles.addView(title, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            countView = T.text(c, countLabel(items.size()), 12, T.DIM);
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            cLp.topMargin = T.dp(2);
            titles.addView(countView, cLp);

            // Suggestions fills itself with what was used last, so there is nothing to add there
            if (!CAT_SUGGESTIONS.equals(cat.name)) {
                FrameLayout addBtn = new FrameLayout(c);
                addBtn.setBackground(T.plate(24));
                addBtn.setContentDescription("Add apps to " + cat.name);
                ImageView addIcon = new ImageView(c);
                addIcon.setImageDrawable(new Glyph("plus", T.CRIMSON));
                addIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                addBtn.addView(addIcon, new LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
                T.tap(addBtn, () -> openPicker(categoryName));
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(T.dp(48), T.dp(48));
                aLp.rightMargin = T.dp(10);
                header.addView(addBtn, aLp);
            }

            FrameLayout closeBtn = new FrameLayout(c);
            closeBtn.setBackground(T.plate(24));
            closeBtn.setContentDescription("Close " + cat.name);
            ImageView closeIcon = new ImageView(c);
            closeIcon.setImageDrawable(new Glyph("close", T.INK));
            closeIcon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            closeBtn.addView(closeIcon, new LayoutParams(T.dp(20), T.dp(20), Gravity.CENTER));
            T.tap(closeBtn, host::dismiss);
            header.addView(closeBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

            FrameLayout card = new FrameLayout(c);
            card.setBackground(T.plate(26));
            card.setClickable(true);
            panel.addView(card, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

            GridView grid = new GridView(c);
            grid.setNumColumns(4);
            grid.setHorizontalSpacing(T.dp(8));
            grid.setVerticalSpacing(T.dp(16));
            grid.setPadding(T.dp(14), T.dp(18), T.dp(14), T.dp(18));
            grid.setClipToPadding(false);
            grid.setVerticalScrollBarEnabled(false);
            grid.setSelector(new ColorDrawable(0));
            grid.setCacheColorHint(0);
            adapter = new GridAdapter();
            grid.setAdapter(adapter);
            card.addView(grid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        void update(Category cat) {
            items.clear();
            items.addAll(cat.apps);
            countView.setText(countLabel(items.size()));
            adapter.notifyDataSetChanged();
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (openSheet == this) openSheet = null;
        }

        private String countLabel(int n) {
            return n == 1 ? "1 app" : n + " apps";
        }

        private final class GridAdapter extends BaseAdapter {
            @Override public int getCount() { return items.size(); }
            @Override public App getItem(int position) { return items.get(position); }
            @Override public long getItemId(int position) { return position; }

            @Override public View getView(int position, View convertView, ViewGroup parent) {
                App app = items.get(position);
                GridHolder h;
                if (convertView == null) {
                    Context c = getContext();
                    LinearLayout cell = new LinearLayout(c);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.setPadding(T.dp(2), T.dp(4), T.dp(2), T.dp(4));

                    h = new GridHolder();
                    h.icon = new ImageView(c);
                    h.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    h.icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                    cell.addView(h.icon, new LinearLayout.LayoutParams(T.dp(56), T.dp(56)));

                    h.label = T.text(c, "", 12, T.INK);
                    h.label.setGravity(Gravity.CENTER);
                    h.label.setSingleLine(true);
                    h.label.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    lLp.topMargin = T.dp(6);
                    cell.addView(h.label, lLp);

                    final GridHolder holder = h;
                    T.tap(cell, () -> {
                        if (holder.app != null) host.launch(holder.app, holder.icon);
                    });
                    cell.setOnLongClickListener(v -> {
                        if (holder.app != null) {
                            T.tick(v);
                            host.menu(holder.app, holder.icon);
                            return true;
                        }
                        return false;
                    });
                    cell.setTag(h);
                    convertView = cell;
                } else {
                    h = (GridHolder) convertView.getTag();
                    convertView.animate().cancel();
                    convertView.setScaleX(1f);
                    convertView.setScaleY(1f);
                    convertView.setAlpha(1f);
                }

                h.app = app;
                h.label.setText(app.label != null ? app.label : app.pkg);
                bindIcon(h.icon, app, 14);
                return convertView;
            }
        }
    }
}
