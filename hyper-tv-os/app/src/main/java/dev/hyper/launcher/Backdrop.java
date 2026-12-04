package dev.hyper.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.LruCache;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.hyper.launcher.ui.Ui;

/**
 * Full-screen artwork behind Home: cross-fades to whatever holds focus.
 *
 * Colour grade and shading are baked into each picture off the main thread, so
 * the screen only ever draws one opaque bitmap (two during a fade). Blending
 * them live was too much for TV hardware.
 */
final class Backdrop extends FrameLayout {

    /** For the picture being waited on. */
    private static final ExecutorService COMPOSER = Executors.newFixedThreadPool(2);
    /** For pictures likely to be wanted next, never in the way of that one. */
    private static final ExecutorService AHEAD = Executors.newSingleThreadExecutor();
    /** Finished pictures, about 3.6 MB each: moving back and forth is then instant. */
    private static final LruCache<String, Bitmap> READY = new LruCache<>(7);
    private static final int WIDTH = 1280, HEIGHT = 720;
    private static final long SETTLE_MS = 80, FADE_MS = 180;

    private final ImageView[] layers = new ImageView[2];
    /** Holds the artwork, so it can recede while this view stays opaque. */
    private final FrameLayout stage;
    private int front;
    private volatile int request;
    private String shown = "";
    private Runnable pending;
    private Runnable onSwap;

    Backdrop(Context c) {
        super(c);
        setBackgroundColor(Ui.BLACK);
        stage = new FrameLayout(c);
        addView(stage, new LayoutParams(-1, -1));
        for (int i = 0; i < 2; i++) {
            layers[i] = new ImageView(c);
            layers[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            layers[i].setAlpha(0f);
            stage.addView(layers[i], new LayoutParams(-1, -1));
        }
    }

    /** Sets how strongly the artwork shows behind the current page. */
    void strength(float alpha) {
        stage.animate().alpha(alpha).setDuration(320).start();
        if (onSwap != null) onSwap.run();
    }

    /** Runs whenever the picture starts to change. */
    void setOnSwap(Runnable r) {
        onSwap = r;
    }

    /** Shows artwork from a URI, or a wash of the app's own colour. */
    void show(String key, String imageUri, Drawable fallback) {
        if (key.equals(shown)) return;
        shown = key;
        int token = ++request;
        removeCallbacks(pending);
        Bitmap ready = READY.get(key);
        if (ready != null) {
            swap(new BitmapDrawable(getResources(), ready));
            return;
        }
        // Debounced so holding a direction key doesn't decode every card passed.
        pending = () -> {
            // Drawables are read here, on the main thread; composing happens off it.
            int tint = dominant(fallback);
            Context app = getContext().getApplicationContext();
            COMPOSER.execute(() -> {
                if (token != request) return;
                Bitmap made = make(app, key, imageUri);
                Bitmap result = made != null ? made : wash(tint);
                // A wash standing in for art that failed isn't kept: try again next time.
                if (made == null && empty(imageUri)) READY.put(key, result);
                result.prepareToDraw();
                post(() -> {
                    if (token == request) swap(new BitmapDrawable(getResources(), result));
                });
            });
        };
        postDelayed(pending, SETTLE_MS);
    }

    /** Composes artwork that is likely to be focused next. */
    void prepare(String key, String imageUri) {
        if (empty(imageUri) || READY.get(key) != null) return;
        Context app = getContext().getApplicationContext();
        AHEAD.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            if (READY.get(key) == null) make(app, key, imageUri);
        });
    }

    /** Loads, grades and remembers one picture. Off the main thread only. */
    private static Bitmap make(Context app, String key, String imageUri) {
        if (empty(imageUri)) return null;
        String large = LargerArt.of(imageUri);
        Bitmap art = BitmapLoader.read(app, large, WIDTH, HEIGHT);
        // The bigger copy isn't there: use what the app supplied.
        if (art == null && !large.equals(imageUri))
            art = BitmapLoader.read(app, imageUri, WIDTH, HEIGHT);
        if (art == null) return null;
        Bitmap out = picture(art);
        out.prepareToDraw();
        READY.put(key, out);
        return out;
    }

    /** Gives the memory back while something else, such as a film, is on screen. */
    static void release() {
        READY.evictAll();
    }

    private static boolean empty(String uri) {
        return uri == null || uri.isEmpty();
    }

    private void swap(Drawable d) {
        int back = 1 - front;
        ImageView old = layers[front], next = layers[back];
        old.animate().cancel();
        next.animate().cancel();
        if (old.getDrawable() != null) old.setAlpha(1f);
        next.setImageDrawable(d);
        next.setAlpha(0f);
        next.bringToFront();
        // The old picture is dropped once covered, so it costs nothing at rest.
        next.animate().alpha(1f).setDuration(FADE_MS)
                .withEndAction(() -> old.setAlpha(0f)).start();
        front = back;
        if (onSwap != null) onSwap.run();
    }

    private static Bitmap picture(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(1.18f);
        float contrast = 1.14f, shift = 128f * (1f - contrast);
        m.postConcat(new ColorMatrix(new float[]{
                contrast, 0, 0, 0, shift,
                0, contrast, 0, 0, shift,
                0, 0, contrast, 0, shift,
                0, 0, 0, 1, 0}));
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(m));
        // Centre crop to 16:9.
        int w = source.getWidth(), h = source.getHeight();
        int cropW = Math.min(w, h * 16 / 9), cropH = Math.min(h, w * 9 / 16);
        Rect from = new Rect((w - cropW) / 2, (h - cropH) / 2,
                (w + cropW) / 2, (h + cropH) / 2);
        c.drawColor(Ui.BLACK);
        c.drawBitmap(source, from, new Rect(0, 0, WIDTH, HEIGHT), p);
        shade(c);
        out.setHasAlpha(false);
        return out;
    }

    private static Bitmap wash(int color) {
        // Smooth enough to compose small and let the GPU scale it up.
        Bitmap out = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Ui.BLACK);
        gradient(c, GradientDrawable.Orientation.TR_BL, new int[]{color, 0xFF000000});
        shade(c);
        out.setHasAlpha(false);
        return out;
    }

    private static void shade(Canvas c) {
        gradient(c, GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xF2000000, 0x73000000, 0x00000000});
        gradient(c, GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xFF000000, 0xB3000000, 0x00000000});
        gradient(c, GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xB3000000, 0x33000000, 0x00000000});
    }

    private static void gradient(Canvas c, GradientDrawable.Orientation o, int[] colors) {
        GradientDrawable g = new GradientDrawable(o, colors);
        g.setDither(true);
        g.setBounds(0, 0, c.getWidth(), c.getHeight());
        g.draw(c);
    }

    private static int dominant(Drawable source) {
        int color = 0xFF2C2C30;
        if (source == null) return color;
        Bitmap b = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888);
        Rect old = source.copyBounds();
        source.setBounds(0, 0, 12, 12);
        source.draw(new Canvas(b));
        source.setBounds(old);
        float best = -1;
        float[] hsv = new float[3];
        for (int x = 0; x < 12; x++)
            for (int y = 0; y < 12; y++) {
                int p = b.getPixel(x, y);
                if (Color.alpha(p) < 200) continue;
                Color.colorToHSV(p, hsv);
                float score = hsv[1] * hsv[2];
                if (score > best) {
                    best = score;
                    color = p;
                }
            }
        b.recycle();
        return color;
    }
}
