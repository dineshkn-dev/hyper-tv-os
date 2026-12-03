package dev.hyper.launcher.weather;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.util.Random;

/**
 * The living sky: sun, moon, stars, drifting cloud, fog, rain, snow and
 * lightning. Every ingredient has a strength that eases towards the chosen
 * sky, so one weather melts into the next.
 *
 * It paints on its own surface at half resolution, which the TV scales up: soft
 * skies look the same and cost a quarter as much. Frames follow the display's
 * refresh (every one while rain or snow falls, every other one otherwise), soft
 * shapes are baked once, and the motion rests after a few untouched minutes.
 */
public final class SkyView extends SurfaceView implements SurfaceHolder.Callback {

    private static final float SCALE = 0.5f;

    private final Object lock = new Object();
    private HandlerThread painter;
    private Handler onPainter;

    private static final long AWAKE_MS = 3 * 60_000L;
    private static final int STARS = 110, DROPS = 260, FLAKES = 150, CLOUDS = 9;
    // Strengths, in this order.
    private static final int SUN = 0, MOON = 1, STAR = 2, CLOUD = 3, FOG = 4,
            RAIN = 5, SNOW = 6, STORM = 7, DARK = 8, N = 9;

    private final float[] now = new float[N], goal = new float[N];
    private final int[] topNow = {0, 0, 0}, topGoal = {0, 0, 0};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sprite = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint sky = new Paint(), shade = new Paint();
    private final RectF box = new RectF();
    private final Path bolt = new Path();
    private final Bitmap glow = disc(256), cloudA, cloudB;
    private final Random random = new Random(11);
    private final float d;

    private final float[] starX = new float[STARS], starY = new float[STARS];
    private final float[][] stars = new float[3][STARS * 2];
    private final float[] dropX = new float[DROPS], dropY = new float[DROPS],
            dropZ = new float[DROPS];
    private final float[] near = new float[DROPS * 4], far = new float[DROPS * 4];
    private final float[] flakeX = new float[FLAKES], flakeY = new float[FLAKES],
            flakeZ = new float[FLAKES];
    private final float[][] flakes = new float[3][FLAKES * 2];
    private final float[] cloudX = new float[CLOUDS], cloudY = new float[CLOUDS],
            cloudS = new float[CLOUDS];

    private float time, flash, nextStrike = 2.5f;
    private long last;
    // Painter thread only.
    private boolean running, skipped;
    private volatile long awakeUntil;
    private boolean first = true;
    private Shader gradient;

    public SkyView(Context c) {
        super(c);
        getHolder().addCallback(this);
        d = c.getResources().getDisplayMetrics().density;
        cloudA = cloud(384, 192, 3);
        cloudB = cloud(384, 192, 29);
        for (int i = 0; i < STARS; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat() * 0.68f;
        }
        for (int i = 0; i < DROPS; i++) {
            dropX[i] = random.nextFloat() * 1.2f;
            dropY[i] = random.nextFloat();
            dropZ[i] = random.nextFloat();
        }
        for (int i = 0; i < FLAKES; i++) {
            flakeX[i] = random.nextFloat();
            flakeY[i] = random.nextFloat();
            flakeZ[i] = random.nextFloat();
        }
        for (int i = 0; i < CLOUDS; i++) {
            cloudX[i] = (i * 0.37f) % 1.4f;
            cloudY[i] = -0.08f + (i * 0.23f) % 0.46f;
            cloudS[i] = 0.7f + random.nextFloat() * 0.7f;
        }
    }

    public void show(Sky kind, boolean day) {
        synchronized (lock) {
            change(kind, day);
        }
        wake();
    }

    private void change(Sky kind, boolean day) {
        float[] g = goal;
        java.util.Arrays.fill(g, 0);
        boolean open = kind == Sky.CLEAR || kind == Sky.PARTLY;
        if (open) {
            g[day ? SUN : MOON] = 1;
            if (!day) g[STAR] = kind == Sky.CLEAR ? 1 : 0.5f;
        }
        g[CLOUD] = kind == Sky.CLEAR ? 0.12f : kind == Sky.PARTLY ? 0.5f
                : kind == Sky.FOG ? 0.35f : kind == Sky.SNOW ? 0.65f : 0.95f;
        g[FOG] = kind == Sky.FOG ? 1 : 0;
        g[RAIN] = kind == Sky.RAIN ? 0.75f : kind == Sky.STORM ? 1
                : kind == Sky.DRIZZLE ? 0.35f : 0;
        g[SNOW] = kind == Sky.SNOW ? 1 : 0;
        g[STORM] = kind == Sky.STORM ? 1 : 0;
        g[DARK] = kind == Sky.STORM ? 1 : kind == Sky.RAIN ? 0.6f : day ? 0 : 0.5f;
        int[] colors = palette(kind, day);
        System.arraycopy(colors, 0, topGoal, 0, 3);
        if (first) {
            System.arraycopy(goal, 0, now, 0, N);
            System.arraycopy(topGoal, 0, topNow, 0, 3);
            first = false;
        }
        gradient = null;
        if (kind == Sky.STORM) nextStrike = time + 0.7f;
    }

    /** Deep, calm colours: bright enough to read as the sky, never glaring. */
    private static int[] palette(Sky kind, boolean day) {
        switch (kind) {
            case CLEAR:
                return day ? new int[]{0xFF0E3F7E, 0xFF2D74B3, 0xFF7FB0D0}
                        : new int[]{0xFF02040E, 0xFF0A1232, 0xFF1E2A55};
            case PARTLY:
                return day ? new int[]{0xFF173E6B, 0xFF3D6D98, 0xFF87A6BA}
                        : new int[]{0xFF050812, 0xFF121C37, 0xFF2A3553};
            case CLOUDY:
                return day ? new int[]{0xFF2A3A4C, 0xFF4C6073, 0xFF76889A}
                        : new int[]{0xFF080B12, 0xFF161D29, 0xFF2A3341};
            case FOG:
                return day ? new int[]{0xFF3E4A52, 0xFF69767E, 0xFF949FA4}
                        : new int[]{0xFF101417, 0xFF262D31, 0xFF424A4F};
            case DRIZZLE:
            case RAIN:
                return day ? new int[]{0xFF142536, 0xFF2C455C, 0xFF4E687C}
                        : new int[]{0xFF04080F, 0xFF0E1A28, 0xFF1F2F40};
            case STORM:
                return new int[]{0xFF07060F, 0xFF18152F, 0xFF332C4C};
            default:
                return day ? new int[]{0xFF34475C, 0xFF63788E, 0xFF9DAEBD}
                        : new int[]{0xFF0A101C, 0xFF1D2940, 0xFF3B4B66};
        }
    }

    public void wake() {
        awakeUntil = SystemClock.uptimeMillis() + AWAKE_MS;
        Handler h = onPainter;
        if (h != null) h.post(this::resume);
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        painter = new HandlerThread("sky", Process.THREAD_PRIORITY_DISPLAY);
        painter.start();
        onPainter = new Handler(painter.getLooper());
        running = false;
        wake();
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int f, int w, int h) {
        wake();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        HandlerThread old = painter;
        Handler h = onPainter;
        painter = null;
        onPainter = null;
        if (old == null) return;
        h.postAtFrontOfQueue(() -> {
            Choreographer.getInstance().removeFrameCallback(frame);
            old.quit();
        });
        try {
            old.join(500);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void resume() {
        if (running) return;
        running = true;
        last = 0;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long nanos) {
            // Resting: the last frame stays on screen until woken.
            running = SystemClock.uptimeMillis() <= awakeUntil;
            if (running) Choreographer.getInstance().postFrameCallback(this);
            boolean falling;
            synchronized (lock) {
                falling = now[RAIN] > 0.01f || now[SNOW] > 0.01f;
            }
            skipped = !falling && !skipped && last != 0;
            if (!skipped) paintFrame(nanos / 1_000_000);
        }
    };

    private void paintFrame(long at) {
        SurfaceHolder holder = getHolder();
        if (!holder.getSurface().isValid()) return;
        Canvas c = holder.lockHardwareCanvas();
        if (c == null) return;
        try {
            synchronized (lock) {
                c.scale(SCALE, SCALE);
                render(c, at);
            }
        } finally {
            holder.unlockCanvasAndPost(c);
        }
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (w == 0 || h == 0) return;
        getHolder().setFixedSize(Math.round(w * SCALE), Math.round(h * SCALE));
        synchronized (lock) {
            gradient = null;
            shade.setShader(new LinearGradient(0, h * 0.38f, 0, h,
                    new int[]{0x00000000, 0x66000000, 0xB3000000}, new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
        }
    }

    private void render(Canvas c, long t) {
        int w = getWidth(), h = getHeight();
        float dt = last == 0 ? 0.017f : Math.max(0, Math.min(0.05f, (t - last) / 1000f));
        last = t;
        time += dt;
        ease(dt);

        if (gradient == null)
            gradient = new LinearGradient(0, 0, 0, h, topNow, new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP);
        sky.setShader(gradient);
        sky.setDither(true);
        c.drawRect(0, 0, w, h, sky);

        if (now[STAR] > 0.01f) stars(c, w, h);
        if (now[SUN] > 0.01f) sun(c, w, h);
        if (now[MOON] > 0.01f) moon(c, w, h);
        if (now[STORM] > 0.01f) lightning(c, w, h, dt);
        if (now[CLOUD] > 0.01f) clouds(c, w, h, dt);
        if (now[RAIN] > 0.01f) rain(c, w, h, dt);
        if (now[SNOW] > 0.01f) snow(c, w, h, dt);
        if (now[FOG] > 0.01f) fog(c, w, h);
        c.drawRect(0, h * 0.38f, w, h, shade);
    }

    private void ease(float dt) {
        float k = 1 - (float) Math.exp(-dt * 3.2f);
        for (int i = 0; i < N; i++) now[i] += (goal[i] - now[i]) * k;
        boolean changed = false;
        for (int i = 0; i < 3; i++) {
            if (topNow[i] == topGoal[i]) continue;
            int next = Color.rgb(step(Color.red(topNow[i]), Color.red(topGoal[i]), k),
                    step(Color.green(topNow[i]), Color.green(topGoal[i]), k),
                    step(Color.blue(topNow[i]), Color.blue(topGoal[i]), k));
            topNow[i] = next;
            changed = true;
        }
        if (changed) gradient = null;
    }

    private static int step(int from, int to, float k) {
        if (from == to) return to;
        int move = Math.round((to - from) * k);
        return from + (move != 0 ? move : Integer.signum(to - from));
    }

    private void bloom(Canvas c, float x, float y, float r, int color, float alpha) {
        sprite.setColor(color);
        sprite.setAlpha((int) (255 * Math.max(0, Math.min(1, alpha))));
        box.set(x - r, y - r, x + r, y + r);
        c.drawBitmap(glow, null, box, sprite);
    }

    private void sun(Canvas c, int w, int h) {
        float a = now[SUN], x = w * 0.37f, y = h * (0.19f + 0.10f * (1 - a));
        float breathe = 1 + 0.035f * (float) Math.sin(time * 1.3f);
        bloom(c, x, y, 250 * d * breathe, 0xFFFFB454, 0.30f * a);
        bloom(c, x, y, 105 * d * breathe, 0xFFFFD27A, 0.60f * a);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFFFE2A8);
        for (int i = 0; i < 16; i++) {
            double r = Math.PI * 2 * i / 16 + time * 0.07;
            float pulse = (float) Math.sin(time * 1.1f + i * 1.7f);
            float from = 52 * d, to = (68 + 10 * pulse + (i % 2) * 9) * d;
            paint.setStrokeWidth((i % 2 == 0 ? 2.2f : 1.2f) * d);
            paint.setAlpha((int) (80 * a));
            c.drawLine(x + (float) Math.cos(r) * from, y + (float) Math.sin(r) * from,
                    x + (float) Math.cos(r) * to, y + (float) Math.sin(r) * to, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFFFCB5C);
        paint.setAlpha((int) (255 * a));
        c.drawCircle(x, y, 37 * d, paint);
        bloom(c, x - 12 * d, y - 14 * d, 34 * d, 0xFFFFF1CF, 0.9f * a);
    }

    private void moon(Canvas c, int w, int h) {
        float a = now[MOON], x = w * 0.37f, y = h * (0.19f + 0.10f * (1 - a));
        bloom(c, x, y, 170 * d, 0xFF8FA8E8, 0.30f * a);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFE9EDF8);
        paint.setAlpha((int) (255 * a));
        c.drawCircle(x, y, 36 * d, paint);
        paint.setColor(0xFFB9C2DA);
        paint.setAlpha((int) (150 * a));
        c.drawCircle(x - 12 * d, y - 8 * d, 7 * d, paint);
        c.drawCircle(x + 9 * d, y + 12 * d, 10 * d, paint);
        c.drawCircle(x + 14 * d, y - 13 * d, 4 * d, paint);
    }

    private void stars(Canvas c, int w, int h) {
        int[] n = {0, 0, 0};
        for (int i = 0; i < STARS; i++) {
            int k = i % 3;
            stars[k][n[k]++] = starX[i] * w;
            stars[k][n[k]++] = starY[i] * h;
        }
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.WHITE);
        for (int k = 0; k < 3; k++) {
            float twinkle = 0.65f + 0.35f * (float) Math.sin(time * (0.9f + k * 0.6f) + k * 2);
            paint.setStrokeWidth((1.1f + k * 0.6f) * d);
            paint.setAlpha((int) (200 * twinkle * now[STAR]));
            c.drawPoints(stars[k], 0, n[k], paint);
        }
        // An occasional shooting star.
        float cycle = time % 9f;
        if (cycle < 0.8f) {
            float p = cycle / 0.8f, x = w * (0.75f - 0.28f * p), y = h * (0.06f + 0.22f * p);
            paint.setStrokeWidth(1.6f * d);
            paint.setAlpha((int) (220 * (1 - p) * now[STAR]));
            c.drawLine(x, y, x + 60 * d * (1 - p * 0.5f), y - 32 * d * (1 - p * 0.5f), paint);
        }
    }

    private void clouds(Canvas c, int w, int h, float dt) {
        float strength = now[CLOUD];
        int shown = Math.max(2, Math.round(CLOUDS * Math.min(1, strength + 0.1f)));
        int tint = now[DARK] > 0.5f ? 0xFF6C7590 : now[MOON] > 0.4f ? 0xFF8E9CC0 : 0xFFF2F6FA;
        for (int i = 0; i < shown; i++) {
            cloudX[i] += dt * (0.006f + 0.004f * (i % 3)) * (1 + now[STORM] * 2.5f);
            if (cloudX[i] > 1.35f) cloudX[i] = -0.5f;
            float width = w * 0.46f * cloudS[i], height = width * 0.5f;
            float x = cloudX[i] * w, y = cloudY[i] * h + (float) Math.sin(time * 0.25f + i) * 4 * d;
            sprite.setColor(tint);
            sprite.setAlpha((int) (255 * Math.min(0.62f, 0.2f + strength * 0.45f)
                    * (1 - 0.18f * (i % 3))));
            box.set(x, y, x + width, y + height);
            c.drawBitmap(i % 2 == 0 ? cloudA : cloudB, null, box, sprite);
        }
    }

    private void fog(Canvas c, int w, int h) {
        for (int i = 0; i < 4; i++) {
            float drift = (float) Math.sin(time * (0.07f + 0.02f * i) + i * 1.9f);
            float width = w * 1.25f, height = h * 0.34f;
            float x = -w * 0.12f + drift * w * 0.16f, y = h * (0.22f + 0.17f * i);
            sprite.setColor(0xFFDCE3E6);
            sprite.setAlpha((int) (95 * now[FOG]));
            box.set(x, y, x + width, y + height);
            c.drawBitmap(i % 2 == 0 ? cloudB : cloudA, null, box, sprite);
        }
    }

    private void rain(Canvas c, int w, int h, float dt) {
        int shown = Math.round(DROPS * now[RAIN]);
        float slant = 0.16f + 0.1f * now[STORM];
        int n = 0, f = 0;
        for (int i = 0; i < shown; i++) {
            float z = dropZ[i], speed = 1.1f + z * 0.9f;
            dropY[i] += dt * speed;
            dropX[i] -= dt * speed * slant * h / w;
            if (dropY[i] > 1.05f) {
                dropY[i] = -0.1f;
                dropX[i] = random.nextFloat() * 1.2f;
            }
            float x = dropX[i] * w, y = dropY[i] * h, length = (10 + 20 * z) * d;
            float[] out = z > 0.6f ? near : far;
            int at = z > 0.6f ? n : f;
            out[at] = x;
            out[at + 1] = y;
            out[at + 2] = x - length * slant;
            out[at + 3] = y + length;
            if (z > 0.6f) n += 4;
            else f += 4;
        }
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xFFBFDcff);
        paint.setStrokeWidth(0.9f * d);
        paint.setAlpha(80);
        c.drawLines(far, 0, f, paint);
        paint.setStrokeWidth(1.5f * d);
        paint.setAlpha(135);
        c.drawLines(near, 0, n, paint);
    }

    private void snow(Canvas c, int w, int h, float dt) {
        int[] n = {0, 0, 0};
        int shown = Math.round(FLAKES * now[SNOW]);
        for (int i = 0; i < shown; i++) {
            float z = flakeZ[i];
            flakeY[i] += dt * (0.05f + z * 0.09f);
            if (flakeY[i] > 1.03f) {
                flakeY[i] = -0.03f;
                flakeX[i] = random.nextFloat();
            }
            int k = Math.min(2, (int) (z * 3));
            float x = flakeX[i] * w + (float) Math.sin(time * 0.8f + i) * (6 + 12 * z) * d;
            flakes[k][n[k]++] = x;
            flakes[k][n[k]++] = flakeY[i] * h;
        }
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.WHITE);
        for (int k = 0; k < 3; k++) {
            paint.setStrokeWidth((2.2f + k * 1.6f) * d);
            paint.setAlpha(110 + k * 55);
            c.drawPoints(flakes[k], 0, n[k], paint);
        }
    }

    private void lightning(Canvas c, int w, int h, float dt) {
        if (time >= nextStrike) {
            forge(w * (0.3f + random.nextFloat() * 0.55f), h);
            flash = 1;
            nextStrike = time + 3f + random.nextFloat() * 4.5f;
        }
        if (flash <= 0.01f) return;
        // Two quick pulses, kept gentle enough for a dark room.
        float pulse = flash > 0.72f || (flash < 0.55f && flash > 0.38f) ? flash : flash * 0.35f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFB9B2FF);
        paint.setAlpha((int) (62 * pulse * now[STORM]));
        c.drawRect(0, 0, w, h, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(0xFF9D8CFF);
        paint.setStrokeWidth(7 * d);
        paint.setAlpha((int) (70 * pulse * now[STORM]));
        c.drawPath(bolt, paint);
        paint.setColor(0xFFF4F1FF);
        paint.setStrokeWidth(2 * d);
        paint.setAlpha((int) (240 * pulse * now[STORM]));
        c.drawPath(bolt, paint);
        paint.setStyle(Paint.Style.FILL);
        flash -= dt * 1.9f;
    }

    private void forge(float x, int h) {
        bolt.rewind();
        float y = 0;
        bolt.moveTo(x, y);
        while (y < h * 0.55f) {
            x += (random.nextFloat() - 0.5f) * 46 * d;
            y += (14 + random.nextFloat() * 22) * d;
            bolt.lineTo(x, y);
            if (random.nextFloat() < 0.22f) {
                float bx = x, by = y, side = random.nextBoolean() ? 1 : -1;
                for (int i = 0; i < 3; i++) {
                    bx += side * (10 + random.nextFloat() * 18) * d;
                    by += (8 + random.nextFloat() * 14) * d;
                    bolt.lineTo(bx, by);
                }
                bolt.moveTo(x, y);
            }
        }
    }

    private static Bitmap disc(int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float h = size / 2f;
        p.setShader(new RadialGradient(h, h, h, new int[]{0xFF000000, 0x8C000000, 0x26000000, 0},
                new float[]{0f, 0.35f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        new Canvas(b).drawRect(0, 0, size, size, p);
        return b;
    }

    /** Overlapping soft puffs along a flat base, as one alpha mask. */
    private static Bitmap cloud(int w, int h, int seed) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(b);
        Random r = new Random(seed);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 26; i++) {
            float t = r.nextFloat();
            float hump = (float) Math.sin(Math.PI * t);
            float radius = h * (0.12f + 0.2f * hump * (0.6f + r.nextFloat() * 0.4f));
            float x = w * 0.18f + t * w * 0.64f;
            float y = h * 0.66f - hump * h * 0.26f * r.nextFloat();
            p.setShader(new RadialGradient(x, y, radius, new int[]{0x66000000, 0x38000000, 0},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, radius, p);
        }
        return b;
    }
}
