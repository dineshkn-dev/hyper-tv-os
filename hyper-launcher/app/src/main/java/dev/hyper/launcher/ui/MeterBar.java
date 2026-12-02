package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/** A thin gradient scale with a marker that glides to the current reading. */
public final class MeterBar extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] colors;
    private final float target;
    private float shown;

    public MeterBar(Context c, float fraction, int... colors) {
        super(c);
        this.colors = colors;
        target = Math.max(0, Math.min(1, fraction));
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(getContext(), 12));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, target);
        a.setDuration(800);
        a.setStartDelay(160);
        a.setInterpolator(Ui.EASE);
        a.addUpdateListener(v -> {
            shown = (float) v.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override protected void onDraw(Canvas c) {
        float r = getHeight() / 2f, bar = Ui.dp(getContext(), 5);
        paint.setShader(new LinearGradient(0, 0, getWidth(), 0, colors, null,
                Shader.TileMode.CLAMP));
        c.drawRoundRect(0, r - bar / 2, getWidth(), r + bar / 2, bar, bar, paint);
        paint.setShader(null);
        float x = r + shown * (getWidth() - 2 * r);
        paint.setColor(0xFF1C1C1F);
        c.drawCircle(x, r, r, paint);
        paint.setColor(Ui.WHITE);
        c.drawCircle(x, r, r * 0.65f, paint);
    }
}
