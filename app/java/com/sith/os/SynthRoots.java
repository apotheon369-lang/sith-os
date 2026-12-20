package com.sith.os;


/**
 * Rhythms and scales of twenty-four musical traditions, ready to play in a pattern. One letter is one step: X loud, x usual, o soft.
 * Beats in six or twelve take three bars, so four rounds of twelve steps fit. Everything is in equal temperament, which is
 * only near what gamelan, Arab or Persian players tune to.
 */
final class SynthRoots {
    final String name, place, scale, story; private final int bpm, root, kit, lead, under; private final float swing; private final String[] beat;
    /** beat holds a part's number in SynthSong.PART, a space and its steps. */
    private SynthRoots(String name, String place, int bpm, float swing, int root, String scale, int kit, int lead, int under, String story, String... beat) {
        this.name = name; this.place = place; this.bpm = bpm; this.swing = swing; this.root = root; this.scale = scale; this.kit = kit; this.lead = lead; this.under = under; this.story = story; this.beat = beat;
    }
    static final SynthRoots[] ALL = {
        new SynthRoots("Son clave", "Cuba", 96, 0, 2, "harmonic minor", 25, 23, 16, "Five strokes over two bars, three on one side and two on the other. Every player in a son band locks to this key, even when nobody plays it aloud.", "5 X..x..x...X.x...", "3 x.o.x.o.x.o.x.o.", "0 ......x.......x.", "1 ....o.......x.x."),
        new SynthRoots("Samba", "Brazil", 100, .06f, 7, "mixolydian", 24, 84, 18, "The deep surdo drum answers on the second beat while small drums and shakers run sixteenths over it. The weight on two is what makes samba sway.", "0 o.......X.......", "1 x..x.x.x..x.x.x.", "3 xooxxooxxooxxoox", "5 ..x.x..x.x..x..."),
        new SynthRoots("Bossa nova", "Brazil", 64, 0, 5, "major", 25, 79, 16, "Samba turned quiet in late 1950s Rio de Janeiro. The rim pattern is close to the son clave, with the last stroke pushed later.", "5 x..x..x...x..x..", "0 x..ox..ox..ox..o", "3 x.x.x.x.x.x.x.x."),
        new SynthRoots("Gahu bell", "Ewe people, Ghana and Togo", 108, 0, 9, "minor pentatonic", 21, 62, 61, "One iron bell holds the whole circle together. Its last stroke comes late, so the pattern always seems to lean into its next round.", "5 X..x..x...x...x.", "3 x.x.x.x.x.x.x.x.", "0 X.....x.....x...", "1 ..x.x.....x.x..."),
        new SynthRoots("Standard bell in twelve", "West and Central Africa", 120, 0, 2, "major pentatonic", 21, 88, 61, "Seven strokes in twelve steps. You can count it in four or in three, and dancers feel both at once. The same pattern lives on in Cuban bemb\u00e9.", "5 X.x.xx.x.x.x", "0 X..x..x..x..", "1 ..x..x..x..x", "3 x.xx.xx.xx.x"),
        new SynthRoots("Maqsum", "Egypt and the Arab world", 104, 0, 2, "double harmonic", 22, 57, 65, "Low doum, high tek: doum tek, tek, doum, tek. It carries countless songs and dances. The scale is near maqam hijaz kar, whose name players still use.", "0 X.......x.......", "1 ..x...x.....x...", "3 ..oo..oo..oo..oo", "5 x...............", "2 ............o..."),
        new SynthRoots("Saidi", "Upper Egypt", 100, 0, 7, "phrygian dominant", 22, 87, 81, "Maqsum's cousin from the south, with two doums in the middle. It goes with the tahtib, the stick dance.", "0 X.....x.x.......", "1 ..x.........x...", "3 ....oo....oo..oo", "4 ........x......."),
        new SynthRoots("Ayoub", "Egypt, Sudan and Sufi gatherings", 92, 0, 2, "phrygian", 32, 65, 70, "Short, turning and steady. It is played in zar and in some Sufi ceremonies, where it begins slowly and gathers speed.", "0 X...x...X...x...", "1 ...x..x....x..x.", "3 x.x.x.x.x.x.x.x."),
        new SynthRoots("Teental", "North India", 80, 0, 2, "dorian", 26, 56, 70, "Sixteen beats in four groups of four. The low drum falls silent from the tenth beat, and its return tells listeners that beat one is near.", "0 X.x.x.x.x.x.x.x.x.........x.x.x.", "1 x.o.o.x.x.o.o.x.x.x.x.x.x.o.o.x.", "5 x.......x...............x......."),
        new SynthRoots("Keherwa", "North India and Pakistan", 96, .08f, 0, "major", 26, 79, 86, "Eight light beats under folk songs, bhajans and qawwali. Dha ge na ti, na ka dhi na.", "0 X.x.........x...", "1 x...x.o.x.o...x.", "2 ....x.......x...", "3 x.x.x.x.x.x.x.x."),
        new SynthRoots("Malkauns at night", "North India", 60, 0, 1, "malkauns", 26, 56, 70, "A raga of five notes for the deep night, heavy and inward. Slow down and let each note ring. The drone below is its home.", "0 X.......x...............x.......", "1 ....o.......x.......o.......o..."),
        new SynthRoots("Soleares", "Andalusia, Spain", 110, 0, 4, "phrygian dominant", 23, 84, 84, "Flamenco counts twelve beats with accents on three, six, eight, ten and twelve. Clap those and you hold the comp\u00e1s.", "2 o.o.X.o.o.X.o.X.o.X.o.X.", "0 x...x.....x...x...x...x.", "5 ....x.....x...x...x...x."),
        new SynthRoots("Jig", "Ireland", 112, 0, 2, "dorian", 28, 91, 69, "Two groups of three, quick and light. The frame drum rocks between its low and its high voice under the tune.", "0 X.....X.....", "1 ..o.x...o.x.", "3 x.o.x.x.o.x."),
        new SynthRoots("Plainchant", "Medieval Europe", 60, 0, 2, "dorian", 33, 95, 31, "One line, no beat, sung in unison and breathing with the words. The held note under it is a later habit, and it makes the mode easy to feel.", "7 o...............................", "5 o..............................."),
        new SynthRoots("Lancaran", "Java, Indonesia", 72, 0, 0, "pelog", 27, 73, 72, "Gamelan time is a circle of gongs. Small ones mark the beats, larger ones the halves, and the great gong closes the round where the next one starts.", "7 ..............................X.", "5 ......x.......x.......x.......x.", "1 ..........o.......o.......o.....", "3 x...x...x...x...x...x...x...x..."),
        new SynthRoots("Taiko", "Japan", 108, 0, 2, "insen", 20, 59, 58, "Don is the centre of the skin, ka the rim. Drummers play with the whole body, and the silence between strokes has a name of its own: ma.", "0 X...x.xxX...x.x.X...x.xxX.x.x...", "5 ..x.....x.x.....x.x.....x.x.x.x.", "7 X..............................."),
        new SynthRoots("Koto garden", "Japan", 66, 0, 9, "hirajoshi", 33, 58, 59, "A tuning of five notes with two half steps in it, which give it its ache. Leave space and let one string answer another.", "5 x...............................", "7 ................o..............."),
        new SynthRoots("Steppe gallop", "Mongolia and Tuva", 112, 0, 7, "major pentatonic", 34, 60, 78, "Horse rhythm under a fiddle and a singer who holds a drone and whistles overtones above it, two voices out of one throat.", "0 X.xxX.xxX.xxX.xx", "5 x.......x.......", "3 ..x...x...x...x."),
        new SynthRoots("Tizita", "Ethiopia", 100, 0, 0, "major pentatonic", 21, 80, 86, "Tizita means memory and longing. It is a scale, a song and a feeling at once, over a rolling beat in six.", "0 X.....x.....", "2 ....x.....x.", "3 x.x.x.x.x.x.", "1 ......x..x.."),
        new SynthRoots("Huayno", "Andes of Peru and Bolivia", 92, 0, 4, "minor pentatonic", 29, 77, 76, "One long stroke, two short ones, older than the Spanish strings it is now played on. Panpipe players split one tune between two people.", "0 X...x.x.X...x.x.", "3 ....x.x.....x.x.", "5 x.......x......."),
        new SynthRoots("Cumbia", "Colombia", 90, 0, 9, "minor", 25, 82, 82, "African drums, Indigenous flutes and, later, the accordion met on the Caribbean coast. The scraper goes long, short, short and never stops.", "3 X.xxX.xxX.xxX.xx", "0 x.......x.......", "1 ....x.......x...", "5 ..x...x...x...x."),
        new SynthRoots("One drop", "Jamaica", 74, .1f, 9, "minor", 30, 19, 82, "Reggae leaves beat one empty and lands kick and rim together on three. That hole is the groove.", "0 ........X.......", "1 ........x.......", "3 x.x.x.x.x.x.x.x.", "5 ......o.......o.", "4 ..............o."),
        new SynthRoots("Dembow", "Jamaica, Panama and Puerto Rico", 94, 0, 10, "phrygian", 30, 81, 24, "Four steady kicks with a snare that counts three, three, two. It grew from dancehall into the engine of reggaeton.", "0 X...X...X...X...", "1 ...x..x....x..x.", "3 x.x.x.x.x.x.x.x."),
        new SynthRoots("Delta shuffle", "Mississippi, United States", 100, 0, 4, "blues", 4, 84, 82, "Work songs and spirituals became twelve bars of truth. Every beat splits in three and the middle one is left out.", "0 X.....x.....", "1 ...x.....x..", "3 x.xx.xx.xx.x"),
    };

    /** Writes it into the open pattern: drums, key, sounds, and a held drone below. The tune is left to whoever plays. */
    void into(SynthSong s) {
        int p = s.current, n = beat[0].length() - 2, round = n % 12 == 0 ? 48 : 64; s.bars = round / 16; s.bpm = bpm; s.swing = swing; s.kit = kit; s.userKit = ""; s.key(root, Harmony.scale(scale)); s.style = name; s.clear(p);
        for (String b : beat) {
            int t = s.role(b.charAt(0) - '0'); if (t < 0) continue; String q = b.substring(2);
            for (int i = 0; i < round; i++) { char c = q.charAt(i % q.length()); if (c == '.') continue; s.vel[p][t][i] = (byte) (c == 'X' ? 118 : c == 'x' ? 96 : 62); }
        }
        int[] sc = Harmony.STEPS[s.scale]; int lead = s.role(SynthSong.LEAD), low = s.role(SynthSong.PAD);
        if (low >= 0) {
            s.patch[low] = under; s.own[low] = null; int fifth = 7; boolean has = false; for (int x : sc) has |= x == 7; if (!has) for (int x : sc) if (x == 5 || x == 6 && fifth == 7) fifth = x;
            int held = round == 48 ? 12 : 16; for (int i = 0; i < round; i += held) { s.put(p, low, i, 48 + root, held, 0, 70); s.put(p, low, i, 48 + root + fifth, held, 0, 70); }
        }
        if (lead < 0) return; s.patch[lead] = this.lead; s.own[lead] = null;
    }
}
