package com.sith.os;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Free, legal Creative Commons albums from Internet Archive: browse, stream, and download. */
final class AlbumVault extends FrameLayout implements Live {
    private static final String USER_AGENT = "AlbumVault/1.0";
    private static final String[] MOODS = {
        "Dark ambient", "Industrial", "Synthwave", "Metal", "Electronic", "Orchestral"
    };
    private static final int PAGE_SIZE = 24;
    private static final int MAX_EMPTY_PAGES = 3;
    private static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
    private static final int MAX_COVER_BYTES = 3 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 5;
    private static final int NET_OFFLINE = 0, NET_UNMETERED = 1, NET_MOBILE = 2, NET_UNKNOWN = 3;
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audioManager;
    private final AudioAttributes audioAttrs;
    private final AudioFocusRequest focusRequest;

    private final LruCache<String, Bitmap> coverCache = new LruCache<String, Bitmap>(4 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };
    private final LruCache<String, Album> detailCache = new LruCache<>(16);
    private final Set<String> inFlightCovers = new HashSet<>();
    private final Set<String> missingCovers = new HashSet<>();

    private final List<Album> albums = new ArrayList<>();
    private final Map<String, TextView> moodChips = new LinkedHashMap<>();
    private final Map<String, DownloadBatch> downloads = new HashMap<>();

    private ExecutorService io;
    private boolean shown, loadedOnce, receiversRegistered;
    private String selectedMood;
    private String currentQuery = "";
    private int nextPage = 1;
    private boolean hasMore, loadingList;
    private int searchGen, detailGen;
    private Album detailAlbum;

    // Playback state (main thread only)
    private MediaPlayer player;
    private Album playingAlbum;
    private int playingIndex = -1;
    private boolean playerPrepared, playerPlaying, playerBuffering, playerCompleted, resumeOnFocusGain, seeking;
    private boolean hasAudioFocus;

    // Root layout views
    private final LinearLayout mainColumn;
    private final FrameLayout pagesBox;

    // Browse page views
    private final LinearLayout browsePage;
    private final EditText searchInput, albumInput;
    /** Live shows whose artists allow sharing; the collection page states the terms. */
    private static final String LIVE = "https://archive.org/details/etree";
    private final ImageView searchClear;
    private final ListView gridList;
    private final GridAdapter gridAdapter;
    private final FrameLayout loadMoreFooter;
    private final TextView loadMoreBtn;
    private final LinearLayout browseStateCard;
    private final TextView browseStateTitle, browseStateBody, browseStatePrimary, browseStateSecondary;

    // Detail page views
    private final LinearLayout detailPage;
    private final TextView detailBarTitle;
    private final ScrollView detailScroll;
    private final ImageView detailCover;
    private final TextView detailTitle, detailArtist, detailMeta;
    private final LinearLayout detailLicenseRow;
    private final TextView detailLicenseName, detailLicenseUrl;
    private final LinearLayout detailNoticeCard;
    private final TextView detailNoticeText, detailNoticeAction;
    private final TextView detailTracksMeta;
    private final LinearLayout detailTracksBox;
    private final LinearLayout detailStateCard;
    private final TextView detailStateTitle, detailStateBody, detailStateAction;
    private final LinearLayout playAlbumBtn, downloadAlbumBtn;
    private final ImageView playAlbumIcon, downloadAlbumIcon;
    private final TextView playAlbumText, downloadAlbumText;

    // Mini-player bar
    private final LinearLayout playerBar;
    private final ImageView playerCover;
    private final TextView playerTrackTitle, playerSubTitle;
    private final SeekBar playerSeek;
    private final FrameLayout playerPlayBtn;
    private final ImageView playerPlayIcon;

    // Mobile data confirm overlay
    private final FrameLayout confirmOverlay;
    private final TextView confirmTitle, confirmBody, confirmDest;
    private Album pendingDownloadAlbum;

    private final Runnable searchDebounce = () -> startSearch(true);

    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (!shown || player == null || !playerPrepared || !playerPlaying) return;
            updateProgressUi();
            main.postDelayed(this, 500);
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if (player == null) return;
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                hasAudioFocus = false;
                resumeOnFocusGain = false;
                pausePlayback();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                hasAudioFocus = false;
                resumeOnFocusGain = playerPlaying;
                pausePlayback();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                try { player.setVolume(0.25f, 0.25f); } catch (IllegalStateException ignored) {}
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                hasAudioFocus = true;
                try { player.setVolume(1f, 1f); } catch (IllegalStateException ignored) {}
                if (resumeOnFocusGain && playerPrepared) {
                    resumeOnFocusGain = false;
                    resumePlayback();
                }
            }
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                pausePlayback();
            }
        }
    };

    private final BroadcastReceiver downloadReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if (!DownloadManager.ACTION_DOWNLOAD_COMPLETE.equals(intent.getAction())) return;
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L);
            if (id < 0) return;
            onDownloadFinished(id);
        }
    };

    AlbumVault(Context c, Host h) {
        super(c);
        this.host = h;
        setBackgroundColor(T.VOID);
        this.audioManager = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        this.audioAttrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
        this.focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(audioAttrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusListener, main)
                .build();

        mainColumn = new LinearLayout(c);
        mainColumn.setOrientation(LinearLayout.VERTICAL);
        addView(mainColumn, new LayoutParams(-1, -1));

        pagesBox = new FrameLayout(c);
        mainColumn.addView(pagesBox, new LinearLayout.LayoutParams(-1, 0, 1f));

        // --- Browse Page ---
        browsePage = new LinearLayout(c);
        browsePage.setOrientation(LinearLayout.VERTICAL);
        pagesBox.addView(browsePage, new LayoutParams(-1, -1));

        // Browse header
        LinearLayout header = new LinearLayout(c);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(T.dp(16), T.dp(8), T.dp(8), T.dp(8));

        LinearLayout titleStack = new LinearLayout(c);
        titleStack.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleLine = new LinearLayout(c);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = T.heading(c, "Album vault", 22);
        titleLine.addView(heading);
        TextView runeWord = T.text(c, "vault", 12, T.alpha(T.CRIMSON, 0.8f));
        runeWord.setTypeface(T.rune());
        LinearLayout.LayoutParams runeLp = new LinearLayout.LayoutParams(-2, -2);
        runeLp.leftMargin = T.dp(8);
        titleLine.addView(runeWord, runeLp);
        titleStack.addView(titleLine);

        TextView subtitle = T.text(c, "Free, legal albums and live shows", 12, T.DIM);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-2, -2);
        subLp.topMargin = T.dp(2);
        titleStack.addView(subtitle, subLp);
        header.addView(titleStack, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView closeBtn = iconButton(c, "close", T.INK, "Close Album vault", host::dismiss);
        header.addView(closeBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        browsePage.addView(header, new LinearLayout.LayoutParams(-1, -2));

        // Search field
        LinearLayout searchBox = new LinearLayout(c);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(T.round(T.RAISED, 18, T.LINE));
        searchBox.setMinimumHeight(T.dp(48));
        searchBox.setPadding(T.dp(12), 0, T.dp(4), 0);

        ImageView searchIcon = glyphView(c, "search", T.DIM);
        searchBox.addView(searchIcon, new LinearLayout.LayoutParams(T.dp(20), T.dp(20)));

        searchInput = field(c, "Artist"); albumInput = field(c, "Album");
        searchInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1f));

        searchClear = iconButton(c, "close", T.DIM, "Clear search", () -> {
            currentQuery = "";
            searchInput.setText("");
            albumInput.setText("");
            main.removeCallbacks(searchDebounce);
            hideKeyboard();
            startSearch(true);
        });
        searchClear.setVisibility(GONE);
        searchBox.addView(searchClear, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, -2);
        searchLp.setMargins(T.dp(16), T.dp(4), T.dp(16), T.dp(8));
        browsePage.addView(searchBox, searchLp);
        LinearLayout albumRow = new LinearLayout(c);
        albumRow.setGravity(Gravity.CENTER_VERTICAL);
        albumInput.setBackground(T.round(T.RAISED, 18, T.LINE));
        albumInput.setPadding(T.dp(42), T.dp(12), T.dp(12), T.dp(12));
        albumRow.addView(albumInput, new LinearLayout.LayoutParams(0, T.dp(48), 1f));
        TextView find = T.text(c, "Find it", 15, T.INK);
        find.setGravity(Gravity.CENTER); find.setBackground(T.hot(18)); find.setPadding(T.dp(22), 0, T.dp(22), 0);
        T.tap(find, this::find);
        LinearLayout.LayoutParams findLp = new LinearLayout.LayoutParams(-2, T.dp(48)); findLp.leftMargin = T.dp(8); albumRow.addView(find, findLp);
        LinearLayout.LayoutParams albumLp = new LinearLayout.LayoutParams(-1, -2); albumLp.setMargins(T.dp(16), 0, T.dp(16), T.dp(8));
        browsePage.addView(albumRow, albumLp);

        // Mood chips strip
        HorizontalScrollView chipsScroll = new HorizontalScrollView(c);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout chipsRow = new LinearLayout(c);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(T.dp(16), T.dp(4), T.dp(16), T.dp(8));
        for (int i = 0; i < MOODS.length; i++) {
            final String mood = MOODS[i];
            TextView chip = T.text(c, mood, 13, T.INK);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(T.dp(48));
            chip.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));
            chip.setBackground(T.plate(24));
            T.tap(chip, () -> toggleMood(mood));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, T.dp(48));
            if (i > 0) clp.leftMargin = T.dp(8);
            chipsRow.addView(chip, clp);
            moodChips.put(mood, chip);
        }
        chipsScroll.addView(chipsRow);
        browsePage.addView(chipsScroll, new LinearLayout.LayoutParams(-1, -2));

        // Browse content area (grid + calm states)
        FrameLayout browseBody = new FrameLayout(c);
        browsePage.addView(browseBody, new LinearLayout.LayoutParams(-1, 0, 1f));

        gridList = new ListView(c);
        gridList.setDivider(null);
        gridList.setDividerHeight(0);
        gridList.setSelector(android.R.color.transparent);
        gridList.setClipToPadding(false);
        gridList.setPadding(0, T.dp(8), 0, T.dp(16));
        gridList.setVerticalScrollBarEnabled(false);

        loadMoreFooter = new FrameLayout(c);
        loadMoreFooter.setPadding(T.dp(16), T.dp(4), T.dp(16), T.dp(16));
        loadMoreBtn = T.text(c, "Load more albums", 14, T.INK);
        loadMoreBtn.setGravity(Gravity.CENTER);
        loadMoreBtn.setBackground(T.plate(18));
        loadMoreBtn.setMinHeight(T.dp(48));
        T.tap(loadMoreBtn, () -> {
            if (!loadingList && hasMore) fetchSearchPage(nextPage, false);
        });
        loadMoreFooter.addView(loadMoreBtn, new LayoutParams(-1, T.dp(48)));
        loadMoreFooter.setVisibility(GONE);
        gridList.addFooterView(loadMoreFooter, null, false);

        gridAdapter = new GridAdapter(c);
        gridList.setAdapter(gridAdapter);
        browseBody.addView(gridList, new LayoutParams(-1, -1));

        // Calm browse state overlay card
        browseStateCard = new LinearLayout(c);
        browseStateCard.setOrientation(LinearLayout.VERTICAL);
        browseStateCard.setGravity(Gravity.CENTER_HORIZONTAL);
        browseStateCard.setBackground(T.plate(26));
        browseStateCard.setPadding(T.dp(24), T.dp(24), T.dp(24), T.dp(24));

        browseStateTitle = T.heading(c, "Loading albums", 20);
        browseStateTitle.setGravity(Gravity.CENTER);
        browseStateCard.addView(browseStateTitle);

        browseStateBody = T.text(c, "Fetching Creative Commons releases from Internet Archive.", 14, T.DIM);
        browseStateBody.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
        sblp.topMargin = T.dp(8);
        browseStateCard.addView(browseStateBody, sblp);

        browseStatePrimary = T.text(c, "Try again", 14, T.INK);
        browseStatePrimary.setGravity(Gravity.CENTER);
        browseStatePrimary.setBackground(T.hot(18));
        browseStatePrimary.setPadding(T.dp(24), 0, T.dp(24), 0);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(-1, T.dp(48));
        splp.topMargin = T.dp(16);
        browseStateCard.addView(browseStatePrimary, splp);

        browseStateSecondary = T.text(c, "Network settings", 14, T.INK);
        browseStateSecondary.setGravity(Gravity.CENTER);
        browseStateSecondary.setBackground(T.plate(18));
        browseStateSecondary.setPadding(T.dp(24), 0, T.dp(24), 0);
        LinearLayout.LayoutParams sslp = new LinearLayout.LayoutParams(-1, T.dp(48));
        sslp.topMargin = T.dp(8);
        browseStateCard.addView(browseStateSecondary, sslp);

        LayoutParams stateCardLp = new LayoutParams(-1, -2, Gravity.CENTER);
        stateCardLp.setMargins(T.dp(24), T.dp(16), T.dp(24), T.dp(16));
        browseBody.addView(browseStateCard, stateCardLp);
        browseStateCard.setVisibility(GONE);

        // --- Album Detail Page ---
        detailPage = new LinearLayout(c);
        detailPage.setOrientation(LinearLayout.VERTICAL);
        detailPage.setBackgroundColor(T.VOID);
        detailPage.setClickable(true);
        detailPage.setVisibility(GONE);
        pagesBox.addView(detailPage, new LayoutParams(-1, -1));

        LinearLayout detailBar = new LinearLayout(c);
        detailBar.setOrientation(LinearLayout.HORIZONTAL);
        detailBar.setGravity(Gravity.CENTER_VERTICAL);
        detailBar.setPadding(T.dp(8), T.dp(8), T.dp(8), T.dp(4));

        ImageView backBtn = iconButton(c, "back", T.INK, "Back to albums", this::closeDetail);
        detailBar.addView(backBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        detailBarTitle = T.text(c, "Album", 14, T.DIM);
        detailBarTitle.setSingleLine(true);
        detailBarTitle.setEllipsize(TextUtils.TruncateAt.END);
        detailBarTitle.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dbtLp = new LinearLayout.LayoutParams(0, -2, 1f);
        dbtLp.leftMargin = T.dp(4);
        dbtLp.rightMargin = T.dp(4);
        detailBar.addView(detailBarTitle, dbtLp);

        ImageView detailCloseBtn = iconButton(c, "close", T.INK, "Close Album vault", host::dismiss);
        detailBar.addView(detailCloseBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));
        detailPage.addView(detailBar, new LinearLayout.LayoutParams(-1, -2));

        detailScroll = new ScrollView(c);
        detailScroll.setVerticalScrollBarEnabled(false);
        detailScroll.setClipToPadding(false);
        detailPage.addView(detailScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout detailContent = new LinearLayout(c);
        detailContent.setOrientation(LinearLayout.VERTICAL);
        detailContent.setPadding(T.dp(16), T.dp(8), T.dp(16), T.dp(16));
        detailScroll.addView(detailContent, new LayoutParams(-1, -2));

        // Hero card
        LinearLayout heroCard = new LinearLayout(c);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setBackground(T.plate(26));
        heroCard.setPadding(T.dp(16), T.dp(16), T.dp(16), T.dp(16));

        LinearLayout heroTop = new LinearLayout(c);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout coverWrap = new FrameLayout(c);
        coverWrap.setBackground(T.round(T.RAISED, 18, T.LINE));
        clipRounded(coverWrap, 18);
        ImageView coverPlaceholder = glyphView(c, "grid", T.alpha(T.DIM, 0.35f));
        coverWrap.addView(coverPlaceholder, new LayoutParams(T.dp(28), T.dp(28), Gravity.CENTER));
        detailCover = new ImageView(c);
        detailCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverWrap.addView(detailCover, new LayoutParams(-1, -1));
        heroTop.addView(coverWrap, new LinearLayout.LayoutParams(T.dp(108), T.dp(108)));

        LinearLayout heroText = new LinearLayout(c);
        heroText.setOrientation(LinearLayout.VERTICAL);
        detailTitle = T.heading(c, "", 20);
        detailTitle.setMaxLines(3);
        detailTitle.setEllipsize(TextUtils.TruncateAt.END);
        heroText.addView(detailTitle);

        detailArtist = T.text(c, "", 14, T.INK);
        detailArtist.setMaxLines(2);
        detailArtist.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams daLp = new LinearLayout.LayoutParams(-1, -2);
        daLp.topMargin = T.dp(6);
        heroText.addView(detailArtist, daLp);

        detailMeta = T.text(c, "", 12, T.DIM);
        detailMeta.setMaxLines(2);
        LinearLayout.LayoutParams dmLp = new LinearLayout.LayoutParams(-1, -2);
        dmLp.topMargin = T.dp(6);
        heroText.addView(detailMeta, dmLp);

        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(0, -2, 1f);
        htLp.leftMargin = T.dp(16);
        heroTop.addView(heroText, htLp);
        heroCard.addView(heroTop, new LinearLayout.LayoutParams(-1, -2));

        View heroDivider = new View(c);
        heroDivider.setBackgroundColor(T.LINE);
        LinearLayout.LayoutParams hdLp = new LinearLayout.LayoutParams(-1, Math.max(1, T.dp(1)));
        hdLp.topMargin = T.dp(14);
        hdLp.bottomMargin = T.dp(12);
        heroCard.addView(heroDivider, hdLp);

        // License row with link
        detailLicenseRow = new LinearLayout(c);
        detailLicenseRow.setOrientation(LinearLayout.HORIZONTAL);
        detailLicenseRow.setGravity(Gravity.CENTER_VERTICAL);
        detailLicenseRow.setBackground(T.round(T.RAISED, 18, T.LINE));
        detailLicenseRow.setMinimumHeight(T.dp(48));
        detailLicenseRow.setPadding(T.dp(12), T.dp(8), T.dp(12), T.dp(8));
        detailLicenseRow.setContentDescription("Open license page");

        ImageView licIcon = glyphView(c, "info", T.GREEN);
        detailLicenseRow.addView(licIcon, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));

        LinearLayout licTextCol = new LinearLayout(c);
        licTextCol.setOrientation(LinearLayout.VERTICAL);
        detailLicenseName = T.text(c, "", 13, T.INK);
        detailLicenseName.setSingleLine(true);
        detailLicenseName.setEllipsize(TextUtils.TruncateAt.END);
        licTextCol.addView(detailLicenseName);

        detailLicenseUrl = T.text(c, "", 12, T.EMBER);
        detailLicenseUrl.setSingleLine(true);
        detailLicenseUrl.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams luLp = new LinearLayout.LayoutParams(-1, -2);
        luLp.topMargin = T.dp(2);
        licTextCol.addView(detailLicenseUrl, luLp);

        LinearLayout.LayoutParams ltcLp = new LinearLayout.LayoutParams(0, -2, 1f);
        ltcLp.leftMargin = T.dp(10);
        ltcLp.rightMargin = T.dp(8);
        detailLicenseRow.addView(licTextCol, ltcLp);

        ImageView licChevron = glyphView(c, "chevron", T.EMBER);
        detailLicenseRow.addView(licChevron, new LinearLayout.LayoutParams(T.dp(16), T.dp(16)));
        T.tap(detailLicenseRow, this::openLicenseLink);
        heroCard.addView(detailLicenseRow, new LinearLayout.LayoutParams(-1, -2));

        detailContent.addView(heroCard, new LinearLayout.LayoutParams(-1, -2));

        // Optional inline notice card (permissions / download path status)
        detailNoticeCard = new LinearLayout(c);
        detailNoticeCard.setOrientation(LinearLayout.HORIZONTAL);
        detailNoticeCard.setGravity(Gravity.CENTER_VERTICAL);
        detailNoticeCard.setBackground(T.round(T.CARD, 18, T.LINE));
        detailNoticeCard.setPadding(T.dp(14), T.dp(12), T.dp(12), T.dp(12));
        detailNoticeCard.setVisibility(GONE);

        detailNoticeText = T.text(c, "", 12, T.INK);
        detailNoticeCard.addView(detailNoticeText, new LinearLayout.LayoutParams(0, -2, 1f));

        detailNoticeAction = T.text(c, "Settings", 13, T.EMBER);
        detailNoticeAction.setGravity(Gravity.CENTER);
        detailNoticeAction.setBackground(T.plate(18));
        detailNoticeAction.setMinHeight(T.dp(48));
        detailNoticeAction.setPadding(T.dp(14), 0, T.dp(14), 0);
        LinearLayout.LayoutParams dnaLp = new LinearLayout.LayoutParams(-2, T.dp(48));
        dnaLp.leftMargin = T.dp(10);
        detailNoticeCard.addView(detailNoticeAction, dnaLp);

        LinearLayout.LayoutParams dncLp = new LinearLayout.LayoutParams(-1, -2);
        dncLp.topMargin = T.dp(12);
        detailContent.addView(detailNoticeCard, dncLp);

        // Tracks header
        LinearLayout tracksHeader = new LinearLayout(c);
        tracksHeader.setOrientation(LinearLayout.HORIZONTAL);
        tracksHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView tracksLabel = T.text(c, "Tracks", 14, T.DIM);
        tracksHeader.addView(tracksLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        detailTracksMeta = T.text(c, "", 12, T.DIM);
        tracksHeader.addView(detailTracksMeta);
        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(-1, -2);
        thLp.topMargin = T.dp(16);
        thLp.bottomMargin = T.dp(8);
        detailContent.addView(tracksHeader, thLp);

        // Tracks list card
        detailTracksBox = new LinearLayout(c);
        detailTracksBox.setOrientation(LinearLayout.VERTICAL);
        detailTracksBox.setBackground(T.plate(26));
        detailTracksBox.setPadding(T.dp(8), T.dp(8), T.dp(8), T.dp(8));
        detailContent.addView(detailTracksBox, new LinearLayout.LayoutParams(-1, -2));

        // Detail calm state card (loading / offline / no MP3s)
        detailStateCard = new LinearLayout(c);
        detailStateCard.setOrientation(LinearLayout.VERTICAL);
        detailStateCard.setGravity(Gravity.CENTER_HORIZONTAL);
        detailStateCard.setBackground(T.plate(26));
        detailStateCard.setPadding(T.dp(20), T.dp(20), T.dp(20), T.dp(20));
        detailStateCard.setVisibility(GONE);

        detailStateTitle = T.text(c, "", 15, T.INK);
        detailStateTitle.setGravity(Gravity.CENTER);
        detailStateCard.addView(detailStateTitle);

        detailStateBody = T.text(c, "", 13, T.DIM);
        detailStateBody.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dsbLp = new LinearLayout.LayoutParams(-1, -2);
        dsbLp.topMargin = T.dp(6);
        detailStateCard.addView(detailStateBody, dsbLp);

        detailStateAction = T.text(c, "Try again", 14, T.INK);
        detailStateAction.setGravity(Gravity.CENTER);
        detailStateAction.setBackground(T.hot(18));
        detailStateAction.setPadding(T.dp(24), 0, T.dp(24), 0);
        LinearLayout.LayoutParams dsaLp = new LinearLayout.LayoutParams(-1, T.dp(48));
        dsaLp.topMargin = T.dp(14);
        detailStateCard.addView(detailStateAction, dsaLp);
        detailContent.addView(detailStateCard, new LinearLayout.LayoutParams(-1, -2));

        // Bottom one-hand action bar on detail page
        LinearLayout actionBar = new LinearLayout(c);
        actionBar.setOrientation(LinearLayout.HORIZONTAL);
        actionBar.setPadding(T.dp(16), T.dp(10), T.dp(16), T.dp(10));

        playAlbumBtn = new LinearLayout(c);
        playAlbumBtn.setOrientation(LinearLayout.HORIZONTAL);
        playAlbumBtn.setGravity(Gravity.CENTER);
        playAlbumBtn.setBackground(T.hot(18));
        playAlbumBtn.setPadding(T.dp(12), 0, T.dp(12), 0);
        playAlbumIcon = glyphView(c, "play", T.INK);
        playAlbumBtn.addView(playAlbumIcon, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));
        playAlbumText = T.text(c, "Play album", 14, T.INK);
        playAlbumText.setSingleLine(true);
        LinearLayout.LayoutParams patLp = new LinearLayout.LayoutParams(-2, -2);
        patLp.leftMargin = T.dp(8);
        playAlbumBtn.addView(playAlbumText, patLp);
        T.tap(playAlbumBtn, this::onPlayAlbumTap);
        actionBar.addView(playAlbumBtn, new LinearLayout.LayoutParams(0, T.dp(50), 1f));

        downloadAlbumBtn = new LinearLayout(c);
        downloadAlbumBtn.setOrientation(LinearLayout.HORIZONTAL);
        downloadAlbumBtn.setGravity(Gravity.CENTER);
        downloadAlbumBtn.setBackground(T.plate(18));
        downloadAlbumBtn.setPadding(T.dp(12), 0, T.dp(12), 0);
        downloadAlbumIcon = glyphView(c, "folder", T.EMBER);
        downloadAlbumBtn.addView(downloadAlbumIcon, new LinearLayout.LayoutParams(T.dp(18), T.dp(18)));
        downloadAlbumText = T.text(c, "Download", 14, T.INK);
        downloadAlbumText.setSingleLine(true);
        downloadAlbumText.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams datLp = new LinearLayout.LayoutParams(-2, -2);
        datLp.leftMargin = T.dp(8);
        downloadAlbumBtn.addView(downloadAlbumText, datLp);
        T.tap(downloadAlbumBtn, this::onDownloadAlbumTap);
        LinearLayout.LayoutParams dabLp = new LinearLayout.LayoutParams(0, T.dp(50), 1f);
        dabLp.leftMargin = T.dp(12);
        actionBar.addView(downloadAlbumBtn, dabLp);

        detailPage.addView(actionBar, new LinearLayout.LayoutParams(-1, -2));

        // --- Persistent Mini-Player Bar (low for one hand) ---
        playerBar = new LinearLayout(c);
        playerBar.setOrientation(LinearLayout.VERTICAL);
        playerBar.setBackground(T.plate(26));
        playerBar.setPadding(T.dp(12), T.dp(8), T.dp(8), 0);
        playerBar.setVisibility(GONE);

        LinearLayout playerRow = new LinearLayout(c);
        playerRow.setOrientation(LinearLayout.HORIZONTAL);
        playerRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout playerInfoTap = new LinearLayout(c);
        playerInfoTap.setOrientation(LinearLayout.HORIZONTAL);
        playerInfoTap.setGravity(Gravity.CENTER_VERTICAL);
        playerInfoTap.setMinimumHeight(T.dp(48));
        T.tap(playerInfoTap, () -> {
            if (playingAlbum != null && (detailPage.getVisibility() != VISIBLE || detailAlbum == null || !playingAlbum.id.equals(detailAlbum.id))) {
                openDetail(playingAlbum);
            }
        });

        FrameLayout miniCoverWrap = new FrameLayout(c);
        miniCoverWrap.setBackground(T.round(T.RAISED, 12, T.LINE));
        clipRounded(miniCoverWrap, 12);
        playerCover = new ImageView(c);
        playerCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniCoverWrap.addView(playerCover, new LayoutParams(-1, -1));
        playerInfoTap.addView(miniCoverWrap, new LinearLayout.LayoutParams(T.dp(42), T.dp(42)));

        LinearLayout playerTextCol = new LinearLayout(c);
        playerTextCol.setOrientation(LinearLayout.VERTICAL);
        playerTrackTitle = T.text(c, "", 14, T.INK);
        playerTrackTitle.setSingleLine(true);
        playerTrackTitle.setEllipsize(TextUtils.TruncateAt.END);
        playerTextCol.addView(playerTrackTitle);

        playerSubTitle = T.text(c, "", 12, T.DIM);
        playerSubTitle.setSingleLine(true);
        playerSubTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams pstLp = new LinearLayout.LayoutParams(-1, -2);
        pstLp.topMargin = T.dp(2);
        playerTextCol.addView(playerSubTitle, pstLp);

        LinearLayout.LayoutParams ptcLp = new LinearLayout.LayoutParams(0, -2, 1f);
        ptcLp.leftMargin = T.dp(10);
        ptcLp.rightMargin = T.dp(4);
        playerInfoTap.addView(playerTextCol, ptcLp);
        playerRow.addView(playerInfoTap, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView prevBtn = iconButton(c, "previous", T.INK, "Previous track", this::playPreviousTrack);
        playerRow.addView(prevBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        playerPlayBtn = new FrameLayout(c);
        playerPlayBtn.setContentDescription("Play");
        View playBg = new View(c);
        playBg.setBackground(T.hot(20));
        playerPlayBtn.addView(playBg, new LayoutParams(T.dp(40), T.dp(40), Gravity.CENTER));
        playerPlayIcon = glyphView(c, "play", T.INK);
        playerPlayBtn.addView(playerPlayIcon, new LayoutParams(T.dp(18), T.dp(18), Gravity.CENTER));
        T.tap(playerPlayBtn, this::togglePlayPause);
        playerRow.addView(playerPlayBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        ImageView nextBtn = iconButton(c, "next", T.INK, "Next track", this::playNextTrack);
        playerRow.addView(nextBtn, new LinearLayout.LayoutParams(T.dp(48), T.dp(48)));

        playerBar.addView(playerRow, new LinearLayout.LayoutParams(-1, -2));

        playerSeek = new SeekBar(c);
        styleSeekBar(playerSeek);
        playerSeek.setMax(1000);
        playerSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player != null && playerPrepared) {
                    int dur = safeDuration();
                    if (dur > 0) {
                        int target = (int) ((dur * (long) progress) / 1000L);
                        updatePlayerSubtitle(target, dur);
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                if (player != null && playerPrepared) {
                    int dur = safeDuration();
                    if (dur > 0) {
                        int target = (int) ((dur * (long) sb.getProgress()) / 1000L);
                        try { player.seekTo(target); } catch (IllegalStateException ignored) {}
                    }
                }
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(-1, T.dp(48));
        playerBar.addView(playerSeek, seekLp);

        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(-1, -2);
        pbLp.setMargins(T.dp(16), T.dp(4), T.dp(16), T.dp(8));
        mainColumn.addView(playerBar, pbLp);

        // --- Mobile Data Confirmation Overlay ---
        confirmOverlay = new FrameLayout(c);
        confirmOverlay.setBackgroundColor(T.alpha(T.VOID, 0.8f));
        confirmOverlay.setClickable(true);
        confirmOverlay.setVisibility(GONE);
        confirmOverlay.setOnClickListener(v -> hideConfirm());

        LinearLayout confirmCard = new LinearLayout(c);
        confirmCard.setOrientation(LinearLayout.VERTICAL);
        confirmCard.setBackground(T.plate(26));
        confirmCard.setPadding(T.dp(20), T.dp(20), T.dp(20), T.dp(20));
        confirmCard.setClickable(true);

        confirmTitle = T.heading(c, "Mobile data download", 20);
        confirmCard.addView(confirmTitle);

        confirmBody = T.text(c, "", 14, T.INK);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(-1, -2);
        cbLp.topMargin = T.dp(10);
        confirmCard.addView(confirmBody, cbLp);

        confirmDest = T.text(c, "", 12, T.DIM);
        LinearLayout.LayoutParams cdLp = new LinearLayout.LayoutParams(-1, -2);
        cdLp.topMargin = T.dp(6);
        confirmCard.addView(confirmDest, cdLp);

        LinearLayout confirmActions = new LinearLayout(c);
        confirmActions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancelBtn = T.text(c, "Cancel", 14, T.INK);
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setBackground(T.plate(18));
        T.tap(cancelBtn, this::hideConfirm);
        confirmActions.addView(cancelBtn, new LinearLayout.LayoutParams(0, T.dp(48), 1f));

        TextView proceedBtn = T.text(c, "Download", 14, T.INK);
        proceedBtn.setGravity(Gravity.CENTER);
        proceedBtn.setBackground(T.hot(18));
        T.tap(proceedBtn, () -> {
            Album target = pendingDownloadAlbum;
            hideConfirm();
            if (target != null) enqueueAlbumDownload(target, true);
        });
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(0, T.dp(48), 1f);
        prLp.leftMargin = T.dp(12);
        confirmActions.addView(proceedBtn, prLp);

        LinearLayout.LayoutParams caLp = new LinearLayout.LayoutParams(-1, -2);
        caLp.topMargin = T.dp(18);
        confirmCard.addView(confirmActions, caLp);

        LayoutParams ccLp = new LayoutParams(-1, -2, Gravity.BOTTOM);
        ccLp.setMargins(T.dp(16), T.dp(16), T.dp(16), T.dp(24));
        confirmOverlay.addView(confirmCard, ccLp);
        addView(confirmOverlay, new LayoutParams(-1, -1));

        applyInsets();
    }

    private void applyInsets() {
        int top = Math.max(host.insetTop(), T.dp(8));
        int bot = Math.max(host.insetBottom(), T.dp(8));
        mainColumn.setPadding(0, top, 0, bot);
        confirmOverlay.setPadding(0, top, 0, bot);
    }

    @Override public void onShow() {
        shown = true;
        applyInsets();
        ensureExecutor();
        registerReceivers();
        syncPendingDownloads();
        if (!loadedOnce && !loadingList) {
            startSearch(true);
        } else {
            updatePlayerUi();
            refreshDetailTrackHighlight();
            reloadVisibleCovers();
        }
    }

    @Override public void onHide() {
        shown = false;
        searchGen++;
        detailGen++;
        main.removeCallbacks(searchDebounce);
        main.removeCallbacks(progressTick);
        hideKeyboard();
        hideConfirmImmediate();
        stopPlayback(true);
        updatePlayerUi();
        refreshDetailTrackHighlight();
        unregisterReceivers();
        inFlightCovers.clear();
        if (io != null) {
            io.shutdownNow();
            io = null;
        }
    }

    @Override public void onApps() {}

    private void ensureExecutor() {
        if (io == null || io.isShutdown()) {
            io = Executors.newFixedThreadPool(3);
        }
    }

    private void registerReceivers() {
        if (receiversRegistered) return;
        Context c = getContext();
        try {
            IntentFilter noisy = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            IntentFilter dl = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) {
                c.registerReceiver(noisyReceiver, noisy, Context.RECEIVER_NOT_EXPORTED);
                c.registerReceiver(downloadReceiver, dl, Context.RECEIVER_EXPORTED);
            } else {
                c.registerReceiver(noisyReceiver, noisy);
                c.registerReceiver(downloadReceiver, dl);
            }
            receiversRegistered = true;
        } catch (SecurityException ignored) {
            receiversRegistered = false;
        }
    }

    private void unregisterReceivers() {
        if (!receiversRegistered) return;
        Context c = getContext();
        try { c.unregisterReceiver(noisyReceiver); } catch (IllegalArgumentException ignored) {}
        try { c.unregisterReceiver(downloadReceiver); } catch (IllegalArgumentException ignored) {}
        receiversRegistered = false;
    }

    // --- Moods & Search ---

    private void toggleMood(String mood) {
        if (mood.equals(selectedMood)) {
            selectedMood = null;
        } else {
            selectedMood = mood;
        }
        updateMoodChips();
        main.removeCallbacks(searchDebounce);
        hideKeyboard();
        startSearch(true);
    }

    private void updateMoodChips() {
        for (Map.Entry<String, TextView> e : moodChips.entrySet()) {
            boolean active = e.getKey().equals(selectedMood);
            TextView chip = e.getValue();
            chip.setBackground(active ? T.hot(24) : T.plate(24));
            chip.setTextColor(T.INK);
        }
    }

    private EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setBackground(null); e.setTypeface(T.body()); e.setTextSize(15); e.setTextColor(T.INK); e.setHintTextColor(T.DIM); e.setHint(hint);
        e.setSingleLine(true); e.setImeOptions(EditorInfo.IME_ACTION_SEARCH); e.setPadding(T.dp(10), T.dp(12), T.dp(6), T.dp(12));
        e.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_SEARCH) { find(); return true; } return false; });
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String artist = searchInput.getText().toString().trim(), album = albumInput.getText().toString().trim();
                String q = artist.isEmpty() && album.isEmpty() ? "" : artist + "\n" + album;
                searchClear.setVisibility(q.isEmpty() ? GONE : VISIBLE);
                if (q.equals(currentQuery)) return;
                currentQuery = q; main.removeCallbacks(searchDebounce); main.postDelayed(searchDebounce, 700);
            }
        });
        return e;
    }
    private void find() { main.removeCallbacks(searchDebounce); hideKeyboard(); startSearch(true); }
    /** Nothing free and legal was found: look where the artist sells or streams it, in the browser. */
    private void elsewhere(String site) { host.start(new Intent(Intent.ACTION_VIEW, Uri.parse(site + Uri.encode(currentQuery.replace('\n', ' ').trim())))); }

    private void startSearch(boolean reset) {
        if (!shown) return;
        if (reset) {
            searchGen++;
            albums.clear();
            gridAdapter.notifyDataSetChanged();
            nextPage = 1;
            hasMore = false;
            loadMoreFooter.setVisibility(GONE);
        }
        if (networkState() == NET_OFFLINE) {
            loadingList = false;
            showBrowseState("Offline",
                    "No internet connection right now. Connect to browse free Creative Commons albums.",
                    "Try again", () -> startSearch(true),
                    "Network settings", () -> openSettings(Settings.ACTION_WIRELESS_SETTINGS));
            return;
        }
        if (albums.isEmpty()) {
            showBrowseState("Loading albums",
                    "Fetching Creative Commons MP3 albums from Internet Archive.",
                    null, null, null, null);
        }
        fetchSearchPage(nextPage, reset);
    }

    private void fetchSearchPage(final int startPage, final boolean firstLoad) {
        ensureExecutor();
        final int gen = searchGen;
        final String mood = selectedMood;
        final String query = currentQuery;
        loadingList = true;
        if (!firstLoad) {
            loadMoreBtn.setText("Loading more...");
            loadMoreBtn.setAlpha(0.6f);
        }
        io.execute(() -> {
            List<Album> batch = new ArrayList<>();
            int page = startPage;
            boolean more = false;
            String error = null;
            int tries = 0;
            while (tries < MAX_EMPTY_PAGES && !Thread.currentThread().isInterrupted()) {
                tries++;
                try {
                    String url = buildSearchUrl(mood, query, page);
                    String body = httpGetString(url);
                    JSONObject root = new JSONObject(body);
                    JSONObject resp = root.optJSONObject("response");
                    if (resp == null) break;
                    int numFound = resp.optInt("numFound", 0);
                    JSONArray docs = resp.optJSONArray("docs");
                    int rawCount = docs == null ? 0 : docs.length();
                    if (docs != null) {
                        for (int i = 0; i < rawCount; i++) {
                            JSONObject d = docs.optJSONObject(i);
                            Album a = parseSearchDoc(d);
                            if (a != null) batch.add(a);
                        }
                    }
                    more = (page * PAGE_SIZE) < numFound && rawCount > 0;
                    page++;
                    if (!batch.isEmpty() || !more) break;
                } catch (Exception e) {
                    error = e.getClass().getSimpleName();
                    break;
                }
            }
            final int next = page;
            final boolean hasMoreNow = more;
            final String err = error;
            main.post(() -> {
                if (!shown || gen != searchGen) return;
                loadingList = false;
                loadedOnce = true;
                if (err != null && albums.isEmpty()) {
                    boolean offline = networkState() == NET_OFFLINE;
                    showBrowseState(offline ? "Offline" : "Could not reach Internet Archive",
                            offline ? "Connect to Wi-Fi or mobile data to browse free albums."
                                    : "The archive did not answer. Try again in a moment.",
                            "Try again", () -> startSearch(true),
                            offline ? "Network settings" : null,
                            offline ? () -> openSettings(Settings.ACTION_WIRELESS_SETTINGS) : null);
                    return;
                }
                if (err != null) {
                    host.toast("Could not load more albums");
                    loadMoreBtn.setText("Load more albums");
                    loadMoreBtn.setAlpha(1f);
                    return;
                }
                Set<String> seenIds = new HashSet<>();
                for (Album existing : albums) seenIds.add(existing.id);
                for (Album item : batch) {
                    if (seenIds.add(item.id)) albums.add(item);
                }
                nextPage = next;
                hasMore = hasMoreNow;
                gridAdapter.notifyDataSetChanged();
                if (albums.isEmpty()) {
                    if (!currentQuery.isEmpty()) {
                        showBrowseState("Not in the free libraries", "No free, legal copy of that turned up. You can look for it on Bandcamp, where the artist gets paid, or listen on YouTube.",
                                "Search Bandcamp", () -> elsewhere("https://bandcamp.com/search?q="), "Search YouTube", () -> elsewhere("https://www.youtube.com/results?search_query="));
                    } else {
                        showBrowseState("No albums found", "No albums came back right now.", selectedMood != null ? "Show all albums" : "Try again",
                                () -> { selectedMood = null; updateMoodChips(); startSearch(true); }, null, null);
                    }
                } else {
                    browseStateCard.setVisibility(GONE);
                    gridList.setVisibility(VISIBLE);
                    loadMoreFooter.setVisibility(hasMore ? VISIBLE : GONE);
                    loadMoreBtn.setText("Load more albums");
                    loadMoreBtn.setAlpha(1f);
                }
            });
        });
    }

    private void showBrowseState(String title, String body, String primaryLabel, Runnable primaryAction,
                                 String secondaryLabel, Runnable secondaryAction) {
        gridList.setVisibility(GONE);
        browseStateTitle.setText(title);
        browseStateBody.setText(body);
        if (primaryLabel != null && primaryAction != null) {
            browseStatePrimary.setText(primaryLabel);
            browseStatePrimary.setVisibility(VISIBLE);
            T.tap(browseStatePrimary, primaryAction);
        } else {
            browseStatePrimary.setVisibility(GONE);
        }
        if (secondaryLabel != null && secondaryAction != null) {
            browseStateSecondary.setText(secondaryLabel);
            browseStateSecondary.setVisibility(VISIBLE);
            T.tap(browseStateSecondary, secondaryAction);
        } else {
            browseStateSecondary.setVisibility(GONE);
        }
        browseStateCard.setVisibility(VISIBLE);
    }

    // --- Album Detail ---

    private void openDetail(Album summary) {
        hideKeyboard();
        Album cached = detailCache.get(summary.id);
        detailAlbum = cached != null ? cached : summary;
        detailGen++;
        final int gen = detailGen;

        bindDetailHeader(detailAlbum);
        detailNoticeCard.setVisibility(GONE);
        detailScroll.scrollTo(0, 0);

        detailPage.animate().cancel();
        if (detailPage.getVisibility() != VISIBLE) {
            detailPage.setVisibility(VISIBLE);
            detailPage.setAlpha(0f);
            detailPage.setTranslationX(T.dp(28));
            detailPage.animate().alpha(1f).translationX(0f).setDuration(220).setInterpolator(T.OUT)
                    .withEndAction(() -> {
                        if (detailPage.getVisibility() == VISIBLE) browsePage.setVisibility(INVISIBLE);
                    }).start();
        } else {
            detailPage.setAlpha(1f);
            detailPage.setTranslationX(0f);
            browsePage.setVisibility(INVISIBLE);
        }

        if (detailAlbum.detailsLoaded) {
            renderTrackList(detailAlbum);
            updateDetailButtons();
            return;
        }

        detailTracksBox.setVisibility(GONE);
        detailTracksMeta.setText("");
        showDetailState("Loading tracks", "Checking album files and license...", null, null);
        updateDetailButtons();

        if (networkState() == NET_OFFLINE) {
            showDetailState("Offline", "Connect to load tracks for this album.",
                    "Try again", () -> openDetail(summary));
            return;
        }

        ensureExecutor();
        io.execute(() -> {
            Album loaded = null;
            String err = null;
            try {
                String json = httpGetString("https://archive.org/metadata/" + encodePathPart(summary.id));
                loaded = parseAlbumMetadata(summary, new JSONObject(json));
            } catch (Exception e) {
                err = e.getClass().getSimpleName();
            }
            final Album result = loaded;
            final String fail = err;
            main.post(() -> {
                if (!shown || gen != detailGen) return;
                if (fail != null || result == null) {
                    boolean offline = networkState() == NET_OFFLINE;
                    showDetailState(offline ? "Offline" : "Could not load album",
                            offline ? "Reconnect to view tracks and stream this album."
                                    : "Internet Archive metadata did not load.",
                            "Try again", () -> openDetail(summary));
                    return;
                }
                if (!hasValidLicense(result.licenseUrl) || result.tracks.isEmpty()) {
                    removeAlbumFromGrid(result.id);
                    showDetailState("Unavailable",
                            "This release does not have a verified license and MP3 tracks.",
                            "Back to albums", this::closeDetail);
                    updateDetailButtons();
                    return;
                }
                detailCache.put(result.id, result);
                detailAlbum = result;
                bindDetailHeader(result);
                renderTrackList(result);
                updateDetailButtons();
            });
        });
    }

    private void closeDetail() {
        if (detailPage.getVisibility() != VISIBLE) return;
        detailGen++;
        browsePage.setVisibility(VISIBLE);
        detailPage.animate().cancel();
        detailPage.animate().alpha(0f).translationX(T.dp(28)).setDuration(180).setInterpolator(T.OUT)
                .withEndAction(() -> {
                    detailPage.setVisibility(GONE);
                    detailPage.setTranslationX(0f);
                    detailPage.setAlpha(1f);
                }).start();
    }

    private void bindDetailHeader(Album a) {
        detailBarTitle.setText(a.title);
        detailTitle.setText(a.title);
        detailArtist.setText(a.artist);

        List<String> bits = new ArrayList<>();
        if (!a.year.isEmpty()) bits.add(a.year);
        if (a.detailsLoaded && !a.tracks.isEmpty()) {
            bits.add(a.tracks.size() + (a.tracks.size() == 1 ? " track" : " tracks"));
            if (a.totalBytes > 0) bits.add(formatBytes(a.totalBytes));
        }
        detailMeta.setText(TextUtils.join(" \u00B7 ", bits));

        String lic = a.licenseUrl;
        if (hasValidLicense(lic)) {
            detailLicenseRow.setVisibility(VISIBLE);
            detailLicenseName.setText(licenseLabel(lic));
            detailLicenseUrl.setText(shortLicenseUrl(lic));
        } else {
            detailLicenseRow.setVisibility(GONE);
        }

        detailCover.setTag(a.id);
        Bitmap bmp = coverCache.get(a.id);
        if (bmp != null) {
            detailCover.setImageBitmap(bmp);
            detailCover.setAlpha(1f);
        } else {
            detailCover.setImageDrawable(null);
            loadCover(a.id, detailCover);
        }
    }

    private void renderTrackList(final Album a) {
        detailStateCard.setVisibility(GONE);
        detailTracksBox.setVisibility(VISIBLE);
        detailTracksBox.removeAllViews();

        long totalMs = 0;
        for (Track t : a.tracks) totalMs += t.durationMs;
        detailTracksMeta.setText(totalMs > 0 ? formatMs((int) Math.min(Integer.MAX_VALUE, totalMs)) : "");

        Context c = getContext();
        for (int i = 0; i < a.tracks.size(); i++) {
            final int idx = i;
            final Track t = a.tracks.get(i);
            boolean active = playingAlbum != null && playingAlbum.id.equals(a.id) && playingIndex == idx;

            if (i > 0) {
                View div = new View(c);
                div.setBackgroundColor(T.LINE);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, T.dp(1)));
                dlp.setMargins(T.dp(12), 0, T.dp(12), 0);
                detailTracksBox.addView(div, dlp);
            }

            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(T.dp(56));
            row.setPadding(T.dp(12), T.dp(10), T.dp(12), T.dp(10));
            row.setBackground(active ? T.round(T.alpha(T.CRIMSON, 0.18f), 18, 0) : null);

            FrameLayout lead = new FrameLayout(c);
            if (active) {
                String iconId = playerPlaying ? "pause" : "play";
                ImageView ic = glyphView(c, iconId, T.EMBER);
                lead.addView(ic, new LayoutParams(T.dp(16), T.dp(16), Gravity.CENTER));
            } else {
                TextView num = T.text(c, String.format(Locale.US, "%02d", idx + 1), 13, T.DIM);
                num.setGravity(Gravity.CENTER);
                lead.addView(num, new LayoutParams(-1, -2, Gravity.CENTER));
            }
            row.addView(lead, new LinearLayout.LayoutParams(T.dp(28), T.dp(28)));

            TextView title = T.text(c, t.title, 14, active ? T.EMBER : T.INK);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
            tlp.leftMargin = T.dp(10);
            tlp.rightMargin = T.dp(8);
            row.addView(title, tlp);

            if (!t.durationText.isEmpty()) {
                TextView dur = T.text(c, t.durationText, 12, T.DIM);
                row.addView(dur);
            }

            T.tap(row, () -> {
                if (playingAlbum != null && playingAlbum.id.equals(a.id) && playingIndex == idx && player != null) {
                    togglePlayPause();
                } else {
                    playTrack(a, idx);
                }
            });
            detailTracksBox.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private void showDetailState(String title, String body, String actionLabel, Runnable action) {
        detailTracksBox.setVisibility(GONE);
        detailStateTitle.setText(title);
        detailStateBody.setText(body);
        if (actionLabel != null && action != null) {
            detailStateAction.setText(actionLabel);
            detailStateAction.setVisibility(VISIBLE);
            T.tap(detailStateAction, action);
        } else {
            detailStateAction.setVisibility(GONE);
        }
        detailStateCard.setVisibility(VISIBLE);
    }

    private void showDetailNotice(String text, String actionLabel, Runnable action) {
        detailNoticeText.setText(text);
        if (actionLabel != null && action != null) {
            detailNoticeAction.setText(actionLabel);
            detailNoticeAction.setVisibility(VISIBLE);
            T.tap(detailNoticeAction, action);
        } else {
            detailNoticeAction.setVisibility(GONE);
        }
        detailNoticeCard.setVisibility(VISIBLE);
    }

    private void updateDetailButtons() {
        Album a = detailAlbum;
        boolean ready = a != null && a.detailsLoaded && !a.tracks.isEmpty() && hasValidLicense(a.licenseUrl);
        playAlbumBtn.setAlpha(ready ? 1f : 0.45f);
        downloadAlbumBtn.setAlpha(ready ? 1f : 0.45f);

        boolean sameAlbum = ready && playingAlbum != null && playingAlbum.id.equals(a.id) && player != null;
        boolean thisPlaying = sameAlbum && playerPlaying;
        boolean thisBuffering = sameAlbum && playerBuffering;
        boolean thisPaused = sameAlbum && playerPrepared && !playerPlaying && !playerCompleted;
        playAlbumIcon.setImageDrawable(new Glyph(thisPlaying ? "pause" : "play", T.INK));
        playAlbumText.setText(thisPlaying ? "Pause" : thisBuffering ? "Buffering..." : thisPaused ? "Resume" : "Play album");

        DownloadBatch batch = a == null ? null : downloads.get(a.id);
        if (batch != null && batch.pendingIds.isEmpty() && batch.failed == 0) {
            downloadAlbumIcon.setImageDrawable(new Glyph("check", T.GREEN));
            downloadAlbumText.setText("Saved");
            downloadAlbumBtn.setBackground(T.round(T.CARD, 18, T.GREEN));
        } else if (batch != null && !batch.pendingIds.isEmpty()) {
            int done = batch.total - batch.pendingIds.size();
            downloadAlbumIcon.setImageDrawable(new Glyph("folder", T.EMBER));
            downloadAlbumText.setText("Saving " + done + "/" + batch.total);
            downloadAlbumBtn.setBackground(T.plate(18));
        } else if (batch != null && batch.failed > 0) {
            downloadAlbumIcon.setImageDrawable(new Glyph("folder", T.EMBER));
            downloadAlbumText.setText("Retry download");
            downloadAlbumBtn.setBackground(T.plate(18));
        } else {
            downloadAlbumIcon.setImageDrawable(new Glyph("folder", T.EMBER));
            downloadAlbumText.setText("Download");
            downloadAlbumBtn.setBackground(T.plate(18));
        }
    }

    private void openLicenseLink() {
        if (detailAlbum == null || !hasValidLicense(detailAlbum.licenseUrl)) return;
        String url = detailAlbum.licenseUrl.trim();
        if (url.startsWith("http://creativecommons.org/")) {
            url = "https://" + url.substring("http://".length());
        }
        host.start(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    private void removeAlbumFromGrid(String id) {
        for (int i = albums.size() - 1; i >= 0; i--) {
            if (albums.get(i).id.equals(id)) {
                albums.remove(i);
            }
        }
        gridAdapter.notifyDataSetChanged();
        if (albums.isEmpty() && !hasMore) {
            showBrowseState("No albums found",
                    "No Creative Commons MP3 albums remain in this view.",
                    "Reload", () -> startSearch(true), null, null);
        }
    }

    // --- Streaming Playback (MediaPlayer + Audio Focus) ---

    private void onPlayAlbumTap() {
        Album a = detailAlbum;
        if (a == null || !a.detailsLoaded || a.tracks.isEmpty()) return;
        if (playingAlbum != null && playingAlbum.id.equals(a.id) && player != null) {
            togglePlayPause();
        } else {
            playTrack(a, 0);
        }
    }

    private void playTrack(Album album, int index) {
        if (album == null || index < 0 || index >= album.tracks.size()) return;
        if (networkState() == NET_OFFLINE) {
            host.toast("Offline: cannot stream track");
            return;
        }
        stopPlayback(false);

        playingAlbum = album;
        playingIndex = index;
        playerPrepared = false;
        playerPlaying = false;
        playerBuffering = true;
        playerCompleted = false;
        resumeOnFocusGain = false;

        if (!requestAudioFocus()) {
            playerBuffering = false;
            host.toast("Another app holds audio focus");
            updatePlayerUi();
            return;
        }

        Track track = album.tracks.get(index);
        MediaPlayer mp = new MediaPlayer();
        player = mp;
        mp.setAudioAttributes(audioAttrs);
        mp.setOnPreparedListener(m -> {
            if (m != player || !shown) {
                safeRelease(m);
                return;
            }
            playerPrepared = true;
            playerBuffering = false;
            try {
                m.start();
                playerPlaying = true;
                main.removeCallbacks(progressTick);
                main.postDelayed(progressTick, 500);
            } catch (IllegalStateException e) {
                stopPlayback(true);
                host.toast("Could not start playback");
                return;
            }
            updatePlayerUi();
            refreshDetailTrackHighlight();
        });
        mp.setOnCompletionListener(m -> {
            if (m != player) return;
            main.removeCallbacks(progressTick);
            if (playingAlbum != null && playingIndex + 1 < playingAlbum.tracks.size()) {
                playTrack(playingAlbum, playingIndex + 1);
            } else {
                playerPlaying = false;
                playerCompleted = true;
                abandonAudioFocus();
                playerSeek.setProgress(1000);
                updatePlayerUi();
                refreshDetailTrackHighlight();
            }
        });
        mp.setOnBufferingUpdateListener((m, percent) -> {
            if (m == player) playerSeek.setSecondaryProgress(Math.max(0, Math.min(1000, percent * 10)));
        });
        mp.setOnErrorListener((m, what, extra) -> {
            if (m != player) return true;
            stopPlayback(true);
            host.toast("Track could not be streamed");
            updatePlayerUi();
            refreshDetailTrackHighlight();
            return true;
        });

        try {
            Map<String, String> headers = new HashMap<>();
            headers.put("User-Agent", USER_AGENT);
            mp.setDataSource(getContext(), Uri.parse(track.url), headers);
            mp.prepareAsync();
        } catch (IOException | IllegalArgumentException | SecurityException | IllegalStateException e) {
            stopPlayback(true);
            host.toast("Track could not be streamed");
        }

        showPlayerBar();
        updatePlayerUi();
        refreshDetailTrackHighlight();
    }

    private void togglePlayPause() {
        if (player == null) {
            if (playingAlbum != null && playingIndex >= 0 && playingIndex < playingAlbum.tracks.size()) {
                playTrack(playingAlbum, playingIndex);
            }
            return;
        }
        if (playerBuffering) {
            stopPlayback(true);
            updatePlayerUi();
            refreshDetailTrackHighlight();
            return;
        }
        if (playerPlaying) {
            resumeOnFocusGain = false;
            pausePlayback();
        } else {
            resumePlayback();
        }
    }

    private void pausePlayback() {
        main.removeCallbacks(progressTick);
        if (player != null && playerPrepared && playerPlaying) {
            try { player.pause(); } catch (IllegalStateException ignored) {}
        }
        playerPlaying = false;
        updatePlayerUi();
        refreshDetailTrackHighlight();
    }

    private void resumePlayback() {
        if (player == null || !playerPrepared) return;
        if (!hasAudioFocus && !requestAudioFocus()) {
            host.toast("Another app holds audio focus");
            return;
        }
        try {
            if (playerCompleted) {
                player.seekTo(0);
                playerCompleted = false;
            }
            player.start();
            playerPlaying = true;
            main.removeCallbacks(progressTick);
            main.postDelayed(progressTick, 500);
        } catch (IllegalStateException e) {
            stopPlayback(true);
            host.toast("Playback stopped");
        }
        updatePlayerUi();
        refreshDetailTrackHighlight();
    }

    private void playPreviousTrack() {
        if (playingAlbum == null || playingAlbum.tracks.isEmpty()) return;
        if (player != null && playerPrepared) {
            try {
                if (player.getCurrentPosition() > 3000) {
                    player.seekTo(0);
                    updateProgressUi();
                    return;
                }
            } catch (IllegalStateException ignored) {}
        }
        int prev = Math.max(0, playingIndex - 1);
        playTrack(playingAlbum, prev);
    }

    private void playNextTrack() {
        if (playingAlbum == null || playingAlbum.tracks.isEmpty()) return;
        if (playingIndex + 1 < playingAlbum.tracks.size()) {
            playTrack(playingAlbum, playingIndex + 1);
        } else {
            stopPlayback(true);
            updatePlayerUi();
            refreshDetailTrackHighlight();
        }
    }

    private void stopPlayback(boolean releaseFocus) {
        main.removeCallbacks(progressTick);
        MediaPlayer mp = player;
        player = null;
        playerPrepared = false;
        playerPlaying = false;
        playerBuffering = false;
        playerCompleted = false;
        resumeOnFocusGain = false;
        safeRelease(mp);
        if (releaseFocus) abandonAudioFocus();
    }

    private static void safeRelease(MediaPlayer mp) {
        if (mp == null) return;
        try { mp.setOnPreparedListener(null); } catch (Exception ignored) {}
        try { mp.setOnCompletionListener(null); } catch (Exception ignored) {}
        try { mp.setOnErrorListener(null); } catch (Exception ignored) {}
        try { mp.setOnBufferingUpdateListener(null); } catch (Exception ignored) {}
        try { mp.stop(); } catch (Exception ignored) {}
        try { mp.reset(); } catch (Exception ignored) {}
        try { mp.release(); } catch (Exception ignored) {}
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return true;
        int res = audioManager.requestAudioFocus(focusRequest);
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        return hasAudioFocus;
    }

    private void abandonAudioFocus() {
        if (audioManager != null && hasAudioFocus) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
        hasAudioFocus = false;
    }

    private void showPlayerBar() {
        if (playerBar.getVisibility() == VISIBLE) return;
        playerBar.setVisibility(VISIBLE);
        playerBar.setAlpha(0f);
        playerBar.setTranslationY(T.dp(24));
        playerBar.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(T.OUT).start();
    }

    private void updatePlayerUi() {
        playerSeek.setEnabled(playerPrepared);
        if (playingAlbum == null || playingIndex < 0 || playingIndex >= playingAlbum.tracks.size()) {
            playerPlayIcon.setImageDrawable(new Glyph("play", T.INK));
            playerPlayBtn.setContentDescription("Play");
            updateDetailButtons();
            return;
        }
        Track t = playingAlbum.tracks.get(playingIndex);
        playerTrackTitle.setText(t.title);
        playerPlayIcon.setImageDrawable(new Glyph(playerPlaying ? "pause" : "play", T.INK));
        playerPlayBtn.setContentDescription(playerPlaying ? "Pause" : "Play");

        playerCover.setTag(playingAlbum.id);
        Bitmap bmp = coverCache.get(playingAlbum.id);
        if (bmp != null) {
            playerCover.setImageBitmap(bmp);
            playerCover.setAlpha(1f);
        } else {
            playerCover.setImageDrawable(null);
            loadCover(playingAlbum.id, playerCover);
        }

        if (playerBuffering) {
            playerSubTitle.setText("Buffering \u00B7 " + playingAlbum.artist);
            playerSeek.setProgress(0);
            playerSeek.setSecondaryProgress(0);
        } else if (playerPrepared) {
            updateProgressUi();
        } else {
            playerSubTitle.setText(playingAlbum.artist);
        }
        updateDetailButtons();
    }

    private void updateProgressUi() {
        if (player == null || !playerPrepared) return;
        int pos = 0, dur = safeDuration();
        try { pos = Math.max(0, player.getCurrentPosition()); } catch (IllegalStateException ignored) {}
        if (!seeking && dur > 0) {
            playerSeek.setProgress((int) Math.min(1000L, (pos * 1000L) / dur));
        }
        updatePlayerSubtitle(pos, dur);
    }

    private void updatePlayerSubtitle(int posMs, int durMs) {
        if (playingAlbum == null) return;
        String time = durMs > 0 ? (formatMs(posMs) + " / " + formatMs(durMs)) : formatMs(posMs);
        playerSubTitle.setText(time + " \u00B7 " + playingAlbum.artist);
    }

    private int safeDuration() {
        if (player == null || !playerPrepared) return 0;
        try { return Math.max(0, player.getDuration()); } catch (IllegalStateException e) { return 0; }
    }

    private void refreshDetailTrackHighlight() {
        if (detailPage.getVisibility() == VISIBLE && detailAlbum != null && detailAlbum.detailsLoaded && !detailAlbum.tracks.isEmpty()) {
            renderTrackList(detailAlbum);
        }
        updateDetailButtons();
    }

    // --- Album Downloading (DownloadManager) ---

    private void onDownloadAlbumTap() {
        Album a = detailAlbum;
        if (a == null || !a.detailsLoaded || a.tracks.isEmpty() || !hasValidLicense(a.licenseUrl)) return;
        DownloadBatch existing = downloads.get(a.id);
        if (existing != null && !existing.pendingIds.isEmpty()) {
            host.toast("Album download is already running");
            return;
        }
        if (existing != null && existing.failed == 0) {
            host.toast("Already saved in Documents/Music/" + existing.folderName);
            return;
        }
        int net = networkState();
        if (net == NET_OFFLINE) {
            showDetailNotice("Offline. Connect to Wi-Fi or mobile data to download this album.",
                    "Network", () -> openSettings(Settings.ACTION_WIRELESS_SETTINGS));
            return;
        }
        if (net == NET_MOBILE) {
            showMobileConfirm(a);
            return;
        }
        enqueueAlbumDownload(a, net == NET_UNKNOWN);
    }

    private void showMobileConfirm(Album a) {
        pendingDownloadAlbum = a;
        String sizeText = a.totalBytes > 0 ? formatBytes(a.totalBytes) : "an unknown size";
        int count = a.tracks.size();
        confirmTitle.setText("Mobile data download");
        confirmBody.setText("You are on mobile data. Downloading \"" + a.title + "\" (" + count
                + (count == 1 ? " MP3 track, " : " MP3 tracks, ") + sizeText + ") will use cellular data.");
        confirmDest.setText("Saves to Documents/Music/" + albumFolderName(a));
        confirmOverlay.animate().cancel();
        confirmOverlay.setVisibility(VISIBLE);
        confirmOverlay.setAlpha(0f);
        confirmOverlay.animate().alpha(1f).setDuration(200).setInterpolator(T.OUT).withEndAction(null).start();
    }

    private void hideConfirm() {
        pendingDownloadAlbum = null;
        if (confirmOverlay.getVisibility() != VISIBLE) return;
        confirmOverlay.animate().cancel();
        confirmOverlay.animate().alpha(0f).setDuration(180).setInterpolator(T.OUT)
                .withEndAction(() -> confirmOverlay.setVisibility(GONE)).start();
    }

    private void hideConfirmImmediate() {
        pendingDownloadAlbum = null;
        confirmOverlay.animate().cancel();
        confirmOverlay.setVisibility(GONE);
    }

    private void enqueueAlbumDownload(Album a, boolean allowMetered) {
        if (!Shared.ready(host.activity())) return; // Android 8 and 9 ask first; tapping download again goes on
        DownloadManager dm = (DownloadManager) getContext().getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) {
            showDetailNotice("Download Manager is not available on this phone.",
                    "Settings", () -> openAppSettings());
            return;
        }

        String folder = albumFolderName(a);
        String dirPrefix = "Music/" + folder + "/";
        Set<String> usedNames = new HashSet<>();
        DownloadBatch batch = new DownloadBatch(a.id, folder);

        try {
            for (int i = 0; i < a.tracks.size(); i++) {
                Track t = a.tracks.get(i);
                String fileName = safeTrackFileName(i + 1, t, usedNames);
                DownloadManager.Request req = new DownloadManager.Request(Uri.parse(t.url));
                req.setTitle(a.artist + " - " + t.title);
                req.setDescription(a.title);
                req.setMimeType("audio/mpeg");
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                req.setAllowedOverMetered(allowMetered);
                req.setAllowedOverRoaming(false);
                req.addRequestHeader("User-Agent", USER_AGENT);
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOCUMENTS, dirPrefix + fileName);
                long id = dm.enqueue(req);
                batch.pendingIds.add(id);
            }
            if (a.coverFileUrl != null && !a.coverFileUrl.isEmpty()) {
                DownloadManager.Request cov = new DownloadManager.Request(Uri.parse(a.coverFileUrl));
                cov.setTitle(a.title + " cover");
                cov.setDescription(a.artist);
                cov.setMimeType("image/jpeg");
                cov.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
                cov.setAllowedOverMetered(allowMetered);
                cov.setAllowedOverRoaming(false);
                cov.addRequestHeader("User-Agent", USER_AGENT);
                cov.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOCUMENTS, dirPrefix + "cover.jpg");
                try {
                    batch.pendingIds.add(dm.enqueue(cov));
                } catch (RuntimeException ignored) {
                    // Cover is optional; MP3 tracks are already queued.
                }
            }
        } catch (SecurityException e) {
            cancelQueued(dm, batch.pendingIds);
            showDetailNotice("Storage or download permission is needed to save albums.",
                    "App settings", this::openAppSettings);
            return;
        } catch (RuntimeException e) {
            cancelQueued(dm, batch.pendingIds);
            showDetailNotice("Could not start Download Manager. Check that Downloads is enabled.",
                    "App settings", this::openAppSettings);
            return;
        }

        batch.total = batch.pendingIds.size();
        downloads.put(a.id, batch);
        showDetailNotice("Downloading to Documents/Music/" + folder, null, null);
        updateDetailButtons();
        host.toast("Downloading " + a.tracks.size() + " tracks to Documents/Music");
    }

    private static void cancelQueued(DownloadManager dm, Set<Long> ids) {
        if (ids.isEmpty()) return;
        long[] arr = new long[ids.size()];
        int idx = 0;
        for (Long id : ids) arr[idx++] = id;
        try { dm.remove(arr); } catch (RuntimeException ignored) {}
    }

    private void onDownloadFinished(final long downloadId) {
        if (!shown) return;
        DownloadBatch match = null;
        for (DownloadBatch b : downloads.values()) {
            if (b.pendingIds.contains(downloadId)) {
                match = b;
                break;
            }
        }
        if (match == null) return;
        ensureExecutor();
        final Context ctx = getContext().getApplicationContext();
        io.execute(() -> {
            int status = queryDownloadStatus(ctx, downloadId, DownloadManager.STATUS_SUCCESSFUL);
            main.post(() -> applyDownloadStatus(downloadId, status));
        });
    }

    private void syncPendingDownloads() {
        final List<Long> pending = new ArrayList<>();
        for (DownloadBatch b : downloads.values()) {
            pending.addAll(b.pendingIds);
        }
        if (pending.isEmpty()) return;
        ensureExecutor();
        final Context ctx = getContext().getApplicationContext();
        io.execute(() -> {
            final Map<Long, Integer> results = new HashMap<>();
            for (Long id : pending) {
                int st = queryDownloadStatus(ctx, id, 0);
                if (st == DownloadManager.STATUS_SUCCESSFUL || st == DownloadManager.STATUS_FAILED) {
                    results.put(id, st);
                }
            }
            if (!results.isEmpty()) {
                main.post(() -> {
                    for (Map.Entry<Long, Integer> e : results.entrySet()) {
                        applyDownloadStatus(e.getKey(), e.getValue());
                    }
                });
            }
        });
    }

    private static int queryDownloadStatus(Context ctx, long id, int fallbackOnError) {
        try {
            DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm == null) return fallbackOnError;
            DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
            try (Cursor cur = dm.query(q)) {
                if (cur != null && cur.moveToFirst()) {
                    int col = cur.getColumnIndex(DownloadManager.COLUMN_STATUS);
                    if (col >= 0) return cur.getInt(col);
                }
                return DownloadManager.STATUS_FAILED;
            }
        } catch (RuntimeException ignored) {}
        return fallbackOnError;
    }

    private void applyDownloadStatus(long downloadId, int status) {
        for (DownloadBatch b : downloads.values()) {
            if (b.pendingIds.remove(downloadId)) {
                if (status == DownloadManager.STATUS_FAILED) {
                    b.failed++;
                }
                if (b.pendingIds.isEmpty()) {
                    if (b.failed == 0) {
                        if (shown) host.toast("Saved to Documents/Music/" + b.folderName);
                        if (detailAlbum != null && detailAlbum.id.equals(b.albumId)) {
                            showDetailNotice("Saved to Documents/Music/" + b.folderName + " for Sith Music.", null, null);
                        }
                    } else {
                        int ok = Math.max(0, b.total - b.failed);
                        if (shown) host.toast("Downloaded " + ok + " of " + b.total + " files");
                        if (detailAlbum != null && detailAlbum.id.equals(b.albumId)) {
                            showDetailNotice("Downloaded " + ok + " of " + b.total + " files. Tap Retry download to try again.", null, null);
                        }
                    }
                }
                updateDetailButtons();
                return;
            }
        }
    }

    private void openAppSettings() {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getContext().getPackageName(), null));
        host.start(i);
    }

    private void openSettings(String action) {
        host.start(new Intent(action));
    }

    // --- Cover Image Loading & In-Memory Cache ---

    private void loadCover(final String id, final ImageView target) {
        Bitmap cached = coverCache.get(id);
        if (cached != null) {
            if (id.equals(target.getTag())) {
                target.setImageBitmap(cached);
                target.setAlpha(1f);
            }
            return;
        }
        if (!shown || missingCovers.contains(id) || !inFlightCovers.add(id)) return;
        ensureExecutor();
        final int targetPx = Math.min(300, Math.max(160, T.dp(150)));
        io.execute(() -> {
            Bitmap bmp = null;
            boolean interrupted = false;
            try {
                byte[] data = httpGetBytes("https://archive.org/services/img/" + encodePathPart(id), MAX_COVER_BYTES);
                bmp = decodeSampledBitmap(data, targetPx);
            } catch (Exception ignored) {
                interrupted = Thread.currentThread().isInterrupted();
                bmp = null;
            }
            final Bitmap decoded = bmp;
            final boolean wasInterrupted = interrupted;
            main.post(() -> {
                inFlightCovers.remove(id);
                if (decoded != null) {
                    coverCache.put(id, decoded);
                } else if (!wasInterrupted && shown) {
                    missingCovers.add(id);
                }
                if (!shown) return;
                if (decoded != null) {
                    applyCoverIfMatch(detailCover, id, decoded);
                    applyCoverIfMatch(playerCover, id, decoded);
                    for (int i = 0; i < gridList.getChildCount(); i++) {
                        Object tag = gridList.getChildAt(i).getTag();
                        if (tag instanceof RowHolder) {
                            RowHolder rh = (RowHolder) tag;
                            applyCoverIfMatch(rh.left.cover, id, decoded);
                            applyCoverIfMatch(rh.right.cover, id, decoded);
                        }
                    }
                    applyCoverIfMatch(target, id, decoded);
                }
            });
        });
    }

    private void reloadVisibleCovers() {
        for (int i = 0; i < gridList.getChildCount(); i++) {
            Object tag = gridList.getChildAt(i).getTag();
            if (tag instanceof RowHolder) {
                RowHolder rh = (RowHolder) tag;
                retryCoverView(rh.left.cover);
                retryCoverView(rh.right.cover);
            }
        }
        retryCoverView(detailCover);
        retryCoverView(playerCover);
    }

    private void retryCoverView(ImageView iv) {
        if (iv == null || iv.getDrawable() != null) return;
        Object tag = iv.getTag();
        if (tag instanceof String) loadCover((String) tag, iv);
    }

    private static void applyCoverIfMatch(ImageView iv, String id, Bitmap bmp) {
        if (iv == null || !id.equals(iv.getTag()) || iv.getDrawable() != null) return;
        iv.setImageBitmap(bmp);
        iv.setAlpha(0f);
        iv.animate().alpha(1f).setDuration(200).setInterpolator(T.OUT).start();
    }

    private static Bitmap decodeSampledBitmap(byte[] data, int reqSize) {
        if (data == null || data.length == 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        int sample = 1;
        while ((o.outWidth / sample) > reqSize * 2 || (o.outHeight / sample) > reqSize * 2) {
            sample *= 2;
        }
        BitmapFactory.Options dec = new BitmapFactory.Options();
        dec.inSampleSize = sample;
        dec.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(data, 0, data.length, dec);
    }

    // --- Archive.org API & Parsing ---

    private static String buildSearchUrl(String mood, String userQuery, int page) {
        StringBuilder q = new StringBuilder(userQuery.isEmpty()
                ? "collection:netlabels AND mediatype:audio AND licenseurl:*creativecommons*"
                : "((collection:netlabels AND licenseurl:*creativecommons*) OR (collection:etree AND -collection:stream_only))");
        if (mood != null) {
            q.append(" AND ").append(moodQuery(mood));
        }
        String terms = buildUserTerms(userQuery);
        if (!terms.isEmpty()) {
            q.append(" AND (").append(terms).append(")");
        }
        StringBuilder u = new StringBuilder("https://archive.org/advancedsearch.php?q=")
                .append(Uri.encode(q.toString()))
                .append("&fl%5B%5D=identifier")
                .append("&fl%5B%5D=title")
                .append("&fl%5B%5D=creator")
                .append("&fl%5B%5D=licenseurl")
                .append("&fl%5B%5D=year")
                .append("&fl%5B%5D=downloads")
                .append("&fl%5B%5D=format");
        u.append("&fl%5B%5D=collection");
        u.append("&sort%5B%5D=downloads%20desc"); // the most loved first
        u.append("&rows=").append(PAGE_SIZE)
                .append("&page=").append(page)
                .append("&output=json");
        return u.toString();
    }

    private static String moodQuery(String mood) {
        switch (mood) {
            case "Dark ambient": return "\"dark ambient\"";
            case "Industrial": return "industrial";
            case "Synthwave": return "(synthwave OR \"synth wave\")";
            case "Metal": return "metal";
            case "Electronic": return "electronic";
            case "Orchestral": return "orchestral";
            default: return "\"" + mood.replace("\"", "") + "\"";
        }
    }

    /** Artist, newline, album: every artist word must be in the creator; album words in the title, or the date for live shows. */
    private static String buildUserTerms(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        int n = raw.indexOf('\n'); StringBuilder sb = new StringBuilder();
        terms(sb, n < 0 ? raw : raw.substring(0, n), "creator"); terms(sb, n < 0 ? "" : raw.substring(n + 1), "title");
        return sb.toString();
    }
    private static void terms(StringBuilder sb, String text, String field) {
        for (String w : text.split("[^\\p{L}\\p{N}]+")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" AND ");
            sb.append(field).append(":\"").append(w).append('"');
        }
    }

    private static Album parseSearchDoc(JSONObject d) {
        if (d == null) return null;
        String id = firstString(d, "identifier");
        String license = firstString(d, "licenseurl");
        if (!hasValidLicense(license) && String.valueOf(d.opt("collection")).contains("etree")) license = LIVE;
        if (id.isEmpty() || !hasValidLicense(license)) return null;
        if (!hasMp3Format(d)) return null;

        String title = firstString(d, "title");
        if (title.isEmpty()) title = id;
        String artist = joinString(d, "creator");
        if (artist.isEmpty()) artist = "Unknown artist";
        String year = extractYear(firstString(d, "year"));
        long downloads = parseLongSafe(d.opt("downloads"));
        return new Album(id, title, artist, license, year, downloads);
    }

    private static Album parseAlbumMetadata(Album summary, JSONObject root) {
        JSONObject meta = root.optJSONObject("metadata");
        String title = meta != null ? firstString(meta, "title") : "";
        if (title.isEmpty()) title = summary.title;
        String artist = meta != null ? joinString(meta, "creator") : "";
        if (artist.isEmpty()) artist = summary.artist;
        String license = meta != null ? firstString(meta, "licenseurl") : "";
        if (!hasValidLicense(license)) license = summary.licenseUrl;
        String year = meta != null ? extractYear(firstString(meta, "year")) : "";
        if (year.isEmpty() && meta != null) year = extractYear(firstString(meta, "date"));
        if (year.isEmpty()) year = summary.year;

        Album full = new Album(summary.id, title, artist, license, year, summary.downloads);
        full.detailsLoaded = true;

        JSONArray files = root.optJSONArray("files");
        if (files == null) return full;

        List<RawMp3> originals = new ArrayList<>();
        List<RawMp3> derivatives = new ArrayList<>();
        Set<String> originalNames = new HashSet<>();
        String coverCandidate = null;
        long coverSize = 0;

        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            String name = firstString(f, "name");
            if (name.isEmpty() || isJunkFile(name)) continue;
            String lower = name.toLowerCase(Locale.US);
            String fmt = firstString(f, "format");
            long sz = parseLongSafe(f.opt("size"));

            if (lower.endsWith(".mp3")) {
                String source = firstString(f, "source");
                String origRef = firstString(f, "original");
                boolean lowBitrate = fmt.toLowerCase(Locale.US).contains("64kbps") || lower.endsWith("_64kb.mp3");
                RawMp3 item = new RawMp3(name, firstString(f, "title"), firstString(f, "track"),
                        firstString(f, "length"), sz, origRef, lowBitrate);
                if ("original".equalsIgnoreCase(source)) {
                    originals.add(item);
                    originalNames.add(name);
                } else {
                    derivatives.add(item);
                }
            } else if ((lower.endsWith(".jpg") || lower.endsWith(".jpeg")) && sz > 0 && sz <= MAX_COVER_BYTES) {
                boolean looksLikeCover = "Item Image".equalsIgnoreCase(fmt)
                        || lower.contains("cover") || lower.contains("front") || lower.contains("folder");
                if (coverCandidate == null || (looksLikeCover && !coverCandidate.toLowerCase(Locale.US).contains("cover"))) {
                    coverCandidate = name;
                    coverSize = sz;
                }
            }
        }

        // Prefer original MP3s; for non-MP3 originals (e.g. FLAC), pick best derivative per original source.
        List<RawMp3> chosen = new ArrayList<>(originals);
        Map<String, RawMp3> bestDeriv = new LinkedHashMap<>();
        Set<String> origStems = new HashSet<>();
        for (RawMp3 o : originals) origStems.add(mp3Stem(o.name));

        for (RawMp3 d : derivatives) {
            if (!d.originalRef.isEmpty() && originalNames.contains(d.originalRef)) continue;
            if (origStems.contains(mp3Stem(d.name))) continue;
            String key = !d.originalRef.isEmpty() ? d.originalRef : mp3Stem(d.name);
            RawMp3 prev = bestDeriv.get(key);
            if (prev == null) {
                bestDeriv.put(key, d);
            } else if (prev.lowBitrate && !d.lowBitrate) {
                bestDeriv.put(key, d);
            } else if (prev.lowBitrate == d.lowBitrate && d.size > prev.size) {
                bestDeriv.put(key, d);
            }
        }
        chosen.addAll(bestDeriv.values());

        // If we have non-64kb tracks, drop stray 64kb-only tracks.
        boolean hasGood = false;
        for (RawMp3 m : chosen) {
            if (!m.lowBitrate) { hasGood = true; break; }
        }
        if (hasGood) {
            for (int i = chosen.size() - 1; i >= 0; i--) {
                if (chosen.get(i).lowBitrate) chosen.remove(i);
            }
        }

        Collections.sort(chosen, new Comparator<RawMp3>() {
            @Override public int compare(RawMp3 a, RawMp3 b) {
                int dirCmp = parentDir(a.name).compareToIgnoreCase(parentDir(b.name));
                if (dirCmp != 0) return dirCmp;
                if (a.trackNum != b.trackNum) return Integer.compare(a.trackNum, b.trackNum);
                return a.name.compareToIgnoreCase(b.name);
            }
        });

        long totalBytes = 0;
        for (RawMp3 m : chosen) {
            String trackTitle = m.title.trim();
            if (trackTitle.isEmpty()) trackTitle = titleFromFileName(m.name);
            long durMs = parseDurationMs(m.length);
            String durText = durMs > 0 ? formatMs((int) Math.min(Integer.MAX_VALUE, durMs)) : "";
            String url = downloadUrl(summary.id, m.name);
            full.tracks.add(new Track(m.name, trackTitle, url, durMs, durText, m.size));
            if (m.size > 0) totalBytes += m.size;
        }
        if (coverCandidate != null && !full.tracks.isEmpty()) {
            full.coverFileUrl = downloadUrl(summary.id, coverCandidate);
            totalBytes += coverSize;
        }
        full.totalBytes = totalBytes;
        return full;
    }

    private static boolean hasMp3Format(JSONObject doc) {
        Object f = doc.opt("format");
        if (f instanceof JSONArray) {
            JSONArray arr = (JSONArray) f;
            for (int i = 0; i < arr.length(); i++) {
                if (arr.optString(i, "").toLowerCase(Locale.US).contains("mp3")) return true;
            }
            return false;
        }
        if (f != null) {
            return String.valueOf(f).toLowerCase(Locale.US).contains("mp3");
        }
        return false;
    }

    private static boolean hasValidLicense(String url) {
        if (url == null) return false;
        String s = url.trim();
        String lower = s.toLowerCase(Locale.US);
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false;
        String hostName = Uri.parse(s).getHost();
        return hostName != null && hostName.contains(".");
    }

    private static String licenseLabel(String url) {
        if (LIVE.equals(url)) return "Live show, shared with the artist's permission";
        String s = url.trim().toLowerCase(Locale.US);
        if (s.contains("creativecommons.org/publicdomain/zero")) return "Creative Commons CC0 (Public Domain)";
        if (s.contains("creativecommons.org/publicdomain/mark")) return "Public Domain Mark";
        int idx = s.indexOf("creativecommons.org/licenses/");
        if (idx >= 0) {
            String rest = s.substring(idx + "creativecommons.org/licenses/".length());
            String[] parts = rest.split("/");
            String code = parts.length > 0 && !parts[0].isEmpty() ? parts[0].toUpperCase(Locale.US) : "";
            String ver = parts.length > 1 && !parts[1].isEmpty() ? parts[1] : "";
            if (!code.isEmpty()) {
                return "Creative Commons " + code + (ver.isEmpty() ? "" : " " + ver);
            }
        }
        return "Creative Commons license";
    }

    private static String shortLicenseUrl(String url) {
        String s = url.trim();
        if (s.startsWith("https://")) s = s.substring(8);
        else if (s.startsWith("http://")) s = s.substring(7);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String downloadUrl(String id, String fileName) {
        StringBuilder sb = new StringBuilder("https://archive.org/download/");
        sb.append(encodePathPart(id));
        String[] parts = fileName.split("/", -1);
        for (String p : parts) {
            if (p.isEmpty()) continue;
            sb.append('/').append(encodePathPart(p));
        }
        return sb.toString();
    }

    private static String encodePathPart(String part) {
        byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(bytes.length + 8);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~') {
                sb.append((char) c);
            } else {
                sb.append('%').append(HEX[(c >>> 4) & 0xF]).append(HEX[c & 0xF]);
            }
        }
        return sb.toString();
    }

    // --- HTTPS Transport (no cookies, no personal data) ---

    private static String httpGetString(String urlStr) throws IOException {
        byte[] data = httpGetBytes(urlStr, MAX_JSON_BYTES);
        return new String(data, StandardCharsets.UTF_8);
    }

    private static byte[] httpGetBytes(String urlStr, int maxBytes) throws IOException {
        String current = urlStr;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            URL url = new URL(current);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                throw new IOException("HTTPS required");
            }
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "*/*");
            try {
                int code = conn.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String loc = conn.getHeaderField("Location");
                    if (loc == null || loc.isEmpty()) throw new IOException("Empty redirect");
                    URL next = new URL(url, loc);
                    if ("http".equalsIgnoreCase(next.getProtocol()) && isArchiveHost(next.getHost())) {
                        next = new URL("https", next.getHost(), next.getPort() == 80 ? -1 : next.getPort(), next.getFile());
                    }
                    current = next.toString();
                    continue;
                }
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code);
                }
                try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int total = 0, n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > maxBytes) throw new IOException("Response too large");
                        out.write(buf, 0, n);
                    }
                    return out.toByteArray();
                }
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static boolean isArchiveHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.US);
        return h.equals("archive.org") || h.endsWith(".archive.org");
    }

    private int networkState() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return NET_UNKNOWN;
            Network net = cm.getActiveNetwork();
            if (net == null) return NET_OFFLINE;
            NetworkCapabilities cap = cm.getNetworkCapabilities(net);
            if (cap == null || !cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return NET_OFFLINE;
            boolean cellular = cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
            boolean wifi = cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
            if (cellular && !wifi) return NET_MOBILE;
            if (cm.isActiveNetworkMetered()) return NET_MOBILE;
            return NET_UNMETERED;
        } catch (SecurityException e) {
            return NET_UNKNOWN;
        }
    }

    // --- Safe File Names & Formatting ---

    private static String albumFolderName(Album a) {
        String artist = safeSegment(a.artist, "Unknown artist", 55);
        String album = safeSegment(a.title, safeSegment(a.id, "Album", 55), 65);
        return artist + " - " + album;
    }

    private static String safeTrackFileName(int trackNum, Track t, Set<String> usedLower) {
        String title = t.title.replaceFirst("^\\d{1,3}\\s*[-._)]\\s*", "").trim();
        if (title.isEmpty()) title = t.title;
        String base = String.format(Locale.US, "%02d - %s", trackNum, safeSegment(title, "Track " + trackNum, 75));
        String candidate = base + ".mp3";
        int dup = 2;
        while (!usedLower.add(candidate.toLowerCase(Locale.US))) {
            candidate = base + " (" + dup + ").mp3";
            dup++;
        }
        return candidate;
    }

    private static String safeSegment(String raw, String fallback, int maxLen) {
        if (raw == null) return fallback;
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch < 0x20 || ch == 0x7F || ch == '/' || ch == '\\' || ch == ':'
                    || ch == '*' || ch == '?' || ch == '"' || ch == '<' || ch == '>' || ch == '|') {
                sb.append(' ');
            } else {
                sb.append(ch);
            }
        }
        String s = sb.toString().replaceAll("\\s+", " ").trim();
        while (s.contains("..")) s = s.replace("..", ".");
        s = trimDotsAndSpaces(s);
        if (s.length() > maxLen) {
            s = trimDotsAndSpaces(s.substring(0, maxLen));
        }
        return s.isEmpty() ? fallback : s;
    }

    private static String trimDotsAndSpaces(String s) {
        int start = 0, end = s.length();
        while (start < end && (s.charAt(start) == ' ' || s.charAt(start) == '.')) start++;
        while (end > start && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '.')) end--;
        return s.substring(start, end);
    }

    private static boolean isJunkFile(String name) {
        if (name.startsWith("__MACOSX/") || name.contains("/__MACOSX/")) return true;
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        return base.startsWith("._") || base.startsWith(".");
    }

    private static String mp3Stem(String name) {
        String s = name.toLowerCase(Locale.US);
        if (s.endsWith("_64kb.mp3")) s = s.substring(0, s.length() - 9);
        else if (s.endsWith(".mp3")) s = s.substring(0, s.length() - 4);
        return s;
    }

    private static String parentDir(String name) {
        int slash = name.lastIndexOf('/');
        return slash > 0 ? name.substring(0, slash) : "";
    }

    private static String titleFromFileName(String name) {
        int slash = name.lastIndexOf('/');
        String base = slash >= 0 ? name.substring(slash + 1) : name;
        if (base.toLowerCase(Locale.US).endsWith(".mp3")) {
            base = base.substring(0, base.length() - 4);
        }
        return base.replace('_', ' ').trim();
    }

    private static int parseTrackNumber(String raw) {
        if (raw == null) return Integer.MAX_VALUE;
        String s = raw.trim();
        int slash = s.indexOf('/');
        if (slash > 0) s = s.substring(0, slash).trim();
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return Integer.MAX_VALUE; }
    }

    private static long parseDurationMs(String raw) {
        if (raw == null) return 0;
        String s = raw.trim();
        if (s.isEmpty()) return 0;
        try {
            if (s.contains(":")) {
                String[] parts = s.split(":");
                long sec = 0;
                for (String p : parts) sec = sec * 60 + Math.round(Double.parseDouble(p.trim()));
                return Math.max(0, sec * 1000L);
            }
            return Math.max(0, Math.round(Double.parseDouble(s) * 1000.0));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String formatMs(int ms) {
        if (ms <= 0) return "0:00";
        int totalSec = ms / 1000;
        int h = totalSec / 3600;
        int m = (totalSec % 3600) / 60;
        int s = totalSec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    private static String formatBytes(long bytes) {
        if (bytes <= 0) return "Unknown size";
        if (bytes < 1024L * 1024L) return Math.max(1, bytes / 1024L) + " KB";
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private static String firstString(JSONObject obj, String key) {
        Object v = obj.opt(key);
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty()) return s;
            }
            return "";
        }
        return String.valueOf(v).trim();
    }

    private static String joinString(JSONObject obj, String key) {
        Object v = obj.opt(key);
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < a.length(); i++) {
                String s = a.optString(i, "").trim();
                if (s.isEmpty()) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(s);
            }
            return sb.toString();
        }
        return String.valueOf(v).trim();
    }

    private static String extractYear(String raw) {
        if (raw == null) return "";
        for (int i = 0; i <= raw.length() - 4; i++) {
            char a = raw.charAt(i), b = raw.charAt(i + 1), c = raw.charAt(i + 2), d = raw.charAt(i + 3);
            if ((a == '1' || a == '2') && Character.isDigit(b) && Character.isDigit(c) && Character.isDigit(d)) {
                return raw.substring(i, i + 4);
            }
        }
        return "";
    }

    private static long parseLongSafe(Object v) {
        if (v == null || v == JSONObject.NULL) return 0;
        if (v instanceof Number) return ((Number) v).longValue();
        try { return Long.parseLong(String.valueOf(v).trim()); } catch (NumberFormatException e) { return 0; }
    }

    // --- View Helpers ---

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && getWindowToken() != null) {
            imm.hideSoftInputFromWindow(getWindowToken(), 0);
        }
    }

    private static ImageView glyphView(Context c, String id, int color) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(id, color));
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        return iv;
    }

    private static ImageView iconButton(Context c, String id, int color, String desc, Runnable action) {
        ImageView iv = new ImageView(c);
        iv.setImageDrawable(new Glyph(id, color));
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        int pad = T.dp(13);
        iv.setPadding(pad, pad, pad, pad);
        iv.setContentDescription(desc);
        T.tap(iv, action);
        return iv;
    }

    private static void clipRounded(View v, final float radiusDp) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), T.dp(radiusDp));
            }
        });
        v.setClipToOutline(true);
    }

    private static void styleSeekBar(SeekBar sb) {
        Drawable bg = T.round(T.LINE, 2, 0);
        Drawable sec = new ClipDrawable(T.round(T.BLOOD, 2, 0), Gravity.START, ClipDrawable.HORIZONTAL);
        Drawable prog = new ClipDrawable(T.round(T.CRIMSON, 2, 0), Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{bg, sec, prog});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.secondaryProgress);
        layers.setId(2, android.R.id.progress);
        int h = T.dp(4);
        for (int i = 0; i < 3; i++) {
            layers.setLayerHeight(i, h);
            layers.setLayerGravity(i, Gravity.CENTER_VERTICAL);
        }
        sb.setProgressDrawable(layers);

        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(T.EMBER);
        thumb.setStroke(Math.max(1, T.dp(1)), T.INK);
        int sz = T.dp(14);
        thumb.setSize(sz, sz);
        sb.setThumb(thumb);
        sb.setSplitTrack(false);
        sb.setPadding(T.dp(8), 0, T.dp(8), 0);
    }

    // --- 2-Column Album Grid Adapter ---

    private final class GridAdapter extends BaseAdapter {
        private final Context ctx;
        GridAdapter(Context c) { this.ctx = c; }
        @Override public int getCount() { return (albums.size() + 1) / 2; }
        @Override public Object getItem(int position) { return position; }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int pos, View convertView, ViewGroup parent) {
            RowHolder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(T.dp(16), 0, T.dp(16), T.dp(12));
                CardHolder left = createCard();
                CardHolder right = createCard();
                row.addView(left.root, new LinearLayout.LayoutParams(0, -2, 1f));
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, -2, 1f);
                rlp.leftMargin = T.dp(12);
                row.addView(right.root, rlp);
                h = new RowHolder(row, left, right);
                row.setTag(h);
                convertView = row;
            } else {
                h = (RowHolder) convertView.getTag();
            }
            int i1 = pos * 2;
            int i2 = i1 + 1;
            bindCard(h.left, i1 < albums.size() ? albums.get(i1) : null);
            bindCard(h.right, i2 < albums.size() ? albums.get(i2) : null);
            return convertView;
        }

        private CardHolder createCard() {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(T.plate(26));
            card.setPadding(T.dp(10), T.dp(10), T.dp(10), T.dp(12));

            SquareBox coverBox = new SquareBox(ctx);
            coverBox.setBackground(T.round(T.RAISED, 18, T.LINE));
            clipRounded(coverBox, 18);
            ImageView ph = glyphView(ctx, "grid", T.alpha(T.DIM, 0.3f));
            coverBox.addView(ph, new LayoutParams(T.dp(28), T.dp(28), Gravity.CENTER));
            ImageView cover = new ImageView(ctx);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            coverBox.addView(cover, new LayoutParams(-1, -1));
            card.addView(coverBox, new LinearLayout.LayoutParams(-1, -2));

            TextView title = T.text(ctx, "", 14, T.INK);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
            tlp.topMargin = T.dp(8);
            card.addView(title, tlp);

            TextView artist = T.text(ctx, "", 12, T.DIM);
            artist.setSingleLine(true);
            artist.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, -2);
            alp.topMargin = T.dp(2);
            card.addView(artist, alp);

            TextView meta = T.text(ctx, "", 12, T.GREEN);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, -2);
            mlp.topMargin = T.dp(4);
            card.addView(meta, mlp);

            return new CardHolder(card, cover, title, artist, meta);
        }

        private void bindCard(CardHolder ch, final Album a) {
            ch.root.animate().cancel();
            ch.root.setScaleX(1f);
            ch.root.setScaleY(1f);
            ch.root.setAlpha(1f);
            if (a == null) {
                ch.root.setVisibility(INVISIBLE);
                ch.root.setOnClickListener(null);
                ch.cover.setTag(null);
                ch.cover.setImageDrawable(null);
                return;
            }
            ch.root.setVisibility(VISIBLE);
            ch.title.setText(a.title);
            ch.artist.setText(a.artist);
            String badge = compactCcBadge(a.licenseUrl);
            ch.meta.setText(a.year.isEmpty() ? badge : (a.year + " \u00B7 " + badge));

            ch.cover.setTag(a.id);
            Bitmap bmp = coverCache.get(a.id);
            if (bmp != null) {
                ch.cover.animate().cancel();
                ch.cover.setImageBitmap(bmp);
                ch.cover.setAlpha(1f);
            } else {
                ch.cover.animate().cancel();
                ch.cover.setImageDrawable(null);
                loadCover(a.id, ch.cover);
            }
            T.tap(ch.root, () -> openDetail(a));
        }
    }

    private static String compactCcBadge(String url) {
        if (LIVE.equals(url)) return "Live show";
        String s = url == null ? "" : url.toLowerCase(Locale.US);
        if (s.contains("publicdomain/zero")) return "CC0";
        if (s.contains("publicdomain/mark")) return "Public domain";
        int idx = s.indexOf("creativecommons.org/licenses/");
        if (idx >= 0) {
            String rest = s.substring(idx + "creativecommons.org/licenses/".length());
            String[] parts = rest.split("/");
            if (parts.length > 0 && !parts[0].isEmpty()) {
                return "CC " + parts[0].toUpperCase(Locale.US);
            }
        }
        return "CC";
    }

    private static final class SquareBox extends FrameLayout {
        SquareBox(Context c) { super(c); }
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, widthMeasureSpec);
        }
    }

    private static final class RowHolder {
        final View root;
        final CardHolder left, right;
        RowHolder(View r, CardHolder l, CardHolder rt) { root = r; left = l; right = rt; }
    }

    private static final class CardHolder {
        final LinearLayout root;
        final ImageView cover;
        final TextView title, artist, meta;
        CardHolder(LinearLayout r, ImageView c, TextView t, TextView a, TextView m) {
            root = r; cover = c; title = t; artist = a; meta = m;
        }
    }

    private static final class Album {
        final String id, title, artist, licenseUrl, year;
        final long downloads;
        final List<Track> tracks = new ArrayList<>();
        boolean detailsLoaded;
        long totalBytes;
        String coverFileUrl;
        Album(String id, String title, String artist, String licenseUrl, String year, long downloads) {
            this.id = id; this.title = title; this.artist = artist;
            this.licenseUrl = licenseUrl; this.year = year; this.downloads = downloads;
        }
    }

    private static final class Track {
        final String fileName, title, url, durationText;
        final long durationMs, sizeBytes;
        Track(String fileName, String title, String url, long durationMs, String durationText, long sizeBytes) {
            this.fileName = fileName; this.title = title; this.url = url;
            this.durationMs = durationMs; this.durationText = durationText; this.sizeBytes = sizeBytes;
        }
    }

    private static final class RawMp3 {
        final String name, title, length, originalRef;
        final int trackNum;
        final long size;
        final boolean lowBitrate;
        RawMp3(String name, String title, String track, String length, long size, String originalRef, boolean lowBitrate) {
            this.name = name; this.title = title; this.trackNum = parseTrackNumber(track);
            this.length = length; this.size = size; this.originalRef = originalRef; this.lowBitrate = lowBitrate;
        }
    }

    private static final class DownloadBatch {
        final String albumId, folderName;
        final Set<Long> pendingIds = new HashSet<>();
        int total, failed;
        DownloadBatch(String albumId, String folderName) {
            this.albumId = albumId; this.folderName = folderName;
        }
    }
}
