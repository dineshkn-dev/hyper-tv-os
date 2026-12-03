package dev.hyper.launcher.eco;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * A turning dotted Earth inside an atmosphere tinted by the day's footprint,
 * with a marker over India. A few hundred points in four batches at thirty
 * frames a second; it comes to rest after a while to spare the TV.
 */
public final class GlobeView extends View {

    private static final long FRAME_MS = 33, AWAKE_MS = 45_000;
    private static final int SHADES = 4;

    /** Land as longitude spans for each 6-degree band, from 75N down to 51S. */
    private static final int[][] LAND = {
            {-120, -75, -55, -20, 60, 110},
            {-165, -85, -50, -22, 15, 30, 60, 180},
            {-165, -95, -80, -62, -45, -42, 5, 30, 35, 170},
            {-160, -135, -130, -58, -8, 0, 10, 140, 155, 162},
            {-128, -55, -10, 140},
            {-125, -65, 0, 28, 30, 135},
            {-122, -75, -8, 0, 15, 25, 28, 122, 138, 142},
            {-117, -80, -10, 35, 38, 122, 130, 140},
            {-110, -98, -90, -80, -15, 35, 38, 60, 68, 120},
            {-105, -88, -17, 38, 42, 55, 72, 88, 95, 110},
            {-90, -83, -17, 48, 75, 80, 98, 108, 120, 124},
            {-78, -52, -12, 45, 78, 81, 99, 104, 115, 125},
            {-80, -50, 10, 40, 100, 118, 120, 150},
            {-80, -36, 12, 40, 120, 150},
            {-76, -38, 14, 40, 44, 50, 130, 142},
            {-71, -40, 13, 35, 44, 48, 122, 145},
            {-71, -48, 17, 32, 115, 153},
            {-72, -55, 18, 28, 117, 125, 135, 151},
            {-73, -62, 143, 148, 170, 175},
            {-74, -65, 168, 172},
            {-75, -68},
    };

    private final float[] x, y, z;
    private final boolean[] land;
    private final float[][] batch;
    private final int[] used = new int[SHADES + 1];
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint air = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    private int tint = 0xFF30D158;
    private float turn = (float) Math.toRadians(-78 + 18);
    private long last, awakeUntil;
    private final Runnable nextFrame = this::invalidate;
    private Shader atmosphere, body;

    public GlobeView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        List<float[]> points = new ArrayList<>();
        for (int lat = -51; lat <= 75; lat += 3) {
            double cos = Math.cos(Math.toRadians(lat));
            double step = 3.4 / Math.max(0.25, cos);
            for (double lon = -180; lon < 180; lon += step) {
                boolean on = isLand(lat, lon);
                // Sea is only hinted at, with a sparser grid.
                if (!on && (lat % 9 != 0 || (int) ((lon + 180) / step) % 3 != 0)) continue;
                double a = Math.toRadians(lat), o = Math.toRadians(lon);
                points.add(new float[]{(float) (Math.cos(a) * Math.sin(o)),
                        (float) Math.sin(a), (float) (Math.cos(a) * Math.cos(o)), on ? 1 : 0});
            }
        }
        int n = points.size();
        x = new float[n];
        y = new float[n];
        z = new float[n];
        land = new boolean[n];
        for (int i = 0; i < n; i++) {
            float[] p = points.get(i);
            x[i] = p[0];
            y[i] = p[1];
            z[i] = p[2];
            land[i] = p[3] > 0;
        }
        batch = new float[SHADES + 1][n * 2];
        dot.setStrokeCap(Paint.Cap.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        wake();
    }

    private static boolean isLand(int lat, double lon) {
        int band = Math.max(0, Math.min(LAND.length - 1, Math.round((75 - lat) / 6f)));
        int[] spans = LAND[band];
        for (int i = 0; i < spans.length; i += 2)
            if (lon >= spans[i] && lon <= spans[i + 1]) return true;
        return false;
    }

    public void setTint(int color) {
        if (color == tint) return;
        tint = color;
        atmosphere = null;
        wake();
    }

    /** Sets the Earth turning again for a while. */
    public void wake() {
        awakeUntil = SystemClock.uptimeMillis() + AWAKE_MS;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        atmosphere = null;
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(nextFrame);
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) wake();
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(cx, cy) / 1.34f;
        long now = SystemClock.uptimeMillis();
        if (last != 0) turn += Math.min(100, now - last) / 1000f * 0.16f;
        last = now;

        if (atmosphere == null) {
            int clear = tint & 0x00FFFFFF;
            atmosphere = new RadialGradient(cx, cy, r * 1.34f,
                    new int[]{clear, clear | 0x00000000, clear | 0x66000000, clear},
                    new float[]{0f, 0.70f, 0.76f, 1f}, Shader.TileMode.CLAMP);
            body = new RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 1.7f,
                    new int[]{0xFF15324A, 0xFF081521, 0xFF03080D}, null, Shader.TileMode.CLAMP);
        }
        air.setShader(atmosphere);
        c.drawCircle(cx, cy, r * 1.34f, air);
        air.setShader(body);
        c.drawCircle(cx, cy, r, air);

        float sin = (float) Math.sin(turn), cos = (float) Math.cos(turn);
        float tiltSin = 0.31f, tiltCos = 0.95f;
        for (int k = 0; k <= SHADES; k++) used[k] = 0;
        for (int i = 0; i < x.length; i++) {
            float px = x[i] * cos + z[i] * sin;
            float pz = z[i] * cos - x[i] * sin;
            float py = y[i] * tiltCos - pz * tiltSin;
            float depth = y[i] * tiltSin + pz * tiltCos;
            if (depth <= 0.02f) continue;
            // Batch 0 is sea; land is shaded by how squarely it faces us.
            int k = !land[i] ? 0 : 1 + Math.min(SHADES - 1, (int) (depth * SHADES));
            float[] out = batch[k];
            out[used[k]++] = cx + px * r;
            out[used[k]++] = cy - py * r;
        }
        dot.setStrokeWidth(1.4f * d);
        dot.setColor(0xFF4A90C2);
        dot.setAlpha(80);
        c.drawPoints(batch[0], 0, used[0], dot);
        dot.setColor(tint);
        for (int k = 1; k <= SHADES; k++) {
            dot.setStrokeWidth((1.7f + k * 0.35f) * d);
            dot.setAlpha(50 + k * 50);
            c.drawPoints(batch[k], 0, used[k], dot);
        }
        marker(c, cx, cy, r, sin, cos, tiltSin, tiltCos, now);

        // One pending frame at most: extra redraws must not start extra chains.
        removeCallbacks(nextFrame);
        if (now < awakeUntil && getWindowVisibility() == VISIBLE) postDelayed(nextFrame, FRAME_MS);
        else last = 0;
    }

    /** A pulse over India, whose grid the numbers are based on. */
    private void marker(Canvas c, float cx, float cy, float r, float sin, float cos,
                        float tiltSin, float tiltCos, long now) {
        double a = Math.toRadians(21), o = Math.toRadians(78);
        float mx = (float) (Math.cos(a) * Math.sin(o)), my = (float) Math.sin(a),
                mz = (float) (Math.cos(a) * Math.cos(o));
        float px = mx * cos + mz * sin, pz = mz * cos - mx * sin;
        float py = my * tiltCos - pz * tiltSin, depth = my * tiltSin + pz * tiltCos;
        if (depth <= 0.1f) return;
        float sx = cx + px * r, sy = cy - py * r;
        float beat = (now % 1600) / 1600f;
        ring.setColor(0xFFFFFFFF);
        ring.setStrokeWidth(1.5f * d);
        ring.setAlpha((int) (220 * (1 - beat) * depth));
        c.drawCircle(sx, sy, (3 + 11 * beat) * d, ring);
        dot.setColor(0xFFFFFFFF);
        dot.setAlpha(255);
        dot.setStrokeWidth(5 * d);
        c.drawPoint(sx, sy, dot);
    }
}
