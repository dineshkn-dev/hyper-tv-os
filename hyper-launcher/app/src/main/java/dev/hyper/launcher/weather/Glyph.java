package dev.hyper.launcher.weather;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/** Small hand-drawn weather icons, so every size looks the same family. */
final class Glyph {

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF R = new RectF();

    private Glyph() {}

    /** Draws centred on x,y within a square of side {@code s}. UI thread only. */
    static void draw(Canvas c, Sky kind, boolean day, float x, float y, float s) {
        P.setStyle(Paint.Style.FILL);
        P.setStrokeCap(Paint.Cap.ROUND);
        if (kind == Sky.CLEAR) {
            if (day) sun(c, x, y, s * 0.5f);
            else moon(c, x, y, s * 0.3f);
            return;
        }
        if (kind == Sky.PARTLY) {
            if (day) sun(c, x + s * 0.14f, y - s * 0.14f, s * 0.36f);
            else moon(c, x + s * 0.17f, y - s * 0.16f, s * 0.2f);
            cloud(c, x - s * 0.05f, y + s * 0.12f, s * 0.8f, 0xFFF2F5F8);
            return;
        }
        if (kind == Sky.FOG) {
            P.setColor(0xFFD5DDE2);
            P.setStrokeWidth(s * 0.08f);
            for (int i = 0; i < 4; i++) {
                float yy = y - s * 0.24f + i * s * 0.17f, shift = (i % 2) * s * 0.1f;
                c.drawLine(x - s * 0.34f + shift, yy, x + s * 0.24f + shift, yy, P);
            }
            return;
        }
        boolean heavy = kind == Sky.STORM || kind == Sky.RAIN;
        cloud(c, x, y - s * 0.08f, s * 0.86f, heavy ? 0xFFC3CCDA : 0xFFE6EBF0);
        if (kind == Sky.RAIN || kind == Sky.DRIZZLE) {
            P.setColor(0xFF64C8FF);
            P.setStrokeWidth(s * 0.07f);
            for (int i = -1; i <= 1; i++) {
                float xx = x + i * s * 0.2f;
                c.drawLine(xx, y + s * 0.24f, xx - s * 0.06f,
                        y + s * (kind == Sky.RAIN ? 0.42f : 0.32f), P);
            }
        } else if (kind == Sky.STORM) {
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(x + s * 0.04f, y + s * 0.1f);
            path.lineTo(x - s * 0.13f, y + s * 0.32f);
            path.lineTo(x, y + s * 0.31f);
            path.lineTo(x - s * 0.07f, y + s * 0.5f);
            path.lineTo(x + s * 0.15f, y + s * 0.22f);
            path.lineTo(x + s * 0.02f, y + s * 0.23f);
            path.close();
            P.setColor(0xFFFFD60A);
            c.drawPath(path, P);
        } else if (kind == Sky.SNOW) {
            P.setColor(0xFFFFFFFF);
            for (int i = -1; i <= 1; i++)
                c.drawCircle(x + i * s * 0.2f, y + s * (0.3f + (i == 0 ? 0.1f : 0)),
                        s * 0.05f, P);
        }
    }

    private static void sun(Canvas c, float x, float y, float r) {
        P.setColor(0xFFFFC93C);
        c.drawCircle(x, y, r * 0.5f, P);
        P.setStrokeWidth(r * 0.14f);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * i / 4;
            c.drawLine(x + (float) Math.cos(a) * r * 0.68f, y + (float) Math.sin(a) * r * 0.68f,
                    x + (float) Math.cos(a) * r * 0.9f, y + (float) Math.sin(a) * r * 0.9f, P);
        }
    }

    private static void moon(Canvas c, float x, float y, float r) {
        android.graphics.Path full = new android.graphics.Path(), cut = new android.graphics.Path();
        full.addCircle(x, y, r, android.graphics.Path.Direction.CW);
        cut.addCircle(x + r * 0.55f, y - r * 0.4f, r * 0.85f, android.graphics.Path.Direction.CW);
        full.op(cut, android.graphics.Path.Op.DIFFERENCE);
        P.setColor(0xFFE4E9FA);
        c.drawPath(full, P);
    }

    private static void cloud(Canvas c, float x, float y, float s, int color) {
        P.setColor(color);
        c.drawCircle(x - s * 0.14f, y, s * 0.2f, P);
        c.drawCircle(x + s * 0.1f, y - s * 0.07f, s * 0.25f, P);
        R.set(x - s * 0.44f, y - s * 0.02f, x + s * 0.46f, y + s * 0.26f);
        c.drawRoundRect(R, s * 0.14f, s * 0.14f, P);
    }
}
