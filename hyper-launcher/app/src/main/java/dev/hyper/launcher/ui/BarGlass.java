package dev.hyper.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.List;

/**
 * The material behind the top bar: each group of controls rests on a frosted
 * capsule, and a lighter frosted highlight slides to whichever has focus.
 *
 * The frost is a tiny blurred snapshot taken only when the artwork or layout
 * changes, so sliding the highlight costs a few rounded rectangles per frame.
 * (Blurring live ran at under ten frames a second on TV hardware.)
 *
 * Must fill the same parent as {@code source}, between it and the controls.
 */
public final class BarGlass extends View {

    private static final long SLIDE_MS = 240;
    private static final int PAD_DP = 4, HEIGHT_DP = 44, SHRINK = 10;

    private static final class Capsule {
        final RectF bounds = new RectF();
        Bitmap frost;
        Shader shader;
    }

    private final View source;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frosted = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final List<List<View>> groups = new ArrayList<>();
    private final List<Capsule> capsules = new ArrayList<>();
    private final RectF pill = new RectF(), scratch = new RectF();
    private final PathInterpolator glide = new PathInterpolator(0.25f, 0.8f, 0.25f, 1f);
    private float pillAlpha, gradientTop = -1;
    private Shader pillFill;
    private ValueAnimator slide, fade;
    private View target, selected;
    private final Runnable snapshot = () -> {
        for (Capsule k : capsules) frost(k);
        invalidate();
    };

    public BarGlass(Context c, View source) {
        super(c);
        this.source = source;
        density = c.getResources().getDisplayMetrics().density;
    }

    /** The controls sharing each capsule, plus the tab marked as current. */
    public void setGroups(List<List<View>> controls, View current) {
        groups.clear();
        groups.addAll(controls);
        selected = current;
        post(this::refit);
    }

    /** Marks the tab whose page is showing. */
    public void select(View v) {
        selected = v;
        invalidate();
    }

    /** Slides the highlight to {@code v}; {@code null} removes it. */
    public void focus(View v) {
        target = v;
        if (v == null) {
            fadeTo(0f);
            return;
        }
        RectF to = bounds(v);
        if (slide != null) slide.cancel();
        if (pillAlpha < 0.05f) pill.set(to);
        RectF from = new RectF(pill);
        slide = ValueAnimator.ofFloat(0, 1);
        slide.setDuration(SLIDE_MS);
        slide.setInterpolator(glide);
        slide.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            pill.set(mix(from.left, to.left, t), mix(from.top, to.top, t),
                    mix(from.right, to.right, t), mix(from.bottom, to.bottom, t));
            invalidate();
        });
        slide.start();
        fadeTo(1f);
    }

    /** Re-reads positions after the bar lays out again. */
    public void refit() {
        boolean changed = false;
        for (int i = 0; i < groups.size(); i++) {
            if (capsules.size() <= i) capsules.add(new Capsule());
            RectF union = null;
            for (View v : groups.get(i)) {
                if (v.getVisibility() != VISIBLE || v.getWidth() == 0) continue;
                if (union == null) union = layoutBounds(v);
                else union.union(layoutBounds(v));
            }
            if (union == null) union = new RectF();
            else {
                float middle = union.centerY(), half = HEIGHT_DP * density / 2f;
                union.set(union.left - PAD_DP * density, middle - half,
                        union.right + PAD_DP * density, middle + half);
            }
            if (!union.equals(capsules.get(i).bounds)) {
                capsules.get(i).bounds.set(union);
                changed = true;
            }
        }
        if (target != null && (slide == null || !slide.isRunning())) pill.set(bounds(target));
        if (changed) snapshot.run();
        else invalidate();
    }

    /** Re-frosts once, after new artwork has finished fading in. */
    public void artworkChanged(long settleMs) {
        removeCallbacks(snapshot);
        postDelayed(snapshot, settleMs);
    }

    private void frost(Capsule k) {
        int w = Math.round(k.bounds.width() / SHRINK), h = Math.round(k.bounds.height() / SHRINK);
        if (w < 2 || h < 2) return;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF000000);
        c.scale(w / k.bounds.width(), h / k.bounds.height());
        c.translate(-k.bounds.left, -k.bounds.top);
        source.draw(c);
        blur(b);
        BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(k.bounds.width() / w, k.bounds.height() / h);
        m.postTranslate(k.bounds.left, k.bounds.top);
        shader.setLocalMatrix(m);
        k.frost = b;
        k.shader = shader;
    }

    /** Two small box passes; the upscale back to size does the rest. */
    private static void blur(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] in = new int[w * h], out = new int[w * h];
        b.getPixels(in, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int r = 0, g = 0, bl = 0, n = 0;
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++) {
                            int xx = x + dx, yy = y + dy;
                            if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                            int p = in[yy * w + xx];
                            r += (p >> 16) & 255;
                            g += (p >> 8) & 255;
                            bl += p & 255;
                            n++;
                        }
                    out[y * w + x] = 0xFF000000 | (r / n) << 16 | (g / n) << 8 | bl / n;
                }
            System.arraycopy(out, 0, in, 0, in.length);
        }
        b.setPixels(in, 0, w, 0, 0, w, h);
    }

    private void fadeTo(float to) {
        if (fade != null) fade.cancel();
        if (pillAlpha == to) return;
        fade = ValueAnimator.ofFloat(pillAlpha, to);
        fade.setDuration(160);
        fade.addUpdateListener(a -> {
            pillAlpha = (float) a.getAnimatedValue();
            invalidate();
        });
        fade.start();
    }

    private RectF layoutBounds(View v) {
        Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
        ((ViewGroup) getParent()).offsetDescendantRectToMyCoords(v, r);
        return new RectF(r);
    }

    private RectF bounds(View v) {
        RectF r = layoutBounds(v);
        // Slightly proud of its control, so focus reads as lifted.
        r.inset(-2 * density, -2 * density);
        return r;
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private void round(Canvas c, RectF r, Paint p) {
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p);
    }

    @Override protected void onDraw(Canvas c) {
        for (Capsule k : capsules) {
            if (k.bounds.isEmpty() || k.shader == null) continue;
            frosted.setShader(k.shader);
            round(c, k.bounds, frosted);
            // Smoked, so the bar stays quiet over bright artwork.
            paint.setColor(0x8C0A0A0C);
            round(c, k.bounds, paint);
            paint.setColor(0x21FFFFFF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, 0.5f * density));
            round(c, k.bounds, paint);
            paint.setStyle(Paint.Style.FILL);
        }
        // Where you are, quietly, while focus is elsewhere.
        if (selected != null && selected.getWidth() > 0 && pillAlpha < 1f) {
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha((int) (30 * (1 - pillAlpha)));
            round(c, layoutBounds(selected), paint);
        }
        if (pillAlpha > 0f && !pill.isEmpty()) drawFocus(c);
    }

    /** A raised pane of lighter frost: soft lift, even fill, one fine edge. */
    private void drawFocus(Canvas c) {
        // A lift built from two faint offsets; a real blur is too costly here.
        paint.setColor(0xFF000000);
        for (int i = 2; i >= 1; i--) {
            scratch.set(pill);
            scratch.inset(-i * density, -i * density);
            scratch.offset(0, 2 * i * density);
            paint.setAlpha((int) (28 * pillAlpha));
            round(c, scratch, paint);
        }
        if (pillFill == null || gradientTop != pill.top) {
            gradientTop = pill.top;
            pillFill = new LinearGradient(0, pill.top, 0, pill.bottom,
                    0xFF67676D, 0xFF4A4A50, Shader.TileMode.CLAMP);
        }
        paint.setColor(0xFFFFFFFF);
        paint.setShader(pillFill);
        paint.setAlpha((int) (225 * pillAlpha));
        round(c, pill, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 0.6f * density));
        paint.setColor(0xFFFFFFFF);
        paint.setAlpha((int) (70 * pillAlpha));
        round(c, pill, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
    }
}
