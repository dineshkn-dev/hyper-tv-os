package dev.hyper.launcher.eco;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;

import java.util.function.IntConsumer;

import dev.hyper.launcher.ui.Ui;

/**
 * CO₂ for each of the last seven days, every bar labelled, with a dashed line
 * for a usual day. Focus it and press left or right to inspect a day.
 */
public final class DayChart extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path line = new Path();
    private final float d;

    private String[] names = new String[0], values = new String[0];
    private float[] sizes = new float[0];
    private float usual;
    private int selected = UsageRepository.DAYS - 1;
    private boolean whole;
    private float grow = 1;
    private ValueAnimator rise;
    private IntConsumer listener;

    public DayChart(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(d);
        dash.setColor(0x99FFD60A);
        dash.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
    }

    public void setListener(IntConsumer l) {
        listener = l;
    }

    /** {@code kg} per day; a negative value means there is no record. */
    public void bind(String[] dayNames, String[] labels, float[] kg, float average,
                     boolean wholeWeek, boolean animate) {
        names = dayNames;
        values = labels;
        sizes = kg;
        usual = average;
        whole = wholeWeek;
        if (animate) {
            if (rise != null) rise.cancel();
            rise = ValueAnimator.ofFloat(0, 1);
            rise.setDuration(800);
            rise.setInterpolator(Ui.EASE);
            rise.addUpdateListener(v -> {
                grow = (float) v.getAnimatedValue();
                invalidate();
            });
            rise.start();
        }
        invalidate();
    }

    public int selected() {
        return selected;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1
                : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        if (step == 0) return super.onKeyDown(code, e);
        selected = Math.max(0, Math.min(UsageRepository.DAYS - 1, selected + step));
        if (listener != null) listener.accept(selected);
        return true;
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        box.set(0, 0, w, h);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isFocused() ? 0x26FFFFFF : 0x0FFFFFFF);
        c.drawRoundRect(box, 18 * d, 18 * d, paint);
        if (isFocused()) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.5f * d);
            paint.setColor(0x80FFFFFF);
            c.drawRoundRect(box, 18 * d, 18 * d, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(12 * d);
        paint.setColor(0xFFFFFFFF);
        c.drawText("CO₂ each day", 14 * d, 22 * d, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(9 * d);
        paint.setColor(0xFF9C9CA3);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText(isFocused() ? "◀ ▶ to pick a day" : "select to explore",
                w - 14 * d, 22 * d, paint);
        if (sizes.length == 0) return;

        float top = Math.max(0.001f, usual);
        for (float v : sizes) top = Math.max(top, v);
        float slot = (w - 16 * d) / sizes.length;
        float base = h - 24 * d, room = base - 52 * d;
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < sizes.length; i++) {
            boolean on = whole || i == selected;
            float mid = 8 * d + slot * (i + 0.5f);
            float height = Math.max(3 * d, room * Math.max(0, sizes[i]) / top * grow);
            box.set(mid - 10 * d, base - height, mid + 10 * d, base);
            paint.setColor(sizes[i] < 0 ? 0x1FFFFFFF : on ? 0xFF30D158 : 0x59FFFFFF);
            c.drawRoundRect(box, 5 * d, 5 * d, paint);
            paint.setTextSize(9 * d);
            paint.setColor(on ? 0xFFFFFFFF : 0xFF9C9CA3);
            c.drawText(values[i], mid, base - height - 6 * d, paint);
            paint.setTextSize(10 * d);
            c.drawText(names[i], mid, h - 9 * d, paint);
        }
        if (usual > 0) {
            float y = base - room * usual / top;
            line.rewind();
            line.moveTo(8 * d, y);
            line.lineTo(w - 8 * d, y);
            c.drawPath(line, dash);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(9 * d);
            paint.setColor(0xFFFFD60A);
            c.drawText("– – usual day", 14 * d, 36 * d, paint);
        }
    }
}
