package dev.hyper.launcher.weather;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

import java.util.function.IntConsumer;

import dev.hyper.launcher.ui.Ui;

/**
 * A focusable forecast row. Hourly is one pane with a temperature curve and a
 * lens that glides along it; daily is a card per day, the chosen one rising.
 * Left and right move; leaving returns to now.
 */
final class ForecastStrip extends View {

    private static final int GAP_DP = 8, HEADROOM_DP = 6;
    private static final int WARM = 0xFFFFD27A, COOL = 0xFF7FD4FF;

    private final boolean hourly;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint range = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path line = new Path(), fill = new Path();
    private final float d;
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private Forecast forecast;
    private int selected;
    private float cursor, grow = 1, lit;
    private ValueAnimator glide, light;
    /** Called with the selected index, or -1 when focus leaves. */
    private IntConsumer listener;

    ForecastStrip(Context c, boolean hourly) {
        super(c);
        this.hourly = hourly;
        d = c.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        range.setShader(new LinearGradient(0, 0, 90 * d, 0, COOL, 0xFFFFB45C,
                Shader.TileMode.CLAMP));
    }

    void setListener(IntConsumer l) {
        listener = l;
    }

    void bind(Forecast f, boolean animate) {
        forecast = f;
        selected = Math.max(0, Math.min(selected, count() - 1));
        if (animate) {
            ValueAnimator a = ValueAnimator.ofFloat(0, 1);
            a.setDuration(900);
            a.setStartDelay(150);
            a.setInterpolator(Ui.EASE);
            a.addUpdateListener(v -> {
                grow = (float) v.getAnimatedValue();
                invalidate();
            });
            grow = 0;
            a.start();
        }
        invalidate();
    }

    private int count() {
        if (forecast == null) return 0;
        return hourly ? Math.min(12, (forecast.hours.size() + 1) / 2) : forecast.days.size();
    }

    Forecast.Hour hour(int i) {
        return forecast.hours.get(i * 2);
    }

    private RectF card(int i, RectF into) {
        int n = count();
        float width = (getWidth() - GAP_DP * d * (n - 1)) / n;
        float left = i * (width + GAP_DP * d);
        into.set(left, HEADROOM_DP * d, left + width, getHeight());
        return into;
    }

    private void select(int i) {
        int next = Math.max(0, Math.min(count() - 1, i));
        if (next == selected) return;
        selected = next;
        if (glide != null) glide.cancel();
        glide = ValueAnimator.ofFloat(cursor, selected);
        glide.setDuration(300);
        glide.setInterpolator(Ui.EASE);
        glide.addUpdateListener(v -> {
            cursor = (float) v.getAnimatedValue();
            invalidate();
        });
        glide.start();
        if (listener != null) listener.accept(selected);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) select(selected - 1);
        else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) select(selected + 1);
        else return super.onKeyDown(code, e);
        return true;
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        if (light != null) light.cancel();
        light = ValueAnimator.ofFloat(lit, has ? 1 : 0);
        light.setDuration(260);
        light.addUpdateListener(v -> {
            lit = (float) v.getAnimatedValue();
            invalidate();
        });
        light.start();
        if (listener != null) listener.accept(has ? selected : -1);
    }

    @Override protected void onDraw(Canvas c) {
        if (count() == 0) return;
        paint.setTextAlign(Paint.Align.CENTER);
        if (hourly) hours(c);
        else week(c);
    }

    /* ---------------- hourly ---------------- */

    private int temp(int i) {
        return i == 0 ? forecast.temp : hour(i).temp;
    }

    private void hours(Canvas c) {
        float w = getWidth(), h = getHeight();
        glass(c, box(0, 0, w, h), 22 * d, 0x38000000, 0x1FFFFFFF);
        int n = count();
        float slot = (w - 16 * d) / n;
        if (lit > 0.01f) {
            // The lens: a soft raised capsule over the chosen time.
            float x = 8 * d + cursor * slot;
            glass(c, box(x + 3 * d, 5 * d, x + slot - 3 * d, h - 5 * d), 24 * d,
                    alpha(0xFFFFFF, 0.17f * lit), alpha(0xFFFFFF, 0.38f * lit));
        }
        int low = 99, high = -99;
        for (int i = 0; i < n; i++) {
            low = Math.min(low, temp(i));
            high = Math.max(high, temp(i));
        }
        float span = Math.max(1, high - low), top = 76 * d, bottom = h - 27 * d;
        line.rewind();
        float px = 0, py = 0, dotX = 0, dotY = 0;
        for (int i = 0; i < n; i++) {
            float x = 8 * d + slot * (i + 0.5f);
            float y = bottom - (temp(i) - low) / span * (bottom - top) * grow;
            if (i == 0) line.moveTo(x, y);
            else line.cubicTo((px + x) / 2, py, (px + x) / 2, y, x, y);
            int from = (int) cursor;
            if (i == from) {
                dotX = x;
                dotY = y;
            } else if (i == from + 1) {
                float t = cursor - from;
                dotX += (x - dotX) * t;
                dotY += (y - dotY) * (t * t * (3 - 2 * t));
            }
            px = x;
            py = y;
        }
        fill.set(line);
        fill.lineTo(px, h - 14 * d);
        fill.lineTo(8 * d + slot * 0.5f, h - 14 * d);
        fill.close();
        area.setShader(new LinearGradient(0, top, 0, h - 14 * d, 0x4DFFD27A, 0x00FFD27A,
                Shader.TileMode.CLAMP));
        c.drawPath(fill, area);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f * d);
        paint.setColor(WARM);
        c.drawPath(line, paint);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n; i++) {
            Forecast.Hour x = hour(i);
            float mid = 8 * d + slot * (i + 0.5f);
            float near = Math.max(0, 1 - Math.abs(i - cursor)) * lit;
            float y = bottom - (temp(i) - low) / span * (bottom - top) * grow;
            text(c, i == 0 ? "Now" : Forecast.format(x.time, "h a"), mid, 21 * d, 10,
                    alpha(0xFFFFFF, 0.65f + 0.35f * near), near > 0.5f);
            Glyph.draw(c, i == 0 ? forecast.sky : x.sky, i == 0 ? forecast.day : x.day,
                    mid, 42 * d, (23 + 6 * near) * d);
            paint.setColor(0xCCFFFFFF);
            c.drawCircle(mid, y, 2 * d, paint);
            text(c, temp(i) + "°", mid, y - (8 + 2 * near) * d, 12 + 3 * near, 0xFFFFFFFF, true);
            if (x.rainChance >= 20) text(c, x.rainChance + "%", mid, h - 7 * d, 9, COOL, true);
        }
        if (lit > 0.01f) {
            paint.setColor(alpha(0xFFD27A, 0.35f * lit));
            c.drawCircle(dotX, dotY, 9 * d, paint);
            paint.setColor(alpha(0xFFFFFF, lit));
            c.drawCircle(dotX, dotY, 4 * d, paint);
        }
    }

    /* ---------------- daily ---------------- */

    private void week(Canvas c) {
        int low = 99, high = -99;
        for (Forecast.Day x : forecast.days) {
            low = Math.min(low, x.low);
            high = Math.max(high, x.high);
        }
        float span = Math.max(1, high - low);
        for (int i = 0; i < count(); i++) {
            Forecast.Day x = forecast.days.get(i);
            float near = Math.max(0, 1 - Math.abs(i - cursor)) * lit;
            card(i, box);
            c.save();
            c.translate(0, -HEADROOM_DP * d * near);
            float top = box.top, left = box.left, right = box.right, mid = box.centerX();
            glass(c, box, 20 * d, mix(0x38000000, 0x4DFFFFFF, near),
                    mix(0x1FFFFFFF, 0x99FFFFFF, near));
            paint.setTextAlign(Paint.Align.LEFT);
            text(c, i == 0 ? "Today" : Forecast.format(x.date, "EEE"), left + 12 * d,
                    top + 21 * d, 11, 0xFFFFFFFF, true);
            if (x.rainChance >= 20)
                text(c, x.rainChance + "%", left + 12 * d, top + 36 * d, 9, COOL, true);
            Glyph.draw(c, x.sky, true, right - 24 * d, top + 25 * d, (27 + 5 * near) * d);
            text(c, x.high + "°", left + 12 * d, top + 61 * d, 18, 0xFFFFFFFF, true);
            float used = paint.measureText(x.high + "°");
            text(c, x.low + "°", left + 17 * d + used, top + 61 * d, 12, 0x99FFFFFF, false);
            paint.setTextAlign(Paint.Align.CENTER);
            // This day's range within the week's.
            float from = left + 12 * d, to = right - 12 * d, y = top + 75 * d;
            paint.setColor(0x2BFFFFFF);
            c.drawRoundRect(from, y, to, y + 4 * d, 2 * d, 2 * d, paint);
            float a = from + (x.low - low) / span * (to - from);
            float b = from + (x.high - low) / span * (to - from);
            float centre = (a + b) / 2, half = Math.max(3 * d, (b - a) / 2) * grow;
            c.save();
            c.translate(from, 0);
            c.drawRoundRect(centre - half - from, y, centre + half - from, y + 4 * d,
                    2 * d, 2 * d, range);
            c.restore();
            c.restore();
        }
    }

    /* ---------------- drawing ---------------- */

    private RectF box(float l, float t, float r, float b) {
        box.set(l, t, r, b);
        return box;
    }

    private void glass(Canvas c, RectF r, float radius, int body, int edge) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(body);
        c.drawRoundRect(r, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(d);
        paint.setColor(edge);
        c.drawRoundRect(r, radius, radius, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private static int alpha(int rgb, float a) {
        return (rgb & 0x00FFFFFF) | Math.round(255 * Math.max(0, Math.min(1, a))) << 24;
    }

    private static int mix(int from, int to, float t) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            out |= Math.round(a + (b - a) * t) << shift;
        }
        return out;
    }

    private void text(Canvas c, String s, float x, float y, float sp, int color, boolean bold) {
        paint.setColor(color);
        paint.setTextSize(sp * d);
        paint.setTypeface(bold ? medium : regular);
        c.drawText(s, x, y, paint);
    }
}
