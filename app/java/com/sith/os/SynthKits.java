package com.sith.os;

/**
 * Sixty-two drum kits of eight pads. Every hit is synthesized offline in plain Java at 48 kHz:
 * no sample files, deterministic noise (the same kit and pad always give the same samples),
 * at most 2.5 s a hit. render() allocates and computes, so call it off the audio thread.
 */
final class SynthKits {
    static final String[] KITS = SynthPatch.join(new String[]{"Classic 808", "Modern trap", "Drill", "Phonk", "Boom bap", "House",
            "Techno", "Industrial", "Lo-fi", "Cinematic", "Glitch", "Sith",
            "Colossus", "Thunder god", "Dragon war", "Neon titan", "Void breaker", "Warehouse rage", "Samurai storm", "Star destroyer",
            "Taiko hall", "Village circle", "Cairo night", "Flamenco patio", "Samba street", "Havana", "Tabla room", "Gamelan court",
            "Celtic hearth", "Andes wind", "Dub yard", "Log drum", "Desert caravan", "Temple bells", "Steppe riders", "Carnival steel",
            "Atlanta night", "Ice 808", "Purple haze", "Rage mode", "Memphis smoke", "Plugg cloud", "Glo drill", "Crystal trap", "Vamp", "Cash flow",
            "Glitch byte", "Data rot", "Circuit bend", "Stutter fault",
            "Kyber forge", "Mustafar", "Order 66", "Death march", "Jersey riot", "Amapiano dusk", "Hyperpop razor", "Garage ghost", "Rain on Kamino", "Sandcrawler", "Dark saber", "Detroit shadow"}, SynthArmory.KITS);
    static final String[] PADS = {"Kick", "Snare", "Clap", "Closed hat", "Open hat", "Perc", "808", "FX"};

    private static final int SR = 48000;
    /** -1 dBFS. */
    private static final float CEILING = 0.8913f;
    /** Peak per pad relative to the ceiling, so a pattern sounds balanced with every track gain at 1. */
    private static final float[] LEVEL = {1f, 0.92f, 0.88f, 0.5f, 0.56f, 0.72f, 1f, 0.8f};
    /** The six square oscillators of the classic metal voice, Hz. */
    private static final float[] METAL = {205.3f, 304.4f, 369.6f, 522.7f, 540f, 800f};
    private static final int TBL = 4096;
    private static final float[] SIN = new float[TBL + 1];
    static { for (int i = 0; i <= TBL; i++) SIN[i] = (float) Math.sin(2 * Math.PI * i / TBL); }

    private SynthKits() {}

    /** A mono one-shot at 48 kHz, peak at or under -1 dBFS, starting and ending at silence. */
    static float[] render(int kit, int pad) { return render(kit, pad, false); }
    /** Set while a thread renders without the rooms that the older kits have in their sound. */
    private static final ThreadLocal<Boolean> DRY = new ThreadLocal<>();
    static float[] render(int kit, int pad, boolean dry) { if (!dry) return made(kit, pad); DRY.set(true); try { return made(kit, pad); } finally { DRY.remove(); } }
    private static float[] made(int kit, int pad) {
        kit = Math.max(0, Math.min(KITS.length - 1, kit));
        pad = Math.max(0, Math.min(PADS.length - 1, pad));
        Rng r = new Rng(0x5EED1234 ^ (kit * 0x9E3779B1 + pad * 0x85EBCA6B + 0x1234567));
        float[] x;
        if (kit > 61) return finish(SynthArmory.render(kit - 62, pad), LEVEL[pad]);
        if (kit > 49) return finish(dark(kit - 50, pad, r), LEVEL[pad]);
        if (kit > 35) return finish(fresh(kit - 36, pad, r), LEVEL[pad]);
        if (kit > 19) return finish(world(kit - 20, pad, r), LEVEL[pad]);
        if (kit > 11) return finish(epic(kit - 12, pad, r), LEVEL[pad]);
        switch (pad) {
            case 0: x = kickOf(kit, r); break;
            case 1: x = snareOf(kit, r); break;
            case 2: x = clapOf(kit, r); break;
            case 3: x = hatOf(kit, r, false); break;
            case 4: x = hatOf(kit, r, true); break;
            case 5: x = percOf(kit, r); break;
            case 6: x = bassOf(kit, r); break;
            default: x = fxOf(kit, r); break;
        }
        float lv = LEVEL[pad];
        if (pad == 7 && (kit == 5 || kit == 8)) lv *= 0.75f;      // cymbal FX sit back
        if ((pad == 3 || pad == 4) && kit == 10) lv *= 0.8f;      // crushed digital hats are piercing
        return finish(x, lv);
    }

    // ---------------------------------------------------------------- 36-49: ten trap kits and four glitch kits, dry

    /** [kit] kick: len, f0, f1, sweep, zap, hold, dec, click, clickHz, knock, drive. */
    private static final float[][] TK = {
            {.55f, 240, 50, 20, 800, 12, 180, .6f, 3400, .2f, 2.2f}, {.5f, 300, 56, 14, 1400, 8, 130, .9f, 4500, .3f, 2.4f},
            {.7f, 200, 46, 30, 500, 15, 260, .4f, 2600, .25f, 2f}, {.45f, 340, 60, 10, 2000, 6, 110, 1f, 5200, .35f, 3.2f},
            {.6f, 220, 48, 24, 600, 18, 220, .5f, 3000, .4f, 2.8f}, {.5f, 190, 52, 26, 200, 10, 200, .25f, 2000, .2f, 1.6f},
            {.45f, 310, 55, 14, 1300, 8, 120, .9f, 4300, .3f, 2.4f}, {.5f, 280, 58, 16, 1800, 8, 140, .8f, 6000, .25f, 2f},
            {.8f, 170, 42, 40, 400, 20, 320, .4f, 2400, .3f, 2.6f}, {.55f, 260, 52, 20, 1000, 10, 170, .7f, 3600, .3f, 2.3f},
            {.3f, 420, 62, 8, 2600, 5, 70, 1f, 6500, .2f, 3f}, {.4f, 360, 58, 10, 2200, 6, 90, 1f, 5500, .3f, 4f},
            {.35f, 500, 70, 6, 3000, 4, 80, 1f, 7000, .2f, 3.5f}, {.5f, 280, 54, 14, 1600, 8, 140, .8f, 5000, .3f, 2.6f}};
    /** [kit] snare: len, t1, t2, toneAmt, toneDec, nDec, tailAmt, tailDec, hp, lp, snap, drive. */
    private static final float[][] TS = {
            {.45f, 210, 380, .7f, 35, 85, .2f, 160, 2200, 11500, .8f, 1.7f}, {.4f, 280, 520, .8f, 28, 70, .2f, 130, 3000, 13500, 1f, 2f},
            {.55f, 190, 340, .8f, 45, 110, .3f, 200, 1500, 9000, .6f, 1.6f}, {.35f, 300, 560, .6f, 22, 60, .15f, 100, 3200, 15000, 1f, 3f},
            {.5f, 220, 410, .7f, 50, 120, .3f, 190, 1400, 8000, .6f, 2.6f}, {.4f, 240, 450, .6f, 30, 75, .15f, 120, 2600, 12000, .7f, 1.4f},
            {.4f, 290, 520, .8f, 30, 70, .2f, 140, 3000, 13000, 1f, 2f}, {.35f, 320, 640, .5f, 20, 60, .1f, 90, 3600, 16000, 1f, 1.8f},
            {.6f, 170, 300, .9f, 60, 140, .35f, 240, 1100, 7500, .5f, 2.2f}, {.45f, 230, 420, .7f, 35, 90, .2f, 150, 2400, 12000, .8f, 1.8f},
            {.25f, 400, 800, .5f, 12, 40, .1f, 60, 4000, 16000, 1f, 3f}, {.3f, 260, 600, .7f, 18, 50, .1f, 70, 2500, 15000, 1f, 3.5f},
            {.3f, 500, 900, .6f, 10, 45, .1f, 60, 4200, 16000, 1f, 4f}, {.35f, 280, 520, .7f, 20, 60, .15f, 90, 3000, 14000, 1f, 3f}};
    /** [kit] hats: scale, closed decay, open decay, band, high pass, noise, drive. */
    private static final float[][] TH = {
            {1.4f, 18, 200, 10500, 8000, .3f, 1.4f}, {1.7f, 13, 150, 12000, 9500, .25f, 1.3f}, {1.2f, 24, 260, 9000, 7000, .35f, 1.3f}, {1.6f, 12, 140, 11500, 9000, .4f, 2f},
            {1.1f, 22, 240, 8500, 6500, .3f, 1.8f}, {1.5f, 16, 180, 11000, 8500, .2f, 1.1f}, {1.6f, 14, 160, 11000, 9000, .3f, 1.4f}, {2f, 10, 130, 13500, 11000, .2f, 1.2f},
            {1.2f, 26, 300, 9000, 7000, .3f, 1.5f}, {1.5f, 15, 170, 11000, 8800, .3f, 1.3f}, {2.2f, 8, 90, 14000, 11000, .5f, 2.5f}, {1.8f, 10, 110, 12500, 10000, .6f, 3f},
            {2.4f, 6, 80, 15000, 12000, .4f, 2.8f}, {1.9f, 9, 100, 13000, 10500, .5f, 2.4f}};
    /** [kit] 808: len, hz, glide, punch, dec, drive, h2, h3, lp. */
    private static final float[][] TB = {
            {1.9f, 49, 0, .8f, 1.1f, 2.2f, .2f, .08f, 2800}, {1.6f, 55, 0, 1f, .9f, 2f, .15f, .05f, 3200}, {2.4f, 46.25f, 5, .7f, 1.3f, 1.8f, .25f, .1f, 2400}, {1.4f, 51.9f, 0, 1f, .8f, 3.2f, .3f, .15f, 3500},
            {2.2f, 43.65f, 0, .8f, 1.2f, 3f, .3f, .12f, 2600}, {1.8f, 55, 0, .6f, 1.1f, 1.4f, .1f, .04f, 2200}, {2f, 46.25f, 7, .9f, 1f, 2.2f, .2f, .1f, 3000}, {1.5f, 58.3f, 0, .9f, .9f, 1.6f, .12f, .05f, 3800},
            {2.6f, 41.2f, 3, .8f, 1.4f, 2.4f, .25f, .1f, 2300}, {1.8f, 49, 0, .9f, 1f, 2f, .2f, .08f, 3000}, {1f, 55, 0, 1f, .6f, 3f, .3f, .2f, 4000}, {1.2f, 49, 12, 1f, .7f, 3.5f, .3f, .2f, 3500},
            {.9f, 61.7f, 0, 1f, .5f, 3f, .3f, .2f, 4500}, {1.3f, 51.9f, 0, 1f, .8f, 3f, .25f, .15f, 3600}};

    // ---------------------------------------------------------------- 50-61: the dark side, twelve kits that each have a second voice of their own under the drum

    /** [kit] kick: len, f0, f1, sweep, zap, hold, dec, click, clickHz, knock, drive. */
    private static final float[][] DK = {
            {.6f, 260, 49, 18, 1500, 10, 170, .8f, 5200, .3f, 2.4f}, {.9f, 210, 41, 34, 900, 22, 300, .6f, 2600, .45f, 3.8f}, {.4f, 360, 57, 9, 2400, 6, 95, 1f, 5600, .3f, 3f}, {1.1f, 170, 38, 48, 300, 24, 360, .5f, 1900, .5f, 2.6f},
            {.4f, 330, 60, 12, 1700, 9, 105, .9f, 4600, .35f, 2.8f}, {.7f, 150, 48, 30, 0, 12, 230, .2f, 1700, .15f, 1.4f}, {.35f, 520, 64, 7, 3200, 7, 85, 1f, 7200, .25f, 4.5f}, {.45f, 230, 55, 16, 600, 8, 140, .5f, 3000, .3f, 1.7f},
            {.8f, 190, 45, 30, 200, 14, 260, .3f, 2200, .2f, 1.6f}, {.5f, 240, 53, 15, 700, 10, 130, .7f, 1500, .7f, 3.2f}, {.75f, 280, 44, 26, 1900, 16, 230, .8f, 4000, .35f, 3.4f}, {.6f, 250, 50, 24, 600, 10, 230, .5f, 2800, .2f, 2f}};
    /** [kit] snare: len, t1, t2, toneAmt, toneDec, nDec, tailAmt, tailDec, hp, lp, snap, drive. */
    private static final float[][] DS = {
            {.5f, 260, 610, .7f, 30, 80, .25f, 160, 2600, 14000, .9f, 1.9f}, {.6f, 180, 310, .9f, 55, 130, .35f, 230, 1200, 8200, .7f, 3f}, {.3f, 310, 590, .6f, 18, 55, .12f, 80, 3300, 15000, 1f, 2.8f}, {.8f, 160, 285, 1f, 70, 150, .45f, 320, 900, 7600, .7f, 2.2f},
            {.35f, 250, 470, .7f, 24, 65, .2f, 110, 2400, 13000, 1f, 2.2f}, {.3f, 340, 700, .4f, 16, 45, .15f, 90, 3600, 12500, .5f, 1.2f}, {.35f, 420, 860, .6f, 14, 70, .2f, 120, 3800, 16000, 1f, 4f}, {.4f, 230, 430, .5f, 28, 60, .25f, 130, 2100, 10500, .7f, 1.4f},
            {.7f, 210, 390, .5f, 40, 100, .5f, 300, 1800, 9000, .4f, 1.4f}, {.35f, 280, 450, .9f, 30, 60, .15f, 100, 1600, 8800, .8f, 3.4f}, {.5f, 220, 440, .8f, 35, 95, .25f, 170, 2300, 13000, .9f, 2.8f}, {.4f, 200, 370, .6f, 30, 85, .2f, 140, 2000, 11500, .7f, 1.6f}};
    /** [kit] hats: scale, closed decay, open decay, band, high pass, noise, drive. */
    private static final float[][] DH = {
            {1.9f, 14, 190, 12500, 9500, .15f, 1.4f}, {1.15f, 20, 260, 8800, 6500, .45f, 2.4f}, {1.7f, 10, 130, 12000, 9500, .35f, 2f}, {.95f, 30, 420, 7600, 5500, .35f, 1.6f}, {1.6f, 12, 140, 11500, 9000, .3f, 1.6f}, {1.45f, 16, 170, 11000, 8800, .55f, 1f},
            {2.3f, 8, 110, 14500, 11500, .4f, 3f}, {1.3f, 15, 200, 9800, 7600, .4f, 1.2f}, {1.8f, 18, 300, 12500, 10000, .6f, 1f}, {1f, 13, 120, 7800, 5200, .3f, 2.8f}, {1.75f, 12, 210, 12000, 8800, .25f, 2.2f}, {1.25f, 17, 230, 9600, 7400, .2f, 1.4f}};
    /** [kit] 808: len, hz, glide, punch, dec, drive, h2, h3, lp. */
    private static final float[][] DB = {
            {1.8f, 49, 0, .9f, 1f, 2.2f, .25f, .12f, 3400}, {2.3f, 41.2f, 0, .8f, 1.3f, 3.6f, .35f, .18f, 2600}, {1.4f, 51.9f, 7, 1f, .8f, 3f, .3f, .15f, 3600}, {2.5f, 38.9f, 0, .7f, 1.5f, 2.4f, .25f, .1f, 2000}, {1.3f, 55, 12, .9f, .7f, 2.4f, .25f, .1f, 3200}, {1.5f, 55, 5, .9f, .55f, 3f, .35f, .12f, 1700},
            {1.1f, 58.3f, 12, 1f, .6f, 4.5f, .4f, .25f, 5200}, {1.5f, 49, 0, .5f, .9f, 1.5f, .12f, .05f, 1500}, {2.4f, 43.7f, 0, .5f, 1.4f, 1.5f, .12f, .05f, 1800}, {1.3f, 46.3f, -5, 1f, .7f, 4f, .4f, .25f, 2800}, {2f, 46.3f, 7, .9f, 1.1f, 3.4f, .3f, .2f, 3800}, {1.7f, 49, 0, .7f, 1f, 1.9f, .2f, .08f, 2400}};
    /** [kit] the room around it, its size, and where its second voice sits in Hz. */
    private static final float[][] DR = {{.1f, .5f, 1760}, {.16f, .7f, 92}, {.04f, .3f, 2300}, {.3f, .95f, 73}, {.05f, .3f, 1250}, {.08f, .5f, 640}, {0, .2f, 3100}, {.14f, .5f, 880}, {.34f, .9f, 1320}, {.07f, .35f, 310}, {.12f, .6f, 110}, {.1f, .5f, 440}};
    private static float[] dark(int k, int pad, Rng r) {
        float[] a, x, w = DR[k]; float hz = w[2];
        switch (pad) {
            case 0:
                a = DK[k]; x = kick(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10]);
                if (k == 1 || k == 3) add(x, impact(r, a[0], 110, a[2], 60, a[6], 120, 3600, 140, 2.4f), .35f); if (k == 0) add(x, metal(r, .4f, 880, BELLS[0], new float[]{1f, .6f, .4f, .2f}, new float[]{40, 30, 20, 14}, .1f, 1.2f), .1f); if (k == 9) crush(x, 8, 3); if (k == 10) add(x, zap(r, a[0], 900, 60, 45, 1.01f, 2f, 130, 2f), .3f); break;
            case 1:
                a = DS[k]; x = snare(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11]);
                if (k % 3 == 0) add(x, metal(r, a[0], a[2] * 1.5f, BELLS[3], new float[]{.8f, .6f, .4f, .3f}, new float[]{90, 70, 50, 30}, .2f, 1.5f), .22f); else if (k % 3 == 1) add(x, clap(r, a[0], 4, 8, .3f, 3, 80, 1500, 1f, .4f, a[11]), .35f); else add(x, rim(r, .2f, a[1] * 2.2f, a[2] * 3.1f, 10, .4f, 1.5f), .35f); if (k == 9) crush(x, 7, 4); break;
            case 2:
                x = clap(r, .55f + w[0], 3 + k % 4, 6 + k % 5 * 2, .3f, 3, 75 + 260 * w[0], 1000 + 150 * (k % 6), 1.1f, .45f, 1.2f + DK[k][10] * .25f); if (k == 4 || k == 7) add(x, block(r, .25f, 1500, 25, 1.4f), .35f); if (k == 9) crush(x, 7, 3); break;
            case 3: case 4: { a = DH[k]; boolean open = pad == 4; x = hat(r, open ? 1.1f : .2f, a[0], open ? a[2] : a[1], open ? .3f : .5f, a[3], a[4], a[5], a[6]); if (k == 5 || k == 8) { float[] y = shaker(r, open ? .7f : .16f, open ? 12 : 4, open ? 130 : 30, 7200, 14000); add(x, y, .6f); } if (k == 9) crush(x, 8, 3); break; }
            case 5:
                switch (k) {
                    case 0: x = metal(r, 1.4f, hz, BELLS[0], new float[]{1f, .7f, .5f, .3f}, new float[]{340, 240, 150, 90}, .3f, 1.6f); break; // anvil
                    case 1: case 3: x = kick(r, 1.2f, hz * 2.6f, hz, 30, 0, 4, 240, .6f, 1500, .5f, 2f); break; // war drum
                    case 4: x = block(r, .25f, hz, 34, 1.8f); add(x, cowbell(r, .25f, 800, 1180, 45, 1400, 1.5f), .4f); break;
                    case 5: x = bass(r, .6f, hz / 4, 12, 0, 22, .6f, .16f, 2.6f, .3f, .1f, 1900, .25f); break; // log drum
                    case 6: case 2: x = zap(r, .3f, hz * 2, 260, 22, 2.01f, 3f, 60, 2.4f); break; // blaster
                    case 8: x = metal(r, 1.2f, hz, BELLS[2], new float[]{1f, .4f, .2f, .1f}, new float[]{260, 120, 60, 30}, 0f, 1f); break; // a drop of rain
                    case 10: x = zap(r, .7f, 620, hz, 90, 1.01f, 4f, 220, 2.4f); break; // a blade passing
                    default: x = rim(r, .2f, hz, hz * 2.7f, 16, .4f, 1.8f); add(x, cowbell(r, .4f, hz * 1.2f, hz * 1.78f, 80, 1500, 1.3f), .4f);
                } break;
            case 6:
                a = DB[k]; x = bass(r, a[0], a[1], a[2], a[2] != 0 ? 40 : 0, a[2] != 0 ? 55 : 0, a[3], a[4], a[5], a[6], a[7], a[8], .25f); break;
            default:
                switch (k % 6) {
                    case 0: x = k == 0 ? saber(r) : sweep(r, 1.8f, 300, 10000, .9f, 900, 260, .25f, true, 1.4f); break;
                    case 1: x = impact(r, 2.2f, 90, 30, 90, 800, 420, 7000, 160, 2.6f); break;
                    case 2: x = k == 2 ? zap(r, .8f, 5200, 140, 60, 1.5f, 3f, 200, 2.6f) : sweep(r, 2.2f, 900, 7000, .6f, 1400, 300, .1f, true, 1f); break;
                    case 3: x = metal(r, 2.4f, 61, new float[]{1f, 1.5f, 2.02f, 2.8f, 3.7f}, new float[]{1f, .7f, .6f, .5f, .4f}, new float[]{1200, 900, 700, 450, 300}, .2f, 2.2f); add(x, impact(r, 2.4f, 70, 33, 100, 900, 300, 5000, 150, 2f), .6f); break;
                    case 4: x = k == 4 ? scratch(r) : saber(r); break;
                    default: x = stutter(r);
                }
        }
        if (w[0] > 0 && pad != 6) room(x, 1f, pad == 0 ? w[0] * .3f : w[0], w[1], .4f, pad == 0 ? 90 : 260); return x;
    }

    private static float[] fresh(int k, int pad, Rng r) {
        k = Math.max(0, Math.min(TK.length - 1, k)); boolean glitch = k >= 10; float[] x, a;
        switch (pad) {
            case 0: a = TK[k]; x = kick(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10]); break;
            case 1: a = TS[k]; x = snare(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11]); break;
            case 2: a = TS[k]; x = clap(r, .45f + (k % 3) * .08f, 3 + k % 3, 7 + k % 4, .15f, 2.5f, 70 + 10 * (k % 4), 1100 + 120 * (k % 5), 1f, .4f + .1f * (k % 3), a[11]); break;
            case 3: case 4: { a = TH[k]; boolean open = pad == 4; x = hat(r, open ? .8f : .18f, a[0], open ? a[2] : a[1], open ? .3f : .5f, a[3], a[4], a[5], a[6]); break; }
            case 5: x = k % 3 == 0 ? rim(r, .15f, 420 + 20 * k, 1600 + 40 * k, 9, .4f, 1.6f) : k % 3 == 1 ? cowbell(r, .5f, 520 + 8 * k, 790 + 10 * k, 120, 1100, 1.4f) : block(r, .22f, 1100 + 60 * k, 40, 1.5f); break;
            case 6: a = TB[k]; x = bass(r, a[0], a[1], a[2], a[2] > 0 ? 60 : 0, a[2] > 0 ? 60 : 0, a[3], a[4], a[5], a[6], a[7], a[8], .25f); break;
            default: x = glitch ? (k % 2 == 0 ? stutter(r) : scratch(r)) : k % 3 == 0 ? zap(r, .5f, 2600, 110, 40, 1.5f, 1.5f, 120, 1.5f) : k % 3 == 1 ? impact(r, 1.2f, 90, 40, 80, 500, 300, 6000, 300, 1.6f) : sweep(r, 1.4f, 400, 9000, .5f, .1f, 1.3f, .3f, true, 1.2f); break;
        }
        if (glitch) { int[] bits = {6, 5, 4, 7}, hold = {3, 6, 2, 4}; int g = k - 10; if (pad != 6) crush(x, bits[g] + (pad == 3 || pad == 4 ? 1 : 0), hold[g]); else crush(x, 9, 2); if (g == 3 && pad < 3) { float[] y = x.clone(); int gap = SR / 32; for (int i = 0; i < x.length; i++) if (i / gap % 2 == 1 && i < SR / 4) x[i] = 0; else if (i >= SR / 4 && i - SR / 8 < y.length) x[i] = y[Math.max(0, i - SR / 8)] * .7f; } }
        return x;
    }

    // ---------------------------------------------------------------- kits

    private static float[] kickOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: // long boomy 808 kick, soft beater
                return kick(r, 1.3f, 130, 47, 45, 0, 10, 450, 0.15f, 2500, 0f, 1.4f);
            case 1: // punchy, clicky, saturated
                return kick(r, 0.55f, 260, 52, 22, 900, 15, 170, 0.7f, 3500, 0.25f, 2.6f);
            case 2: // short, tight, hard click
                return kick(r, 0.45f, 300, 55, 15, 1200, 8, 120, 0.9f, 4200, 0.3f, 2.4f);
            case 3: // blown-out
                x = kick(r, 0.6f, 240, 50, 20, 600, 20, 200, 0.6f, 3000, 0.3f, 5f);
                crush(x, 9, 2); return x;
            case 4: // round, knocking, dusty
                x = kick(r, 0.5f, 180, 58, 18, 300, 12, 140, 0.4f, 1800, 0.55f, 2.2f);
                lowpass(x, 4500); room(x, 1f, 0.12f, 0.3f, 0.6f, 250); return x;
            case 5: // 909 style
                return kick(r, 0.55f, 250, 52, 25, 700, 10, 220, 0.55f, 2800, 0.2f, 1.8f);
            case 6: { // hard kick with a rumble tail made from its own reverb
                x = kick(r, 1.0f, 220, 47, 30, 500, 20, 240, 0.5f, 3000, 0.3f, 3.2f);
                float[] ru = x.clone();
                room(ru, 0f, 1f, 0.85f, 0.3f, 30);
                lowpass(ru, 180); lowpass(ru, 180);
                norm(ru);
                for (int i = 0; i < ru.length; i++) ru[i] = sat(ru[i] * 2.5f);
                add(x, ru, 0.45f);
                return x;
            }
            case 7: // distorted, metallic click
                x = kick(r, 0.6f, 320, 50, 18, 1500, 10, 180, 1f, 5000, 0.4f, 5.5f);
                crush(x, 7, 1); return x;
            case 8: // soft and warm
                x = kick(r, 0.5f, 160, 55, 22, 0, 10, 160, 0.2f, 1500, 0.4f, 1.5f);
                lowpass(x, 2500); crush(x, 10, 2); return x;
            case 9: // huge boom in a hall
                x = kick(r, 2.0f, 110, 38, 60, 200, 30, 600, 0.5f, 1800, 0.5f, 2f);
                room(x, 1f, 0.35f, 0.9f, 0.4f, 120); return x;
            case 10: // tiny, clicky, crushed
                x = kick(r, 0.3f, 400, 60, 8, 2500, 5, 70, 1f, 6000, 0.2f, 3f);
                crush(x, 6, 4); return x;
            default: // Sith: deep, dark, driven
                x = kick(r, 0.9f, 200, 42, 35, 600, 25, 320, 0.6f, 2600, 0.35f, 3.5f);
                lowpass(x, 6000); room(x, 1f, 0.15f, 0.7f, 0.5f, 200); return x;
        }
    }

    private static float[] snareOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: return snare(r, 0.45f, 185, 330, 0.9f, 45, 70, 0.15f, 140, 1800, 9000, 0.3f, 1.3f);
            case 1:
                x = snare(r, 0.6f, 200, 380, 0.7f, 35, 90, 0.25f, 180, 2500, 12000, 0.8f, 1.8f);
                room(x, 1f, 0.12f, 0.4f, 0.4f, 300); return x;
            case 2:
                x = snare(r, 0.5f, 290, 520, 0.8f, 30, 70, 0.2f, 140, 3000, 13000, 1f, 2f);
                room(x, 1f, 0.1f, 0.4f, 0.4f, 300); return x;
            case 3:
                x = snare(r, 0.55f, 210, 400, 0.8f, 50, 110, 0.3f, 200, 1500, 9000, 0.6f, 4f);
                crush(x, 8, 2); return x;
            case 4:
                x = snare(r, 0.7f, 180, 300, 0.9f, 70, 130, 0.35f, 250, 1200, 7000, 0.5f, 2.2f);
                room(x, 1f, 0.25f, 0.45f, 0.6f, 250); lowpass(x, 9000); return x;
            case 5:
                x = snare(r, 0.6f, 220, 350, 0.6f, 40, 150, 0.2f, 220, 1000, 14000, 0.6f, 1.4f);
                room(x, 1f, 0.1f, 0.4f, 0.4f, 300); return x;
            case 6:
                x = snare(r, 0.9f, 200, 330, 0.6f, 30, 80, 0.2f, 160, 2000, 11000, 0.7f, 2f);
                room(x, 1f, 0.35f, 0.8f, 0.4f, 300); return x;
            case 7:
                x = snare(r, 0.6f, 240, 410, 0.6f, 40, 90, 0.3f, 200, 1500, 10000, 1f, 4f);
                add(x, metal(r, 0.6f, 610, new float[]{1f, 1.47f, 2.09f, 2.56f, 3.73f},
                        new float[]{1f, 0.8f, 0.6f, 0.5f, 0.3f}, new float[]{140, 110, 90, 70, 50}, 0f, 2f), 0.5f);
                crush(x, 7, 1); return x;
            case 8:
                x = snare(r, 0.6f, 190, 320, 0.8f, 50, 120, 0.3f, 200, 1200, 5000, 0.4f, 1.3f);
                lowpass(x, 4500); crush(x, 10, 2); room(x, 1f, 0.15f, 0.4f, 0.6f, 300); return x;
            case 9:
                x = snare(r, 1.4f, 170, 290, 0.9f, 80, 200, 0.4f, 400, 1000, 10000, 0.6f, 1.8f);
                room(x, 1f, 0.45f, 0.9f, 0.4f, 200); return x;
            case 10:
                x = snare(r, 0.35f, 260, 600, 0.7f, 20, 60, 0.15f, 100, 2500, 15000, 1f, 3f);
                crush(x, 5, 6); return x;
            default:
                x = snare(r, 1.1f, 150, 240, 1f, 70, 160, 0.3f, 300, 900, 7000, 0.6f, 2.5f);
                room(x, 1f, 0.35f, 0.8f, 0.5f, 200); return x;
        }
    }

    private static float[] clapOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: return clap(r, 0.5f, 4, 10, 0.15f, 3, 70, 1100, 1.2f, 0.2f, 1.2f);
            case 1:
                x = clap(r, 0.7f, 4, 9, 0.2f, 2.5f, 110, 1300, 0.9f, 0.5f, 1.8f);
                room(x, 1f, 0.15f, 0.4f, 0.4f, 300); return x;
            case 2:
                x = clap(r, 0.55f, 3, 7, 0.15f, 2.5f, 80, 1600, 1f, 0.6f, 2f);
                room(x, 1f, 0.1f, 0.4f, 0.4f, 300); return x;
            case 3:
                x = clap(r, 0.6f, 4, 11, 0.2f, 3, 120, 1000, 1f, 0.3f, 4f);
                crush(x, 8, 2); return x;
            case 4:
                x = clap(r, 0.7f, 3, 12, 0.2f, 3, 90, 1000, 1f, 0.2f, 1.6f);
                lowpass(x, 8000); room(x, 1f, 0.3f, 0.45f, 0.6f, 250); return x;
            case 5:
                x = clap(r, 0.8f, 4, 8, 0.1f, 2.5f, 160, 1200, 1.4f, 0.35f, 1.3f);
                room(x, 1f, 0.18f, 0.5f, 0.4f, 300); return x;
            case 6:
                x = clap(r, 1.0f, 4, 9, 0.15f, 2.5f, 100, 1150, 1.1f, 0.4f, 1.6f);
                room(x, 1f, 0.45f, 0.85f, 0.4f, 300); return x;
            case 7:
                x = clap(r, 0.7f, 5, 6, 0.3f, 2, 140, 900, 0.7f, 0.6f, 5f);
                crush(x, 7, 1); room(x, 1f, 0.15f, 0.5f, 0.3f, 300); return x;
            case 8:
                x = clap(r, 0.6f, 3, 13, 0.2f, 3, 90, 900, 1f, 0.1f, 1.3f);
                lowpass(x, 4500); crush(x, 10, 2); room(x, 1f, 0.15f, 0.4f, 0.6f, 300); return x;
            case 9:
                x = clap(r, 1.6f, 6, 6, 0.5f, 3, 200, 1000, 0.8f, 0.4f, 1.6f);
                room(x, 1f, 0.5f, 0.9f, 0.4f, 200); return x;
            case 10:
                x = clap(r, 0.45f, 6, 18, 0.1f, 6, 40, 1400, 1.2f, 0.5f, 2.5f);
                crush(x, 6, 4); return x;
            default:
                x = clap(r, 1.1f, 4, 11, 0.2f, 3, 180, 850, 1f, 0.3f, 2.4f);
                room(x, 1f, 0.4f, 0.8f, 0.5f, 250); return x;
        }
    }

    private static float[] hatOf(int k, Rng r, boolean open) {
        float[] x;
        switch (k) {
            case 0: return open ? hat(r, 1.0f, 1f, 260, 0.3f, 8000, 6500, 0.15f, 1.2f)
                                : hat(r, 0.25f, 1f, 28, 0.5f, 8000, 6500, 0.15f, 1.2f);
            case 1: return open ? hat(r, 0.8f, 1.4f, 200, 0.3f, 10500, 8000, 0.3f, 1.4f)
                                : hat(r, 0.15f, 1.4f, 18, 0.5f, 10500, 8000, 0.3f, 1.4f);
            case 2: return open ? hat(r, 0.7f, 1.6f, 160, 0.3f, 11000, 9000, 0.3f, 1.4f)
                                : hat(r, 0.12f, 1.6f, 14, 0.5f, 11000, 9000, 0.3f, 1.4f);
            case 3:
                x = open ? hat(r, 0.9f, 1.2f, 220, 0.3f, 7000, 5500, 0.25f, 2.5f)
                         : hat(r, 0.2f, 1.2f, 24, 0.5f, 7000, 5500, 0.25f, 2.5f);
                crush(x, 6, 3); return x;
            case 4:
                x = open ? hat(r, 0.9f, 1.1f, 240, 0.3f, 6500, 5000, 0.5f, 1.4f)
                         : hat(r, 0.25f, 1.1f, 30, 0.45f, 6500, 5000, 0.5f, 1.4f);
                lowpass(x, 9000); return x;
            case 5:
                x = open ? hat(r, 1.0f, 1.3f, 280, 0.25f, 9000, 7000, 0.6f, 1.3f)
                         : hat(r, 0.25f, 1.3f, 35, 0.4f, 9000, 7000, 0.6f, 1.3f);
                crush(x, 8, 1); return x;
            case 6: return open ? hat(r, 0.8f, 1.3f, 190, 0.3f, 9500, 7500, 0.35f, 2f)
                                : hat(r, 0.18f, 1.3f, 22, 0.5f, 9500, 7500, 0.35f, 2f);
            case 7:
                x = open ? hat(r, 1.0f, 2.2f, 260, 0.3f, 6000, 4500, 0.2f, 3f)
                         : hat(r, 0.2f, 2.2f, 26, 0.5f, 6000, 4500, 0.2f, 3f);
                crush(x, 7, 2); return x;
            case 8:
                x = open ? hat(r, 0.9f, 1.1f, 230, 0.3f, 6000, 4500, 0.4f, 1.1f)
                         : hat(r, 0.22f, 1.1f, 30, 0.4f, 6000, 4500, 0.4f, 1.1f);
                lowpass(x, 7000); crush(x, 10, 2); return x;
            case 9:
                x = open ? hat(r, 1.6f, 1.1f, 380, 0.25f, 7500, 6000, 0.4f, 1.1f)
                         : hat(r, 0.35f, 1.1f, 40, 0.4f, 7500, 6000, 0.4f, 1.1f);
                room(x, 1f, open ? 0.3f : 0.25f, open ? 0.7f : 0.6f, 0.4f, 1000); return x;
            case 10:
                x = open ? hat(r, 0.5f, 3f, 110, 0.4f, 9000, 6000, 0f, 2f)
                         : hat(r, 0.1f, 3f, 12, 0.6f, 9000, 6000, 0f, 2f);
                crush(x, 5, 4); return x;
            default:
                x = open ? hat(r, 1.4f, 0.85f, 340, 0.3f, 5500, 4000, 0.3f, 1.5f)
                         : hat(r, 0.3f, 0.85f, 30, 0.45f, 5500, 4000, 0.3f, 1.5f);
                room(x, 1f, open ? 0.2f : 0.15f, open ? 0.6f : 0.5f, 0.5f, 1000); return x;
        }
    }

    private static float[] percOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: // cowbell
                return cowbell(r, 0.6f, 540, 800, 110, 1100, 1.4f);
            case 1: // rim
                return rim(r, 0.15f, 480, 1720, 9, 0.4f, 1.6f);
            case 2: // high wood perc
                x = block(r, 0.25f, 1250, 40, 1.5f);
                room(x, 1f, 0.1f, 0.4f, 0.4f, 400); return x;
            case 3: // driven cowbell
                x = cowbell(r, 0.8f, 560, 845, 200, 1100, 4f);
                crush(x, 8, 2); return x;
            case 4: // side stick in a room
                x = rim(r, 0.25f, 400, 1600, 14, 0.6f, 1.8f);
                room(x, 1f, 0.25f, 0.45f, 0.6f, 300); return x;
            case 5: // shaker
                return shaker(r, 0.25f, 7, 45, 6000, 14000);
            case 6: // low tom, driven
                x = kick(r, 0.5f, 220, 110, 20, 300, 5, 120, 0.4f, 2500, 0.2f, 2.5f);
                room(x, 1f, 0.2f, 0.6f, 0.4f, 200); return x;
            case 7: // anvil
                return metal(r, 1.4f, 420, new float[]{1f, 2.76f, 5.40f, 8.93f, 13.34f},
                        new float[]{1f, 0.7f, 0.5f, 0.35f, 0.25f}, new float[]{500, 300, 180, 120, 80}, 0.5f, 2.5f);
            case 8: // warm conga
                x = kick(r, 0.5f, 420, 300, 8, 0, 3, 110, 0.15f, 2000, 0.1f, 1.2f);
                lowpass(x, 3500); crush(x, 10, 2); return x;
            case 9: // taiko
                x = kick(r, 1.8f, 160, 72, 40, 200, 10, 300, 0.6f, 1200, 0.45f, 1.6f);
                room(x, 1f, 0.4f, 0.9f, 0.4f, 150); return x;
            case 10: // FM blip
                x = zap(r, 0.12f, 2400, 1800, 5, 3.5f, 2f, 25, 1.5f);
                crush(x, 6, 3); return x;
            default: // dark bell
                x = metal(r, 2.2f, 330, new float[]{1f, 2f, 2.92f, 4.16f, 5.43f, 6.79f},
                        new float[]{1f, 0.5f, 0.6f, 0.35f, 0.25f, 0.15f},
                        new float[]{700, 500, 420, 300, 220, 160}, 0.2f, 1.4f);
                room(x, 1f, 0.3f, 0.7f, 0.4f, 300); return x;
        }
    }

    private static float[] bassOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: return bass(r, 1.8f, 55f, 0, 0, 0, 0.6f, 0.9f, 2f, 0.2f, 0.05f, 3000, 0.2f);
            case 1: return bass(r, 2.2f, 49f, 0, 0, 0, 1f, 1.1f, 2.6f, 0.25f, 0.1f, 2500, 0.3f);
            case 2: // slides down a fourth into the note
                return bass(r, 2.0f, 46.25f, 5, 90, 50, 0.8f, 1f, 3f, 0.2f, 0.1f, 2800, 0.3f);
            case 3:
                x = bass(r, 1.5f, 69.3f, 0, 0, 0, 1.2f, 0.7f, 7f, 0.3f, 0f, 3500, 0.3f);
                crush(x, 8, 2); return x;
            case 4: return bass(r, 1.2f, 73.42f, 0, 0, 0, 0.5f, 0.45f, 1.8f, 0.3f, 0.1f, 1800, 0.2f);
            case 5: return bass(r, 1.0f, 55f, 0, 0, 0, 0.4f, 0.35f, 1.8f, 0.25f, 0.05f, 1500, 0.15f);
            case 6: return bass(r, 1.6f, 43.65f, 0, 0, 0, 0.8f, 0.6f, 4f, 0.1f, 0.2f, 1200, 0.2f);
            case 7:
                x = bass(r, 1.8f, 41.2f, 0, 0, 0, 1.2f, 0.9f, 8f, 0.35f, 0f, 4000, 0.4f);
                crush(x, 7, 1); return x;
            case 8:
                x = bass(r, 1.4f, 65.41f, 0, 0, 0, 0.3f, 0.6f, 1.8f, 0.25f, 0.05f, 1000, 0.1f);
                crush(x, 10, 2); return x;
            case 9: // sub drop, an octave down
                x = bass(r, 2.5f, 36.71f, 12, 0, 500, 0.5f, 1.2f, 2.2f, 0.3f, 0.1f, 2000, 0.3f);
                room(x, 1f, 0.2f, 0.8f, 0.4f, 120); return x;
            case 10: // rises an octave, square-ish
                x = bass(r, 1.2f, 61.74f, -12, 0, 25, 0.5f, 0.6f, 6f, 0.2f, 0f, 5000, 0.3f);
                crush(x, 6, 3); return x;
            default:
                return bass(r, 2.4f, 41.2f, 3, 0, 120, 1f, 1.4f, 4.5f, 0.3f, 0.15f, 2600, 0.3f);
        }
    }

    private static float[] fxOf(int k, Rng r) {
        float[] x;
        switch (k) {
            case 0: // laser zap
                x = zap(r, 0.5f, 2800, 120, 40, 1.5f, 1.5f, 120, 1.5f);
                room(x, 1f, 0.15f, 0.4f, 0.4f, 300); return x;
            case 1: // riser
                x = sweep(r, 2.0f, 400, 9000, 2.5f, 110, 880, 0.5f, true, 1.4f);
                room(x, 1f, 0.25f, 0.6f, 0.4f, 300); return x;
            case 2: // impact
                x = impact(r, 2.0f, 90, 32, 80, 600, 250, 9000, 300, 2f);
                room(x, 1f, 0.3f, 0.8f, 0.4f, 200); return x;
            case 3: // downlifter
                x = sweep(r, 1.6f, 8000, 250, 3f, 880, 55, 0.6f, false, 3f);
                crush(x, 8, 2); return x;
            case 4: // vinyl scratch
                x = scratch(r);
                room(x, 1f, 0.12f, 0.3f, 0.5f, 300); return x;
            case 5: // crash
                x = hat(r, 2.2f, 1.9f, 650, 0.3f, 7000, 3500, 0.5f, 1.2f);
                room(x, 1f, 0.15f, 0.6f, 0.4f, 1000); return x;
            case 6: // resonant noise sweep down
                x = sweep(r, 1.4f, 12000, 400, 6f, 0, 0, 0f, false, 1.5f);
                room(x, 1f, 0.4f, 0.8f, 0.4f, 300); return x;
            case 7: { // anvil impact
                x = metal(r, 1.8f, 260, new float[]{1f, 2.32f, 4.25f, 6.63f, 9.38f},
                        new float[]{1f, 0.8f, 0.6f, 0.4f, 0.3f}, new float[]{600, 400, 260, 160, 100}, 0.8f, 2.5f);
                add(x, impact(r, 1.8f, 80, 35, 60, 400, 150, 7000, 400, 3f), 0.8f);
                room(x, 1f, 0.25f, 0.7f, 0.4f, 200); return x;
            }
            case 8: // reverse cymbal
                x = hat(r, 1.3f, 1.6f, 380, 0.2f, 6500, 3000, 0.6f, 1.2f);
                room(x, 1f, 0.4f, 0.6f, 0.5f, 300);
                reverse(x); lowpass(x, 5500); crush(x, 11, 2); endFade(x, 6);
                return x;
            case 9: // long whoosh riser
                x = sweep(r, 2.5f, 150, 6000, 1.5f, 55, 440, 0.7f, true, 1.6f);
                room(x, 1f, 0.45f, 0.9f, 0.4f, 200); return x;
            case 10: return stutter(r);
            default: return saber(r);
        }
    }

    // ---------------------------------------------------------------- epic kits: every hit is layered, then set in a space of its own

    /** For each: kick start and end Hz, its ring ms, drive; snare tone Hz and tail ms; hat tone; metal Hz; 808 Hz; room size, how much of it; bits. */
    private static final float[][] EPIC = {
            {150, 36, 620, 2.6f, 165, 260, .9f, 180, 36.7f, .95f, .42f, 16}, // Colossus
            {210, 41, 480, 4.2f, 190, 340, 1.2f, 240, 41.2f, .9f, .38f, 12}, // Thunder god
            {135, 55, 420, 2.2f, 150, 180, .8f, 310, 49f, .85f, .4f, 16},    // Dragon war
            {290, 49, 260, 3f, 230, 230, 1.6f, 520, 49f, .6f, .24f, 16},     // Neon titan
            {190, 31, 700, 5f, 140, 420, .7f, 130, 32.7f, 1f, .5f, 9},       // Void breaker
            {320, 48, 300, 6.5f, 210, 160, 1.4f, 400, 43.7f, .7f, .28f, 10}, // Warehouse rage
            {170, 62, 360, 1.9f, 250, 140, 1f, 440, 55f, .8f, .36f, 16},     // Samurai storm
            {360, 34, 560, 4.8f, 175, 300, 1.8f, 220, 34.6f, .95f, .4f, 11}}; // Star destroyer
    private static float[] epic(int k, int pad, Rng r) {
        float[] e = EPIC[k], x; float wet = e[10], size = e[9]; int bits = (int) e[11];
        switch (pad) {
            case 0:
                x = kick(r, 1.9f, e[0], e[1], 26, 900 + 180 * k, 22, e[2] * .55f, .9f, 2600 + 350 * k, .35f, e[3]);
                add(x, impact(r, 1.9f, e[0] * .6f, e[1], 70, e[2], 90, 4200, 120, 2f), .5f); room(x, 1f, wet * .4f, size, .45f, 140); break;
            case 1:
                x = snare(r, 1.6f, e[4], e[4] * 1.83f, .9f, 60, e[5] * .5f, .4f, e[5], 1300, 11000, .9f, e[3] * .7f);
                add(x, kick(r, .5f, e[4] * 1.6f, e[4] * .7f, 14, 0, 4, 90, .3f, 2000, .2f, 2f), .55f);
                if (k % 2 == 1) add(x, metal(r, 1.2f, e[7] * 2, new float[]{1f, 1.5f, 2.31f, 3.9f}, new float[]{1f, .7f, .5f, .3f}, new float[]{150, 110, 80, 50}, .3f, 2f), .3f);
                room(x, 1f, wet, size, .35f, 220); break;
            case 2:
                x = clap(r, 1.3f, 5 + k % 3, 9 + k, .35f, 4, 130 + e[5] * .3f, 1000 + 120 * k, 1.1f, .4f, 1.4f + e[3] * .25f);
                add(x, snare(r, 1.3f, e[4] * 1.4f, e[4] * 2.6f, .3f, 30, 120, .3f, 260, 1800, 12000, .6f, 1.6f), .4f); room(x, 1f, wet * .9f, size, .35f, 350); break;
            case 3: x = hat(r, .28f, e[6], 34 + 4 * k, .5f, 8500 + 300 * k, 6800, .3f, 1.5f); add(x, rim(r, .2f, e[7] * 3, e[7] * 7.3f, 5, .3f, 1.5f), .22f); break;
            case 4: x = hat(r, 1.5f, e[6] * 1.07f, 330, .4f, 8000 + 300 * k, 5800, .35f, 1.5f); room(x, 1f, wet * .35f, size * .7f, .4f, 900); break;
            case 5:
                if (k == 2 || k == 0 || k == 6) { x = kick(r, 1.8f, e[0] * 1.5f, e[1] * 1.9f, 34, 220, 8, 260, .7f, 1500, .45f, 1.8f); add(x, block(r, .6f, e[7] * 2.1f, 60, 1.6f), .35f); }
                else { x = metal(r, 1.7f, e[7], new float[]{1f, 1.41f, 2.76f, 4.1f, 5.4f}, new float[]{1f, .8f, .55f, .4f, .25f}, new float[]{420, 300, 200, 130, 90}, .6f, 2.4f); add(x, kick(r, .8f, 260, 90, 18, 0, 6, 120, .3f, 2000, .3f, 2f), .5f); }
                room(x, 1f, wet, size, .4f, 180); break;
            case 6:
                x = bass(r, 2.5f, e[8], k % 3 == 1 ? 7 : k == 7 ? 12 : 0, 0, 160, .9f, 1.3f, 2.5f + e[3] * .8f, .35f, .1f, 2600 + 250 * k, .4f);
                add(x, kick(r, .4f, e[0] * 1.4f, e[8] * 1.5f, 12, 800, 3, 40, .8f, 3500, .2f, 3f), .5f); break;
            default:
                if (k % 4 == 0) { x = impact(r, 2.5f, 100, 27, 120, 1000, 500, 8000, 160, 3f); add(x, metal(r, 2.5f, e[7], new float[]{1f, 2.1f, 3.3f, 5.2f}, new float[]{1f, .6f, .5f, .3f}, new float[]{900, 700, 400, 250}, .5f, 2f), .4f); }
                else if (k % 4 == 1) { x = sweep(r, 2.4f, 260, 11000, 3f, 60 + 10 * k, 900, .7f, true, 2.2f); add(x, hat(r, 2.4f, 1.4f, 900, .2f, 6000, 2500, .6f, 1.2f), .15f); }
                else if (k % 4 == 2) { x = bass(r, 2.4f, 55, -5, 200, 300, .4f, 1.2f, 6f, .5f, 0f, 1800, .2f); add(x, metal(r, 2.4f, 110, new float[]{1f, 2.01f, 3.02f, 4.98f}, new float[]{1f, .8f, .6f, .5f}, new float[]{900, 800, 600, 400}, .2f, 3f), .6f); }
                else { x = zap(r, 2.2f, 4200, 46, 190, 1.51f, 3f, 520, 2.6f); add(x, impact(r, 2.2f, 80, 30, 90, 800, 300, 6000, 200, 2.5f), .7f); }
                room(x, 1f, wet, 1f, .35f, 130);
        }
        if (bits < 16 && pad != 6) { float[] d = x.clone(); norm(x); crush(d, bits - 2, 2); lowpass(d, 9000); for (int i = 0; i < x.length; i++) x[i] = x[i] * .75f + d[i] * .3f; }
        return x;
    }

    // ---------------------------------------------------------------- world kits: skins, wood and bells, modelled rather than sampled

    /** For each: low skin start and end Hz, its ring ms; high skin Hz, ring ms, slap; bell kind (0 bell, 1 gong, 2 wood, 3 cup), Hz, ring ms; shaker Hz; 808 Hz; room size, how much of it. */
    private static final float[][] WORLD = {
            {120, 58, 620, 210, 200, .5f, 2, 720, 70, 5200, 49, .95f, .4f},     // Taiko hall
            {190, 78, 330, 330, 150, .8f, 0, 620, 120, 5000, 55, .5f, .16f},    // Village circle
            {230, 92, 260, 520, 90, 1.1f, 3, 2400, 160, 7600, 49, .55f, .18f},  // Cairo night
            {210, 98, 190, 410, 80, 1.2f, 2, 1900, 35, 6800, 55, .6f, .22f},    // Flamenco patio
            {130, 62, 420, 480, 120, .9f, 0, 1180, 130, 7200, 49, .45f, .12f},  // Samba street
            {200, 105, 260, 360, 140, .9f, 2, 2350, 60, 6400, 52, .4f, .14f},   // Havana
            {150, 84, 420, 380, 300, .4f, 3, 1500, 220, 6000, 55, .45f, .14f},  // Tabla room
            {140, 66, 700, 260, 260, .3f, 1, 410, 1100, 5600, 46, .85f, .36f},  // Gamelan court
            {170, 72, 340, 240, 150, .5f, 2, 1100, 45, 5200, 49, .55f, .2f},    // Celtic hearth
            {160, 68, 480, 220, 190, .5f, 2, 900, 80, 4200, 46, .8f, .32f},     // Andes wind
            {120, 46, 420, 260, 170, .8f, 3, 1700, 60, 6200, 44, .9f, .42f},    // Dub yard
            {180, 60, 260, 300, 110, .8f, 2, 640, 90, 6600, 55, .4f, .12f},     // Log drum
            {170, 82, 380, 340, 160, .9f, 3, 2900, 260, 5800, 49, .75f, .28f},  // Desert caravan
            {110, 52, 800, 200, 280, .3f, 1, 620, 1500, 5000, 41, 1f, .5f},     // Temple bells
            {140, 64, 400, 230, 160, .6f, 0, 880, 150, 4600, 44, .7f, .26f},    // Steppe riders
            {170, 60, 280, 440, 130, .9f, 3, 1250, 420, 7400, 52, .45f, .15f}}; // Carnival steel
    private static final float[][] BELLS = {{1f, 1.48f, 2.74f, 4.2f}, {1f, 1.52f, 2.07f, 2.93f}, {1f, 2.76f, 5.4f, 8.1f}, {1f, 2.32f, 4.25f, 6.63f}};
    private static float[] world(int k, int pad, Rng r) {
        float[] e = WORLD[k], x; int kind = (int) e[6]; float size = e[11], wet = e[12], ring = e[8];
        switch (pad) {
            case 0:
                x = kick(r, Math.min(2.2f, e[2] / 260), e[0], e[1], 24, 0, 6, e[2] * .5f, .45f, 1500, .35f, 1.5f); add(x, rim(r, .12f, e[1] * 5.2f, e[1] * 8.6f, 9, .4f, 1f), .12f); room(x, 1f, wet * .6f, size, .45f, 90); break;
            case 1:
                x = kick(r, Math.min(1.4f, e[4] / 130), e[3] * 1.35f, e[3], 10, 0, 2, e[4] * .6f, .5f, 3200, .5f, 1.5f); add(x, rim(r, .25f, e[3] * 2.3f, e[3] * 3.6f, 22, e[5], 1.5f), .4f * e[5]); room(x, 1f, wet, size, .4f, 160); break;
            case 2:
                x = clap(r, .8f, 2 + k % 3, 11, .5f, 5, 70 + wet * 160, 1350 + 60 * k, 1.2f, .35f, 1.4f); add(x, block(r, .3f, 900 + 40 * k, 22, 1.2f), .16f); room(x, 1f, wet * .8f, size, .4f, 350); break;
            case 3: x = shaker(r, .2f, 4, 26 + k % 4 * 6, e[9], 13500); break;
            case 4: x = shaker(r, .8f, 14, 120 + k % 3 * 40, e[9] * .8f, 12500); if (kind == 3 || kind == 0) add(x, metal(r, .8f, 5200 + 130 * k, new float[]{1f, 1.23f, 1.61f, 1.97f}, new float[]{1f, .8f, .7f, .5f}, new float[]{130, 110, 90, 70}, .1f, .8f), .22f); room(x, 1f, wet * .4f, size, .4f, 900); break;
            case 5:
                x = kind == 2 ? block(r, .5f, e[7], ring, 1.5f) : kind == 0 ? cowbell(r, .7f, e[7], e[7] * 1.48f, ring, e[7] * 1.8f, 1.6f) : metal(r, Math.min(2.4f, .5f + ring / 500), e[7], BELLS[kind], new float[]{1f, .7f, .45f, .3f}, new float[]{ring, ring * .7f, ring * .45f, ring * .3f}, .3f, 1.4f);
                room(x, 1f, wet, size, .35f, 200); break;
            case 6: x = bass(r, 1.8f, e[10], k == 11 ? 9 : 2, 0, 60, .5f, 1.2f, k == 11 ? 3.4f : 1.8f, .3f, .1f, k == 11 ? 1500 : 900, .25f); break;
            default:
                if (kind == 1 || k % 3 == 0) { float g = 70 + 9 * k; x = metal(r, 2.5f, g, new float[]{1f, 1.5f, 2.02f, 2.8f, 3.7f}, new float[]{1f, .6f, .6f, .4f, .3f}, new float[]{1300, 1000, 800, 500, 350}, .08f, 1.8f); }
                else if (k % 3 == 1) { x = shaker(r, 1.6f, 320, 260, e[9] * .5f, 9000); add(x, metal(r, 1.6f, 1900 + 60 * k, BELLS[3], new float[]{.6f, .5f, .4f, .3f}, new float[]{500, 400, 300, 200}, 0f, 1f), .12f); }
                else { x = kick(r, 1.2f, e[3] * .9f, e[3] * 1.5f, 160, 0, 4, 260, .3f, 1800, .3f, 1.4f); add(x, rim(r, .2f, e[3] * 2, e[3] * 3.1f, 14, .5f, 1.2f), .25f); }
                room(x, 1f, wet * 1.2f, size, .4f, 110);
        }
        return x;
    }

    // ---------------------------------------------------------------- voices

    /**
     * Pitch-swept sine kick: f0 to f1 Hz (sweep tau ms), plus a zap chirp (Hz, 2.5 ms), held then
     * decaying (tau ms), a band-passed noise click, a second-harmonic knock, and saturation.
     */
    static float[] kick(Rng r, float len, float f0, float f1, float sweep, float zap, float holdMs,
                                float dec, float click, float clickHz, float knock, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        float e = 1, ek = tau(sweep), z = 1, zk = tau(2.5f);
        float a = 1, ak = tau(dec), c = 1, ck = tau(1.4f), kn = 1, knk = tau(30);
        int hold = (int) (holdMs * SR / 1000f);
        Svf cf = new Svf().set(clickHz, 0.8f);
        double ph = 0;
        for (int i = 0; i < n; i++) {
            float f = f1 + (f0 - f1) * e + zap * z;
            e *= ek; z *= zk;
            ph += f / SR; if (ph >= 1) ph -= 1;
            float body = sin(ph) + knock * kn * sin(ph * 2);
            kn *= knk;
            if (i >= hold) a *= ak;
            cf.run(r.next());
            float v = body * a + click * 3f * cf.bp * c;
            c *= ck;
            o[i] = sat(v * drive);
        }
        return o;
    }

    /**
     * Tuned 808: sine at hz with 2nd and 3rd harmonics, an attack pitch punch, an optional glide from
     * glide semitones away (after glideDelay ms, tau glideMs), long decay (tau s), drive for harmonics a
     * phone speaker can play, a smoothing low-pass and a soft release at the end.
     */
    static float[] bass(Rng r, float len, float hz, float glide, float glideDelay, float glideMs,
                                float punch, float dec, float drive, float h2, float h3, float lp, float click) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        float gr = (float) Math.pow(2, glide / 12.0) - 1f;
        float ge = 1, gk = tau(glideMs);
        int gd = (int) (glideDelay * SR / 1000f);
        float p = 1, pk = tau(14);
        float a = 1, ak = tau(dec * 1000f);
        int att = SR / 500;
        int rel = Math.min(n / 4, SR / 4);
        float c = 1, ck = tau(1.2f);
        Svf l = new Svf().set(lp, 0.6f);
        double ph = 0;
        for (int i = 0; i < n; i++) {
            float f = hz * (1f + gr * ge) * (1f + punch * p);
            if (i >= gd) ge *= gk;
            p *= pk;
            ph += f / SR; if (ph >= 1) ph -= 1;
            float s = sin(ph) + h2 * sin(ph * 2) + h3 * sin(ph * 3);
            float env = a;
            a *= ak;
            if (i < att) env *= i / (float) att;
            int left = n - i;
            if (left < rel) { float u = left / (float) rel; env *= u * u; }
            float v = sat(s * env * drive) + click * r.next() * c;
            c *= ck;
            l.run(v);
            o[i] = l.lp;
        }
        return o;
    }

    /**
     * Layered snare: two pitch-bent body tones, high-passed then low-passed noise with a fast burst
     * and a slower wire tail, a bright snap transient, saturation.
     */
    static float[] snare(Rng r, float len, float t1, float t2, float toneAmt, float toneDec, float nDec,
                                 float tailAmt, float tailDec, float hp, float lp, float snap, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        double p1 = 0, p2 = 0;
        float d = 1, dk = tau(7), ta = 1, tk = tau(toneDec);
        float na = 1, nk = tau(nDec), tl = 1, tlk = tau(tailDec), sa = 1, sk = tau(1.5f);
        Svf h = new Svf().set(hp, 0.7f), l = new Svf().set(lp, 0.7f), sf = new Svf().set(5000, 0.8f);
        for (int i = 0; i < n; i++) {
            float bend = 1f + 0.5f * d;
            d *= dk;
            p1 += t1 * bend / SR; if (p1 >= 1) p1 -= 1;
            p2 += t2 * bend / SR; if (p2 >= 1) p2 -= 1;
            float tone = (sin(p1) + 0.6f * sin(p2)) * ta * toneAmt;
            ta *= tk;
            float w = r.next();
            h.run(w); l.run(h.hp); sf.run(w);
            float env = na + tailAmt * tl;
            na *= nk; tl *= tlk;
            float v = tone + l.lp * env * 1.6f + snap * 3f * sf.bp * sa;
            sa *= sk;
            o[i] = sat(v * drive);
        }
        return o;
    }

    /** Clap: several jittered noise bursts (tau bDec ms) and a tail (tau tailDec ms), band-passed with a crisp top. */
    static float[] clap(Rng r, float len, int bursts, float spacing, float jitter, float bDec, float tailDec,
                                float bp, float q, float hi, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        int[] at = new int[bursts];
        float t = 0;
        for (int k = 0; k < bursts; k++) {
            at[k] = (int) (t * SR / 1000f);
            t += spacing * (1f + jitter * r.next());
        }
        Svf b = new Svf().set(bp, q), h = new Svf().set(4500, 0.7f);
        float env = 0, k1 = tau(bDec), k2 = tau(tailDec), kk = k1;
        int next = 0;
        for (int i = 0; i < n; i++) {
            if (next < bursts && i >= at[next]) {
                env = 1f;
                kk = next == bursts - 1 ? k2 : k1;
                next++;
            }
            float w = r.next();
            b.run(w); h.run(w);
            float v = (b.bp * 2.2f + hi * h.hp) * env;
            env *= kk;
            o[i] = sat(v * drive);
        }
        return o;
    }

    /**
     * Metal: six detuned square oscillators (scaled), band-passed, plus noise, through two high-passes.
     * Envelope mixes a 5 ms snap (weight fast) and a body (tau dec ms).
     */
    static float[] hat(Rng r, float len, float scale, float dec, float fast, float bp, float hp,
                               float noise, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        float[] inc = new float[6], ph = new float[6];
        for (int k = 0; k < 6; k++) {
            inc[k] = METAL[k] * scale * (1f + 0.004f * r.next()) / SR;
            ph[k] = r.uni();
        }
        Svf b = new Svf().set(bp, 1.1f), h1 = new Svf().set(hp, 0.7f), h2 = new Svf().set(hp, 0.7f);
        float ef = 1, efk = tau(5), es = 1, esk = tau(dec);
        for (int i = 0; i < n; i++) {
            float m = 0;
            for (int k = 0; k < 6; k++) {
                float p = ph[k] + inc[k];
                if (p >= 1) p -= 1;
                ph[k] = p;
                m += p < 0.5f ? 1f : -1f;
            }
            b.run(m * (1f / 6f));
            h1.run(b.bp + noise * r.next());
            h2.run(h1.hp);
            float env = fast * ef + (1f - fast) * es;
            ef *= efk; es *= esk;
            o[i] = sat(h2.hp * env * drive * 2f);
        }
        return o;
    }

    /** Two squares through a band-pass, sharp strike then a ringing body. */
    static float[] cowbell(Rng r, float len, float f1, float f2, float dec, float bp, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        float p1 = r.uni(), p2 = r.uni(), i1 = f1 / SR, i2 = f2 / SR;
        Svf b = new Svf().set(bp, 1.4f);
        float ef = 1, efk = tau(9), es = 1, esk = tau(dec);
        for (int i = 0; i < n; i++) {
            p1 += i1; if (p1 >= 1) p1 -= 1;
            p2 += i2; if (p2 >= 1) p2 -= 1;
            float sq = (p1 < 0.5f ? 0.5f : -0.5f) + (p2 < 0.5f ? 0.5f : -0.5f);
            b.run(sq);
            float env = 0.6f * ef + 0.4f * es;
            ef *= efk; es *= esk;
            o[i] = sat((b.bp + 0.12f * sq) * env * drive);
        }
        return o;
    }

    /** Rim: two short partials and a band-passed noise tick, high-passed. */
    static float[] rim(Rng r, float len, float f1, float f2, float dec, float noise, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        double a = 0, b = 0;
        float e = 1, ek = tau(dec), ne = 1, nek = tau(dec * 0.5f);
        Svf nb = new Svf().set(3200, 1.2f), hp = new Svf().set(250, 0.7f);
        for (int i = 0; i < n; i++) {
            a += f1 / SR; if (a >= 1) a -= 1;
            b += f2 / SR; if (b >= 1) b -= 1;
            nb.run(r.next());
            float v = (0.8f * sin(a) + sin(b)) * e + noise * 2.5f * nb.bp * ne;
            e *= ek; ne *= nek;
            hp.run(v);
            o[i] = sat(hp.hp * drive);
        }
        return o;
    }

    /** Shaker: band-limited noise with a soft attack (tau att ms) and decay (tau dec ms). */
    static float[] shaker(Rng r, float len, float att, float dec, float hp, float lp) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        Svf h = new Svf().set(hp, 0.8f), l = new Svf().set(lp, 0.7f);
        float ra = 1, rak = tau(att), da = 1, dak = tau(dec);
        for (int i = 0; i < n; i++) {
            h.run(r.next());
            l.run(h.hp);
            float env = (1f - ra) * da;
            ra *= rak; da *= dak;
            o[i] = l.lp * env * 2f;
        }
        return o;
    }

    /** Wood block: a pitch-blipped sine with an inharmonic overtone and a tiny click. */
    static float[] block(Rng r, float len, float f, float dec, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        double a = 0, b = 0;
        float d = 1, dk = tau(3), e = 1, ek = tau(dec), e2 = 1, e2k = tau(dec * 0.4f), c = 1, ck = tau(0.8f);
        for (int i = 0; i < n; i++) {
            float bend = 1f + 0.25f * d;
            d *= dk;
            a += f * bend / SR; if (a >= 1) a -= 1;
            b += f * 2.76f * bend / SR; if (b >= 1) b -= 1;
            float v = sin(a) * e + 0.4f * sin(b) * e2 + 0.3f * r.next() * c;
            e *= ek; e2 *= e2k; c *= ck;
            o[i] = sat(v * drive);
        }
        return o;
    }

    /** Additive bell or anvil: inharmonic sine partials (ratio, amp, tau ms) plus a noise strike. */
    static float[] metal(Rng r, float len, float f, float[] ratio, float[] amp, float[] dec,
                                 float noise, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        int m = ratio.length;
        float[] ph = new float[m], inc = new float[m], env = new float[m], k = new float[m];
        for (int j = 0; j < m; j++) {
            inc[j] = f * ratio[j] * (1f + 0.002f * r.next()) / SR;
            env[j] = amp[j];
            k[j] = tau(dec[j]);
        }
        Svf h = new Svf().set(3000, 0.7f);
        float ne = 1, nk = tau(5);
        for (int i = 0; i < n; i++) {
            float v = 0;
            for (int j = 0; j < m; j++) {
                float p = ph[j] + inc[j];
                if (p >= 1) p -= 1;
                ph[j] = p;
                v += sin(p) * env[j];
                env[j] *= k[j];
            }
            h.run(r.next());
            v += noise * h.hp * ne;
            ne *= nk;
            o[i] = sat(v * drive * 0.5f);
        }
        return o;
    }

    /** FM zap: carrier falling from f0 to f1 (tau sweep ms), phase-modulated by ratio, decaying (tau dec ms). */
    static float[] zap(Rng r, float len, float f0, float f1, float sweep, float ratio, float idx,
                               float dec, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        double pc = 0, pm = 0;
        float e = 1, ek = tau(sweep), a = 1, ak = tau(dec);
        for (int i = 0; i < n; i++) {
            float f = f1 + (f0 - f1) * e;
            pc += f / SR; if (pc >= 1) pc -= 1;
            pm += f * ratio / SR; if (pm >= 1) pm -= 1;
            float v = sin(pc + idx * (0.3f + 0.7f * e) * sin(pm));
            e *= ek;
            o[i] = sat(v * a * drive);
            a *= ak;
        }
        return o;
    }

    /**
     * Noise sweep: band-pass moving exponentially from c0 to c1 Hz with level-compensated noise, plus two
     * detuned saws gliding from t0 to t1 Hz (mix tone). up swells to the end; otherwise it falls away.
     */
    static float[] sweep(Rng r, float len, float c0, float c1, float q, float t0, float t1, float tone,
                                 boolean up, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        Svf b = new Svf();
        boolean hasTone = tone > 0 && t0 > 0 && t1 > 0;
        double tf = hasTone ? t0 : 0, tr = hasTone ? Math.pow(t1 / t0, 1.0 / n) : 1;
        double pa = 0, pb = 0, cr = Math.log(c1 / c0);
        float tl = 0, tla = onePole(4000), ng = 1;
        int att = SR / 200;
        for (int i = 0; i < n; i++) {
            if ((i & 31) == 0) {
                float cut = (float) (c0 * Math.exp(cr * i / n));
                b.set(cut, q);
                ng = (float) (64.0 / Math.sqrt(q * Math.max(cut, 10f)));
            }
            float u = i / (float) n;
            float env = up ? u * u : (1f - u) * (1f - u);
            if (i < att) env *= i / (float) att;
            b.run(r.next());
            float v = b.bp * ng;
            if (hasTone) {
                pa += tf / SR; if (pa >= 1) pa -= 1;
                pb += tf * 1.007 / SR; if (pb >= 1) pb -= 1;
                tf *= tr;
                tl += tla * ((float) (pa + pb - 1) - tl);
                v += tone * tl;
            }
            o[i] = sat(v * env * drive);
        }
        if (up) endFade(o, 15);
        return o;
    }

    /** Impact: a falling sine boom plus a crack of noise whose low-pass closes from lp0 to lp1 Hz. */
    static float[] impact(Rng r, float len, float b0, float b1, float bSweep, float bDec, float nDec,
                                  float lp0, float lp1, float drive) {
        int n = (int) (len * SR);
        float[] o = new float[n];
        double ph = 0;
        float e = 1, ek = tau(bSweep), ba = 1, bak = tau(bDec);
        float na = 1, nak = tau(nDec), cr = 1, crk = tau(3), ce = 1, cek = tau(nDec * 1.5f);
        Svf l = new Svf();
        for (int i = 0; i < n; i++) {
            if ((i & 31) == 0) l.set(lp1 + (lp0 - lp1) * ce, 0.9f);
            float f = b1 + (b0 - b1) * e;
            e *= ek;
            ph += f / SR; if (ph >= 1) ph -= 1;
            l.run(r.next());
            float v = sin(ph) * ba + l.lp * (na * 0.9f + cr * 0.8f);
            ba *= bak; na *= nak; cr *= crk; ce *= cek;
            o[i] = sat(v * drive);
        }
        return o;
    }

    /** Vinyl scratch: a vocal-ish saw through two formants, its speed and formants following five hand strokes. */
    static float[] scratch(Rng r) {
        float[][] strokes = {{0f, 0.11f, 1f}, {0.11f, 0.09f, 0.8f}, {0.24f, 0.07f, 1.3f},
                {0.31f, 0.07f, 1.1f}, {0.42f, 0.17f, 0.9f}};
        int n = (int) (0.62f * SR);
        float[] o = new float[n];
        Svf f1 = new Svf(), f2 = new Svf();
        double ph = 0;
        for (int i = 0; i < n; i++) {
            float t = i / (float) SR, v = 0;
            for (float[] s : strokes) {
                if (t >= s[0] && t < s[0] + s[1]) { v = s[2] * sin((t - s[0]) / s[1] * 0.5f); break; }
            }
            if ((i & 31) == 0) { f1.set(650f * (0.35f + v), 4f); f2.set(1500f * (0.35f + v), 5f); }
            ph += 170f * (0.15f + 2f * v) / SR; if (ph >= 1) ph -= 1;
            float src = (float) (2 * ph - 1) + 0.3f * r.next();
            f1.run(src); f2.run(src);
            o[i] = sat((f1.bp + 0.7f * f2.bp) * (float) Math.sqrt(Math.max(0f, v)) * 0.6f);
        }
        return o;
    }

    /** Glitch stutter: an FM chord blip repeated in ever shorter, higher slices, then crushed. */
    static float[] stutter(Rng r) {
        int sn = (int) (0.09f * SR);
        float[] src = new float[sn];
        double a = 0, b = 0, c = 0;
        float e = 1, ek = tau(40);
        for (int i = 0; i < sn; i++) {
            a += 660.0 / SR; if (a >= 1) a -= 1;
            b += 990.0 / SR; if (b >= 1) b -= 1;
            c += 1333.2 / SR; if (c >= 1) c -= 1;
            src[i] = 0.8f * (sin(a + 1.5f * e * sin(c)) + 0.6f * sin(b)) + 0.25f * r.next() * e;
            e *= ek;
        }
        int[] reps = {2, 4, 4, 6};
        float[] lens = {0.09f, 0.045f, 0.0225f, 0.01125f}, rate = {1f, 1.122f, 1.335f, 1.782f};
        int total = 0;
        for (int g = 0; g < reps.length; g++) total += reps[g] * (int) (lens[g] * SR);
        float[] o = new float[total];
        int pos = 0;
        for (int g = 0; g < reps.length; g++) {
            int chunk = (int) (lens[g] * SR);
            for (int k = 0; k < reps[g]; k++) {
                for (int j = 0; j < chunk; j++) {
                    int idx = (int) (j * rate[g]);
                    float v = idx < sn ? src[idx] : 0f;
                    float w = Math.min(1f, Math.min(j / 48f, (chunk - j) / 48f));
                    o[pos + j] = v * w;
                }
                pos += chunk;
            }
        }
        crush(o, 8, 3);
        return o;
    }

    /** Sith blade: an ignition crackle, a buzzing hum rising to pitch, one swing, then a soft fade. */
    static float[] saber(Rng r) {
        int n = (int) (2.2f * SR);
        float[] o = new float[n];
        double p1 = 0, p2 = 0, p3 = 0;
        float ig = 1, igk = tau(110), cr = 1, crk = tau(140);
        Svf hiss = new Svf().set(2400, 1.5f), l = new Svf().set(2600, 0.8f);
        int att = SR / 120, rel = SR / 2;
        for (int i = 0; i < n; i++) {
            float d = (i / (float) SR - 1.15f) / 0.16f;
            float sw = d > -4f && d < 4f ? (float) Math.exp(-0.5f * d * d) : 0f;
            float f = 92f * (1f - 0.65f * ig) * (1f + 0.1f * sw);
            ig *= igk;
            p1 += f / SR; if (p1 >= 1) p1 -= 1;
            p2 += f * 1.011f / SR; if (p2 >= 1) p2 -= 1;
            p3 += f * 0.5f / SR; if (p3 >= 1) p3 -= 1;
            float hum = (float) (p1 + p2 - 1) * 0.6f + 0.7f * sin(p3);
            hiss.run(r.next());
            float a = (0.8f + 0.35f * sw) * (i < att ? i / (float) att : 1f);
            int left = n - i;
            if (left < rel) { float u = left / (float) rel; a *= u * u; }
            float v = sat((hum + hiss.bp * (1.6f * cr + 0.5f * sw)) * a * 1.6f);
            cr *= crk;
            l.run(v);
            o[i] = l.lp;
        }
        return o;
    }

    // ---------------------------------------------------------------- processing

    /** DC block, trim the silent tail, fade both ends, set the peak to level x -1 dBFS. */
    static float[] finish(float[] x, float level) {
        int n = x.length;
        float px = 0, py = 0;
        for (int i = 0; i < n; i++) {
            float v = x[i], y = v - px + 0.99869f * py;
            px = v; py = y; x[i] = y;
        }
        float peak = 0;
        for (int i = 0; i < n; i++) { float a = Math.abs(x[i]); if (a > peak) peak = a; }
        if (peak < 1e-6f || Float.isNaN(peak)) return new float[64];
        float thr = peak * 0.001f;
        int end = n;
        while (end > 256 && Math.abs(x[end - 1]) < thr) end--;
        float tail = 0;
        for (int i = Math.max(0, end - 64); i < end; i++) tail = Math.max(tail, Math.abs(x[i]));
        int fade = tail > peak * 0.01f ? Math.min(end / 5, SR / 10) : Math.min(end / 4, SR / 100);
        if (fade < 1) fade = 1;
        float g = CEILING * level / peak;
        float[] o = new float[end];
        for (int i = 0; i < end; i++) {
            float w = i < 24 ? i / 24f : 1f;
            int k = end - 1 - i;
            if (k < fade) { float u = k / (float) fade; w *= u * u * (3f - 2f * u); }
            o[i] = x[i] * g * w;
        }
        return o;
    }

    /** Small mono Schroeder room: four damped combs and two allpasses, reverb input high-passed at hpHz. */
    static void room(float[] x, float dry, float wet, float size, float damp, float hpHz) {
        if (dry > 0 && DRY.get() != null) return; // with no dry part the room is the sound itself
        int[] cl = {1214, 1389, 1547, 1759};
        int[] al = {605, 480};
        float scale = 0.55f + 0.6f * size, fb = 0.68f + 0.24f * size, d1 = damp * 0.5f, d2 = 1f - d1;
        float[][] cb = new float[4][];
        float[] cs = new float[4];
        int[] ci = new int[4];
        for (int c = 0; c < 4; c++) cb[c] = new float[Math.max(16, (int) (cl[c] * scale))];
        float[][] ab = new float[2][];
        int[] ai = new int[2];
        for (int a = 0; a < 2; a++) ab[a] = new float[Math.max(8, (int) (al[a] * scale))];
        float hpa = onePole(hpHz), hs = 0;
        for (int i = 0; i < x.length; i++) {
            float in = x[i];
            hs += hpa * (in - hs);
            float h = (in - hs) * 0.25f, out = 0;
            for (int c = 0; c < 4; c++) {
                float[] b = cb[c];
                int j = ci[c];
                float y = b[j];
                cs[c] = y * d2 + cs[c] * d1;
                b[j] = h + cs[c] * fb;
                if (++j == b.length) j = 0;
                ci[c] = j;
                out += y;
            }
            for (int a = 0; a < 2; a++) {
                float[] b = ab[a];
                int j = ai[a];
                float bo = b[j], y = bo - out;
                b[j] = out + bo * 0.5f;
                if (++j == b.length) j = 0;
                ai[a] = j;
                out = y;
            }
            x[i] = in * dry + out * wet;
        }
    }

    /** Bit depth and sample-rate reduction, on a copy scaled to full range. */
    static void crush(float[] x, int bits, int hold) {
        norm(x);
        float q = (float) (1 << (bits - 1)), h = 0;
        if (hold < 1) hold = 1;
        for (int i = 0; i < x.length; i++) {
            if (i % hold == 0) h = Math.round(x[i] * q) / q;
            x[i] = h;
        }
    }

    static void lowpass(float[] x, float hz) {
        Svf f = new Svf().set(hz, 0.707f);
        for (int i = 0; i < x.length; i++) { f.run(x[i]); x[i] = f.lp; }
    }

    static void norm(float[] x) {
        float p = 0;
        for (float v : x) p = Math.max(p, Math.abs(v));
        if (p > 1e-9f) { float g = 1f / p; for (int i = 0; i < x.length; i++) x[i] *= g; }
    }

    static void add(float[] dst, float[] src, float gain) {
        int n = Math.min(dst.length, src.length);
        for (int i = 0; i < n; i++) dst[i] += src[i] * gain;
    }

    static void reverse(float[] x) {
        for (int i = 0, j = x.length - 1; i < j; i++, j--) { float t = x[i]; x[i] = x[j]; x[j] = t; }
    }

    static void endFade(float[] x, float ms) {
        int f = Math.min(x.length, (int) (ms * SR / 1000f));
        for (int k = 0; k < f; k++) x[x.length - 1 - k] *= k / (float) f;
    }

    /** Per-sample multiplier that falls to 1/e after ms. */
    private static float tau(float ms) {
        return ms <= 0 ? 0f : (float) Math.exp(-1000.0 / (ms * SR));
    }

    /** One-pole coefficient for a cutoff in Hz. */
    private static float onePole(float hz) {
        return (float) (1 - Math.exp(-2 * Math.PI * hz / SR));
    }

    /** Smooth saturation, a rational tanh: exact at 0, reaches 1 at |x| = 3. */
    private static float sat(float x) {
        if (x > 3f) return 1f;
        if (x < -3f) return -1f;
        float x2 = x * x;
        return x * (27f + x2) / (27f + 9f * x2);
    }

    /** Sine of a phase given in cycles, from a table with linear interpolation. */
    private static float sin(double cycles) {
        double p = cycles - Math.floor(cycles);
        float f = (float) (p * TBL);
        int i = (int) f;
        if (i >= TBL) { i = TBL - 1; f = TBL; }
        float a = SIN[i];
        return a + (SIN[i + 1] - a) * (f - i);
    }

    /** Deterministic xorshift noise. */
    static final class Rng {
        private int s;
        Rng(int seed) { s = seed == 0 ? 0x2545F491 : seed; }
        /** -1 to 1. */
        float next() { s ^= s << 13; s ^= s >>> 17; s ^= s << 5; return s * 4.656613e-10f; }
        /** 0 to 1. */
        float uni() { return next() * 0.5f + 0.5f; }
    }

    /** Topology-preserving state-variable filter (Zavalishin). run() fills lp, bp (peak gain q) and hp. */
    private static final class Svf {
        private float g, k, a1, a2, a3, ic1, ic2;
        float lp, bp, hp;

        Svf set(float hz, float q) {
            float f = Math.max(10f, Math.min(SR * 0.45f, hz));
            g = (float) Math.tan(Math.PI * f / SR);
            k = 1f / Math.max(0.1f, q);
            a1 = 1f / (1f + g * (g + k));
            a2 = g * a1;
            a3 = g * a2;
            return this;
        }

        void run(float v0) {
            float v3 = v0 - ic2;
            float v1 = a1 * ic1 + a2 * v3;
            float v2 = ic2 + a2 * ic1 + a3 * v3;
            ic1 = 2f * v1 - ic1;
            ic2 = 2f * v2 - ic2;
            lp = v2; bp = v1; hp = v0 - k * v1 - v2;
        }
    }
}
