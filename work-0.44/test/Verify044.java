package com.sith.os;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;

/**
 * Standalone verifier harness for Synthia 0.44 swarm parts.
 * Uses reflection so individual modules can be verified before all 11 files exist.
 */
public final class Verify044 {
    private static int fails = 0;
    private static int warns = 0;

    private static void fail(String msg) {
        fails++;
        System.out.println("  FAIL: " + msg);
    }

    private static void warn(String msg) {
        warns++;
        System.out.println("  WARN: " + msg);
    }

    private static void ok(String msg) {
        System.out.println("  OK: " + msg);
    }

    private static boolean hasNanOrInf(float v) {
        return Float.isNaN(v) || Float.isInfinite(v);
    }

    private static SynthPatch makePatchFromPreset(float[] q, int engineId) {
        SynthPatch p = new SynthPatch();
        p.osc2Wave = SynthPatch.SINE;
        p.osc2Level = 0f;
        p.osc2Semi = 0f;
        p.osc2Detune = 0f;
        p.osc2Pw = 0.5f;
        p.filterType = SynthPatch.LP;
        p.cutoff = q[4];
        p.resonance = q[5];
        p.filterEnv = q[6];
        p.keyTrack = 0.4f;
        p.drive = 0f;
        p.ampA = q[7];
        p.ampD = q[8];
        p.ampS = q[9];
        p.ampR = q[10];
        p.modA = 0.002f;
        p.modD = q[11];
        p.modS = 0.25f;
        p.modR = q[10];
        p.mono = q[12] > 0;
        p.glide = q[13];
        p.velToFilter = 0.35f;
        p.sidechain = 0f;
        p.gain = q[14];
        p.lfoWave = SynthPatch.SINE;
        p.lfoRate = q[15];
        p.lfoPitch = q[16];
        p.lfoCutoff = q[17];
        p.lfoAmp = 0f;
        p.lfoDelay = 0.2f;
        p.subLevel = q[18];
        p.subWave = SynthPatch.SINE;
        p.subOct = -1;
        p.engine = engineId;
        p.m1 = q[0];
        p.m2 = q[1];
        p.m3 = q[2];
        p.m4 = q[3];
        return p;
    }

    private static void testEngine(String simpleName) {
        System.out.println("=== ENGINE: " + simpleName + " ===");
        Class<?> cls;
        try {
            cls = Class.forName("com.sith.os." + simpleName);
        } catch (ClassNotFoundException e) {
            fail("Class not found: com.sith.os." + simpleName);
            return;
        }
        int mods = cls.getModifiers();
        if (!Modifier.isFinal(mods)) fail("Class is not final");
        if (!SynthTone.class.isAssignableFrom(cls)) {
            fail("Does not extend SynthTone");
            return;
        }

        // Static fields
        try {
            Field fName = cls.getDeclaredField("NAME");
            String name = (String) fName.get(null);
            if (name == null || name.trim().isEmpty()) fail("NAME is empty");
            else ok("NAME = \"" + name + "\"");

            Field fSays = cls.getDeclaredField("SAYS");
            String says = (String) fSays.get(null);
            if (says == null || says.trim().isEmpty()) fail("SAYS is empty");
            else ok("SAYS = \"" + says + "\"");

            Field fKnobs = cls.getDeclaredField("KNOBS");
            String[] knobs = (String[]) fKnobs.get(null);
            if (knobs == null || knobs.length != 4) fail("KNOBS length != 4");
            else {
                for (int i = 0; i < 4; i++) {
                    if (knobs[i] == null || knobs[i].trim().isEmpty()) fail("KNOBS[" + i + "] empty");
                }
                ok("KNOBS = [" + String.join(", ", knobs) + "]");
            }

            Field fTells = cls.getDeclaredField("TELLS");
            String[] tells = (String[]) fTells.get(null);
            if (tells == null || tells.length != 4) fail("TELLS length != 4");
            else {
                for (int i = 0; i < 4; i++) {
                    if (tells[i] == null || tells[i].trim().isEmpty()) fail("TELLS[" + i + "] empty");
                }
                ok("TELLS length 4, all non-empty");
            }

            // Duplicate check against SynthPatch.NAMES
            Set<String> existing = new HashSet<>();
            for (String s : SynthPatch.NAMES) existing.add(s.trim().toLowerCase());

            Field fPNames = cls.getDeclaredField("PRESET_NAMES");
            String[] pNames = (String[]) fPNames.get(null);
            if (pNames == null || pNames.length != 8) fail("PRESET_NAMES length != 8");
            else {
                Set<String> local = new HashSet<>();
                int dupes = 0;
                for (int i = 0; i < 8; i++) {
                    String pn = pNames[i];
                    if (pn == null || pn.trim().isEmpty()) { fail("PRESET_NAMES[" + i + "] empty"); continue; }
                    String key = pn.trim().toLowerCase();
                    if (existing.contains(key)) { fail("PRESET_NAMES[" + i + "] \"" + pn + "\" duplicates SynthPatch.NAMES"); dupes++; }
                    if (!local.add(key)) { fail("PRESET_NAMES[" + i + "] \"" + pn + "\" duplicates another preset in same class"); dupes++; }
                }
                if (dupes == 0) ok("PRESET_NAMES (8), 0 duplicates: " + String.join(", ", pNames));
            }

            Field fRole = cls.getDeclaredField("ROLE");
            int[] role = (int[]) fRole.get(null);
            if (role == null || role.length != 8) fail("ROLE length != 8");
            else {
                boolean roleOk = true;
                for (int i = 0; i < 8; i++) {
                    if (role[i] < 0 || role[i] > 3) { fail("ROLE[" + i + "]=" + role[i] + " out of 0..3"); roleOk = false; }
                }
                if (roleOk) ok("ROLE length 8, all in 0..3");
            }

            Field fPresets = cls.getDeclaredField("PRESETS");
            float[][] presets = (float[][]) fPresets.get(null);
            if (presets == null || presets.length != 8) {
                fail("PRESETS length != 8");
                return;
            }
            boolean presetsOk = true;
            for (int i = 0; i < 8; i++) {
                if (presets[i] == null || presets[i].length != 19) {
                    fail("PRESETS[" + i + "] length != 19");
                    presetsOk = false;
                } else {
                    for (int j = 0; j < 19; j++) {
                        if (hasNanOrInf(presets[i][j])) {
                            fail("PRESETS[" + i + "][" + j + "] is NaN/Inf");
                            presetsOk = false;
                        }
                    }
                }
            }
            if (!presetsOk) return;
            ok("PRESETS shape 8x19, all finite");

            // Instantiate & buffer size check
            java.lang.reflect.Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            SynthTone tone = (SynthTone) ctor.newInstance();

            int totalFloats = 0;
            Class<?> c = cls;
            while (c != null && c != Object.class) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    Object v = f.get(tone);
                    if (v instanceof float[]) totalFloats += ((float[]) v).length;
                    else if (v instanceof float[][]) {
                        for (float[] row : (float[][]) v) if (row != null) totalFloats += row.length;
                    } else if (v instanceof double[]) totalFloats += ((double[]) v).length * 2;
                }
                c = c.getSuperclass();
            }
            if (totalFloats > 4096) fail("Buffer floats per voice = " + totalFloats + " > 4096 limit!");
            else ok("Buffer floats per voice = " + totalFloats + " (<= 4096)");

            // Audio stress test: notes 12, 36, 60, 84, 120 at 48000 and 96000 Hz across all 8 presets
            int[] notes = {12, 36, 60, 84, 120};
            float[] rates = {48000f, 96000f};
            int nanCount = 0;
            float globalPeak = 0f;
            float globalRmsSum = 0f;
            int silentCases = 0;
            int hotCases = 0;
            int totalCases = 0;

            for (int pi = 0; pi < 8; pi++) {
                SynthPatch p = makePatchFromPreset(presets[pi], 1);
                for (float rate : rates) {
                    for (int note : notes) {
                        totalCases++;
                        float hz = (float) (432.0 * Math.pow(2.0, (note - 69) / 12.0));
                        float f = hz / rate;
                        tone.start(p, note, 0.9f);
                        float casePeak = 0f;
                        double sumSq = 0.0;
                        int samp = 0;
                        int chunks = (pi == 0 && note == 60) ? 200 : 100; // ~33ms..66ms
                        for (int ch = 0; ch < chunks; ch++) {
                            if (ch == 40) tone.hit(p, 0.8f);
                            float env = ch < 10 ? 1f : Math.max(0f, 1f - (ch - 10) / 80f);
                            float lfo = (float) Math.sin(ch * 0.25);
                            tone.chunk(p, f, env, lfo, 0.3f, rate);
                            for (int n = 0; n < SynthCore.N; n++) {
                                tone.next();
                                float lv = tone.l, rv = tone.r;
                                if (hasNanOrInf(lv) || hasNanOrInf(rv)) {
                                    nanCount++;
                                    continue;
                                }
                                float ap = Math.max(Math.abs(lv), Math.abs(rv));
                                if (ap > casePeak) casePeak = ap;
                                sumSq += (lv * lv + rv * rv) * 0.5;
                                samp++;
                            }
                        }
                        if (casePeak > globalPeak) globalPeak = casePeak;
                        float rms = samp > 0 ? (float) Math.sqrt(sumSq / samp) : 0f;
                        globalRmsSum += rms;
                        if (casePeak < 1e-4f) {
                            silentCases++;
                            warn("Silent case: preset=" + pi + " (" + pNames[pi] + ") note=" + note + " sr=" + (int) rate + " peak=" + casePeak);
                        }
                        if (casePeak > 4.0f) {
                            hotCases++;
                            warn("Very hot case: preset=" + pi + " (" + pNames[pi] + ") note=" + note + " sr=" + (int) rate + " peak=" + casePeak);
                        }
                    }
                }
            }
            float avgRms = totalCases > 0 ? globalRmsSum / totalCases : 0f;
            if (nanCount > 0) fail("NaN/Inf samples detected: " + nanCount);
            else ok("Audio sweep (" + totalCases + " cases: 8 presets x 5 notes x 2 rates): 0 NaN/Inf, peak=" + String.format("%.3f", globalPeak) + ", avgRMS=" + String.format("%.3f", avgRms));
            if (silentCases > 0) fail("Silent cases: " + silentCases + "/" + totalCases);
            if (globalPeak > 10.0f) fail("Exploding peak: " + globalPeak);
            else if (hotCases > 0) System.out.println("  INFO: hot cases (>4.0): " + hotCases);

            // Also test extreme knobs (all 0 and all 1)
            int extNan = 0;
            float extPeak = 0f;
            for (int mode = 0; mode < 2; mode++) {
                float mv = mode == 0 ? 0f : 1f;
                SynthPatch p = makePatchFromPreset(presets[0], 1);
                p.m1 = mv; p.m2 = mv; p.m3 = mv; p.m4 = mv;
                for (float rate : rates) {
                    for (int note : new int[]{12, 60, 120}) {
                        float f = (float) (432.0 * Math.pow(2.0, (note - 69) / 12.0) / rate);
                        tone.start(p, note, 1f);
                        for (int ch = 0; ch < 60; ch++) {
                            tone.chunk(p, f, 0.8f, 0.5f, mv, rate);
                            for (int n = 0; n < SynthCore.N; n++) {
                                tone.next();
                                if (hasNanOrInf(tone.l) || hasNanOrInf(tone.r)) extNan++;
                                else extPeak = Math.max(extPeak, Math.max(Math.abs(tone.l), Math.abs(tone.r)));
                            }
                        }
                    }
                }
            }
            if (extNan > 0) fail("Extreme knob sweep (0/1) NaN/Inf: " + extNan);
            else ok("Extreme knob sweep (m1..m4 = 0 and 1): 0 NaN/Inf, peak=" + String.format("%.3f", extPeak));

        } catch (Throwable t) {
            fail("Exception: " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void testDark() {
        System.out.println("=== EFFECTS: SynthDark ===");
        Class<?> cls;
        try {
            cls = Class.forName("com.sith.os.SynthDark");
        } catch (ClassNotFoundException e) {
            fail("Class not found: com.sith.os.SynthDark");
            return;
        }
        try {
            if (!Modifier.isFinal(cls.getModifiers())) fail("SynthDark is not final");
            int first = cls.getDeclaredField("FIRST").getInt(null);
            int count = cls.getDeclaredField("COUNT").getInt(null);
            if (first != 36) fail("FIRST=" + first + ", expected 36");
            else ok("FIRST == 36");
            if (count != 8) fail("COUNT=" + count + ", expected 8");
            else ok("COUNT == 8");

            String[] names = (String[]) cls.getDeclaredField("NAMES").get(null);
            String[] tells = (String[]) cls.getDeclaredField("TELLS").get(null);
            if (names == null || names.length != 8) fail("NAMES length != 8");
            else ok("NAMES = [" + String.join(", ", names) + "]");
            if (tells == null || tells.length != 8) fail("TELLS length != 8");
            else ok("TELLS length 8");

            java.lang.reflect.Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            Method mWant = cls.getDeclaredMethod("want", float[].class, float[].class);
            Method mRun = cls.getDeclaredMethod("run", float[].class, float[].class, double.class, float.class, float.class);
            mWant.setAccessible(true);
            mRun.setAccessible(true);

            int arrSize = first + count;
            int N = SynthCore.N;

            // 1. Bit-for-bit passthrough when all 8 knobs are 0
            Object fx0 = ctor.newInstance();
            float[] a = new float[arrSize];
            float[] all = new float[arrSize];
            boolean w0 = (Boolean) mWant.invoke(fx0, a, all);
            if (w0) fail("want() returned true when all knobs are 0");
            else ok("want() returns false at all-zero");

            float[] l = new float[N], r = new float[N];
            int[] origL = new int[N], origR = new int[N];
            for (int i = 0; i < N; i++) {
                l[i] = (float) Math.sin(i * 0.4) * 0.5f;
                r[i] = (float) Math.cos(i * 0.3) * 0.5f;
                origL[i] = Float.floatToRawIntBits(l[i]);
                origR[i] = Float.floatToRawIntBits(r[i]);
            }
            mRun.invoke(fx0, l, r, 0.0, 6000f, 108f);
            boolean bitExact = true;
            for (int i = 0; i < N; i++) {
                if (Float.floatToRawIntBits(l[i]) != origL[i] || Float.floatToRawIntBits(r[i]) != origR[i]) {
                    bitExact = false;
                    break;
                }
            }
            if (!bitExact) fail("run() modified audio when all knobs are 0 (NOT bit-for-bit passthrough!)");
            else ok("Bit-for-bit passthrough at all-zero verified");

            // 2. Test each individual effect 0..7 (indices 36..43)
            for (int idx = 0; idx < 8; idx++) {
                String nm = (names != null && idx < names.length) ? names[idx] : ("fx" + idx);
                // Silence test
                Object fxS = ctor.newInstance();
                float[] as = new float[arrSize], alls = new float[arrSize];
                as[first + idx] = 0.8f;
                boolean ws = (Boolean) mWant.invoke(fxS, as, alls);
                if (!ws) fail(nm + " (" + (first + idx) + "): want() false when knob=0.8");

                int sNan = 0;
                float sPeak = 0f;
                for (int b = 0; b < 60; b++) {
                    float[] zl = new float[N], zr = new float[N];
                    mRun.invoke(fxS, zl, zr, (double) (b * N), 6000f, 108f);
                    for (int i = 0; i < N; i++) {
                        if (hasNanOrInf(zl[i]) || hasNanOrInf(zr[i])) sNan++;
                        else sPeak = Math.max(sPeak, Math.max(Math.abs(zl[i]), Math.abs(zr[i])));
                    }
                }
                if (sNan > 0) fail(nm + ": NaN/Inf on silence: " + sNan);
                if (sPeak > 1e-4f) fail(nm + ": silence did NOT stay silence! peak=" + sPeak);

                // Non-silent signal test
                Object fx = ctor.newInstance();
                float[] ax = new float[arrSize], allx = new float[arrSize];
                ax[first + idx] = 0.75f;
                mWant.invoke(fx, ax, allx);
                int nan = 0;
                float peak = 0f, maxDiff = 0f;
                double sumSq = 0.0;
                int samp = 0;
                for (int b = 0; b < 400; b++) {
                    float[] sl = new float[N], sr = new float[N];
                    float[] il = new float[N], ir = new float[N];
                    for (int i = 0; i < N; i++) {
                        int t = b * N + i;
                        float sig = (float) (0.35 * Math.sin(2 * Math.PI * 110 * t / 48000.0)
                                + 0.2 * Math.sin(2 * Math.PI * 440 * t / 48000.0)
                                + ((t % 6000 == 0) ? 0.45 : 0.0));
                        sl[i] = il[i] = sig;
                        sr[i] = ir[i] = sig * 0.9f;
                    }
                    mRun.invoke(fx, sl, sr, (double) ((b * N) % 24000), 6000f, 108f);
                    for (int i = 0; i < N; i++) {
                        if (hasNanOrInf(sl[i]) || hasNanOrInf(sr[i])) { nan++; continue; }
                        float ap = Math.max(Math.abs(sl[i]), Math.abs(sr[i]));
                        if (ap > peak) peak = ap;
                        maxDiff = Math.max(maxDiff, Math.max(Math.abs(sl[i] - il[i]), Math.abs(sr[i] - ir[i])));
                        sumSq += (sl[i] * sl[i] + sr[i] * sr[i]) * 0.5;
                        samp++;
                    }
                }
                float rms = samp > 0 ? (float) Math.sqrt(sumSq / samp) : 0f;
                if (nan > 0) fail(nm + ": NaN/Inf on signal: " + nan);
                else if (maxDiff < 1e-4f) fail(nm + ": did NOT modify signal (maxDiff=" + maxDiff + ")");
                else if (peak > 12f) fail(nm + ": exploding peak=" + peak);
                else ok(String.format("%d %s: silPeak=%.1e, sigPeak=%.3f, RMS=%.3f, maxDiff=%.3f", (first + idx), nm, sPeak, peak, rms, maxDiff));
            }
        } catch (Throwable t) {
            fail("Exception: " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void testArmory() {
        System.out.println("=== KITS: SynthArmory ===");
        Class<?> cls;
        try {
            cls = Class.forName("com.sith.os.SynthArmory");
        } catch (ClassNotFoundException e) {
            fail("Class not found: com.sith.os.SynthArmory");
            return;
        }
        try {
            String[] kits = (String[]) cls.getDeclaredField("KITS").get(null);
            if (kits == null || kits.length != 10) {
                fail("KITS length != 10");
                return;
            }
            Set<String> existing = new HashSet<>();
            for (String s : SynthKits.KITS) existing.add(s.trim().toLowerCase());
            Set<String> local = new HashSet<>();
            int dupes = 0;
            for (int i = 0; i < 10; i++) {
                String kn = kits[i];
                if (kn == null || kn.trim().isEmpty()) { fail("KITS[" + i + "] empty"); continue; }
                String key = kn.trim().toLowerCase();
                if (existing.contains(key)) { fail("KITS[" + i + "] \"" + kn + "\" duplicates SynthKits.KITS"); dupes++; }
                if (!local.add(key)) { fail("KITS[" + i + "] \"" + kn + "\" duplicates another kit in SynthArmory"); dupes++; }
            }
            if (dupes == 0) ok("KITS (10), 0 duplicates: " + String.join(", ", kits));

            Method mRender = cls.getDeclaredMethod("render", int.class, int.class);
            mRender.setAccessible(true);

            int total = 0, nanTotal = 0, nonDet = 0, silent = 0;
            float maxPeak = 0f, minPeak = Float.MAX_VALUE;
            for (int k = 0; k < 10; k++) {
                StringBuilder row = new StringBuilder();
                row.append(String.format("  kit %d (%-16s): ", k, kits[k]));
                for (int pad = 0; pad < 8; pad++) {
                    total++;
                    float[] a = (float[]) mRender.invoke(null, k, pad);
                    float[] b = (float[]) mRender.invoke(null, k, pad);
                    if (a == null || a.length == 0) { fail("kit " + k + " pad " + pad + " empty"); continue; }
                    if (a.length > 48000 * 3) fail("kit " + k + " pad " + pad + " too long: " + a.length);
                    if (b == null || a.length != b.length) { fail("kit " + k + " pad " + pad + " non-deterministic length"); nonDet++; }
                    else {
                        for (int i = 0; i < a.length; i++) {
                            if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) {
                                fail("kit " + k + " pad " + pad + " non-deterministic sample at " + i);
                                nonDet++;
                                break;
                            }
                        }
                    }
                    float pk = 0f;
                    double sq = 0.0;
                    int nan = 0;
                    for (float v : a) {
                        if (hasNanOrInf(v)) nan++;
                        else {
                            float av = Math.abs(v);
                            if (av > pk) pk = av;
                            sq += v * v;
                        }
                    }
                    nanTotal += nan;
                    if (nan > 0) fail("kit " + k + " pad " + pad + " NaN/Inf=" + nan);
                    if (pk < 1e-3f) { fail("kit " + k + " pad " + pad + " silent (peak=" + pk + ")"); silent++; }
                    if (pk > maxPeak) maxPeak = pk;
                    if (pk < minPeak) minPeak = pk;
                    float rms = (float) Math.sqrt(sq / a.length);
                    row.append(String.format("p%d:%.2f/%.2f ", pad, pk, rms));
                }
                System.out.println(row);
            }
            if (nanTotal == 0 && nonDet == 0 && silent == 0) {
                ok(String.format("All %d kit-pads: 0 NaN/Inf, deterministic, peak range %.3f..%.3f", total, minPeak, maxPeak));
            }
        } catch (Throwable t) {
            fail("Exception: " + t);
            t.printStackTrace(System.out);
        }
    }

    public static void main(String[] args) {
        for (String a : args) {
            if (a.equals("dark")) testDark();
            else if (a.equals("armory")) testArmory();
            else testEngine(a);
        }
        System.out.println("SUMMARY: fails=" + fails + " warns=" + warns);
        if (fails > 0) System.exit(1);
    }
}
