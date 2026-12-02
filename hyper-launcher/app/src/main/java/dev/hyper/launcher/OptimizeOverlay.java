package dev.hyper.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.Ui;

/**
 * Full-screen memory optimization: a gauge of memory in use with light drawn
 * into it while the sweep runs, which then settles to the new reading.
 * Back leaves early; the sweep itself always finishes.
 */
final class OptimizeOverlay {

    /** Long enough for the motion to read, even when the sweep is instant. */
    private static final long MIN_MS = 2200;
    private static final long LINGER_MS = 1900;
    private static boolean running;

    private OptimizeOverlay() {}

    static void run(Activity a, Runnable finished) {
        if (running || a.isFinishing() || a.isDestroyed()) return;
        running = true;

        Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xEB000000);
        root.setFocusable(true);
        Orb orb = new Orb(a, used(a));
        LinearLayout column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);

        FrameLayout dial = new FrameLayout(a);
        dial.addView(orb, new FrameLayout.LayoutParams(-1, -1));
        TextView percent = Ui.text(a, Math.round(used(a) * 100) + "%", 52, Ui.WHITE);
        percent.setTypeface(android.graphics.Typeface.create("sans-serif-thin", 0));
        percent.setGravity(Gravity.CENTER);
        dial.addView(percent, new FrameLayout.LayoutParams(-1, -1));
        column.addView(dial, new LinearLayout.LayoutParams(Ui.dp(a, 300), Ui.dp(a, 300)));

        TextView title = Ui.text(a, "Optimizing", 22, Ui.WHITE);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        column.addView(title);
        TextView detail = Ui.text(a, "Closing background apps", 13, Ui.DIM);
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(0, Ui.dp(a, 10), 0, 0);
        column.addView(detail);
        root.addView(column, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        dialog.setContentView(root);

        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setWindowAnimations(android.R.style.Animation_Toast);
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        dialog.show();
        root.requestFocus();
        column.setAlpha(0f);
        column.setScaleX(0.9f);
        column.setScaleY(0.9f);
        column.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(500).setInterpolator(Ui.EASE).start();

        // Not the dialog's view: its posts would never run after an early Back.
        Handler main = new Handler(Looper.getMainLooper());
        long started = SystemClock.uptimeMillis();
        MemoryOptimizer.sweep(a.getApplicationContext(), freed -> main.postDelayed(() -> {
            running = false;
            if (finished != null) finished.run();
            if (!dialog.isShowing() || a.isDestroyed()) return;
            float now = used(a);
            ValueAnimator count = ValueAnimator.ofFloat(orb.level, now);
            count.setDuration(900);
            count.setInterpolator(Ui.EASE);
            count.addUpdateListener(v -> {
                orb.level = (float) v.getAnimatedValue();
                percent.setText(Math.round(orb.level * 100) + "%");
            });
            count.start();
            orb.complete();
            title.setText(freed > 0 ? freed + " MB freed" : "All clear");
            detail.setText(freed > 0 ? "Memory optimized" : "Memory was already optimized");
            title.setAlpha(0f);
            title.setTranslationY(Ui.dp(a, 12));
            title.animate().alpha(1f).translationY(0)
                    .setDuration(450).setInterpolator(Ui.EASE).start();
            main.postDelayed(() -> {
                if (dialog.isShowing() && !a.isDestroyed()) dialog.dismiss();
            }, LINGER_MS);
        }, Math.max(0, MIN_MS - (SystemClock.uptimeMillis() - started))));
        dialog.setOnDismissListener(d -> orb.stop());
    }

    private static float used(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.totalMem > 0 ? (m.totalMem - m.availMem) / (float) m.totalMem : 0;
    }

    private static final class Orb extends View {
        private static final int CYAN = 0xFF64D2FF, VIOLET = 0xFF7D7AFF;
        private static final int PARTICLES = 46;

        float level;
        private float time, burst = -1, doneAt = -1;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix spin = new Matrix();
        private final ValueAnimator clock = ValueAnimator.ofFloat(0, 1);
        private long last;
        private Shader halo;
        private SweepGradient sweep;

        Orb(Context c, float level) {
            super(c);
            this.level = level;
            clock.setDuration(1000);
            clock.setRepeatCount(ValueAnimator.INFINITE);
            clock.setInterpolator(new LinearInterpolator());
            clock.addUpdateListener(a -> {
                long now = SystemClock.uptimeMillis();
                if (last != 0) time += Math.min(50, now - last) / 1000f;
                last = now;
                invalidate();
            });
            clock.start();
        }

        void complete() {
            doneAt = time;
        }

        void stop() {
            clock.cancel();
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = getWidth() * 0.31f;
            float dp = getResources().getDisplayMetrics().density;
            burst = doneAt < 0 ? -1 : Math.min(1f, (time - doneAt) / 0.9f);
            float calm = burst < 0 ? 1f : 1f - burst;

            // Breathing halo behind the dial.
            float breathe = 1f + 0.05f * (float) Math.sin(time * 3);
            paint.setStyle(Paint.Style.FILL);
            if (halo == null) halo = new RadialGradient(cx, cy, r * 1.55f,
                    new int[]{0x00000000, 0x335E5CE6, 0x00000000},
                    new float[]{0.4f, 0.66f, 1f}, Shader.TileMode.CLAMP);
            paint.setShader(halo);
            c.save();
            c.scale(breathe, breathe, cx, cy);
            c.drawCircle(cx, cy, r * 1.55f, paint);
            c.restore();
            paint.setShader(null);

            // Motes spiralling inward while the sweep runs.
            for (int i = 0; i < PARTICLES; i++) {
                float seed = (i * 0.618034f) % 1f;
                float life = (time * (0.35f + 0.3f * seed) + seed * 7) % 1f;
                float distance = r * (1.62f - 0.58f * life);
                double angle = i * 2.39996 + life * 1.6 + time * 0.25;
                paint.setColor(i % 3 == 0 ? VIOLET : CYAN);
                paint.setAlpha((int) (210 * calm * Math.sin(Math.PI * life)));
                c.drawCircle(cx + distance * (float) Math.cos(angle),
                        cy + distance * (float) Math.sin(angle), dp * (0.7f + seed), paint);
            }

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(7 * dp);
            paint.setColor(0x1FFFFFFF);
            c.drawCircle(cx, cy, r, paint);

            // Memory in use.
            if (sweep == null) sweep = new SweepGradient(cx, cy,
                    new int[]{CYAN, VIOLET, CYAN}, null);
            spin.setRotate(time * 110, cx, cy);
            sweep.setLocalMatrix(spin);
            paint.setColor(Color.WHITE);
            paint.setShader(sweep);
            c.drawArc(cx - r, cy - r, cx + r, cy + r, -90, 360 * level, false, paint);

            // Two fine scanning arcs, fading out on completion.
            paint.setStrokeWidth(1.5f * dp);
            paint.setAlpha((int) (255 * calm));
            float o = r + 14 * dp, in = r - 14 * dp;
            c.drawArc(cx - o, cy - o, cx + o, cy + o, time * 190, 70, false, paint);
            c.drawArc(cx - o, cy - o, cx + o, cy + o, time * 190 + 180, 70, false, paint);
            c.drawArc(cx - in, cy - in, cx + in, cy + in, -time * 130, 110, false, paint);
            paint.setShader(null);

            // One expanding ring to mark completion.
            if (burst >= 0 && burst < 1) {
                paint.setColor(Color.WHITE);
                paint.setStrokeWidth(2 * dp * (1 - burst));
                paint.setAlpha((int) (180 * (1 - burst)));
                float eased = 1 - (1 - burst) * (1 - burst);
                c.drawCircle(cx, cy, r * (1 + 0.55f * eased), paint);
            }
            paint.setAlpha(255);
        }
    }
}
