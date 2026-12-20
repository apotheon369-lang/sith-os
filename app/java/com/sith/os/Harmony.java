package com.sith.os;

import java.util.ArrayList;
import java.util.List;

/** Scales, chords and progressions. Pure data and arithmetic. */
final class Harmony {
    static final String[] SCALES = {"major", "minor", "harmonic minor", "melodic minor", "dorian", "phrygian", "lydian", "mixolydian", "locrian", "blues", "major blues", "minor pentatonic", "major pentatonic",
        "phrygian dominant", "hungarian minor", "double harmonic", "neapolitan minor", "lydian dominant", "altered", "bebop", "hirajoshi", "whole tone", "diminished", "chromatic",
        "insen", "iwato", "yo", "kumoi", "pelog", "slendro", "persian", "ukrainian dorian", "todi", "marwa", "purvi", "malkauns", "hamsadhwani", "charukeshi", "jog", "ambassel", "bati", "anchihoye", "harmonic major", "enigmatic", "prometheus", "romanian major", "augmented"};
    static final int[][] STEPS = {{0, 2, 4, 5, 7, 9, 11}, {0, 2, 3, 5, 7, 8, 10}, {0, 2, 3, 5, 7, 8, 11}, {0, 2, 3, 5, 7, 9, 11}, {0, 2, 3, 5, 7, 9, 10}, {0, 1, 3, 5, 7, 8, 10}, {0, 2, 4, 6, 7, 9, 11}, {0, 2, 4, 5, 7, 9, 10}, {0, 1, 3, 5, 6, 8, 10},
        {0, 3, 5, 6, 7, 10}, {0, 2, 3, 4, 7, 9}, {0, 3, 5, 7, 10}, {0, 2, 4, 7, 9}, {0, 1, 4, 5, 7, 8, 10}, {0, 2, 3, 6, 7, 8, 11}, {0, 1, 4, 5, 7, 8, 11}, {0, 1, 3, 5, 7, 8, 11}, {0, 2, 4, 6, 7, 9, 10}, {0, 1, 3, 4, 6, 8, 10},
        {0, 2, 4, 5, 7, 9, 10, 11}, {0, 2, 3, 7, 8}, {0, 2, 4, 6, 8, 10}, {0, 2, 3, 5, 6, 8, 9, 11}, {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11},
        {0, 1, 5, 7, 10}, {0, 1, 5, 6, 10}, {0, 2, 5, 7, 9}, {0, 2, 3, 7, 9}, {0, 1, 3, 7, 8}, {0, 2, 5, 7, 10}, {0, 1, 4, 5, 6, 8, 11}, {0, 2, 3, 6, 7, 9, 10}, {0, 1, 3, 6, 7, 8, 11}, {0, 1, 4, 6, 7, 9, 11}, {0, 1, 4, 6, 7, 8, 11}, {0, 3, 5, 8, 10}, {0, 2, 4, 7, 11}, {0, 2, 4, 5, 7, 8, 10}, {0, 3, 4, 5, 7, 10}, {0, 1, 5, 7, 8}, {0, 4, 5, 7, 11}, {0, 1, 5, 6, 9}, {0, 2, 4, 5, 7, 8, 11}, {0, 1, 4, 6, 8, 10, 11}, {0, 2, 4, 6, 9, 10}, {0, 1, 4, 6, 7, 9, 10}, {0, 3, 4, 7, 8, 11}};
    static final String[] CHORDS = {"major", "minor", "diminished", "augmented", "7", "major 7", "minor 7", "half diminished", "diminished 7", "sus2", "sus4", "6", "minor 6", "9", "major 9", "minor 9", "add9", "minor add9", "minor major 7", "7 sharp 9", "7 flat 9", "power", "11", "13"};
    private static final String[] SUFFIX = {"", "m", "dim", "aug", "7", "maj7", "m7", "m7b5", "dim7", "sus2", "sus4", "6", "m6", "9", "maj9", "m9", "add9", "madd9", "m(maj7)", "7#9", "7b9", "5", "11", "13"};
    static final int[][] TONES = {{0, 4, 7}, {0, 3, 7}, {0, 3, 6}, {0, 4, 8}, {0, 4, 7, 10}, {0, 4, 7, 11}, {0, 3, 7, 10}, {0, 3, 6, 10}, {0, 3, 6, 9}, {0, 2, 7}, {0, 5, 7}, {0, 4, 7, 9}, {0, 3, 7, 9}, {0, 4, 7, 10, 14}, {0, 4, 7, 11, 14}, {0, 3, 7, 10, 14},
        {0, 4, 7, 14}, {0, 3, 7, 14}, {0, 3, 7, 11}, {0, 4, 7, 10, 15}, {0, 4, 7, 10, 13}, {0, 7, 12}, {0, 7, 10, 14, 17}, {0, 4, 10, 14, 21}};

    /** Group, name, scale it sits in, chords. Capitals are major, small letters minor; b and # shift the degree of the major scale. */
    static final String[][] PROGRESSIONS = {
        {"Minor", "Epic minor", "minor", "i bVI bIII bVII"}, {"Minor", "Dark loop", "minor", "i bVII bVI bVII"}, {"Minor", "Sad ballad", "minor", "i iv bVII bIII"}, {"Minor", "Falling", "minor", "i v bVI bIII"}, {"Minor", "Three chord minor", "minor", "i iv v i"}, {"Minor", "Night drive", "minor", "bVI bVII i i"}, {"Minor", "Long road", "minor", "i bIII bVII iv"}, {"Minor", "Minor eight", "minor", "i bVII bVI v iv bIII bVI bVII"}, {"Minor", "Minor circle", "minor", "i iv bVII bIII bVI iidim v i"},
        {"Harmonic minor", "Andalusian cadence", "harmonic minor", "i bVII bVI V"}, {"Harmonic minor", "Vampire waltz", "harmonic minor", "i iv V7 i"}, {"Harmonic minor", "Classical minor", "harmonic minor", "i bVI iv V7"}, {"Harmonic minor", "Dark opera", "harmonic minor", "i iidim V7 i"}, {"Harmonic minor", "Diminished pull", "harmonic minor", "i viidim7 i V7"}, {"Harmonic minor", "Minor lament", "harmonic minor", "i v6 bVImaj7 V7"}, {"Harmonic minor", "Gothic eight", "harmonic minor", "i V7 i bVII bIII bVII i V7"},
        {"Trap and drill", "Two chord menace", "minor", "i i bVI bVI"}, {"Trap and drill", "Drill slide", "harmonic minor", "i i iv V"}, {"Trap and drill", "Phrygian trap", "phrygian", "i bII i bII"}, {"Trap and drill", "Pain trap", "minor", "bVImaj7 v7 i7 i7"}, {"Trap and drill", "Rage", "minor", "i bIII iv bVI"}, {"Trap and drill", "Phonk drift", "phrygian", "i bII bVII i"},
        {"Major", "Pop anthem", "major", "I V vi IV"}, {"Major", "Emotional pop", "major", "vi IV I V"}, {"Major", "Doo-wop", "major", "I vi IV V"}, {"Major", "Canon", "major", "I V vi iii IV I IV V"}, {"Major", "Three chords", "major", "I IV V I"}, {"Major", "Uplift", "major", "IV V iii vi"}, {"Major", "Sunrise", "major", "I iii IV V"}, {"Major", "Borrowed sadness", "major", "I III7 IV iv"}, {"Major", "Royal road", "major", "IVmaj7 V7 iii7 vi"},
        {"Blues", "12-bar blues", "blues", "I7 I7 I7 I7 IV7 IV7 I7 I7 V7 IV7 I7 V7"}, {"Blues", "Quick change 12-bar", "blues", "I7 IV7 I7 I7 IV7 IV7 I7 I7 V7 IV7 I7 V7"}, {"Blues", "Minor 12-bar blues", "blues", "i7 i7 i7 i7 iv7 iv7 i7 i7 bVI7 V7 i7 V7"}, {"Blues", "8-bar blues", "blues", "I7 V7 IV7 IV7 I7 V7 I7 V7"}, {"Blues", "Jazz blues turnaround", "mixolydian", "I7 VI7 ii7 V7"}, {"Blues", "Slow burn", "blues", "i7 iv7 i7 V7#9"},
        {"Jazz", "Two five one", "major", "ii7 V7 Imaj7 Imaj7"}, {"Jazz", "Minor two five one", "harmonic minor", "iim7b5 V7b9 i7 i7"}, {"Jazz", "Rhythm changes", "major", "Imaj7 vi7 ii7 V7"}, {"Jazz", "Circle of fourths", "major", "iii7 vi7 ii7 V7"}, {"Jazz", "Autumn", "minor", "iv7 bVII7 bIIImaj7 bVImaj7 iim7b5 V7 i7 i7"}, {"Jazz", "Backdoor", "major", "Imaj7 iv7 bVII7 Imaj7"}, {"Jazz", "Tritone slide", "major", "ii9 bII7 Imaj9 Imaj9"}, {"Jazz", "Coltrane steps", "major", "Imaj7 bIII7 bVImaj7 VII7 IIImaj7 V7 Imaj7 Imaj7"},
        {"Soul and R&B", "Neo soul", "dorian", "i9 IV9 i9 IV9"}, {"Soul and R&B", "Velvet", "major", "IVmaj9 iii7 vi9 vi9"}, {"Soul and R&B", "Slow jam", "minor", "bVImaj7 v7 i9 bIIImaj7"}, {"Soul and R&B", "Lo-fi study", "major", "IVmaj7 iii7 ii7 Imaj7"}, {"Soul and R&B", "Gospel walk", "major", "I I7 IV iv"}, {"Soul and R&B", "Late night", "minor", "i9 iv9 bVII13 bIIImaj9"},
        {"Modes", "Dorian groove", "dorian", "i7 IV7"}, {"Modes", "Dorian rise", "dorian", "i ii bIII IV"}, {"Modes", "Phrygian flamenco", "phrygian dominant", "I bII I bII bIII bII I I"}, {"Modes", "Lydian wonder", "lydian", "I II I II"}, {"Modes", "Mixolydian rock", "mixolydian", "I bVII IV I"}, {"Modes", "Locrian dread", "locrian", "idim bII idim bV"}, {"Modes", "Hungarian night", "hungarian minor", "i bVI V i"}, {"Modes", "Double harmonic", "double harmonic", "I bII I iv"}, {"Modes", "Whole tone dream", "whole tone", "Iaug IIaug IIIaug IIaug"},
        {"Cinematic and Sith", "Sith throne", "minor", "i bvi i bvi"}, {"Cinematic and Sith", "Dark side", "harmonic minor", "i bV i viidim"}, {"Cinematic and Sith", "Villain", "minor", "i biii i bvi"}, {"Cinematic and Sith", "Space", "major", "I bVI I bVI"}, {"Cinematic and Sith", "Hero", "major", "I bVII bVI bVII"}, {"Cinematic and Sith", "Ritual", "neapolitan minor", "i bII V7 i"}, {"Cinematic and Sith", "Drone", "minor", "isus2 isus4 i isus2"}, {"Cinematic and Sith", "Chromatic descent", "chromatic", "i VII bVII VI"}};

    static int scale(String n) { for (int i = 0; i < SCALES.length; i++) if (SCALES[i].equals(n)) return i; return 1; }
    /** {semitones above the key, chord number}, or null when the text makes no sense. */
    static int[] parse(String t) {
        int i = 0, shift = 0; if (t.startsWith("b")) { shift = -1; i = 1; } else if (t.startsWith("#")) { shift = 1; i = 1; }
        int j = i; while (j < t.length() && "IViv".indexOf(t.charAt(j)) >= 0) j++;
        String r = t.substring(i, j), x = t.substring(j); boolean minor = !r.isEmpty() && Character.isLowerCase(r.charAt(0));
        String[] n = {"I", "II", "III", "IV", "V", "VI", "VII"}; int d = -1; for (int k = 0; k < 7; k++) if (n[k].equalsIgnoreCase(r)) d = k; if (d < 0) return null;
        if (minor && (x.isEmpty() || x.equals("7") || x.equals("9") || x.equals("6") || x.equals("add9"))) x = "m" + x;
        for (int k = 0; k < SUFFIX.length; k++) if (SUFFIX[k].equals(x)) return new int[]{(STEPS[0][d] + shift + 12) % 12, k};
        return null;
    }
    static List<int[]> chords(String spec) { List<int[]> l = new ArrayList<>(); for (String t : spec.split(" ")) { int[] c = parse(t); if (c != null) l.add(c); } return l; }
    static String name(int pc, int chord) { return SynthSong.NOTES[(pc % 12 + 12) % 12] + SUFFIX[chord]; }
    /** "Cm  Ab  Eb  Bb" in a key. */
    static String spell(String spec, int root) { StringBuilder b = new StringBuilder(); for (int[] c : chords(spec)) { if (b.length() > 0) b.append("  "); b.append(name(root + c[0], c[1])); } return b.toString(); }
    static boolean in(int midi, int root, int scale) { int p = Math.floorMod(midi - root, 12); for (int s : STEPS[scale]) if (s == p) return true; return false; }
    /** The chord a scale gives on one of its notes, as a number in CHORDS. */
    static int diatonic(int midi, int root, int scale, boolean seventh) {
        int[] s = STEPS[scale]; int p = Math.floorMod(midi - root, 12), at = -1; for (int i = 0; i < s.length; i++) if (s[i] == p) at = i;
        if (s.length == 7 && at >= 0) {
            int[] w = new int[seventh ? 4 : 3]; for (int i = 0; i < w.length; i++) w[i] = s[(at + i * 2) % 7] + (at + i * 2) / 7 * 12 - s[at];
            for (int k = 0; k < TONES.length; k++) if (java.util.Arrays.equals(TONES[k], w)) return k;
            if (seventh) return diatonic(midi, root, scale, false);
            return w[2] < 7 ? 2 : w[1] >= 4 ? 0 : 1;
        }
        if (!in(midi + 7, root, scale) && in(midi + 6, root, scale) && in(midi + 3, root, scale)) return seventh ? 8 : 2;
        boolean maj = in(midi + 4, root, scale) && !in(midi + 3, root, scale) || scale == 9 && p == 0; if (seventh) return maj ? 4 : 6; return maj ? 0 : in(midi + 3, root, scale) ? 1 : 21;
    }
    private Harmony() {}
}
