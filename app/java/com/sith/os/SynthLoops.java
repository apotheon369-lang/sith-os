package com.sith.os;

/**
 * Thirty drum loops of kick, snare and hi-hat only, written as steps: X loud, x normal, o ghost, . rest; on the hat
 * r is a roll of two, t a roll of three. One or two bars of sixteenths. Loading one only writes notes; everything
 * stays editable on the grid, and the tempo is left alone.
 */
final class SynthLoops {
    private SynthLoops() {}
    /** name, tempo it was made at, kick, snare, hat. */
    static final String[][] ALL = {
            {"Trap bounce", "140", "X.....x...X.....X.....x..x......", "........X...............X.......", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.r.r."},
            {"Trap rolls", "142", "X......X..X.....X.......x.X.....", "........X...............X.......", "x.x.r.x.x.x.t.x.x.x.r.x.x.r.t.r."},
            {"Atlanta slide", "138", "X..X......X.....X..X..x.........", "........X...............X.....o.", "xxxxxxxxrxxxxxxxxxxxxxxxrxxxtxxx"},
            {"Half-time menace", "150", "X...............X.....X.........", "........X...............X.......", "x...x.x.x...x.r.x...x.x.x...t.r."},
            {"Drill slide", "142", "X......X...X....X.........X.....", "......X..X....X.......X..X......", "x..x..x.x..x..x.x..x..x.x..x.r.x"},
            {"UK drill", "140", "X.....X.........X..X......X.....", "....X.......X.......X.......X..o", "x..x.xx.x..x.xx.x..x.xx.x..x.rx."},
            {"Boom bap", "90", "X.......X.X.....X......XX.......", "....X.......X.......X.......X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Dusty swing", "88", "X......x..X.....X.....x...X.....", "....X..o....X.o.....X..o....X...", "x.xox.xox.xox.xox.xox.xox.xox.xo"},
            {"Lo-fi nod", "78", "X.........X.....X.......X.x.....", "....X.......X.......X.......X...", "x..xx..xx..xx..xx..xx..xx..xx..x"},
            {"Four on the floor", "124", "X...X...X...X...X...X...X...X...", "....X.......X.......X.......X...", "..x...x...x...x...x...x...x...x."},
            {"Deep house shuffle", "122", "X...X...X...X...X...X...X...X...", "....X.......X.......X.......X..o", ".xx..xx..xx..xx..xx..xx..xx..xr."},
            {"Techno drive", "132", "X...X...X...X...X...X...X...X...", "................................", "xxxXxxxXxxxXxxxXxxxXxxxXxxxXxxxX"},
            {"Breakbeat", "130", "X.........X.....X.X.......X.....", "....X..o.o..X.......X..o.o..X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Amen-ish", "165", "X.X.......XX....X.X.......XX....", "....X..o.o..X..o....X..o.o..X..o", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Phonk cowbell kick", "135", "X.....X...X.....X.....X...X.X...", "....X.......X.......X.......X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.r.r.r."},
            {"Memphis", "130", "X..X..X...X.....X..X..X...X..X..", "....X.......X.......X.......X...", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxrrrr"},
            {"Rage", "160", "X.X...X...X.X...X.X...X...X.X...", "....X.......X.......X.......X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Plugg float", "150", "X.........X.....X.....X.........", "........X...............X.......", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Jersey club", "140", "X..X..X.X.X.X...X..X..X.X.X.X...", "........X...............X.......", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Reggaeton", "96", "X...X...X...X...X...X...X...X...", "...X..X....X..X....X..X....X..X.", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Afrobeats", "104", "X......X..X.....X......X..X.....", "...X......X..X.....X......X..X..", "x.xxx.xxx.xxx.xxx.xxx.xxx.xxx.xx"},
            {"Dembow skip", "100", "X..X..X.X..X..X.X..X..X.X..X..X.", "...X..X....X..X....X..X....X..X.", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Funk pocket", "100", "X..X......X.X...X..X......X..X..", "....X..o.o..X..o....X..o.o..X..o", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"},
            {"Rock steady", "112", "X.......X.X.....X.......X.X.....", "....X.......X.......X.......X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Drum and bass", "174", "X.........X.......X.....X.......", "....X.......X.......X.......X...", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
            {"Dubstep halftime", "140", "X.........X.....X..........X....", "........X...............X.......", "x.x.x.x.x.x.x.x.x.x.x.x.x.r.t.r."},
            {"Garage 2-step", "132", "X.........X.......X.....X.......", "....X.......X.......X.......X..o", ".xx..xx..xx..xx..xx..xx..xx..xx."},
            {"Sith march", "120", "X...X...X..XX...X...X...X..XX..X", "....X.......X.......X.......X.XX", "x...x...x...x...x...x...x...t.r."},
            {"Glitch stutter", "128", "X.X.X.....X..X..XXXX......X..X..", "....X.......X..XX...X......XXXX.", "rtrtx.x.trtrx.x.rrrrtttt.x.x.x.x"},
            {"Ghost notes", "94", "X.........X.....X......X..X.....", "o..oX.o..o.oX.o.o..oX.o..o.oX.oo", "x.x.x.x.x.x.x.x.x.x.x.x.x.x.x.x."},
    };
    static String[] names() { String[] n = new String[ALL.length]; for (int i = 0; i < n.length; i++) n[i] = ALL[i][0] + "\n" + ALL[i][1] + " BPM"; return n; }

    /** Writes loop i into the open pattern of the song, on its kick, snare and hat tracks; makes them when missing. Returns a line to show, or null. */
    static String into(SynthSong s, int i) {
        String[] l = ALL[Math.max(0, Math.min(ALL.length - 1, i))]; int p = s.current, steps = s.bars * 16; int[] parts = {SynthSong.KICK, SynthSong.SNARE, SynthSong.HAT};
        for (int k = 0; k < 3; k++) {
            int t = s.role(parts[k]); if (t < 0) return null; s.wipe(p, t); String w = l[2 + k];
            for (int st = 0; st < steps && st < SynthSong.STEPS; st++) {
                char ch = w.charAt(st % w.length()); int v = ch == 'X' ? 122 : ch == 'x' ? 96 : ch == 'o' ? 52 : ch == 'r' || ch == 't' ? 92 : 0; if (v == 0) continue;
                s.note[p][t][st] = 60; s.len[p][t][st] = 1; s.cut[p][t][st] = 0; s.ratchet[p][t][st] = (byte) (ch == 'r' ? 2 : ch == 't' ? 3 : 1); s.vel[p][t][st] = (byte) v;
            }
        }
        return l[0] + ". Made at " + l[1] + " BPM; yours stays at " + Math.round(s.bpm);
    }
}
