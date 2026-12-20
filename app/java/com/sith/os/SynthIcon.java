package com.sith.os;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import java.util.HashMap;
import java.util.Map;

/** Synthia's icons: SVG path data on a 24 grid, drawn as round strokes, so they stay sharp at any size. */
final class SynthIcon extends Drawable {
    private static final Map<String, String> SVG = new HashMap<>();
    static {
        String[][] a = {
                {"play", "M7 4.5L19 12L7 19.5Z"},
                {"pause", "M8 5V19M16 5V19"},
                {"stop", "M6 6H18V18H6Z"},
                {"record", "M12 5A7 7 0 1 1 11.99 5Z"},
                {"back", "M15 5L8 12L15 19"},
                {"next", "M9 5L16 12L9 19"},
                {"previous", "M15 5L8 12L15 19"},
                {"undo", "M9 5L4 10L9 15M4 10H14A6 6 0 0 1 14 22H8"},
                {"redo", "M15 7L20 12L15 17M20 12H10"},
                {"close", "M6 6L18 18M18 6L6 18"},
                {"plus", "M12 5V19M5 12H19"},
                {"minus", "M5 12H19"},
                {"gear", "M12 8.5A3.5 3.5 0 1 1 11.99 8.5ZM12 2V5M12 19V22M2 12H5M19 12H22M4.9 4.9L7 7M17 17L19.1 19.1M4.9 19.1L7 17M17 7L19.1 4.9"},
                {"piano", "M3 5H21V19H3ZM8 5V19M13 5V19M18 5V19M6.5 5V12H9.5V5M16.5 5V12H19.5V5"},
                {"drum", "M4 9A8 3 0 1 0 20 9A8 3 0 1 0 4 9ZM4 9V16A8 3 0 0 0 20 16V9M8 3L11 8M16 3L13 8"},
                {"knob", "M12 5A7 7 0 1 1 11.99 5ZM12 12L16 8M5 19L3 21M19 19L21 21"},
                {"mixer", "M6 3V21M12 3V21M18 3V21M3.5 8H8.5M9.5 15H14.5M15.5 10H20.5"},
                {"wave", "M2 12H5L7 6L10 18L13 4L16 20L18 12H22"},
                {"eq", "M3 16C6 16 7 8 10 8S14 15 17 15S20 10 21 10M3 20H21"},
                {"fx", "M5 4H12M5 4V20M5 12H10M14 9L20 19M20 9L14 19"},
                {"curve", "M4 17A2 2 0 1 1 3.99 17ZM12 5A2 2 0 1 1 11.99 5ZM20 13A2 2 0 1 1 19.99 13ZM5.4 17.4L10.9 8.7M13.6 8.2L18.6 13.6"},
                {"rise", "M3 20H7L19 5M12 5H19V12"},
                {"fall", "M3 4H7L19 19M12 19H19V12"},
                {"dip", "M3 5H6L12 19L18 5H21"},
                {"pulse", "M3 19L9 5V19L15 5V19L21 5V19"},
                {"tracks", "M3 5H14M3 12H20M3 19H10M17 3V7M17 17V21"},
                {"beat", "M3 4H8V9H3ZM10 4H15V9H10ZM17 4H21V9H17ZM3 11H8V16H3ZM17 11H21V16H17ZM10 18H15V21H10Z"},
                {"keys", "M3 5H21V19H3ZM8 5V19M13 5V19M18 5V19"},
                {"master", "M12 3L14.6 8.6L20.6 9.3L16.1 13.4L17.4 19.4L12 16.4L6.6 19.4L7.9 13.4L3.4 9.3L9.4 8.6Z"},
                {"orb", "M12 3A9 9 0 1 1 11.99 3ZM3 12C6 15 18 15 21 12M12 3C9 6 9 18 12 21"},
                {"hex", "M12 2L20.7 7V17L12 22L3.3 17V7ZM12 8L15.5 10V14L12 16L8.5 14V10Z"},
                {"loop", "M4 12A8 8 0 0 1 18 6.5M20 12A8 8 0 0 1 6 17.5M18 2.5V6.5H14M6 21.5V17.5H10"},
                {"sparkle", "M12 2L14 10L22 12L14 14L12 22L10 14L2 12L10 10Z"},
                {"zoomin", "M10.5 4A6.5 6.5 0 1 1 10.49 4ZM15.5 15.5L21 21M10.5 7.5V13.5M7.5 10.5H13.5"},
                {"zoomout", "M10.5 4A6.5 6.5 0 1 1 10.49 4ZM15.5 15.5L21 21M7.5 10.5H13.5"},
                {"metronome", "M8 21L10.5 3H13.5L16 21ZM6 21H18M12 15L18 6"},
                {"save", "M5 3H17L21 7V21H3V5ZM7 3V9H15V3M7 21V14H17V21"},
                {"folder", "M3 6H10L12 8H21V19H3Z"},
                {"share", "M18 3A3 3 0 1 1 17.99 3ZM6 9A3 3 0 1 1 5.99 9ZM18 15A3 3 0 1 1 17.99 15ZM8.6 10.5L15.4 7.5M8.6 13.5L15.4 16.5"},
                {"trash", "M4 7H20M9 7V4H15V7M6 7L7 21H17L18 7M10 11V17M14 11V17"},
                {"edit", "M4 20H8L19 9L15 5L4 16ZM13 7L17 11"},
                {"grid", "M4 4H10V10H4ZM14 4H20V10H14ZM4 14H10V20H4ZM14 14H20V20H14Z"},
                {"dots", "M5 12H5.01M12 12H12.01M19 12H19.01"},
                {"bolt", "M13 2L4 14H12L11 22L20 10H12Z"},
                {"font", "M4 20L10 4H12L18 20M6.5 14H15.5"},
                {"palette", "M12 3A9 9 0 1 0 12 21C13.5 21 14 20 13.5 18.5C13 17 14 16 15.5 16H18A3 3 0 0 0 21 13C21 7.5 17 3 12 3ZM7.5 11H7.51M10 7H10.01M15 7H15.01"},
                {"speaker", "M4 9H8L13 5V19L8 15H4ZM16 9A4 4 0 0 1 16 15M18.5 6.5A8 8 0 0 1 18.5 17.5"},
                {"hand", "M8 13V5A1.5 1.5 0 0 1 11 5V11M11 10V3.5A1.5 1.5 0 0 1 14 3.5V11M14 10V5A1.5 1.5 0 0 1 17 5V14A7 7 0 0 1 10 21C7 21 5 19 4 16L3 13A1.5 1.5 0 0 1 6 12L8 15"},
                {"clock", "M12 3A9 9 0 1 1 11.99 3ZM12 7V12L15 14"},
                {"magnet", "M6 3V12A6 6 0 0 0 18 12V3M6 3H10V12A2 2 0 0 0 14 12V3H18M6 7H10M14 7H18"},
                {"move", "M12 3V21M3 12H21M12 3L9 6M12 3L15 6M12 21L9 18M12 21L15 18M3 12L6 9M3 12L6 15M21 12L18 9M21 12L18 15"},
                {"cut", "M6 6A3 3 0 1 1 5.99 6ZM6 18A3 3 0 1 1 5.99 18ZM8.5 7.5L20 18M8.5 16.5L20 6"},
                {"copy", "M8 8H20V20H8ZM4 16V4H16"},
                {"sliders", "M4 6H14M18 6H20M4 12H8M12 12H20M4 18H16M20 18H20.01M14 4V8M8 10V14M16 16V20"},
                {"music", "M9 18V5L20 3V16M9 18A3 3 0 1 1 8.99 18ZM20 16A3 3 0 1 1 19.99 16Z"},
                {"space", "M12 10A2 2 0 1 1 11.99 10ZM7.5 7A7 7 0 0 0 7.5 17M16.5 7A7 7 0 0 1 16.5 17M4.5 4A11 11 0 0 0 4.5 20M19.5 4A11 11 0 0 1 19.5 20"},
                {"filter", "M3 7H9C14 7 14 19 20 19M3 20H21"},
                {"harp", "M5 21V4C10 3 14 6 20 5V9L8 21ZM9 5V19M13 6V15M17 6V11"},
                {"storm", "M6 14A5 5 0 0 1 7 4.5A6 6 0 0 1 18 7A4 4 0 0 1 18 14M12 10L8 17H13L10 22"},
                {"wheel", "M12 3A9 9 0 1 1 11.99 3ZM12 9A3 3 0 1 1 11.99 9ZM12 3V9M12 15V21M3 12H9M15 12H21"},
                {"saber", "M4 20L7 17M7 17L19 5L20 6L8 18ZM5 16L8 19"},
        };
        for (String[] x : a) SVG.put(x[0], x[1]);
    }
    private static final Map<String, Path> CACHE = new HashMap<>();
    static boolean has(String id) { return SVG.containsKey(id); }
    private static Path path(String id) {
        Path p = CACHE.get(id); if (p != null) return p; p = parse(SVG.containsKey(id) ? SVG.get(id) : SVG.get("dots")); CACHE.put(id, p); return p;
    }

    private final Path path; private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG); private final boolean fill;
    SynthIcon(String id, int color) { path = path(id); pen.setColor(color); pen.setStyle(Paint.Style.STROKE); pen.setStrokeCap(Paint.Cap.ROUND); pen.setStrokeJoin(Paint.Join.ROUND); pen.setStrokeWidth(2.1f); fill = id.equals("play") || id.equals("record") || id.equals("stop") || id.equals("sparkle") || id.equals("bolt"); }
    SynthIcon tint(int color) { pen.setColor(color); invalidateSelf(); return this; }
    @Override public void draw(Canvas k) {
        android.graphics.Rect b = getBounds(); float s = Math.min(b.width(), b.height()) / 24f; k.save(); k.translate(b.exactCenterX() - 12 * s, b.exactCenterY() - 12 * s); k.scale(s, s);
        if (fill) { pen.setStyle(Paint.Style.FILL_AND_STROKE); k.drawPath(path, pen); pen.setStyle(Paint.Style.STROKE); } else k.drawPath(path, pen); k.restore();
    }
    @Override public void setAlpha(int a) { pen.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { pen.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /** Draws an icon straight onto a canvas, centred, size px across. */
    static void draw(Canvas k, String id, float cx, float cy, float size, int color, Paint pen) {
        Path p = path(id); float s = size / 24f; pen.setColor(color); pen.setStyle(Paint.Style.STROKE); pen.setStrokeWidth(2.1f); pen.setStrokeCap(Paint.Cap.ROUND); pen.setStrokeJoin(Paint.Join.ROUND); k.save(); k.translate(cx - 12 * s, cy - 12 * s); k.scale(s, s); k.drawPath(p, pen); k.restore();
    }

    // ---------------------------------------------------------------- a small SVG path reader: M L H V C S Q A Z, absolute and relative

    static Path parse(String d) {
        Path p = new Path(); int i = 0, n = d.length(); char cmd = 'M'; float x = 0, y = 0, sx = 0, sy = 0, cx2 = 0, cy2 = 0; float[] v = new float[7];
        while (i < n) {
            char ch = d.charAt(i); if (Character.isLetter(ch)) { cmd = ch; i++; if (ch == 'Z' || ch == 'z') { p.close(); x = sx; y = sy; } continue; }
            if (ch == ' ' || ch == ',') { i++; continue; }
            int need = "MmLlTt".indexOf(cmd) >= 0 ? 2 : "HhVv".indexOf(cmd) >= 0 ? 1 : "CcSsQq".indexOf(cmd) >= 0 ? ("Cc".indexOf(cmd) >= 0 ? 6 : 4) : "Aa".indexOf(cmd) >= 0 ? 7 : 0;
            if (need == 0) { i++; continue; }
            for (int k = 0; k < need; k++) { int[] at = {i}; v[k] = num(d, at); i = at[0]; }
            boolean rel = Character.isLowerCase(cmd); float ox = rel ? x : 0, oy = rel ? y : 0;
            switch (Character.toUpperCase(cmd)) {
                case 'M': x = v[0] + ox; y = v[1] + oy; p.moveTo(x, y); sx = x; sy = y; cmd = rel ? 'l' : 'L'; break;
                case 'L': x = v[0] + ox; y = v[1] + oy; p.lineTo(x, y); break;
                case 'H': x = v[0] + (rel ? x : 0); p.lineTo(x, y); break;
                case 'V': y = v[0] + (rel ? y : 0); p.lineTo(x, y); break;
                case 'C': p.cubicTo(v[0] + ox, v[1] + oy, v[2] + ox, v[3] + oy, v[4] + ox, v[5] + oy); cx2 = v[2] + ox; cy2 = v[3] + oy; x = v[4] + ox; y = v[5] + oy; break;
                case 'S': { float ax = 2 * x - cx2, ay = 2 * y - cy2; p.cubicTo(ax, ay, v[0] + ox, v[1] + oy, v[2] + ox, v[3] + oy); cx2 = v[0] + ox; cy2 = v[1] + oy; x = v[2] + ox; y = v[3] + oy; break; }
                case 'Q': p.quadTo(v[0] + ox, v[1] + oy, v[2] + ox, v[3] + oy); x = v[2] + ox; y = v[3] + oy; break;
                case 'A': arc(p, x, y, v[0], v[1], v[2], v[3] != 0, v[4] != 0, v[5] + ox, v[6] + oy); x = v[5] + ox; y = v[6] + oy; break;
                default: break;
            }
        }
        return p;
    }
    private static float num(String d, int[] at) {
        int i = at[0], n = d.length(); while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++; int s = i;
        if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++; boolean dot = false;
        while (i < n) { char c = d.charAt(i); if (Character.isDigit(c)) i++; else if (c == '.' && !dot) { dot = true; i++; } else break; }
        at[0] = i; return i > s ? Float.parseFloat(d.substring(s, i)) : 0;
    }
    /** An SVG elliptical arc as cubic curves (from the SVG implementation notes, F.6). */
    private static void arc(Path p, float x0, float y0, float rx, float ry, float rot, boolean large, boolean sweep, float x1, float y1) {
        if (rx == 0 || ry == 0) { p.lineTo(x1, y1); return; }
        double phi = Math.toRadians(rot), cs = Math.cos(phi), sn = Math.sin(phi), dx = (x0 - x1) / 2.0, dy = (y0 - y1) / 2.0, x1p = cs * dx + sn * dy, y1p = -sn * dx + cs * dy;
        double rX = Math.abs(rx), rY = Math.abs(ry), lam = x1p * x1p / (rX * rX) + y1p * y1p / (rY * rY); if (lam > 1) { rX *= Math.sqrt(lam); rY *= Math.sqrt(lam); }
        double num = rX * rX * rY * rY - rX * rX * y1p * y1p - rY * rY * x1p * x1p, den = rX * rX * y1p * y1p + rY * rY * x1p * x1p, co = Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
        double cxp = co * rX * y1p / rY, cyp = -co * rY * x1p / rX, cx = cs * cxp - sn * cyp + (x0 + x1) / 2.0, cy = sn * cxp + cs * cyp + (y0 + y1) / 2.0;
        double t1 = Math.atan2((y1p - cyp) / rY, (x1p - cxp) / rX), dt = Math.atan2((-y1p - cyp) / rY, (-x1p - cxp) / rX) - t1;
        if (sweep && dt < 0) dt += 2 * Math.PI; else if (!sweep && dt > 0) dt -= 2 * Math.PI;
        int segs = (int) Math.ceil(Math.abs(dt) / (Math.PI / 2)); double step = dt / segs, k = 4.0 / 3 * Math.tan(step / 4);
        for (int i = 0; i < segs; i++) {
            double a = t1 + i * step, b = a + step, ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b);
            double ex1 = ca - k * sa, ey1 = sa + k * ca, ex2 = cb + k * sb, ey2 = sb - k * cb;
            p.cubicTo((float) (cx + rX * (cs * ex1) - rY * (sn * ey1)), (float) (cy + rX * (sn * ex1) + rY * (cs * ey1)), (float) (cx + rX * (cs * ex2) - rY * (sn * ey2)), (float) (cy + rX * (sn * ex2) + rY * (cs * ey2)), (float) (cx + rX * (cs * cb) - rY * (sn * sb)), (float) (cy + rX * (sn * cb) + rY * (cs * sb)));
        }
    }
}
