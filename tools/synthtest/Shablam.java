package com.sith.os;

import java.util.Arrays;
import java.util.Random;

/** A rule-based beat writer, only to give the sound tests songs to play. It was in Synthia until 0.43 and is not in the app. */
final class Shablam {
    static final String[] STYLES = {"Trap", "Drill", "Boom bap", "House", "Techno", "Phonk", "Synthwave", "Dark ambient", "Lo-fi", "Cinematic"};
    static final String[] MODES = {"minor", "phrygian", "dorian"};
    private static final int[][] SCALES = {{0, 2, 3, 5, 7, 8, 10}, {0, 1, 3, 5, 7, 8, 10}, {0, 2, 3, 5, 7, 9, 10}};
    static final int TRACKS = SynthSong.TRACKS, STEPS = SynthSong.STEPS;
    static final int KICK = 0, SNARE = 1, CLAP = 2, HAT = 3, OPEN = 4, PERC = 5, BOOM = 6, FX = 7, BASS = 8, LEAD = 9, CHORDS = 10, PAD = 11;
    static final int[] DEF_NOTE = SynthSong.DEF_NOTE, DEF_LEN = SynthSong.DEF_LEN; static final float[] DEF_GAIN = SynthSong.DEF_GAIN, DEF_PAN = SynthSong.DEF_PAN, DEF_SEND = SynthSong.DEF_SEND, DEF_DELAY = SynthSong.DEF_DELAY;
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    static final int[][][] PLAN = {
        {{4, 24, 0}, {8, 11, 0}, {8, 31, 1}, {8, 27, 0}, {8, 31, 1}, {4, 28, 0}, {8, 31, 1}, {4, 24, 0}},
        {{8, 1, 0}, {8, 3, 0}, {4, 24, 0}, {4, 28, 0}, {16, 31, 1}, {8, 24, 0}, {4, 28, 0}, {16, 31, 1}, {8, 3, 0}},
        {{2, 24, 0}, {8, 31, 0}, {4, 31, 1}, {2, 24, 0}}};
    static void build(SynthSong s, int[][] plan, int verse, int hook) {
        int n = 0; for (int[] p : plan) n += p[0]; s.songBars = Math.min(SynthSong.MAX_BARS, Math.max(16, n));
        for (int i = 0; i < s.count; i++) { int t = s.order[i]; if (s.clip(t)) continue; Arrays.fill(s.arr[t], (byte) 0); int bit = s.drum(t) ? 0 : s.src[t] - 7, at = 0; for (int[] p : plan) { int q = p[2] == 1 ? hook : verse; if ((p[1] >> bit & 1) != 0 && s.plays(q, t)) s.fill(t, at, p[0], 1 + q); at += p[0]; } }
    }
    static void into(SynthSong s, String styleName, long seed) {
        int si = -1; for (int i = 0; i < STYLES.length; i++) if (STYLES[i].equalsIgnoreCase(styleName.trim())) si = i; if (si < 0) si = (int) Math.floorMod(seed, (long) STYLES.length);
        Maker m = new Maker(si, seed); m.make(); int p = clamp(s.current, 0, SynthSong.PATTERNS - 1); s.bars = 4; s.bpm = m.bpm; s.swing = m.swing; s.kit = m.kit;
        for (int r = 0; r < TRACKS; r++) {
            int t = s.role(r); if (t < 0) continue; s.wipe(p, t);
            System.arraycopy(m.n[r], 0, s.note[p][t], 0, STEPS); System.arraycopy(m.l[r], 0, s.len[p][t], 0, STEPS); System.arraycopy(m.ra[r], 0, s.ratchet[p][t], 0, STEPS);
            if (r >= 8) { s.patch[t] = m.patch[r - 8]; s.own[t] = null; } else { s.kitOf[t] = -1; s.file[t] = ""; }
            s.gain[t] = m.gain[r]; s.pan[t] = m.pan[r]; s.send[t] = 0; s.delay[t] = 0; System.arraycopy(SynthSong.USUAL, 0, s.fx[t], 0, SynthSong.KNOBS); System.arraycopy(m.v[r], 0, s.vel[p][t], 0, STEPS);
        }
        Arrays.fill(s.mute, false); Arrays.fill(s.solo, false);
        s.low = s.mid = s.high = 0; s.drive = 0; s.glue = 0; s.width = 1; s.ceiling = m.ceiling; s.chorus = s.phaser = 0;
        s.style = STYLES[si]; s.key = SynthSong.NOTES[m.tonic] + " " + MODES[m.mode]; s.keyFrom(s.key);
    }

    /** The rule-based composer. One use per beat; everything comes from one seeded Random. */
    private static final class Maker {
        static final int TRAP = 0, DRILL = 1, BOOMBAP = 2, HOUSE = 3, TECHNO = 4, PHONK = 5, WAVE = 6, AMBIENT = 7, LOFI = 8, CINE = 9;
        static final int SEQ = 0, VAR = 1, ECHO = 2, REST = 3;
        static final int[] BPM_LO = {130, 140, 84, 120, 126, 128, 88, 60, 72, 80};
        static final int[] BPM_HI = {150, 146, 96, 126, 134, 145, 108, 72, 88, 96};
        static final float[] SW_LO = {0, 0, .22f, .08f, 0, .04f, 0, 0, .28f, 0};
        static final float[] SW_HI = {.08f, .06f, .38f, .2f, .06f, .14f, .04f, 0, .45f, .02f};
        /** Kits: 0 classic 808, 1 modern trap, 2 drill, 3 phonk, 4 boom bap, 5 house, 6 techno, 7 industrial, 8 lo-fi, 9 cinematic, 10 glitch, 11 Sith. */
        static final int[][] KIT_OF = {{1, 0, 11}, {2, 1}, {4, 8}, {5}, {6, 7}, {3}, {0, 5}, {11, 9, 7}, {8, 4}, {9, 11}};
        /** 0 minor, 1 phrygian, 2 dorian; the first is the favourite. */
        static final int[][] MODE_OF = {{0, 1}, {1, 0}, {2, 0}, {2, 0}, {1, 0}, {1, 0}, {0, 2}, {1, 0}, {2, 0}, {0, 2}};
        /** Bass, lead, chords, pad sounds, assuming SynthPatch groups 8 basses, 8 leads, 8 keys, 8 pads. */
        static final int[][] PATCH_OF = {{0, 8, 16, 24}, {1, 9, 17, 25}, {2, 10, 18, 26}, {3, 11, 19, 27}, {4, 12, 20, 28},
                {5, 13, 21, 29}, {6, 14, 22, 30}, {7, 15, 23, 31}, {3, 10, 18, 26}, {7, 14, 23, 31}};
        static final int[] HUM = {6, 6, 9, 4, 3, 6, 3, 5, 10, 6};
        static final int[] BASS_LO = {29, 29, 33, 33, 33, 29, 33, 28, 33, 28};
        static final int[] LEAD_LO = {67, 64, 64, 67, 57, 67, 64, 60, 64, 62};
        static final int[] CH_LO = {55, 53, 53, 55, 53, 53, 55, 48, 53, 50};
        static final int[] CH_HI = {77, 74, 74, 76, 74, 74, 77, 70, 74, 72};
        static final boolean[] PAD_ON = {true, true, false, true, true, true, true, true, true, true};
        static final int[] LEAD_VEL = {94, 96, 92, 92, 90, 100, 96, 82, 86, 94};
        static final int[][] PROG_MINOR = {{0, 5, 2, 6}, {0, 3, 5, 4}, {0, 6, 5, 6}, {0, 3, 6, 2}, {5, 6, 0, 0}, {0, 5, 3, 4}, {0, 0, 5, 6}, {0, 2, 6, 3}};
        static final int[][] PROG_PHRYG = {{0, 1, 0, 6}, {0, 1, 6, 0}, {0, 3, 1, 0}, {0, 6, 5, 1}, {0, 0, 1, 1}, {0, 5, 1, 0}, {0, 3, 5, 1}};
        static final int[][] PROG_DORIAN = {{0, 3, 0, 3}, {0, 6, 3, 0}, {0, 2, 3, 0}, {1, 4, 0, 0}, {0, 4, 3, 0}, {0, 3, 6, 0}};
        static final String[] L_SPARSE = {"x-----..x-x-----", "......x-x---x---", "x---..x.x-------", "..x-x-..x-------", "x-------....x-x-", "...x--x-x-------", "x--x--x---------"};
        static final String[] L_GROOVE = {"..x-x...x-..x---", "x-.x..x-....x-x-", "....x-x-..x-----", "x-..x-.x--x-----", "..x..x..x-------", ".x-x....x---x-.."};
        static final String[] L_DENSE = {"x..x..x.x..x..x.", "x.xx..x.x.xx..x.", "x..x..x...x.x.x.", "x.x..x.xx..x.x.."};
        static final String[] L_LONG = {"x-------x---x---", "x-----x-x-------", "x---x---x-------", "x-------------x-", "....x-------x---", "x-----------x---"};
        static final int[] ROLL_SPOTS = {3, 6, 7, 7, 10, 11, 14, 15, 15};

        final Random r;
        final int st, spread;
        final byte[][] v = new byte[TRACKS][STEPS], n = new byte[TRACKS][STEPS], l = new byte[TRACKS][STEPS], ra = new byte[TRACKS][STEPS];
        int mode, tonic, kit, leadTonic;
        float bpm, swing;
        boolean seventh;
        final int[] deg = new int[4], root = new int[4];
        final int[][] tdeg = new int[4][], pcs = new int[4][], voi = new int[4][];
        final int[] patch = new int[4];
        final float[] gain = DEF_GAIN.clone(), pan = DEF_PAN.clone(), send = DEF_SEND.clone(), delay = DEF_DELAY.clone();
        float low = 0, mid = 0, high = 0, drive = .08f, glue = .3f, width = 1, ceiling = -1;

        Maker(int style, long seed) {
            st = style;
            spread = HUM[style];
            r = new Random(seed * 0x9E3779B97F4A7C15L + 0x2545F4914F6CDD1DL * (style + 1));
        }

        void make() {
            bpm = BPM_LO[st] + r.nextInt(BPM_HI[st] - BPM_LO[st] + 1);
            swing = Math.round((SW_LO[st] + r.nextFloat() * (SW_HI[st] - SW_LO[st])) * 100) / 100f;
            int[] ks = KIT_OF[st];
            kit = r.nextFloat() < .6f ? ks[0] : ks[r.nextInt(ks.length)];
            int[] ms = MODE_OF[st];
            mode = r.nextFloat() < .65f ? ms[0] : ms[r.nextInt(ms.length)];
            tonic = r.nextInt(12);
            System.arraycopy(PATCH_OF[st], 0, patch, 0, 4);
            harmony();
            for (int t = 0; t < TRACKS; t++) {
                Arrays.fill(n[t], (byte) DEF_NOTE[t]);
                Arrays.fill(l[t], (byte) DEF_LEN[t]);
                Arrays.fill(ra[t], (byte) 1);
            }
            Arrays.fill(n[BASS], (byte) root[0]);
            Arrays.fill(n[LEAD], (byte) lp(0));
            Arrays.fill(n[CHORDS], (byte) voi[0][0]);
            Arrays.fill(n[PAD], (byte) voi[0][voi[0].length - 1]);
            switch (st) {
                case TRAP: trap(); bassKick(.3f, 12); if (r.nextBoolean()) roll(1, false, 78); else arp(2, new int[]{0, 1, 2, 1}, 74); break;
                case DRILL: drill(); bassKick(.6f, 12); if (r.nextFloat() < .6f) roll(2, false, 76); else arp(2, new int[]{0, 2, 1, 2}, 72); break;
                case BOOMBAP: boomBap(); bassFollow(); roll(1, false, 80); break;
                case HOUSE: house(); bassOff(); stab(new String[]{"...x..x...x..x..", "..x..x..x...x...", "..x...x...x...x.", "...x..x....x..x."}, 88, 1); break;
                case TECHNO: techno(); bassRoll(); stab(new String[]{"......x.........", "...x......x.....", "..........x..x..", "..x............."}, 84, 2); break;
                case PHONK: phonk(); bassKick(.25f, 8); if (r.nextFloat() < .7f) roll(2, true, 70); break;
                case WAVE: wave(); bassOct(); arp(1, r.nextBoolean() ? new int[]{0, 1, 2, 3} : new int[]{0, 1, 2, 3, 2, 1}, 72); break;
                case AMBIENT: ambient(); bassDrone(true); roll(3, true, 70); break;
                case LOFI: lofi(); bassFollow(); roll(1, false, 74); break;
                default: cine(); bassDrone(false); ostinato(80); break;
            }
            pad();
            lead();
            mix();
        }

        // ------------------------------------------------ harmony

        int semis(int d) { return 12 * Math.floorDiv(d, 7) + SCALES[mode][Math.floorMod(d, 7)]; }
        int pc(int d) { return Math.floorMod(tonic + semis(d), 12); }
        int interval(int a, int b) { return Math.floorMod(semis(b) - semis(a), 12); }
        /** Lead pitch of scale degree d (0 = the lead's tonic). */
        int lp(int d) { return leadTonic + semis(d); }
        /** Bass note k scale steps above the root of a bar. */
        int up(int bar, int k) { return root[bar] + semis(deg[bar] + k) - semis(deg[bar]); }

        void harmony() {
            int[][] progs = mode == 0 ? PROG_MINOR : mode == 1 ? PROG_PHRYG : PROG_DORIAN;
            int[] pr = progs[r.nextInt(progs.length)];
            if (st == AMBIENT) {
                int b = mode == 1 ? 1 : 5;
                for (int i = 0; i < 4; i++) if (pr[i] != 0) { b = pr[i]; break; }
                deg[0] = deg[1] = 0; deg[2] = deg[3] = b;
            } else if (st == TECHNO && r.nextBoolean()) {
                deg[0] = deg[1] = pr[0]; deg[2] = deg[3] = pr[1] != pr[0] ? pr[1] : pr[2];
            } else {
                System.arraycopy(pr, 0, deg, 0, 4);
            }
            seventh = st == BOOMBAP || st == LOFI || st == HOUSE;
            int lo = BASS_LO[st], prev = -1;
            for (int b = 0; b < 4; b++) {
                tdeg[b] = b > 0 && deg[b] == deg[b - 1] ? tdeg[b - 1] : tones(deg[b]);
                pcs[b] = new int[tdeg[b].length];
                for (int i = 0; i < pcs[b].length; i++) pcs[b][i] = pc(tdeg[b][i]);
                voi[b] = b > 0 && deg[b] == deg[b - 1] ? voi[b - 1] : voice(pcs[b], b == 0 ? null : voi[b - 1], CH_LO[st], CH_HI[st]);
                root[b] = near(pcs[b][0], lo, lo + 12, prev < 0 ? lo + 5 : prev);
                prev = root[b];
            }
            leadTonic = near(tonic, LEAD_LO[st], LEAD_LO[st] + 11, LEAD_LO[st]);
        }

        /** Chord tones as scale degrees, root first; never a flat ninth. */
        int[] tones(int d) {
            if (st == AMBIENT) return interval(d, d + 8) == 1 ? new int[]{d, d + 2, d + 4} : new int[]{d, d + 2, d + 4, d + 8};
            if (seventh) {
                if ((st == LOFI || st == BOOMBAP) && r.nextFloat() < .4f && interval(d, d + 8) != 1) return new int[]{d, d + 2, d + 6, d + 8};
                return new int[]{d, d + 2, d + 4, d + 6};
            }
            if (st == WAVE && r.nextFloat() < .35f && interval(d, d + 8) != 1) return new int[]{d, d + 2, d + 4, d + 8};
            return new int[]{d, d + 2, d + 4};
        }

        static int near(int pc, int lo, int hi, int target) {
            int best = -1;
            for (int m = lo; m <= hi; m++)
                if (Math.floorMod(m, 12) == pc && (best < 0 || Math.abs(m - target) < Math.abs(best - target))) best = m;
            return best < 0 ? lo : best;
        }

        /** The voicing in range that moves least from the last one: smooth voice leading. Sorted low to high. */
        static int[] voice(int[] pcs, int[] prev, int lo, int hi) {
            int k = pcs.length, center = (lo + hi) / 2, maxSpan = k > 3 ? 16 : 12;
            int[][] opts = new int[k][];
            for (int i = 0; i < k; i++) {
                int[] tmp = new int[8];
                int c = 0;
                for (int m = lo; m <= hi && c < 8; m++) if (Math.floorMod(m, 12) == pcs[i]) tmp[c++] = m;
                if (c == 0) tmp[c++] = lo + Math.floorMod(pcs[i] - lo, 12);
                opts[i] = Arrays.copyOf(tmp, c);
            }
            int[] idx = new int[k], cur = new int[k], best = null;
            double bestCost = Double.MAX_VALUE;
            while (true) {
                for (int i = 0; i < k; i++) cur[i] = opts[i][idx[i]];
                int[] s = cur.clone();
                Arrays.sort(s);
                int span = s[k - 1] - s[0];
                if (span <= maxSpan) {
                    double sum = 0;
                    for (int x : s) sum += x;
                    double avg = sum / k;
                    double cost = prev == null ? Math.abs(avg - center) + span * .25 : move(s, prev) + Math.abs(avg - center) * .35;
                    if (k > 1 && s[1] - s[0] <= 2 && s[0] < 60) cost += 1.5;
                    if (cost < bestCost) { bestCost = cost; best = s; }
                }
                int i = 0;
                while (i < k && ++idx[i] >= opts[i].length) { idx[i] = 0; i++; }
                if (i == k) break;
            }
            if (best == null) {
                best = new int[k];
                int m = lo;
                for (int i = 0; i < k; i++) {
                    while (Math.floorMod(m, 12) != pcs[i]) m++;
                    best[i] = m++;
                }
                Arrays.sort(best);
            }
            return best;
        }

        static double move(int[] a, int[] b) {
            double m = 0;
            for (int x : a) { int d = 99; for (int y : b) d = Math.min(d, Math.abs(x - y)); m += d; }
            for (int y : b) { int d = 99; for (int x : a) d = Math.min(d, Math.abs(x - y)); m += d; }
            return m;
        }

        /** Bars where a chord starts, then 4; merge joins repeated chords into one block. */
        int[] blocks(boolean merge) {
            int[] b = new int[5];
            int c = 0;
            for (int bar = 0; bar < 4; bar++) if (bar == 0 || !merge || deg[bar] != deg[bar - 1]) b[c++] = bar;
            b[c] = 4;
            return Arrays.copyOf(b, c + 1);
        }

        // ------------------------------------------------ writing steps

        int hum(int base) { return clamp(base + (int) Math.round(r.nextGaussian() * spread), 1, 127); }

        <X> X pick(X[] a) { return a[r.nextInt(a.length)]; }

        void put(int t, int s, int midi, int length, int velocity) {
            if (s < 0 || s >= STEPS) return;
            n[t][s] = (byte) clamp(midi, 0, 127);
            l[t][s] = (byte) clamp(length, 1, STEPS);
            ra[t][s] = 1;
            v[t][s] = (byte) clamp(velocity, 1, 127);
        }

        void hit(int t, int s, int velocity, int rolls) {
            if (s < 0 || s >= STEPS) return;
            put(t, s, 60, 1, velocity);
            ra[t][s] = (byte) clamp(rolls, 1, 4);
        }

        /** One bar of a drum: X accent, x hit, o ghost, 2-4 a roll; acc lifts downbeats and softens off 16ths. */
        void row(int t, int bar, String p, int base, int acc) {
            for (int i = 0; i < 16 && i < p.length(); i++) {
                char c = p.charAt(i);
                if (c == '.') continue;
                int s = bar * 16 + i, b = base + (i % 4 == 0 ? acc : i % 2 == 1 ? -acc : 0);
                if (c == 'X') hit(t, s, hum(b + 14), 1);
                else if (c == 'x') hit(t, s, hum(b), 1);
                else if (c == 'o') hit(t, s, hum(b * 2 / 5), 1);
                else if (c >= '2' && c <= '4') hit(t, s, hum(b - 6), c - '0');
            }
        }

        void ghosts(int t, int bar, int[] spots, int count, int base) {
            for (int i = 0; i < count; i++) {
                int s = bar * 16 + spots[r.nextInt(spots.length)];
                if (v[t][s] == 0) hit(t, s, hum(base), 1);
            }
        }

        /** Hi-hat rolls near the ends of phrases. */
        void rolls(int bar, int count, int base, boolean triplets) {
            for (int i = 0; i < count; i++) {
                int s = bar * 16 + ROLL_SPOTS[r.nextInt(ROLL_SPOTS.length)];
                if (v[OPEN][s] != 0) continue;
                hit(HAT, s, hum(base - 6), triplets ? 3 : 2 + r.nextInt(3));
            }
        }

        /** A rising hat run through the last beat of a bar. */
        void run(int bar, int base) {
            int[] k = {2, 3, 3, 4};
            for (int i = 0; i < 4; i++) {
                int s = bar * 16 + 12 + i;
                v[OPEN][s] = 0;
                hit(HAT, s, hum(base - 18 + i * 8), k[i]);
            }
        }

        void open(int s, int base) {
            v[HAT][s] = 0;
            hit(OPEN, s, hum(base), 1);
        }

        // ------------------------------------------------ drums per style

        void trap() {
            String[] kicks = {"x.....x...x.....", "x......x..x.....", "x..x......x..x..", "x.....x.......x.", "x......x.....x..", "x..x.....x......"};
            String ka = pick(kicks), kb = pick(kicks);
            String hats = pick(new String[]{"x.x.x.x.x.x.x.x.", "xxxxxxxxxxxxxxxx", "x.xxx.x.x.xxx.x.", "x.x.x.xxx.x.x.xx"});
            String perc = pick(new String[]{"...........x....", "...x.......x....", "......x.......x."});
            boolean clap = r.nextFloat() < .8f, usePerc = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 || (b == 1 && r.nextBoolean()) ? kb : ka, 112, 0);
                row(SNARE, b, "........X.......", 106, 0);
                if (clap) row(CLAP, b, "........x.......", 100, 0);
                row(HAT, b, hats, 90, 10);
                rolls(b, b % 2 == 1 ? 2 : 1, 90, false);
                if (b % 2 == 1) ghosts(SNARE, b, new int[]{11, 13, 15}, 1, 46);
                if (usePerc && b % 2 == 1) row(PERC, b, perc, 74, 0);
            }
            if (r.nextFloat() < .4f) open(30, 80);
            if (r.nextFloat() < .45f) run(3, 92);
            if (r.nextBoolean()) hit(FX, 0, hum(96), 1);
        }

        void drill() {
            String[] kicks = {"x.........x.....", "x......x........", "x.....x....x....", "x..x......x.....", "x.....x..x......"};
            String ka = pick(kicks), kb = pick(kicks);
            String late = pick(new String[]{"........X.....x.", "........X..x....", "........X....x.."});
            String hats = pick(new String[]{"x..x..x.x..x..x.", "x..x..x...x..x..", "x.x..x.x.x..x.x.", "x..x.x..x..x.x.."});
            String perc = pick(new String[]{"......x.......x.", "...x.......x....", "..........x....."});
            boolean clap = r.nextFloat() < .7f, usePerc = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 110, 0);
                row(SNARE, b, b % 2 == 0 ? "........X......." : late, 104, 0);
                if (clap) row(CLAP, b, "........x.......", 96, 0);
                row(HAT, b, hats, 88, 8);
                rolls(b, 1 + b % 2, 88, true);
                if (r.nextBoolean()) ghosts(SNARE, b, new int[]{3, 5, 13}, 1, 40);
                if (usePerc && b > 0) row(PERC, b, perc, 70, 0);
            }
            if (r.nextFloat() < .3f) open(58, 78);
            if (r.nextFloat() < .4f) hit(FX, 0, hum(94), 1);
        }

        void boomBap() {
            String[] kicks = {"x.........x.....", "x......x..x.....", "x.........xx....", "x..x......x.....", "x.x.......x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            boolean tamb = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 || (b == 1 && r.nextBoolean()) ? kb : ka, 108, 0);
                row(SNARE, b, "....X.......X...", 104, 0);
                ghosts(SNARE, b, new int[]{3, 7, 9, 11, 15}, 1 + r.nextInt(2), 32);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 80, 12);
                if (r.nextFloat() < .4f) hit(HAT, b * 16 + 15, hum(42), 1);
                if (tamb) row(PERC, b, "....x.......x...", 58, 0);
            }
            if (r.nextFloat() < .6f) { open(30, 74); open(62, 74); }
            if (r.nextBoolean() && v[KICK][63] == 0) hit(KICK, 63, hum(56), 1);
        }

        void house() {
            String closed = r.nextBoolean() ? "xx.xxx.xxx.xxx.x" : ".x.x.x.x.x.x.x.x";
            String[] percs = {"...x..x....x..x.", "..x....x..x...x.", "......x..x....x.", "...x...x.x....x."};
            String pa = pick(percs), pb = pick(percs);
            boolean kickFill = r.nextFloat() < .4f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 && kickFill ? "x...x...x...x..o" : "x...x...x...x...", 112, 0);
                row(CLAP, b, "....x.......x...", 100, 0);
                row(OPEN, b, "..x...x...x...x.", 80, 0);
                row(HAT, b, closed, 62, 10);
                row(PERC, b, b == 3 ? pb : pa, 66, 0);
            }
            if (r.nextBoolean()) row(SNARE, 3, "............x.xx", 70, 0);
            if (r.nextBoolean()) hit(FX, 0, hum(90), 1);
        }

        void techno() {
            boolean clap = r.nextFloat() < .6f, kickFill = r.nextFloat() < .3f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 && kickFill ? "x...x...x...x.x." : "x...x...x...x...", 116, 0);
                if (clap) row(CLAP, b, "....x.......x...", 92, 0);
                else row(SNARE, b, "....x.......x...", 72, 0);
                row(OPEN, b, "..x...x...x...x.", 84, 0);
                row(HAT, b, "xx.xxx.xxx.xxx.x", 64, 12);
            }
            // A 3 (or 5) step loop against the 4/4 grid: hypnotic, shifts every bar.
            int per = r.nextFloat() < .7f ? 3 : 5, off = r.nextInt(per);
            for (int s = 0; s < STEPS; s++) if (s % per == off && r.nextFloat() > .12f) hit(PERC, s, hum(s % 4 == 0 ? 82 : 64), 1);
            if (r.nextFloat() < .6f) hit(FX, 0, hum(92), 1);
            if (r.nextFloat() < .3f) hit(FX, 32, hum(76), 1);
        }

        void phonk() {
            String[] kicks = {"x..x..x...x..x..", "x.....x.x.....x.", "x..x....x.x..x..", "x.x...x...x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            String bell = pick(new String[]{"x..x..x.x..x..x.", "..x..x..x..x.x..", "x..x..x...x.x..."});
            boolean snare = r.nextFloat() < .6f, cowbell = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 114, 0);
                row(CLAP, b, "....X.......X...", 106, 0);
                if (snare) row(SNARE, b, "....x.......x...", 92, 0);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 86, 10);
                if (r.nextBoolean()) rolls(b, 1, 86, false);
                if (cowbell) row(PERC, b, bell, 82, 6);
                else if (b % 2 == 1) row(PERC, b, "......x.......x.", 70, 0);
            }
            if (r.nextBoolean()) { open(30, 80); open(62, 80); }
            if (r.nextBoolean()) hit(FX, 0, hum(96), 1);
        }

        void wave() {
            String kick = pick(new String[]{"x.......x.......", "x...x...x...x...", "x.......x.x....."});
            boolean sixteenths = r.nextBoolean(), clap = r.nextBoolean();
            for (int b = 0; b < 4; b++) {
                row(KICK, b, kick, 110, 0);
                row(SNARE, b, "....X.......X...", 106, 0);
                if (clap) row(CLAP, b, "....x.......x...", 92, 0);
                if (sixteenths) row(HAT, b, "xxxxxxxxxxxxxxxx", 70, 14);
                else row(HAT, b, "x.x.x.x.x.x.x.x.", 72, 8);
            }
            if (r.nextBoolean()) row(PERC, 3, "............Xxxx", 92, 0);
            else if (r.nextFloat() < .4f) open(62, 76);
            if (r.nextFloat() < .4f) hit(FX, 0, hum(90), 1);
        }

        void ambient() {
            hit(KICK, 0, hum(96), 1);
            if (r.nextBoolean()) hit(KICK, 32, hum(84), 1);
            if (r.nextFloat() < .3f) hit(KICK, 44, hum(58), 1);
            if (r.nextFloat() < .4f) { hit(SNARE, 24, hum(60), 1); hit(SNARE, 56, hum(64), 1); }
            if (r.nextBoolean()) {
                int k = 3 + r.nextInt(3);
                for (int i = 0; i < k; i++) { int s = 16 + r.nextInt(32); if (v[HAT][s] == 0) hit(HAT, s, 38 + r.nextInt(18), 1); }
            }
            int k = 4 + r.nextInt(4);
            for (int i = 0; i < k; i++) { int s = r.nextInt(STEPS) | 1; if (v[PERC][s] == 0) hit(PERC, s, 50 + r.nextInt(30), 1); }
            hit(FX, 0, hum(90), 1);
            if (r.nextFloat() < .4f) hit(FX, 32, hum(72), 1);
        }

        void lofi() {
            String[] kicks = {"x......x..x.....", "x.........x.....", "x..x......x.....", "x.....x...x..x.."};
            String ka = pick(kicks), kb = pick(kicks);
            boolean shaker = r.nextFloat() < .4f;
            for (int b = 0; b < 4; b++) {
                row(KICK, b, b == 3 ? kb : ka, 96, 0);
                row(SNARE, b, "....x.......x...", 88, 0);
                if (r.nextBoolean()) ghosts(SNARE, b, new int[]{7, 9, 15}, 1, 28);
                row(HAT, b, "x.x.x.x.x.x.x.x.", 64, 10);
                if (r.nextFloat() < .25f) v[HAT][b * 16 + 2 + 4 * r.nextInt(4)] = 0; // a lazy, missing hat
                if (r.nextFloat() < .4f) hit(HAT, b * 16 + 15, hum(34), 1);
                if (shaker) row(PERC, b, "..x...x...x...x.", 42, 0);
            }
            if (r.nextFloat() < .3f) open(62, 66);
            if (r.nextBoolean()) hit(FX, 0, hum(70), 1);
        }

        void cine() {
            row(KICK, 0, "X.......x.......", 112, 0);
            row(KICK, 1, "x.....x.x.......", 108, 0);
            row(KICK, 2, "X.......x.......", 112, 0);
            row(KICK, 3, "x.......x...x.x.", 110, 0);
            String taiko = pick(new String[]{"x..x..x.x..x..x.", "x...x..xx...x...", "x.x...x.x.x...x."});
            row(PERC, 0, "x.......x.......", 84, 0);
            for (int b = 1; b < 4; b++) row(PERC, b, taiko, 90, 8);
            row(PERC, 3, "............xxxx", 88, 0);
            if (r.nextFloat() < .7f) for (int b = 1; b < 3; b++) row(SNARE, b, "........X.......", 100, 0);
            int[] k = {1, 1, 2, 2, 3, 3, 4, 4};
            for (int i = 0; i < 8; i++) hit(SNARE, 56 + i, hum(50 + i * 8), k[i]);
            hit(FX, 0, hum(112), 1);
            if (r.nextBoolean()) hit(FX, 32, hum(80), 1);
        }

        // ------------------------------------------------ bass

        static int next(int[] line, int s) {
            int x = s + 1;
            while (x < STEPS && line[x] < 0) x++;
            return x;
        }

        void flush(int t, int[] line, int maxLen, int gap, int base) {
            for (int s = 0; s < STEPS; s++) {
                if (line[s] < 0) continue;
                int ln = clamp(next(line, s) - s - gap, 1, maxLen);
                put(t, s, line[s], ln, hum(base + (s % 16 == 0 ? 8 : 0)));
            }
        }

        int[] emptyLine() { int[] a = new int[STEPS]; Arrays.fill(a, -1); return a; }

        /** An 808 that lands on every kick and rings until the next, with octave pops and slides. */
        void bassKick(float glide, int maxLen) {
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (v[KICK][s] > 0) line[s] = root[s / 16];
            for (int b = 0; b < 4; b++) line[b * 16] = root[b];
            for (int s = 1; s < STEPS; s++)
                if (line[s] >= 0 && s % 16 != 0 && r.nextFloat() < .18f) line[s] = up(s / 16, r.nextBoolean() ? 7 : 4);
            for (int s = 0; s < STEPS; s++) {
                if (line[s] < 0) continue;
                int nx = next(line, s);
                if (nx - s >= 6 && r.nextFloat() < glide) {
                    int g = nx - 2, b = g / 16;
                    int[] moves = mode == 1 && deg[b] == 0 ? new int[]{1, 7, -1} : new int[]{7, 4, -1, 2};
                    line[g] = up(b, moves[r.nextInt(moves.length)]);
                    s = g;
                }
            }
            if (r.nextFloat() < .4f) { line[62] = up(3, 7); line[63] = up(3, 4); }
            flush(BASS, line, maxLen, 0, 108);
        }

        /** Boom bap and lo-fi: on the kicks, with fifths, octaves and a step into each new chord. */
        void bassFollow() {
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (v[KICK][s] > 0) line[s] = root[s / 16];
            for (int b = 0; b < 4; b++) {
                line[b * 16] = root[b];
                if (r.nextFloat() < .4f) {
                    int s = b * 16 + (r.nextBoolean() ? 7 : 14);
                    if (line[s] < 0) line[s] = up(b, r.nextBoolean() ? 4 : 7);
                }
                if (b < 3 && line[b * 16 + 15] < 0 && r.nextFloat() < .4f)
                    line[b * 16 + 15] = root[b + 1] + semis(deg[b + 1] + (r.nextBoolean() ? -1 : 1)) - semis(deg[b + 1]);
            }
            flush(BASS, line, 6, 1, 100);
        }

        /** House: the bass answers the kick on the offbeats. */
        void bassOff() {
            String tp = pick(new String[]{"..x...x...x...x.", "..x..x.x..x...x.", "..x...xx..x...x.", ".xx...x..xx...x."});
            int[] line = emptyLine();
            for (int b = 0; b < 4; b++) {
                int k = 0;
                for (int i = 0; i < 16; i++) {
                    if (tp.charAt(i) != 'x') continue;
                    float x = r.nextFloat();
                    line[b * 16 + i] = k % 4 == 3 && x < .5f ? up(b, 7) : x > .88f ? up(b, 4) : root[b];
                    k++;
                }
            }
            flush(BASS, line, 2, 0, 100);
        }

        /** Techno: rolling 16ths between the kicks. */
        void bassRoll() {
            String beat = pick(new String[]{".xxx", "..xx", ".x.x", "..x.", ".xx."});
            int[] line = emptyLine();
            for (int s = 0; s < STEPS; s++) if (beat.charAt(s % 4) == 'x') line[s] = r.nextFloat() < .12f ? up(s / 16, 7) : root[s / 16];
            flush(BASS, line, 1, 0, 96);
        }

        /** Synthwave: driving octaves or a pulsing 16th root. */
        void bassOct() {
            boolean pulse = r.nextFloat() < .4f;
            for (int s = 0; s < STEPS; s += pulse ? 1 : 2) {
                int b = s / 16;
                int midi = pulse ? root[b] : (s / 2) % 2 == 1 ? root[b] + 12 : root[b];
                put(BASS, s, midi, 1, hum(s % 4 == 0 ? 104 : 88));
            }
        }

        void bassDrone(boolean merge) {
            int[] bl = blocks(merge);
            for (int i = 0; i + 1 < bl.length; i++) put(BASS, bl[i] * 16, root[bl[i]], (bl[i + 1] - bl[i]) * 16, hum(96));
            if (!merge) for (int b = 0; b < 4; b++) if (r.nextFloat() < .35f) put(BASS, b * 16 + 8, root[b], 8, hum(84));
            if (!merge) for (int b = 0; b < 4; b++) if (v[BASS][b * 16 + 8] > 0) l[BASS][b * 16] = 8;
        }

        // ------------------------------------------------ chords and pad

        /** Rolled chords, low to high, ringing to the end of the chord. */
        void roll(int spacing, boolean merge, int base) {
            int[] bl = blocks(merge);
            for (int i = 0; i + 1 < bl.length; i++) {
                int s0 = bl[i] * 16, end = bl[i + 1] * 16;
                int[] vc = voi[bl[i]];
                for (int k = 0; k < vc.length; k++) {
                    int s = s0 + k * spacing;
                    if (s >= end) break;
                    put(CHORDS, s, vc[k], end - s, hum(base - k * 4));
                }
            }
        }

        void arp(int rate, int[] shape, int base) {
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int[] seq = Arrays.copyOf(vc, vc.length + 1);
                seq[vc.length] = vc[0] + 12;
                int i = 0;
                for (int s = 0; s < 16; s += rate) {
                    int idx = Math.min(shape[i % shape.length], seq.length - 1);
                    put(CHORDS, b * 16 + s, seq[idx], rate, hum(base + (s % 4 == 0 ? 8 : 0)));
                    i++;
                }
            }
        }

        void stab(String[] templates, int base, int length) {
            String tp = pick(templates);
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int top = vc.length - 1;
                int[] order = {top, Math.min(1, top), top, 0};
                int k = 0;
                for (int i = 0; i < 16; i++) {
                    if (tp.charAt(i) != 'x') continue;
                    put(CHORDS, b * 16 + i, vc[order[k % 4]], length, hum(base));
                    k++;
                }
            }
        }

        /** Cinematic strings: low, high, middle, high in 8ths. */
        void ostinato(int base) {
            for (int b = 0; b < 4; b++) {
                int[] vc = voi[b];
                int top = vc.length - 1;
                int[] order = {0, top, Math.min(1, top), top};
                for (int i = 0; i < 8; i++) put(CHORDS, b * 16 + i * 2, vc[order[i % 4]], 2, hum(base + (i % 2 == 0 ? 8 : 0)));
            }
        }

        /** One held inner voice per chord, moving as little as it can. */
        void pad() {
            if (!PAD_ON[st]) return;
            int lo = st == AMBIENT ? 50 : 55, hi = lo + 17, center = lo + 8, prev = -1;
            int[] bl = blocks(true);
            for (int i = 0; i + 1 < bl.length; i++) {
                int b = bl[i], best = -1;
                double bestCost = Double.MAX_VALUE;
                for (int k = 0; k < pcs[b].length; k++)
                    for (int m = lo; m <= hi; m++) {
                        if (Math.floorMod(m, 12) != pcs[b][k]) continue;
                        double cost = (prev < 0 ? Math.abs(m - center) : Math.abs(m - prev)) + (k == 0 ? 2 : 0);
                        if (cost < bestCost) { bestCost = cost; best = m; }
                    }
                if (best < 0) continue;
                put(PAD, b * 16, best, (bl[i + 1] - b) * 16, hum(88));
                prev = best;
            }
        }

        // ------------------------------------------------ lead

        boolean isTone(int d, int bar) {
            int m = Math.floorMod(d, 7);
            for (int t : tdeg[bar]) if (Math.floorMod(t, 7) == m) return true;
            return false;
        }

        /** Nearest chord tone, preferring to fall: tension resolves down. */
        int snap(int d, int bar) {
            for (int dist = 0; dist < 4; dist++) {
                if (isTone(d - dist, bar)) return d - dist;
                if (isTone(d + dist, bar)) return d + dist;
            }
            return d;
        }

        static int norm(int x) { x = Math.floorMod(x, 7); return x > 3 ? x - 7 : x; }

        int[] vary(int[] od, int cnt) {
            int[] c = od.clone();
            c[cnt - 1] += (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(2));
            if (cnt > 2 && r.nextFloat() < .4f) c[cnt - 2] += r.nextBoolean() ? 1 : -1;
            return c;
        }

        void place(int bar, int[] os, int[] ol, int[] od, int cnt, int shift, int from) {
            for (int i = from; i < cnt; i++) {
                int d = clamp(od[i] + shift, -3, 10);
                if (os[i] % 4 == 0 || ol[i] >= 3 || i == cnt - 1) d = snap(d, bar);
                put(LEAD, bar * 16 + os[i], lp(d), ol[i], hum(LEAD_VEL[st] + (os[i] % 4 == 0 ? 6 : 0) + (i == from ? 4 : 0)));
            }
        }

        /** Bar 4: the first half of the motif, then it comes home to the key's root (or the nearest chord tone). */
        void cadence(int[] os, int[] ol, int[] od, int cnt) {
            int last = -1, lastD = od[0];
            for (int i = 0; i < cnt && os[i] < 8; i++) last = os[i];
            int e = last <= 5 ? 8 : 10;
            boolean approach = last >= 0 && e - last >= 4 && r.nextBoolean();
            int limit = approach ? e - 2 : e;
            for (int i = 0; i < cnt && os[i] < 8; i++) {
                int d = clamp(od[i], -3, 10);
                if (os[i] % 4 == 0 || ol[i] >= 3) d = snap(d, 3);
                put(LEAD, 48 + os[i], lp(d), Math.min(ol[i], limit - os[i]), hum(LEAD_VEL[st] + (os[i] % 4 == 0 ? 6 : 0)));
                lastD = d;
            }
            int home = snap(Math.abs(lastD) <= Math.abs(lastD - 7) ? 0 : 7, 3);
            if (approach) put(LEAD, 48 + e - 2, lp(home + 1), 2, hum(LEAD_VEL[st] - 8));
            put(LEAD, 48 + e, lp(home), 16 - e - (r.nextBoolean() ? 0 : 2), hum(LEAD_VEL[st] - 2));
        }

        /** A short motif in bar 1, answered and varied over 4 bars. */
        void lead() {
            String[] fam;
            int[] forms;
            switch (st) {
                case TRAP: fam = r.nextFloat() < .7f ? L_SPARSE : L_LONG; forms = new int[]{SEQ, VAR, ECHO}; break;
                case DRILL: fam = L_SPARSE; forms = new int[]{VAR, ECHO}; break;
                case BOOMBAP: fam = L_GROOVE; forms = new int[]{SEQ, ECHO, VAR}; break;
                case HOUSE: fam = L_GROOVE; forms = new int[]{ECHO, SEQ}; break;
                case TECHNO: fam = L_DENSE; forms = new int[]{VAR}; break;
                case PHONK: fam = L_DENSE; forms = new int[]{VAR, SEQ}; break;
                case WAVE: fam = r.nextBoolean() ? L_LONG : L_GROOVE; forms = new int[]{SEQ, VAR}; break;
                case AMBIENT: fam = L_LONG; forms = new int[]{REST}; break;
                case LOFI: fam = L_GROOVE; forms = new int[]{ECHO, SEQ, VAR}; break;
                default: fam = L_LONG; forms = new int[]{SEQ}; break;
            }
            String rh = pick(fam);
            int[] os = new int[16], ol = new int[16];
            int cnt = 0;
            for (int i = 0; i < 16; i++) {
                if (rh.charAt(i) != 'x') continue;
                if (st == TECHNO && cnt > 0 && (cnt >= 6 || r.nextFloat() < .35f)) continue;
                int j = i + 1;
                while (j < 16 && rh.charAt(j) == '-') j++;
                os[cnt] = i;
                ol[cnt] = j - i;
                cnt++;
            }
            if (cnt == 0) return;
            // Contour: mostly steps, a few skips, rising then falling, kept in a singable range.
            int[] od = new int[cnt];
            int[] t0 = tdeg[0];
            int d = Math.floorMod(t0[r.nextInt(Math.min(3, t0.length))], 7);
            if (d < 2 && r.nextBoolean()) d += 7;
            od[0] = d;
            for (int i = 1; i < cnt; i++) {
                float x = r.nextFloat();
                int step = x < .45f ? 1 : x < .7f ? 2 : x < .82f ? 0 : x < .94f ? 3 : 4;
                int dir = i <= cnt / 2 ? (r.nextFloat() < .65f ? 1 : -1) : (r.nextFloat() < .65f ? -1 : 1);
                if (od[i - 1] >= 7) dir = -1;
                if (od[i - 1] <= 0) dir = 1;
                od[i] = clamp(od[i - 1] + dir * step, -2, 9);
            }
            int form = forms[r.nextInt(forms.length)];
            place(0, os, ol, od, cnt, 0, 0);
            switch (form) {
                case SEQ: place(1, os, ol, od, cnt, norm(deg[1] - deg[0]), 0); break;
                case VAR: place(1, os, ol, vary(od, cnt), cnt, 0, 0); break;
                case ECHO: place(1, os, ol, od, cnt, 0, Math.max(0, cnt - 2)); break;
                default: break;
            }
            if (form == REST) { place(2, os, ol, vary(od, cnt), cnt, 0, 0); return; }
            place(2, os, ol, od, cnt, 0, 0);
            if (st == TECHNO || st == PHONK) { place(3, os, ol, vary(od, cnt), cnt, 0, 0); return; }
            cadence(os, ol, od, cnt);
        }

        // ------------------------------------------------ mix

        void mix() {
            float hp = .12f + r.nextFloat() * .14f;
            boolean flip = r.nextBoolean();
            pan[HAT] = flip ? -hp : hp;
            pan[OPEN] = pan[HAT] * 1.2f;
            pan[PERC] = -pan[HAT] * 1.4f;
            pan[LEAD] = flip ? .06f : -.06f;
            pan[CHORDS] = -pan[LEAD] * 1.5f;
            switch (st) {
                case TRAP: gain[KICK] = .85f; gain[BASS] = .88f; gain[HAT] = .45f; gain[LEAD] = .55f; delay[LEAD] = .22f; send[CHORDS] = .3f;
                    low = 1.5f; drive = .12f; break;
                case DRILL: gain[BASS] = .88f; gain[HAT] = .45f; send[CHORDS] = .35f; delay[LEAD] = .18f; low = 1.5f; drive = .12f; break;
                case BOOMBAP: gain[SNARE] = .8f; gain[HAT] = .45f; gain[BASS] = .75f; send[CHORDS] = .2f; send[SNARE] = .1f;
                    low = 1; high = -1; drive = .15f; glue = .35f; break;
                case HOUSE: gain[OPEN] = .4f; gain[BASS] = .72f; gain[PAD] = .35f; delay[CHORDS] = .25f; send[CHORDS] = .25f;
                    glue = .4f; width = 1.1f; break;
                case TECHNO: gain[KICK] = .95f; gain[PERC] = .45f; delay[PERC] = .25f; delay[CHORDS] = .45f; send[CHORDS] = .35f;
                    gain[PAD] = .3f; gain[BASS] = .72f; glue = .45f; drive = .12f; low = 1; break;
                case PHONK: gain[BASS] = .9f; gain[PERC] = .55f; drive = .35f; low = 2; high = .5f; glue = .4f; break;
                case WAVE: send[SNARE] = .45f; send[CLAP] = .45f; delay[LEAD] = .3f; send[LEAD] = .3f; send[CHORDS] = .4f;
                    delay[CHORDS] = .15f; width = 1.25f; high = 1; break;
                case AMBIENT: gain[KICK] = .75f; send[KICK] = .25f; send[PERC] = .6f; send[SNARE] = .6f; send[HAT] = .4f;
                    send[LEAD] = .6f; delay[LEAD] = .35f; send[CHORDS] = .55f; send[PAD] = .7f; gain[PAD] = .55f; send[FX] = .6f;
                    width = 1.35f; glue = .15f; drive = .04f; low = .5f; high = -1; break;
                case LOFI: gain[KICK] = .8f; gain[SNARE] = .65f; gain[HAT] = .38f; gain[BASS] = .7f; send[CHORDS] = .25f;
                    high = -3.5f; low = 1; drive = .22f; glue = .35f; width = .9f; break;
                default: gain[PERC] = .7f; send[PERC] = .35f; send[SNARE] = .4f; send[FX] = .45f; send[CHORDS] = .4f;
                    gain[PAD] = .5f; send[PAD] = .6f; send[LEAD] = .45f; width = 1.3f; drive = .06f; break;
            }
        }
    }
}
