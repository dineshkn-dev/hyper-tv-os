package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Choreographer;
import android.view.View;

import java.util.Random;

/**
 * The optimizer's stage: light streaming into a segmented memory gauge, then a
 * burst as the freed segments break away.
 *
 * Built to stay smooth on TV hardware: the glow is baked once, lines are drawn
 * in a handful of batches and nothing is allocated while animating.
 */
public final class ReactorView extends View implements Choreographer.FrameCallback {

    private static final int TICKS = 96, STREAKS = 150, SPARKS = 90, SHADES = 8;
    private static final int CYAN = 0xFF5AD7FF, VIOLET = 0xFF8B7CFF, MINT = 0xFF5CFFC2;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Bitmap glow = bakeGlow(256);
    private final float d;

    private final float[] tickCos = new float[TICKS], tickSin = new float[TICKS];
    private final float[] angle = new float[STREAKS], reach = new float[STREAKS],
            pace = new float[STREAKS];
    private final Comets streaks = new Comets(STREAKS), sparks = new Comets(SPARKS);
    private final float[][] lit = new float[SHADES][TICKS * 4];
    private final int[] litCount = new int[SHADES];
    private final float[] unlit = new float[TICKS * 4];
    private final float[] sparkX = new float[SPARKS], sparkY = new float[SPARKS],
            sparkVx = new float[SPARKS], sparkVy = new float[SPARKS];
    private final Random random = new Random(7);

    private boolean running;
    private long last;
    private float time;
    private float level, from, to;
    private float doneAt = -1;

    public ReactorView(Context c, float level) {
        super(c);
        this.level = from = to = level;
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < TICKS; i++) {
            double a = Math.PI * 2 * i / TICKS - Math.PI / 2;
            tickCos[i] = (float) Math.cos(a);
            tickSin[i] = (float) Math.sin(a);
        }
        for (int i = 0; i < STREAKS; i++) {
            angle[i] = random.nextFloat() * (float) Math.PI * 2;
            reach[i] = random.nextFloat();
            pace[i] = 0.35f + random.nextFloat() * 0.65f;
        }
    }

    /** The reading to show right now, easing down after completion. */
    public float level() {
        return level;
    }

    /** The sweep has finished: burst, and settle on {@code reading}. */
    public void complete(float reading) {
        from = level;
        to = Math.min(reading, level);
        doneAt = time;
        float r = radius();
        int first = Math.round(to * TICKS), span = Math.max(8, Math.round(from * TICKS) - first);
        for (int i = 0; i < SPARKS; i++) {
            int t = (first + random.nextInt(span)) % TICKS;
            float speed = (110 + random.nextFloat() * 330) * d;
            float spread = (random.nextFloat() - 0.5f) * 0.9f;
            sparkX[i] = tickCos[t] * r;
            sparkY[i] = tickSin[t] * r;
            sparkVx[i] = (tickCos[t] - tickSin[t] * spread) * speed;
            sparkVy[i] = (tickSin[t] + tickCos[t] * spread) * speed;
        }
    }

    public float radius() {
        return 118 * d;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    public void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    @Override public void doFrame(long nanos) {
        if (!running) return;
        // A stall (memory is being reclaimed) must not make everything jump.
        float dt = last == 0 ? 0.016f : Math.min(0.034f, (nanos - last) / 1e9f);
        last = nanos;
        time += dt;
        step(dt);
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void step(float dt) {
        float since = doneAt < 0 ? -1 : time - doneAt;
        if (since >= 0) {
            float t = Math.min(1f, since / 1.1f);
            level = from + (to - from) * (1 - (1 - t) * (1 - t) * (1 - t));
        }
        // Streaks fall inward, speeding up; after the burst they fly back out.
        float rush = since < 0 ? 0.25f + Math.min(1f, time / 2f) * 0.55f
                : -1.9f * Math.max(0.12f, 1 - since / 1.2f);
        for (int i = 0; i < STREAKS; i++) {
            reach[i] -= dt * rush * pace[i] * (1.25f - reach[i] * 0.6f);
            if (reach[i] < 0f || reach[i] > 1f) {
                reach[i] = reach[i] < 0f ? reach[i] + 1f : reach[i] - 1f;
                angle[i] = random.nextFloat() * (float) Math.PI * 2;
            }
            if (since < 0) angle[i] += dt * 0.12f;
        }
        if (since >= 0) {
            float drag = (float) Math.pow(0.12, dt);
            for (int i = 0; i < SPARKS; i++) {
                sparkX[i] += sparkVx[i] * dt;
                sparkY[i] += sparkVy[i] * dt;
                sparkVx[i] *= drag;
                sparkVy[i] *= drag;
            }
        }
    }

    @Override protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() * 0.43f;
        float since = doneAt < 0 ? -1 : time - doneAt;
        float intro = ease(Math.min(1f, time / 0.9f));
        float done = since < 0 ? 0 : Math.min(1f, since / 0.6f);
        float r = radius() * (0.82f + 0.18f * intro);
        if (since >= 0 && since < 0.45f)
            r *= 1f + 0.06f * (float) Math.sin(since / 0.45f * Math.PI);
        int accent = mix(CYAN, MINT, done);

        // Ambient bloom behind everything, breathing; flares on completion.
        float breathe = 1f + 0.05f * (float) Math.sin(time * 4.2f);
        float flare = since < 0 ? 0 : (float) Math.exp(-since * 3.2f);
        bloom(c, cx, cy, r * 2.5f * breathe, mix(VIOLET, MINT, done), 0.30f * intro);
        bloom(c, cx, cy, r * 1.25f * (breathe + flare), accent, 0.20f * intro + 0.55f * flare);

        drawStreaks(c, cx, cy, r, intro, mix(CYAN, MINT, done));
        drawGauge(c, cx, cy, r, intro, since, done);
        drawOrbits(c, cx, cy, r, intro, done, accent);
        if (since >= 0) drawBurst(c, cx, cy, r, since, accent);
    }

    private void bloom(Canvas c, float x, float y, float radius, int color, float alpha) {
        glowPaint.setColor(color);
        glowPaint.setAlpha((int) (255 * Math.min(1f, alpha)));
        box.set(x - radius, y - radius, x + radius, y + radius);
        c.drawBitmap(glow, null, box, glowPaint);
    }

    private void drawStreaks(Canvas c, float cx, float cy, float r, float intro, int color) {
        float inner = r * 1.34f, span = Math.max(getWidth(), getHeight()) * 0.6f - inner;
        streaks.clear();
        for (int i = 0; i < STREAKS; i++) {
            float p = reach[i];
            float at = inner + p * p * span;
            float length = (10 + 74 * pace[i] * p) * d;
            // Nearer the gauge reads brighter, which pulls the eye inward.
            int alpha = (int) ((p < 0.25f ? 220 : p < 0.6f ? 160 : 105) * intro);
            float cos = (float) Math.cos(angle[i]), sin = (float) Math.sin(angle[i]);
            streaks.add(cx + cos * at, cy + sin * at,
                    cx + cos * (at + length), cy + sin * (at + length),
                    (2.0f + p) * d, withAlpha(color, alpha));
        }
        streaks.draw(c);
    }

    private void drawGauge(Canvas c, float cx, float cy, float r, float intro,
                           float since, float done) {
        int shown = Math.round(level * TICKS * intro);
        // A band of light chasing round the ring while the sweep runs.
        float head = (time * 0.85f % 1f) * TICKS;
        int none = 0;
        for (int s = 0; s < SHADES; s++) litCount[s] = 0;
        for (int i = 0; i < TICKS; i++) {
            boolean on = i < shown;
            float behind = (head - i + TICKS) % TICKS;
            float boost = since < 0 && behind < 14 ? 1 - behind / 14f : 0;
            float inner = r - (on ? 11 : 7) * d;
            float outer = r + ((on ? 5 : 2) + boost * 9) * d;
            float x0 = cx + tickCos[i] * inner, y0 = cy + tickSin[i] * inner;
            float x1 = cx + tickCos[i] * outer, y1 = cy + tickSin[i] * outer;
            float[] out;
            int n;
            if (on || boost > 0.45f) {
                int s = Math.min(SHADES - 1, i * SHADES / Math.max(1, shown));
                out = lit[s];
                n = litCount[s];
                litCount[s] = n + 4;
            } else {
                out = unlit;
                n = none;
                none += 4;
            }
            out[n] = x0;
            out[n + 1] = y0;
            out[n + 2] = x1;
            out[n + 3] = y1;
        }
        line.setStrokeWidth(2.6f * d);
        line.setColor(Color.WHITE);
        line.setAlpha((int) (34 * intro));
        c.drawLines(unlit, 0, none, line);
        line.setStrokeWidth(3.4f * d);
        for (int s = 0; s < SHADES; s++) {
            line.setColor(mix(mix(VIOLET, CYAN, s / (float) (SHADES - 1)), MINT, done));
            line.setAlpha((int) (255 * intro));
            c.drawLines(lit[s], 0, litCount[s], line);
        }
    }

    private void drawOrbits(Canvas c, float cx, float cy, float r, float intro,
                            float done, int accent) {
        float speed = 1 - 0.8f * done;
        float turn = time * 60 + (float) Math.sin(time * 1.7f) * 35 * speed;
        line.setColor(accent);
        arc(c, cx, cy, r + 25 * d, turn * 2.1f, 54, 1.6f, 210 * intro);
        arc(c, cx, cy, r + 25 * d, turn * 2.1f + 180, 54, 1.6f, 210 * intro);
        arc(c, cx, cy, r + 36 * d, -turn * 1.2f, 110, 0.8f, 110 * intro);
        arc(c, cx, cy, r + 36 * d, -turn * 1.2f + 190, 36, 0.8f, 110 * intro);
        line.setColor(Color.WHITE);
        arc(c, cx, cy, r - 22 * d, turn * 3.2f, 26, 1.2f, 200 * intro * (1 - done));
        arc(c, cx, cy, r - 22 * d, 0, 360, 0.6f, 34 * intro);
    }

    private void arc(Canvas c, float cx, float cy, float radius, float start, float sweep,
                     float width, float alpha) {
        if (alpha < 1) return;
        line.setStrokeWidth(width * d);
        line.setAlpha((int) alpha);
        box.set(cx - radius, cy - radius, cx + radius, cy + radius);
        c.drawArc(box, start, sweep, false, line);
    }

    private void drawBurst(Canvas c, float cx, float cy, float r, float since, int accent) {
        for (int i = 0; i < 2; i++) {
            float t = (since - i * 0.16f) / 0.95f;
            if (t <= 0 || t >= 1) continue;
            line.setColor(i == 0 ? Color.WHITE : accent);
            arc(c, cx, cy, r * (1f + 2.6f * ease(t)), 0, 360, 3.2f * (1 - t) + 0.2f,
                    (i == 0 ? 190 : 150) * (1 - t));
        }
        float life = 1 - since / 1.5f;
        if (life <= 0) return;
        int color = withAlpha(mix(Color.WHITE, accent, 1 - life), (int) (255 * life));
        sparks.clear();
        for (int i = 0; i < SPARKS; i++) {
            float x = cx + sparkX[i], y = cy + sparkY[i];
            sparks.add(x, y, x - sparkVx[i] * 0.09f, y - sparkVy[i] * 0.09f,
                    4.2f * d * life, color);
        }
        sparks.draw(c);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | alpha << 24;
    }

    private static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u;
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb(
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** A soft disc as an alpha mask, so one bitmap serves every colour. */
    private static Bitmap bakeGlow(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float h = size / 2f;
        p.setShader(new RadialGradient(h, h, h,
                new int[]{0xFF000000, 0x99000000, 0x33000000, 0x00000000},
                new float[]{0f, 0.28f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(b).drawRect(0, 0, size, size, p);
        return b;
    }
}
