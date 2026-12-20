package com.sith.os;

/**
 * Ten Star Wars / Sith-themed drum kits of eight pads (raw, dry, 48 kHz mono).
 * Deterministic synthesis using SynthKits voices and Rng; no reverb is applied.
 * Claude's SynthKits.finish() applies final DC block, trim, fade and peak leveling.
 */
final class SynthArmory {
    static final String[] KITS = {
            "Korriban tomb",
            "Exegol storm",
            "Malachor ash",
            "Beskar forge",
            "Hoth blizzard",
            "Tatooine dune",
            "Naboo marble",
            "Coruscant neon",
            "Bounty hunter",
            "Sith holocron"
    };

    private static final int PAD_COUNT = 8;

    /** [kit] kick: len, f0, f1, sweep, zap, hold, dec, click, clickHz, knock, drive. */
    private static final float[][] KICK = {
            {1.15f, 155f, 38f, 44f, 260f, 22f, 360f, 0.45f, 1700f, 0.45f, 2.5f}, // Korriban tomb
            {0.95f, 230f, 40f, 32f, 1300f, 18f, 280f, 0.75f, 3600f, 0.4f, 3.6f}, // Exegol storm
            {0.85f, 185f, 44f, 36f, 420f, 20f, 270f, 0.5f, 2100f, 0.5f, 3.2f},   // Malachor ash
            {0.55f, 310f, 54f, 15f, 1700f, 10f, 150f, 0.9f, 5400f, 0.35f, 2.8f}, // Beskar forge
            {0.48f, 275f, 56f, 16f, 950f, 9f, 145f, 0.7f, 6200f, 0.2f, 1.8f},    // Hoth blizzard
            {0.52f, 195f, 52f, 22f, 350f, 12f, 170f, 0.45f, 2500f, 0.4f, 2.1f},  // Tatooine dune
            {0.55f, 220f, 50f, 20f, 500f, 11f, 190f, 0.5f, 3200f, 0.25f, 1.7f},  // Naboo marble
            {0.45f, 340f, 58f, 11f, 2100f, 8f, 115f, 0.95f, 5000f, 0.3f, 2.7f},  // Coruscant neon
            {0.58f, 250f, 48f, 18f, 1050f, 14f, 185f, 0.75f, 3000f, 0.55f, 3.3f},// Bounty hunter
            {0.72f, 265f, 45f, 25f, 1450f, 14f, 225f, 0.7f, 4600f, 0.35f, 2.6f}  // Sith holocron
    };

    /** [kit] snare: len, t1, t2, toneAmt, toneDec, nDec, tailAmt, tailDec, hp, lp, snap, drive. */
    private static final float[][] SNARE = {
            {0.78f, 155f, 275f, 0.95f, 68f, 145f, 0.4f, 290f, 950f, 7200f, 0.65f, 2.3f},  // Korriban tomb
            {0.62f, 195f, 360f, 0.75f, 45f, 115f, 0.35f, 220f, 1800f, 12500f, 0.95f, 3.1f},// Exegol storm
            {0.65f, 175f, 315f, 0.85f, 58f, 130f, 0.35f, 230f, 1250f, 6800f, 0.6f, 2.9f}, // Malachor ash
            {0.44f, 275f, 620f, 0.65f, 28f, 75f, 0.25f, 145f, 2800f, 14500f, 0.95f, 2.4f},// Beskar forge
            {0.42f, 250f, 480f, 0.55f, 26f, 70f, 0.22f, 135f, 3400f, 15000f, 0.8f, 1.5f}, // Hoth blizzard
            {0.48f, 210f, 370f, 0.8f, 40f, 95f, 0.25f, 155f, 1700f, 9500f, 0.7f, 1.9f},   // Tatooine dune
            {0.44f, 235f, 435f, 0.7f, 32f, 80f, 0.2f, 140f, 2400f, 12200f, 0.75f, 1.5f},  // Naboo marble
            {0.36f, 315f, 610f, 0.65f, 22f, 62f, 0.16f, 105f, 3200f, 15200f, 1f, 2.6f},   // Coruscant neon
            {0.50f, 225f, 405f, 0.8f, 38f, 92f, 0.28f, 165f, 1950f, 10400f, 0.85f, 3.0f}, // Bounty hunter
            {0.52f, 245f, 520f, 0.72f, 36f, 95f, 0.28f, 180f, 2500f, 13200f, 0.9f, 2.2f}  // Sith holocron
    };

    /** [kit] clap: len, bursts, spacing, jitter, bDec, tailDec, bp, q, hi, drive. */
    private static final float[][] CLAP = {
            {0.78f, 5, 11f, 0.3f, 4.0f, 210f, 920f, 1.0f, 0.3f, 1.9f},   // Korriban tomb
            {0.72f, 5, 9f, 0.35f, 3.0f, 190f, 1250f, 1.05f, 0.5f, 2.4f}, // Exegol storm
            {0.66f, 4, 12f, 0.35f, 3.5f, 160f, 980f, 0.95f, 0.32f, 2.5f},// Malachor ash
            {0.52f, 4, 7f, 0.2f, 2.5f, 115f, 1550f, 1.15f, 0.55f, 2.0f}, // Beskar forge
            {0.58f, 3, 8f, 0.2f, 2.5f, 125f, 1750f, 1.1f, 0.6f, 1.4f},   // Hoth blizzard
            {0.56f, 3, 10f, 0.28f, 3.0f, 120f, 1150f, 1.15f, 0.35f, 1.7f},// Tatooine dune
            {0.54f, 4, 8f, 0.16f, 2.5f, 110f, 1380f, 1.2f, 0.45f, 1.4f}, // Naboo marble
            {0.46f, 4, 6f, 0.18f, 2.0f, 88f, 1650f, 1.1f, 0.58f, 2.2f},  // Coruscant neon
            {0.60f, 5, 8f, 0.3f, 2.8f, 135f, 1120f, 0.95f, 0.48f, 2.6f}, // Bounty hunter
            {0.62f, 4, 9f, 0.25f, 3.0f, 150f, 1320f, 1.15f, 0.46f, 1.9f} // Sith holocron
    };

    /** [kit] hats: scale, closedDec, openDec, bp, hp, noise, drive. */
    private static final float[][] HAT = {
            {0.92f, 30f, 380f, 7400f, 5400f, 0.32f, 1.6f},  // Korriban tomb
            {1.55f, 15f, 220f, 11200f, 8600f, 0.45f, 2.2f}, // Exegol storm
            {1.08f, 24f, 280f, 8200f, 6200f, 0.42f, 1.9f},  // Malachor ash
            {1.95f, 12f, 180f, 12800f, 9800f, 0.18f, 1.6f}, // Beskar forge
            {2.05f, 14f, 210f, 13600f, 10800f, 0.5f, 1.2f}, // Hoth blizzard
            {1.22f, 20f, 230f, 9200f, 7000f, 0.38f, 1.4f},  // Tatooine dune
            {1.48f, 15f, 195f, 10800f, 8400f, 0.28f, 1.2f}, // Naboo marble
            {1.85f, 10f, 145f, 12600f, 9800f, 0.3f, 1.7f},  // Coruscant neon
            {1.32f, 16f, 190f, 9600f, 7200f, 0.42f, 2.1f},  // Bounty hunter
            {1.68f, 14f, 225f, 11800f, 9000f, 0.24f, 1.5f}  // Sith holocron
    };

    /** [kit] 808: len, hz, glide, punch, dec, drive, h2, h3, lp. */
    private static final float[][] BASS = {
            {2.4f, 38.9f, 0f, 0.7f, 1.45f, 2.3f, 0.25f, 0.10f, 1900f}, // Korriban tomb
            {2.2f, 41.2f, 7f, 0.95f, 1.25f, 3.6f, 0.35f, 0.18f, 3100f},// Exegol storm
            {2.1f, 43.65f, 3f, 0.8f, 1.2f, 3.2f, 0.3f, 0.14f, 2200f},  // Malachor ash
            {1.6f, 49.0f, 0f, 0.95f, 0.9f, 2.6f, 0.28f, 0.12f, 3400f}, // Beskar forge
            {1.7f, 55.0f, 0f, 0.65f, 1.0f, 1.6f, 0.14f, 0.05f, 2400f}, // Hoth blizzard
            {1.9f, 46.25f, 0f, 0.75f, 1.05f, 2.0f, 0.22f, 0.08f, 2300f},// Tatooine dune
            {1.8f, 51.9f, 0f, 0.7f, 1.05f, 1.6f, 0.16f, 0.06f, 2600f}, // Naboo marble
            {1.5f, 49.0f, 12f, 1.0f, 0.85f, 2.8f, 0.3f, 0.14f, 3600f}, // Coruscant neon
            {1.9f, 43.65f, -5f, 0.95f, 1.05f, 3.5f, 0.34f, 0.18f, 2800f},// Bounty hunter
            {2.2f, 41.2f, 5f, 0.85f, 1.25f, 2.4f, 0.24f, 0.12f, 3000f} // Sith holocron
    };

    private static final float[] ANVIL = {1f, 1.48f, 2.74f, 4.2f};
    private static final float[] GONG = {1f, 1.52f, 2.07f, 2.93f};
    private static final float[] CHIME = {1f, 2.76f, 5.4f, 8.1f};
    private static final float[] CUP = {1f, 2.32f, 4.25f, 6.63f};

    private SynthArmory() {}

    static float[] render(int k, int pad) {
        k = Math.max(0, Math.min(KITS.length - 1, k));
        pad = Math.max(0, Math.min(PAD_COUNT - 1, pad));
        SynthKits.Rng r = new SynthKits.Rng(0x4A7E29D1 ^ (k * 0x9E3779B1 + pad * 0x85EBCA6B + 0x0051A7F3));
        float[] x;
        switch (pad) {
            case 0: x = kickOf(k, r); break;
            case 1: x = snareOf(k, r); break;
            case 2: x = clapOf(k, r); break;
            case 3: x = hatOf(k, r, false); break;
            case 4: x = hatOf(k, r, true); break;
            case 5: x = percOf(k, r); break;
            case 6: x = bassOf(k, r); break;
            default: x = fxOf(k, r); break;
        }
        return sanitize(x);
    }

    private static float[] kickOf(int k, SynthKits.Rng r) {
        float[] a = KICK[k];
        float[] x = SynthKits.kick(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10]);
        switch (k) {
            case 0: SynthKits.add(x, SynthKits.impact(r, a[0], 95f, 36f, 65f, 340f, 110f, 2800f, 120f, 2.0f), 0.35f); break;
            case 1: SynthKits.add(x, SynthKits.zap(r, 0.35f, 1400f, 52f, 38f, 1.5f, 2.2f, 95f, 2.0f), 0.25f); break;
            case 2: SynthKits.lowpass(x, 4200f); SynthKits.crush(x, 10, 2); break;
            case 3: SynthKits.add(x, SynthKits.metal(r, 0.32f, 920f, ANVIL, new float[]{1f, 0.55f, 0.3f, 0.15f}, new float[]{35f, 26f, 18f, 12f}, 0.12f, 1.3f), 0.12f); break;
            case 4: SynthKits.add(x, SynthKits.rim(r, 0.12f, 1600f, 3800f, 7f, 0.45f, 1.2f), 0.14f); break;
            case 8: SynthKits.crush(x, 9, 2); break;
            case 9: SynthKits.add(x, SynthKits.metal(r, 0.4f, 660f, CUP, new float[]{0.8f, 0.4f, 0.2f, 0.1f}, new float[]{55f, 40f, 24f, 14f}, 0.08f, 1.1f), 0.1f); break;
            default: break;
        }
        return x;
    }

    private static float[] snareOf(int k, SynthKits.Rng r) {
        float[] a = SNARE[k];
        float[] x = SynthKits.snare(r, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10], a[11]);
        switch (k) {
            case 0: SynthKits.add(x, SynthKits.metal(r, a[0], 330f, GONG, new float[]{0.8f, 0.5f, 0.35f, 0.2f}, new float[]{120f, 90f, 60f, 40f}, 0.15f, 1.4f), 0.2f); break;
            case 1: SynthKits.add(x, SynthKits.zap(r, 0.22f, 2200f, 180f, 20f, 1.41f, 2.5f, 65f, 1.8f), 0.22f); break;
            case 2: SynthKits.lowpass(x, 6500f); SynthKits.crush(x, 9, 2); break;
            case 3: SynthKits.add(x, SynthKits.metal(r, a[0], 1120f, ANVIL, new float[]{0.9f, 0.6f, 0.4f, 0.25f}, new float[]{75f, 55f, 38f, 24f}, 0.2f, 1.5f), 0.28f); break;
            case 4: SynthKits.add(x, SynthKits.shaker(r, 0.18f, 5f, 45f, 7500f, 15000f), 0.45f); break;
            case 5: SynthKits.add(x, SynthKits.rim(r, 0.18f, 520f, 1480f, 14f, 0.5f, 1.4f), 0.3f); break;
            case 7: SynthKits.add(x, SynthKits.clap(r, a[0], 3, 6f, 0.2f, 2.2f, 65f, 1850f, 1.1f, 0.5f, 1.8f), 0.3f); break;
            case 8: SynthKits.crush(x, 8, 2); SynthKits.add(x, SynthKits.rim(r, 0.18f, 440f, 1620f, 12f, 0.45f, 1.6f), 0.32f); break;
            case 9: SynthKits.add(x, SynthKits.metal(r, a[0], 880f, CUP, new float[]{0.8f, 0.5f, 0.35f, 0.2f}, new float[]{90f, 65f, 45f, 30f}, 0.15f, 1.3f), 0.22f); break;
            default: break;
        }
        return x;
    }

    private static float[] clapOf(int k, SynthKits.Rng r) {
        float[] a = CLAP[k];
        float[] x = SynthKits.clap(r, a[0], (int) a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9]);
        if (k == 2 || k == 8) SynthKits.crush(x, k == 2 ? 9 : 8, 2);
        if (k == 3) SynthKits.add(x, SynthKits.rim(r, 0.15f, 920f, 2450f, 10f, 0.4f, 1.4f), 0.28f);
        if (k == 5 || k == 6) SynthKits.add(x, SynthKits.block(r, 0.2f, k == 5 ? 1150f : 1480f, 22f, 1.3f), 0.22f);
        if (k == 4) SynthKits.add(x, SynthKits.shaker(r, 0.22f, 6f, 60f, 8200f, 15500f), 0.4f);
        return x;
    }

    private static float[] hatOf(int k, SynthKits.Rng r, boolean open) {
        float[] a = HAT[k];
        float len = open ? 0.95f : 0.2f;
        float dec = open ? a[2] : a[1];
        float[] x = SynthKits.hat(r, len, a[0], dec, open ? 0.28f : 0.5f, a[3], a[4], a[5], a[6]);
        if (k == 4) SynthKits.add(x, SynthKits.shaker(r, open ? 0.7f : 0.15f, open ? 12f : 4f, open ? 140f : 28f, 8500f, 15500f), 0.55f);
        if (k == 5) SynthKits.add(x, SynthKits.shaker(r, open ? 0.6f : 0.14f, open ? 10f : 4f, open ? 110f : 26f, 6200f, 13200f), 0.45f);
        if (k == 2) SynthKits.lowpass(x, 8200f);
        if (k == 8) SynthKits.crush(x, 9, 2);
        return x;
    }

    private static float[] percOf(int k, SynthKits.Rng r) {
        switch (k) {
            case 0: // Korriban tomb: deep ceremonial gong/bell
                return SynthKits.metal(r, 1.4f, 146.8f, GONG, new float[]{1f, 0.7f, 0.48f, 0.3f}, new float[]{420f, 300f, 200f, 120f}, 0.2f, 1.8f);
            case 1: // Exegol storm: high-voltage crack zap
                return SynthKits.zap(r, 0.35f, 3200f, 160f, 34f, 1.62f, 3.2f, 95f, 2.2f);
            case 2: { // Malachor ash: low charred wood/tom strike
                float[] x = SynthKits.kick(r, 0.45f, 230f, 96f, 22f, 180f, 6f, 135f, 0.45f, 1600f, 0.4f, 2.4f);
                SynthKits.lowpass(x, 3800f); SynthKits.crush(x, 9, 2); return x;
            }
            case 3: // Beskar forge: bright anvil ring
                return SynthKits.metal(r, 1.15f, 1320f, ANVIL, new float[]{1f, 0.72f, 0.45f, 0.28f}, new float[]{320f, 220f, 140f, 85f}, 0.35f, 1.7f);
            case 4: // Hoth blizzard: icy crystal chime
                return SynthKits.metal(r, 0.9f, 2112f, CHIME, new float[]{1f, 0.5f, 0.32f, 0.18f}, new float[]{210f, 140f, 85f, 50f}, 0.1f, 1.1f);
            case 5: // Tatooine dune: dry wood block + subtle rim
                float[] x = SynthKits.block(r, 0.28f, 980f, 42f, 1.6f);
                SynthKits.add(x, SynthKits.rim(r, 0.18f, 540f, 1380f, 12f, 0.4f, 1.3f), 0.35f);
                return x;
            case 6: // Naboo marble: clean harmonic cup bell
                return SynthKits.metal(r, 0.85f, 880f, CUP, new float[]{1f, 0.48f, 0.28f, 0.15f}, new float[]{220f, 150f, 95f, 55f}, 0.12f, 1.2f);
            case 7: // Coruscant neon: tight FM laser blip
                return SynthKits.zap(r, 0.22f, 2800f, 340f, 18f, 2.01f, 2.8f, 55f, 2.0f);
            case 8: // Bounty hunter: gritty industrial cowbell
                float[] c = SynthKits.cowbell(r, 0.45f, 590f, 885f, 95f, 1350f, 2.8f);
                SynthKits.crush(c, 8, 2); return c;
            default: // Sith holocron: tuned resonant chime
                return SynthKits.metal(r, 1.25f, 587.3f, CUP, new float[]{1f, 0.6f, 0.38f, 0.22f}, new float[]{340f, 240f, 150f, 90f}, 0.15f, 1.4f);
        }
    }

    private static float[] bassOf(int k, SynthKits.Rng r) {
        float[] a = BASS[k];
        float gd = a[2] != 0f ? 42f : 0f;
        float gm = a[2] != 0f ? 58f : 0f;
        float[] x = SynthKits.bass(r, a[0], a[1], a[2], gd, gm, a[3], a[4], a[5], a[6], a[7], a[8], 0.24f);
        if (k == 8) SynthKits.crush(x, 9, 2);
        return x;
    }

    private static float[] fxOf(int k, SynthKits.Rng r) {
        float[] x;
        switch (k) {
            case 0: // Korriban tomb: dark monumental boom + low gong
                x = SynthKits.impact(r, 2.1f, 82f, 29f, 95f, 760f, 360f, 4500f, 130f, 2.3f);
                SynthKits.add(x, SynthKits.metal(r, 2.1f, 73.4f, GONG, new float[]{1f, 0.65f, 0.45f, 0.25f}, new float[]{950f, 700f, 450f, 280f}, 0.15f, 1.7f), 0.45f);
                return x;
            case 1: // Exegol storm: lightning riser into crack
                x = SynthKits.sweep(r, 1.9f, 280f, 10500f, 2.2f, 90f, 660f, 0.35f, true, 1.8f);
                SynthKits.add(x, SynthKits.zap(r, 0.9f, 4600f, 110f, 75f, 1.5f, 3.0f, 220f, 2.2f), 0.35f);
                return x;
            case 2: // Malachor ash: downlifter filtered dark
                x = SynthKits.sweep(r, 1.7f, 6800f, 220f, 2.6f, 440f, 52f, 0.45f, false, 2.2f);
                SynthKits.lowpass(x, 4200f); SynthKits.crush(x, 9, 2);
                return x;
            case 3: // Beskar forge: heavy forged anvil impact
                x = SynthKits.metal(r, 1.8f, 310f, ANVIL, new float[]{1f, 0.78f, 0.56f, 0.38f}, new float[]{640f, 440f, 280f, 170f}, 0.5f, 2.2f);
                SynthKits.add(x, SynthKits.impact(r, 1.8f, 88f, 36f, 65f, 420f, 180f, 5800f, 260f, 2.2f), 0.55f);
                return x;
            case 4: // Hoth blizzard: cold whistling wind sweep
                x = SynthKits.sweep(r, 1.8f, 1200f, 8500f, 4.5f, 0f, 0f, 0f, true, 1.2f);
                SynthKits.endFade(x, 40f);
                return x;
            case 5: // Tatooine dune: twin reverse shimmer into warm zap
                x = SynthKits.hat(r, 1.1f, 1.5f, 280f, 0.2f, 6800f, 3200f, 0.55f, 1.2f);
                SynthKits.reverse(x); SynthKits.lowpass(x, 5800f); SynthKits.endFade(x, 12f);
                return x;
            case 6: // Naboo marble: clean harmonic sweep
                return SynthKits.sweep(r, 1.5f, 500f, 7500f, 1.4f, 110f, 440f, 0.4f, true, 1.2f);
            case 7: // Coruscant neon: tight cyber stutter
                return SynthKits.stutter(r);
            case 8: // Bounty hunter: gritty blaster zap
                x = SynthKits.zap(r, 0.65f, 3800f, 95f, 52f, 1.5f, 3.4f, 160f, 2.6f);
                SynthKits.crush(x, 8, 2);
                return x;
            default: // Sith holocron: saber hum & swing
                return SynthKits.saber(r);
        }
    }

    /** Guard against any NaN/Inf and softly bound peaks to [-2, 2] before SynthKits.finish(). */
    private static float[] sanitize(float[] x) {
        if (x == null || x.length == 0) return new float[64];
        for (int i = 0; i < x.length; i++) {
            float v = x[i];
            if (Float.isNaN(v) || Float.isInfinite(v)) v = 0f;
            else if (v > 2f) v = 2f;
            else if (v < -2f) v = -2f;
            x[i] = v;
        }
        return x;
    }
}
