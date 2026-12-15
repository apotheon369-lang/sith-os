package com.sith.os;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import java.util.HashMap;
import java.util.Map;

/** Crisp rounded line icons on a 24-unit grid, built once and scaled to bounds. */
final class Glyph extends Drawable {
    private static final float GRID = 24f;
    private static final float STROKE = 1.8f;
    private static final Map<String, Path> CACHE = new HashMap<>();
    private static final Path DIAMOND = buildDiamond();

    private final Path base;
    private final Path drawn = new Path();
    private final Matrix matrix = new Matrix();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int baseColor;
    private int baseAlpha;
    private int alpha = 255;

    Glyph(String id, int color) {
        this.base = pathFor(id);
        this.baseColor = color;
        this.baseAlpha = Color.alpha(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
        paint.setStrokeWidth(STROKE);
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        int w = bounds.width(), h = bounds.height();
        if (w <= 0 || h <= 0) {
            drawn.reset();
            return;
        }
        float size = Math.min(w, h);
        float scale = size / GRID;
        matrix.setScale(scale, scale);
        matrix.postTranslate(bounds.left + (w - size) * 0.5f, bounds.top + (h - size) * 0.5f);
        base.transform(matrix, drawn);
        paint.setStrokeWidth(STROKE * scale);
    }

    @Override
    public void draw(Canvas canvas) {
        if (getBounds().isEmpty()) return;
        canvas.drawPath(drawn, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = Math.max(0, Math.min(255, alpha));
        paint.setAlpha((baseAlpha * this.alpha + 127) / 255);
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public void setTint(int tintColor) {
        applyColor(tintColor);
    }

    @Override
    public void setTintList(ColorStateList tint) {
        applyColor(tint == null ? baseColor : tint.getColorForState(getState(), baseColor));
    }

    private void applyColor(int color) {
        baseAlpha = Color.alpha(color);
        paint.setColor(color);
        paint.setAlpha((baseAlpha * alpha + 127) / 255);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.max(24, T.dp(24));
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.max(24, T.dp(24));
    }

    private static Path pathFor(String id) {
        if (id == null || id.isEmpty()) return DIAMOND;
        synchronized (CACHE) {
            Path p = CACHE.get(id);
            if (p != null) return p;
            p = build(id);
            if (p == null) return DIAMOND;
            CACHE.put(id, p);
            return p;
        }
    }

    private static void line(Path p, float x1, float y1, float x2, float y2) {
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
    }

    private static void dot(Path p, float x, float y) {
        p.moveTo(x, y);
        p.lineTo(x + 0.01f, y);
    }

    private static void rays(Path p, float r0, float r1) {
        for (int i = 0; i < 8; i++) {
            double a = i * (Math.PI / 4.0);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            line(p, 12f + r0 * c, 12f + r0 * s, 12f + r1 * c, 12f + r1 * s);
        }
    }

    private static Path buildDiamond() {
        Path p = new Path();
        p.moveTo(12f, 3.5f);
        p.lineTo(20.5f, 12f);
        p.lineTo(12f, 20.5f);
        p.lineTo(3.5f, 12f);
        p.close();
        return p;
    }

    private static Path build(String id) {
        Path p = new Path();
        switch (id) {
            case "torch":
                p.moveTo(7.5f, 3.5f);
                p.lineTo(16.5f, 3.5f);
                p.lineTo(16.5f, 7f);
                p.lineTo(14.5f, 10.5f);
                p.lineTo(14.5f, 19.5f);
                p.quadTo(14.5f, 20.5f, 13.5f, 20.5f);
                p.lineTo(10.5f, 20.5f);
                p.quadTo(9.5f, 20.5f, 9.5f, 19.5f);
                p.lineTo(9.5f, 10.5f);
                p.lineTo(7.5f, 7f);
                p.close();
                line(p, 7.8f, 7f, 16.2f, 7f);
                line(p, 12f, 13.5f, 12f, 15.5f);
                return p;

            case "wifi":
                p.addArc(-1f, 6f, 25f, 32f, 225f, 90f);
                p.addArc(3.5f, 10.5f, 20.5f, 27.5f, 225f, 90f);
                p.addArc(7.8f, 14.8f, 16.2f, 23.2f, 225f, 90f);
                dot(p, 12f, 19f);
                return p;

            case "bluetooth":
                p.moveTo(6.5f, 7.5f);
                p.lineTo(17.5f, 16.5f);
                p.lineTo(12f, 21f);
                p.lineTo(12f, 3f);
                p.lineTo(17.5f, 7.5f);
                p.lineTo(6.5f, 16.5f);
                return p;

            case "data":
                line(p, 8f, 19f, 8f, 5f);
                p.moveTo(4.5f, 8.5f);
                p.lineTo(8f, 5f);
                p.lineTo(11.5f, 8.5f);
                line(p, 16f, 5f, 16f, 19f);
                p.moveTo(12.5f, 15.5f);
                p.lineTo(16f, 19f);
                p.lineTo(19.5f, 15.5f);
                return p;

            case "airplane":
                p.moveTo(12f, 3f);
                p.lineTo(13.5f, 8.5f);
                p.lineTo(20.5f, 13.5f);
                p.lineTo(20.5f, 15.5f);
                p.lineTo(13.5f, 13.5f);
                p.lineTo(13.5f, 18f);
                p.lineTo(16.5f, 20f);
                p.lineTo(16.5f, 21.5f);
                p.lineTo(12f, 20f);
                p.lineTo(7.5f, 21.5f);
                p.lineTo(7.5f, 20f);
                p.lineTo(10.5f, 18f);
                p.lineTo(10.5f, 13.5f);
                p.lineTo(3.5f, 15.5f);
                p.lineTo(3.5f, 13.5f);
                p.lineTo(10.5f, 8.5f);
                p.close();
                return p;

            case "sound":
                p.moveTo(11f, 5.5f);
                p.lineTo(6.5f, 9.2f);
                p.lineTo(3.5f, 9.2f);
                p.lineTo(3.5f, 14.8f);
                p.lineTo(6.5f, 14.8f);
                p.lineTo(11f, 18.5f);
                p.close();
                p.addArc(7f, 7.5f, 16f, 16.5f, -45f, 90f);
                p.addArc(3f, 3.5f, 20f, 20.5f, -45f, 90f);
                return p;

            case "dnd":
                p.addCircle(12f, 12f, 8.5f, Path.Direction.CW);
                line(p, 8f, 12f, 16f, 12f);
                return p;

            case "rotate":
                p.addArc(4.2f, 4.2f, 19.8f, 19.8f, 35f, 290f);
                p.moveTo(18.4f, 3.8f);
                p.lineTo(18.4f, 7.5f);
                p.lineTo(14.7f, 7.5f);
                return p;

            case "location":
                p.arcTo(5.5f, 3f, 18.5f, 16f, 150f, 240f, true);
                p.lineTo(12f, 21f);
                p.close();
                p.addCircle(12f, 9.5f, 2.3f, Path.Direction.CW);
                return p;

            case "battery":
                p.addRoundRect(2.5f, 7f, 19f, 17f, 2.2f, 2.2f, Path.Direction.CW);
                line(p, 21.5f, 10f, 21.5f, 14f);
                line(p, 6.5f, 10f, 6.5f, 14f);
                line(p, 10.5f, 10f, 10.5f, 14f);
                return p;

            case "search":
                p.addCircle(10.5f, 10.5f, 6.5f, Path.Direction.CW);
                line(p, 15.1f, 15.1f, 20.5f, 20.5f);
                return p;

            case "gear":
                p.addCircle(12f, 12f, 3f, Path.Direction.CW);
                p.addCircle(12f, 12f, 6.2f, Path.Direction.CW);
                rays(p, 6.2f, 9f);
                return p;

            case "close":
                line(p, 5.5f, 5.5f, 18.5f, 18.5f);
                line(p, 18.5f, 5.5f, 5.5f, 18.5f);
                return p;

            case "back":
                line(p, 19f, 12f, 5f, 12f);
                p.moveTo(11f, 6f);
                p.lineTo(5f, 12f);
                p.lineTo(11f, 18f);
                return p;

            case "plus":
                line(p, 12f, 5f, 12f, 19f);
                line(p, 5f, 12f, 19f, 12f);
                return p;

            case "minus":
                line(p, 5f, 12f, 19f, 12f);
                return p;

            case "play":
                p.moveTo(7f, 4.5f);
                p.lineTo(19.5f, 12f);
                p.lineTo(7f, 19.5f);
                p.close();
                return p;

            case "pause":
                p.addRoundRect(6f, 5f, 9.8f, 19f, 1f, 1f, Path.Direction.CW);
                p.addRoundRect(14.2f, 5f, 18f, 19f, 1f, 1f, Path.Direction.CW);
                return p;

            case "next":
                p.moveTo(5f, 5.5f);
                p.lineTo(14.5f, 12f);
                p.lineTo(5f, 18.5f);
                p.close();
                line(p, 18.5f, 5.5f, 18.5f, 18.5f);
                return p;

            case "previous":
                line(p, 5.5f, 5.5f, 5.5f, 18.5f);
                p.moveTo(19f, 5.5f);
                p.lineTo(9.5f, 12f);
                p.lineTo(19f, 18.5f);
                p.close();
                return p;

            case "trash":
                line(p, 4f, 6.5f, 20f, 6.5f);
                p.moveTo(9f, 6.5f);
                p.lineTo(9f, 4.5f);
                p.quadTo(9f, 3.8f, 9.8f, 3.8f);
                p.lineTo(14.2f, 3.8f);
                p.quadTo(15f, 3.8f, 15f, 4.5f);
                p.lineTo(15f, 6.5f);
                p.moveTo(6f, 6.5f);
                p.lineTo(7f, 18.5f);
                p.quadTo(7.1f, 20f, 8.6f, 20f);
                p.lineTo(15.4f, 20f);
                p.quadTo(16.9f, 20f, 17f, 18.5f);
                p.lineTo(18f, 6.5f);
                line(p, 10f, 10.5f, 10f, 16f);
                line(p, 14f, 10.5f, 14f, 16f);
                return p;

            case "info":
                p.addCircle(12f, 12f, 9f, Path.Direction.CW);
                line(p, 12f, 11.2f, 12f, 16.5f);
                dot(p, 12f, 7.8f);
                return p;

            case "pin":
                line(p, 8f, 4f, 16f, 4f);
                p.moveTo(9.5f, 4f);
                p.lineTo(9.5f, 10f);
                p.lineTo(6.5f, 13.5f);
                p.lineTo(17.5f, 13.5f);
                p.lineTo(14.5f, 10f);
                p.lineTo(14.5f, 4f);
                line(p, 12f, 13.5f, 12f, 20.5f);
                return p;

            case "edit":
                p.moveTo(15.5f, 4.5f);
                p.lineTo(19.5f, 8.5f);
                p.lineTo(8.5f, 19.5f);
                p.lineTo(4f, 20f);
                p.lineTo(4.5f, 15.5f);
                p.close();
                line(p, 13.2f, 6.8f, 17.2f, 10.8f);
                return p;

            case "folder":
                p.moveTo(3f, 7.5f);
                p.quadTo(3f, 5.5f, 5f, 5.5f);
                p.lineTo(9.5f, 5.5f);
                p.lineTo(11.5f, 8f);
                p.lineTo(19f, 8f);
                p.quadTo(21f, 8f, 21f, 10f);
                p.lineTo(21f, 17f);
                p.quadTo(21f, 19f, 19f, 19f);
                p.lineTo(5f, 19f);
                p.quadTo(3f, 19f, 3f, 17f);
                p.close();
                return p;

            case "terminal":
                p.addRoundRect(3f, 4.5f, 21f, 19.5f, 2.5f, 2.5f, Path.Direction.CW);
                p.moveTo(7f, 9.5f);
                p.lineTo(10.5f, 12.5f);
                p.lineTo(7f, 15.5f);
                line(p, 12.5f, 15.5f, 17f, 15.5f);
                return p;

            case "moon":
                p.arcTo(4f, 4f, 20f, 20f, 255f, -235f, true);
                p.quadTo(10f, 14f, 9.93f, 4.27f);
                p.close();
                return p;

            case "sun":
                p.addCircle(12f, 12f, 4.2f, Path.Direction.CW);
                rays(p, 7.2f, 9.8f);
                return p;

            case "bell":
                p.moveTo(18f, 15.5f);
                p.lineTo(18f, 10f);
                p.arcTo(6f, 4f, 18f, 16f, 0f, -180f, false);
                p.lineTo(6f, 15.5f);
                p.lineTo(4f, 17.5f);
                p.lineTo(20f, 17.5f);
                p.close();
                p.addArc(9.5f, 14.5f, 14.5f, 20.5f, 0f, 180f);
                return p;

            case "chevron":
                p.moveTo(9f, 5.5f);
                p.lineTo(15.5f, 12f);
                p.lineTo(9f, 18.5f);
                return p;

            case "check":
                p.moveTo(4.5f, 12.5f);
                p.lineTo(9.5f, 17.5f);
                p.lineTo(19.5f, 6.5f);
                return p;

            case "keyboard":
                p.addRoundRect(2.5f, 5.5f, 21.5f, 18.5f, 2.2f, 2.2f, Path.Direction.CW);
                dot(p, 6.5f, 9.5f);
                dot(p, 10.2f, 9.5f);
                dot(p, 13.8f, 9.5f);
                dot(p, 17.5f, 9.5f);
                dot(p, 8.3f, 12.5f);
                dot(p, 12f, 12.5f);
                dot(p, 15.7f, 12.5f);
                line(p, 8f, 15.5f, 16f, 15.5f);
                return p;

            case "copy":
                p.addRoundRect(9f, 9f, 20f, 20f, 2f, 2f, Path.Direction.CW);
                p.moveTo(15f, 9f);
                p.lineTo(15f, 6f);
                p.quadTo(15f, 4f, 13f, 4f);
                p.lineTo(6f, 4f);
                p.quadTo(4f, 4f, 4f, 6f);
                p.lineTo(4f, 13f);
                p.quadTo(4f, 15f, 6f, 15f);
                p.lineTo(9f, 15f);
                return p;

            case "paste":
                p.addRoundRect(8.5f, 3f, 15.5f, 6.5f, 1.3f, 1.3f, Path.Direction.CW);
                p.moveTo(15.5f, 4.8f);
                p.lineTo(17.5f, 4.8f);
                p.quadTo(19.5f, 4.8f, 19.5f, 6.8f);
                p.lineTo(19.5f, 19f);
                p.quadTo(19.5f, 21f, 17.5f, 21f);
                p.lineTo(6.5f, 21f);
                p.quadTo(4.5f, 21f, 4.5f, 19f);
                p.lineTo(4.5f, 6.8f);
                p.quadTo(4.5f, 4.8f, 6.5f, 4.8f);
                p.lineTo(8.5f, 4.8f);
                line(p, 8.5f, 11.5f, 15.5f, 11.5f);
                line(p, 8.5f, 15.5f, 13.5f, 15.5f);
                return p;

            case "calendar":
                p.addRoundRect(3.5f, 5.5f, 20.5f, 20f, 2.2f, 2.2f, Path.Direction.CW);
                line(p, 3.5f, 10f, 20.5f, 10f);
                line(p, 8f, 3.5f, 8f, 7f);
                line(p, 16f, 3.5f, 16f, 7f);
                dot(p, 8.5f, 15f);
                dot(p, 12f, 15f);
                dot(p, 15.5f, 15f);
                return p;

            case "bolt":
                p.moveTo(13.5f, 3f);
                p.lineTo(5.5f, 13.5f);
                p.lineTo(11.5f, 13.5f);
                p.lineTo(10.5f, 21f);
                p.lineTo(18.5f, 10.5f);
                p.lineTo(12.5f, 10.5f);
                p.close();
                return p;

            case "grid":
                p.addRoundRect(3.5f, 3.5f, 10f, 10f, 1.8f, 1.8f, Path.Direction.CW);
                p.addRoundRect(14f, 3.5f, 20.5f, 10f, 1.8f, 1.8f, Path.Direction.CW);
                p.addRoundRect(3.5f, 14f, 10f, 20.5f, 1.8f, 1.8f, Path.Direction.CW);
                p.addRoundRect(14f, 14f, 20.5f, 20.5f, 1.8f, 1.8f, Path.Direction.CW);
                return p;

            case "share":
                p.moveTo(8f, 10f);
                p.lineTo(6f, 10f);
                p.quadTo(4f, 10f, 4f, 12f);
                p.lineTo(4f, 18.5f);
                p.quadTo(4f, 20.5f, 6f, 20.5f);
                p.lineTo(18f, 20.5f);
                p.quadTo(20f, 20.5f, 20f, 18.5f);
                p.lineTo(20f, 12f);
                p.quadTo(20f, 10f, 18f, 10f);
                p.lineTo(16f, 10f);
                line(p, 12f, 14.5f, 12f, 3.5f);
                p.moveTo(8.5f, 7f);
                p.lineTo(12f, 3.5f);
                p.lineTo(15.5f, 7f);
                return p;

            default:
                return null;
        }
    }
}
