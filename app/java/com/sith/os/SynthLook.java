package com.sith.os;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.widget.TextView;

/**
 * Synthia's own look, apart from the launcher's: deep colours with strong contrast, a colour for each part of the
 * studio, glass surfaces, a choice of type, and one size for the whole studio that the user can zoom.
 */
final class SynthLook {
    private SynthLook() {}
    static final String SCALE = "synthiaUiScale", TEXT = "synthiaTextScale", FONT = "synthiaFont", GLASS = "synthiaGlass", CONTRAST = "synthiaContrast", BOLD = "synthiaBold", ACCENTS = "synthiaAccents", MOTION = "synthiaMotion", CORNER = "synthiaCorner", HINTS = "synthiaHints", HAPTIC = "synthiaHaptic", BACKDROP = "synthiaBackdrop", HALF = "synthiaHalfRate";
    /** What every view reads at draw time. ACCENT is the colour of the part that is open. */
    static int VOID, PANEL, CARD, RAISED, LINE, INK, DIM, ACCENT, EMBER, BLOOD;
    static int[] HOT = new int[2];
    /** The parts of the studio: Tracks, Beat, Play, Mixer, Master; each with its accent, its glow and its depth. */
    static final String[] ZONE = {"Tracks", "Beat", "Play", "Mixer", "Master"};
    private static final int[][] SETS = {
            // electric
            {0xFF1FD2FF, 0xFFFF2D6B, 0xFFB061FF, 0xFF2BEFA0, 0xFFFFC21F},
            // sith red
            {0xFFFF3B3B, 0xFFFF7A1F, 0xFFFF3D9A, 0xFFE0E0E0, 0xFFFFC21F},
            // ocean
            {0xFF35A7FF, 0xFF00E0C6, 0xFF6C7CFF, 0xFF5CE1FF, 0xFFB5F2FF},
            // toxic
            {0xFF9BFF3B, 0xFFFFE53B, 0xFF3BFF9B, 0xFF3BFFE5, 0xFFD6FF3B},
            // royal
            {0xFFC08CFF, 0xFFFF6BD6, 0xFF8C9BFF, 0xFFFFB86B, 0xFFFFE08C},
            // vampire
            {0xFFFF2E4C, 0xFFC04DFF, 0xFFFF5C8A, 0xFF8F7BFF, 0xFFE8C9A0},
            // neon city
            {0xFF00F0FF, 0xFFFF2BD6, 0xFFFFF03B, 0xFF39FF88, 0xFFFF8A1F},
            // grail
            {0xFFFFD24A, 0xFFFFA63B, 0xFFFFE9B0, 0xFFE0B35A, 0xFFFFFFFF},
            // carbonite
            {0xFF9FC4D8, 0xFFE08A5B, 0xFF7FA8FF, 0xFF8FD6C0, 0xFFF2D7A0},
            // sunset
            {0xFFFF9A3B, 0xFFFF4F6D, 0xFFFF6BB5, 0xFFFFC247, 0xFFB57BFF},
    };
    static final String[] SET_NAMES = {"Electric", "Sith red", "Ocean", "Toxic", "Royal", "Vampire", "Neon city", "Grail", "Carbonite", "Sunset"};
    /** What lies behind everything: the page, its panels, the cards on them and what stands out of those. */
    private static final int[][] BACKS = {{0xFF05060B, 0xFF0A0C14, 0xFF131624, 0xFF1C2033}, {0xFF0B0406, 0xFF13070B, 0xFF220E15, 0xFF32151F}, {0xFF030A12, 0xFF06121F, 0xFF0C1E32, 0xFF142B45}, {0xFF08090A, 0xFF101113, 0xFF1A1C1F, 0xFF26292D}, {0xFF090512, 0xFF10091E, 0xFF1C1033, 0xFF291A48}};
    static final String[] BACK_NAMES = {"Deep space", "Crypt", "Abyss", "Graphite", "Nebula"};
    static final String[] FONTS = {"Chakra", "Orbitron", "Clean", "Condensed", "Heavy", "Serif", "Mono"};
    static float scale = .82f, text = 1f, glass = .7f, corner = 1; static int font, set, backdrop, contrast = 1; static boolean bold = true, motion = true, hints = true, haptic = true, half;
    private static int zone;
    private static Typeface face, heavy;

    static void load(Context c, Store s) {
        scale = s.get(SCALE, 82) / 100f; text = s.get(TEXT, 100) / 100f; font = s.get(FONT, 0); glass = s.get(GLASS, 70) / 100f; contrast = s.get(CONTRAST, 1); bold = s.get(BOLD, true); set = Math.max(0, Math.min(SETS.length - 1, s.get(ACCENTS, 1))); motion = s.get(MOTION, true);
        corner = s.get(CORNER, 100) / 100f; hints = s.get(HINTS, true); haptic = s.get(HAPTIC, true); half = s.get(HALF, false); backdrop = Math.max(0, Math.min(BACKS.length - 1, s.get(BACKDROP, 1)));
        Typeface base = base(c, font);
        face = bold ? Typeface.create(base, Typeface.BOLD) : base; heavy = Typeface.create(base, Typeface.BOLD);
        zone(zone);
    }
    static Typeface base(Context c, int font) {
        Typeface base;
        switch (font) {
            case 1: base = T.font(c, "orbitron-700.ttf"); break;
            case 2: base = Typeface.SANS_SERIF; break;
            case 3: base = Typeface.create("sans-serif-condensed", Typeface.NORMAL); break;
            case 4: base = Typeface.create("sans-serif-black", Typeface.NORMAL); break;
            case 5: base = Typeface.SERIF; break;
            case 6: base = T.mono() != null ? T.mono() : Typeface.MONOSPACE; break;
            default: base = T.body() != null ? T.body() : Typeface.SANS_SERIF;
        }
        return base;
    }
    /** Colours for one part of the studio. */
    static void zone(int z) {
        zone = Math.max(0, Math.min(4, z)); int a = SETS[set][zone];
        boolean hi = contrast > 0, max = contrast > 1;
        int[] b = BACKS[backdrop]; VOID = max ? 0xFF000000 : b[0]; PANEL = max ? mix(b[1], 0xFF000000, .35f) : b[1]; CARD = max ? mix(b[2], 0xFF000000, .2f) : b[2]; RAISED = b[3];
        LINE = hi ? mix(mix(b[3], 0xFFFFFFFF, max ? .28f : .17f), a, .22f) : mix(b[3], 0xFFFFFFFF, .07f); INK = 0xFFFFFFFF; DIM = max ? 0xFFD6DAEB : hi ? 0xFFB4BAD2 : 0xFF8E94AE;
        ACCENT = a; EMBER = mix(a, 0xFFFFFFFF, .35f); BLOOD = mix(a, 0xFF000000, .55f); HOT = new int[]{mix(a, 0xFFFFFFFF, .12f), mix(a, 0xFF000000, .35f)};
    }
    static int[] accents(int set) { return SETS[set]; }
    static int backdrop(int i) { return BACKS[i][3]; }
    static int accent(int z) { return SETS[set][Math.max(0, Math.min(4, z))]; }
    static int mix(int a, int b, float f) { f = Math.max(0, Math.min(1, f)); int r = 0xFF000000; for (int s = 0; s < 24; s += 8) { int x = a >> s & 255, y = b >> s & 255; r |= (int) (x + (y - x) * f) << s; } return r; }
    /** Black or white, whichever reads better on a colour. */
    static int on(int bg) { int r = bg >> 16 & 255, g = bg >> 8 & 255, b = bg & 255; return r * 299 + g * 587 + b * 114 > 150000 ? 0xFF05060B : 0xFFFFFFFF; }

    static int dp(float v) { return T.dp(v * scale); }
    static float sp(float v) { return v * scale * text; }
    static Typeface body() { return face; }
    static Typeface bold() { return heavy; }
    static TextView text(Context c, String s, float sp, int color) { TextView t = T.text(c, s, sp(sp), color); t.setTypeface(face); return t; }
    static TextView heading(Context c, String s, float sp) { TextView t = T.text(c, s, sp(sp), INK); t.setTypeface(sp >= 22 ? T.title() : heavy); t.setLetterSpacing(sp >= 22 ? .06f : .02f); return t; }

    /** A button's word, with its icon right beside it instead of against the edge. */
    static TextView word(Context c, String s, float sp) { TextView t = new Word(c); t.setText(s); t.setTextSize(sp(sp)); t.setTextColor(INK); t.setIncludeFontPadding(false); t.setTypeface(face); t.setHapticFeedbackEnabled(haptic); return t; }
    private static final class Word extends TextView {
        private int side;
        Word(Context c) { super(c); }
        @Override public void setPadding(int l, int t, int r, int b) { side = l; super.setPadding(l, t, r, b); }
        @Override protected void onMeasure(int w, int h) {
            android.graphics.drawable.Drawable d = getCompoundDrawables()[0];
            if (d != null && MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) {
                int free = MeasureSpec.getSize(w) - d.getBounds().width() - getCompoundDrawablePadding() - (int) Math.ceil(getPaint().measureText(getText().toString())) - 2, q = Math.max(Math.min(side, dp(6)), free / 2);
                if (q != getPaddingLeft() || q != getPaddingRight()) super.setPadding(q, getPaddingTop(), q, getPaddingBottom());
            }
            super.onMeasure(w, h);
        }
    }

    /** A filled rounded box with a thin line. */
    static GradientDrawable round(int fill, float r, int line) { GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(r * corner)); if (line != 0) g.setStroke(Math.max(1, T.dp(1)), line); return g; }
    /** Glass: a sheen at the top fading to clear, over a dark tint, with a bright edge. */
    static android.graphics.drawable.Drawable plate(float r) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{T.alpha(mix(CARD, 0xFFFFFFFF, .10f), .82f + .18f * (1 - glass)), T.alpha(CARD, .9f)}); base.setCornerRadius(dp(r * corner)); base.setStroke(Math.max(1, T.dp(1)), T.alpha(mix(LINE, 0xFFFFFFFF, .25f), .55f + .3f * glass));
        if (glass < .05f) return base;
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{T.alpha(0xFFFFFFFF, .09f * glass), T.alpha(0xFFFFFFFF, 0), T.alpha(0xFFFFFFFF, 0)}); sheen.setCornerRadius(dp(r * corner));
        return new LayerDrawable(new android.graphics.drawable.Drawable[]{base, sheen});
    }
    /** A chip that is off: glass, with the part's colour in its edge. */
    static android.graphics.drawable.Drawable chip(float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{T.alpha(mix(RAISED, 0xFFFFFFFF, .06f * glass), .95f), T.alpha(CARD, .95f)}); g.setCornerRadius(dp(r * corner)); g.setStroke(Math.max(1, T.dp(1)), T.alpha(mix(LINE, ACCENT, .25f), .9f)); return g;
    }
    /** The lit chip: the part's colour, bright at the top. */
    static GradientDrawable hot(float r) { GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, HOT); g.setCornerRadius(dp(r * corner)); g.setStroke(Math.max(1, T.dp(1)), T.alpha(0xFFFFFFFF, .35f)); return g; }
    /** A blade of light across the page: white at its heart, the part's colour around it, gone at both ends. */
    static GradientDrawable blade() { return new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{T.alpha(ACCENT, 0), ACCENT, 0xFFFFFFFF, ACCENT, T.alpha(ACCENT, 0)}); }
    static GradientDrawable tint(int color, float r) { GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(color, 0xFF000000, .45f), mix(color, 0xFF000000, .7f)}); g.setCornerRadius(dp(r * corner)); g.setStroke(Math.max(1, T.dp(1)), color); return g; }
    /** The page behind everything: near black with the part's colour rising from the bottom corner. */
    static android.graphics.drawable.Drawable back() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{VOID, PANEL, mix(PANEL, ACCENT, .10f)}); return g;
    }
}
