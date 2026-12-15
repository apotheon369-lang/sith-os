package com.sith.os;

/**
 * Twelve drum kits of eight pads. Every hit is synthesized offline in plain Java at 48 kHz:
 * no sample files, deterministic noise (the same kit and pad always give the same samples),
 * at most 2.5 s a hit. render() allocates and computes, so call it off the audio thread.
 */
final class SynthKits {
    static final String[] KITS = {"Classic 808", "Modern trap", "Drill", "Phonk", "Boom bap", "House",
            "Techno", "Industrial", "Lo-fi", "Cinematic", "Glitch", "Sith"};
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
    static float[] render(int kit, int pad) {
        kit = Math.max(0, Math.min(KITS.length - 1, kit));
        pad = Math.max(0, Math.min(PADS.length - 1, pad));
        Rng r = new Rng(0x5EED1234 ^ (kit * 0x9E3779B1 + pad * 0x85EBCA6B + 0x1234567));
        float[] x;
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

    // ---------------------------------------------------------------- voices

    /**
     * Pitch-swept sine kick: f0 to f1 Hz (sweep tau ms), plus a zap chirp (Hz, 2.5 ms), held then
     * decaying (tau ms), a band-passed noise click, a second-harmonic knock, and saturation.
     */
    private static float[] kick(Rng r, float len, float f0, float f1, float sweep, float zap, float holdMs,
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
    private static float[] bass(Rng r, float len, float hz, float glide, float glideDelay, float glideMs,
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
    private static float[] snare(Rng r, float len, float t1, float t2, float toneAmt, float toneDec, float nDec,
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
    private static float[] clap(Rng r, float len, int bursts, float spacing, float jitter, float bDec, float tailDec,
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
    private static float[] hat(Rng r, float len, float scale, float dec, float fast, float bp, float hp,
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
    private static float[] cowbell(Rng r, float len, float f1, float f2, float dec, float bp, float drive) {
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
    private static float[] rim(Rng r, float len, float f1, float f2, float dec, float noise, float drive) {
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
    private static float[] shaker(Rng r, float len, float att, float dec, float hp, float lp) {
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
    private static float[] block(Rng r, float len, float f, float dec, float drive) {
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
    private static float[] metal(Rng r, float len, float f, float[] ratio, float[] amp, float[] dec,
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
    private static float[] zap(Rng r, float len, float f0, float f1, float sweep, float ratio, float idx,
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
    private static float[] sweep(Rng r, float len, float c0, float c1, float q, float t0, float t1, float tone,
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
    private static float[] impact(Rng r, float len, float b0, float b1, float bSweep, float bDec, float nDec,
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
    private static float[] scratch(Rng r) {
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
    private static float[] stutter(Rng r) {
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
    private static float[] saber(Rng r) {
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
    private static float[] finish(float[] x, float level) {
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
    private static void room(float[] x, float dry, float wet, float size, float damp, float hpHz) {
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
    private static void crush(float[] x, int bits, int hold) {
        norm(x);
        float q = (float) (1 << (bits - 1)), h = 0;
        if (hold < 1) hold = 1;
        for (int i = 0; i < x.length; i++) {
            if (i % hold == 0) h = Math.round(x[i] * q) / q;
            x[i] = h;
        }
    }

    private static void lowpass(float[] x, float hz) {
        Svf f = new Svf().set(hz, 0.707f);
        for (int i = 0; i < x.length; i++) { f.run(x[i]); x[i] = f.lp; }
    }

    private static void norm(float[] x) {
        float p = 0;
        for (float v : x) p = Math.max(p, Math.abs(v));
        if (p > 1e-9f) { float g = 1f / p; for (int i = 0; i < x.length; i++) x[i] *= g; }
    }

    private static void add(float[] dst, float[] src, float gain) {
        int n = Math.min(dst.length, src.length);
        for (int i = 0; i < n; i++) dst[i] += src[i] * gain;
    }

    private static void reverse(float[] x) {
        for (int i = 0, j = x.length - 1; i < j; i++, j--) { float t = x[i]; x[i] = x[j]; x[j] = t; }
    }

    private static void endFade(float[] x, float ms) {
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
    private static final class Rng {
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
