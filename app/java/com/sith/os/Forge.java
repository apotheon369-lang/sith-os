package com.sith.os;

import android.content.Context;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sith Forge's stock: 20 themes and 100 fonts. T wears what the owner picked. */
final class Forge {
    static final String THEME = "theme";
    /** Store keys of the chosen fonts: titles, headings, body, terminal. Empty is the original. */
    static final String[] SLOTS = {"fontTitle", "fontHead", "fontBody", "fontMono"}, SLOT_NAMES = {"Titles", "Headings", "Body", "Terminal"};
    static final String[] KINDS = {"Sith", "Gothic", "Bold", "Clean", "Elegant", "Mono"};
    /** Name, accent, hue of the darkness, and the title, heading and body fonts that suit it. */
    private static final Object[][] LIST = {
        {"Sith", 0xE0122F, 344, "", "", ""},
        {"Blood moon", 0xC8321A, 8, "unifrakturcook", "grenze-gotisch", "spectral"},
        {"Inferno", 0xFF5A1F, 14, "metal-mania", "russo-one", "exo-2"},
        {"Solar flare", 0xFFB020, 30, "audiowide", "oxanium", "rajdhani"},
        {"Old gold", 0xC9982E, 38, "cinzel-decorative", "cinzel", "eb-garamond"},
        {"Bronze", 0xB9773A, 24, "medievalsharp", "almendra", "lora"},
        {"Venom", 0x9CCB1B, 90, "tektur", "quantico", "share-tech"},
        {"Toxic", 0x3FBF2E, 130, "wallpoet", "aldrich", "electrolize"},
        {"Abyss", 0x0FA48E, 172, "michroma", "jura", "saira"},
        {"Frost", 0x29B6D8, 200, "syncopate", "outfit", "outfit"},
        {"Kyber blue", 0x2F7BFF, 218, "orbitron", "oxanium", "chakra-petch"},
        {"Midnight", 0x4C74C9, 226, "marcellus", "philosopher", "figtree"},
        {"Royal", 0x5B55FF, 244, "unbounded", "unbounded", "manrope"},
        {"Void violet", 0x8B3DFF, 264, "zen-dots", "gugi", "sora"},
        {"Phantom", 0xC23BE0, 288, "pirata-one", "new-rocker", "titillium-web"},
        {"Nebula", 0xD13DB0, 310, "monoton", "righteous", "urbanist"},
        {"Black rose", 0xF0327A, 334, "playfair-display", "cormorant-garamond", "dm-sans"},
        {"Crimson ice", 0xF03A55, 214, "tektur", "saira", "inter"},
        {"Ghost", 0xA7B0C2, 222, "poiret-one", "forum", "lexend"},
        {"Obsidian", 0x7F8896, 270, "archivo-black", "archivo-black", "plus-jakarta-sans"}};

    /** One theme's colors. The first is the original look, to the last digit. */
    static final class Theme {
        final String name; final String[] fonts;
        final int ink, dim, dark, card, raised, line, accent, ember, blood;
        final int[] plate, hot;
        private Theme(Object[] o) {
            name = (String) o[0]; fonts = new String[]{(String) o[3], (String) o[4], (String) o[5]};
            int a = 0xFF000000 | (Integer) o[1]; float h = (Integer) o[2];
            if (o == LIST[0]) {
                dark = 0xFF070204; card = 0xFF14070B; raised = 0xFF1F0A11; line = 0xFF3D101B; accent = a; ember = 0xFFFF5468; blood = 0xFF7A0A1C;
                ink = 0xFFF8ECEE; dim = 0xFFA98089; plate = new int[]{0xFF2B0D16, 0xFF14070B, 0xFF0D0407}; hot = new int[]{0xFFF52A45, 0xFFC80D28, 0xFF8E0A1E};
                return;
            }
            float[] v = new float[3]; Color.colorToHSV(a, v);
            float s = v[1] < .3f ? .35f : 1; // the grey themes get a quiet darkness
            dark = hsv(h, .7f * s, .028f); card = hsv(h, .65f * s, .08f); raised = hsv(h, .67f * s, .122f); line = hsv(h, .72f * s, .24f);
            ink = hsv(h, .05f, .97f); dim = hsv(h, .24f * s, .67f);
            accent = a; ember = mix(a, 0xFFFFFFFF, .3f); blood = mix(a, 0xFF000000, .48f);
            plate = new int[]{hsv(h, .7f * s, .17f), card, hsv(h, .68f * s, .05f)};
            int m = a; while (contrast(ink, m) < 4.5) m = mix(m, 0xFF000000, .05f); // labels on buttons stay readable
            hot = new int[]{mix(m, a, .5f), m, mix(m, 0xFF000000, .34f)};
        }
    }
    static final Theme[] THEMES = new Theme[LIST.length];
    static { for (int i = 0; i < LIST.length; i++) THEMES[i] = new Theme(LIST[i]); }
    static Theme theme(String name) { for (Theme t : THEMES) if (t.name.equals(name)) return t; return THEMES[0]; }

    static int mix(int a, int b, float f) {
        return 0xFF000000 | Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * f) << 16
            | Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * f) << 8 | Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f);
    }
    private static int hsv(float h, float s, float v) { return Color.HSVToColor(new float[]{h, s, v}); }
    static double contrast(int a, int b) {
        double x = Color.luminance(a), y = Color.luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }
    /** Turns the drawn crimson into the theme's accent and leaves black and white alone; null for the original. */
    static ColorMatrixColorFilter icons(Theme t) {
        if (t == THEMES[0]) return null;
        float[] m = new float[20]; int[] c = {Color.red(t.accent), Color.green(t.accent), Color.blue(t.accent)};
        for (int i = 0; i < 3; i++) { float k = (c[i] - 18) / 206f; m[i * 5] = k; m[i * 5 + 1] = 1 - k; }
        m[18] = 1;
        return new ColorMatrixColorFilter(m);
    }

    /** A font that ships with the app. */
    static final class Font { final String id, name, kind; Font(String i, String n, String k) { id = i; name = n; kind = k; } }
    private static List<Font> fonts;
    private static final Map<String, Typeface> FACES = new HashMap<>();
    static synchronized List<Font> fonts(Context c) {
        if (fonts != null) return fonts;
        List<Font> l = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("fonts/fonts.tsv"), "UTF-8"))) {
            for (String s; (s = r.readLine()) != null; ) { String[] p = s.split("\t"); if (p.length >= 3) l.add(new Font(p[0], p[1], p[2])); }
        } catch (java.io.IOException e) { return Collections.emptyList(); }
        return fonts = l;
    }
    /** The face of a font id, or the fallback for "" and anything unreadable. */
    static synchronized Typeface face(Context c, String id, Typeface fallback) {
        if (id == null || !id.matches("[a-z0-9-]+")) return fallback;
        Typeface t = FACES.get(id);
        if (t == null) try { FACES.put(id, t = Typeface.createFromAsset(c.getAssets(), "fonts/forge/" + id + ".ttf")); } catch (RuntimeException e) { return fallback; }
        return t;
    }
    private Forge() {}
}
