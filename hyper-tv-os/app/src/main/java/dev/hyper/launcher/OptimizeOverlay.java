package dev.hyper.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.ReactorView;
import dev.hyper.launcher.ui.Ui;

/**
 * Full-screen memory optimization: {@link ReactorView} provides the spectacle,
 * this adds the readings and runs the sweep. Back leaves early; the sweep
 * itself always finishes.
 */
final class OptimizeOverlay {

    /** Long enough for the motion to read, even when the sweep is instant. */
    private static final long MIN_MS = 2800;
    private static final long LINGER_MS = 2600;
    private static final String[] STAGES = {
            "Scanning memory", "Closing background apps", "Reclaiming space"};
    private static boolean running;

    private OptimizeOverlay() {}

    static void run(Activity a, Runnable finished) {
        if (running || a.isFinishing() || a.isDestroyed()) return;
        running = true;

        Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF010207);
        root.setFocusable(true);
        float before = used(a);
        ReactorView reactor = new ReactorView(a, before);
        root.addView(reactor, new FrameLayout.LayoutParams(-1, -1));

        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        // The gauge is centred at 43% of the height; the number sits inside it.
        LinearLayout reading = column(a);
        TextView percent = text(a, percentOf(before), 54, Ui.WHITE, "sans-serif-thin");
        percent.setFontFeatureSettings("tnum");
        reading.addView(percent);
        TextView caption = text(a, "IN USE", 10, 0xB3FFFFFF, "sans-serif-medium");
        caption.setLetterSpacing(0.32f);
        reading.addView(caption);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, Ui.dp(a, 110),
                Gravity.TOP);
        rp.topMargin = Math.round(screenH * 0.43f) - Ui.dp(a, 48);
        root.addView(reading, rp);

        LinearLayout words = column(a);
        TextView title = text(a, STAGES[0], 22, Ui.WHITE, "sans-serif-light");
        title.setLetterSpacing(0.04f);
        words.addView(title);
        TextView detail = text(a, "Optimizing your TV", 12, Ui.FAINT, "sans-serif");
        detail.setPadding(0, Ui.dp(a, 8), 0, 0);
        words.addView(detail);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        wp.bottomMargin = Ui.dp(a, 52);
        root.addView(words, wp);
        dialog.setContentView(root);

        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setWindowAnimations(0);
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        Handler main = new Handler(Looper.getMainLooper());
        boolean[] closing = {false};
        Runnable close = () -> {
            if (closing[0] || !dialog.isShowing() || a.isDestroyed()) return;
            closing[0] = true;
            root.animate().alpha(0f).setDuration(340).withEndAction(() -> {
                if (!a.isDestroyed()) dialog.dismiss();
            }).start();
        };
        dialog.setOnKeyListener((dd, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK) return false;
            if (e.getAction() == android.view.KeyEvent.ACTION_UP) close.run();
            return true;
        });
        root.setAlpha(0f);
        dialog.show();
        root.requestFocus();
        root.animate().alpha(1f).setDuration(380).start();
        words.setAlpha(0f);
        words.setTranslationY(Ui.dp(a, 14));
        words.animate().alpha(1f).translationY(0).setStartDelay(220)
                .setDuration(500).setInterpolator(Ui.EASE).start();

        boolean[] complete = {false};
        for (int i = 1; i < STAGES.length; i++) {
            String stage = STAGES[i];
            main.postDelayed(() -> {
                if (!complete[0]) swap(title, stage);
            }, i * MIN_MS / STAGES.length);
        }
        // The number follows the gauge while it drains.
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            private String shown = "";
            @Override public void doFrame(long nanos) {
                if (!dialog.isShowing()) return;
                String now = percentOf(reactor.level());
                if (!now.equals(shown)) percent.setText(shown = now);
                Choreographer.getInstance().postFrameCallback(this);
            }
        });

        long started = SystemClock.uptimeMillis();
        MemoryOptimizer.sweep(a.getApplicationContext(), freed -> main.postDelayed(() -> {
            running = false;
            complete[0] = true;
            if (finished != null) finished.run();
            if (!dialog.isShowing() || a.isDestroyed()) return;
            float after = used(a);
            reactor.complete(after);
            swap(title, freed > 0 ? freed + " MB freed" : "Already optimized");
            swap(detail, freed > 0 && after < before
                    ? "Memory in use  " + percentOf(before) + "  →  " + percentOf(after)
                    : "Nothing more to reclaim");
            detail.setTextColor(Ui.DIM);
            main.postDelayed(close, LINGER_MS);
        }, Math.max(0, MIN_MS - (SystemClock.uptimeMillis() - started))));
        dialog.setOnDismissListener(dd -> reactor.stop());
    }

    /** Old words lift away, new ones rise into their place. */
    private static void swap(TextView view, String next) {
        float shift = Ui.dp(view.getContext(), 10);
        view.animate().alpha(0f).translationY(-shift).setDuration(140).withEndAction(() -> {
            view.setText(next);
            view.setTranslationY(shift);
            view.animate().alpha(1f).translationY(0).setDuration(380)
                    .setInterpolator(Ui.EASE).start();
        }).start();
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }

    private static TextView text(Context c, String s, float sp, int color, String family) {
        TextView t = Ui.text(c, s, sp, color);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private static String percentOf(float level) {
        return Math.round(level * 100) + "%";
    }

    private static float used(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.totalMem > 0 ? (m.totalMem - m.availMem) / (float) m.totalMem : 0;
    }
}
