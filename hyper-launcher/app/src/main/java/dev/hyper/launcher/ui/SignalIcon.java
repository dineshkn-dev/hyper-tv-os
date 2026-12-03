package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The fan-shaped Wi-Fi strength mark, with the unlit arcs dimmed. */
public final class SignalIcon extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int bars;
    private int color = Ui.TEXT;

    public SignalIcon(Context c, int dbm) {
        super(c);
        bars = dbm > -60 ? 3 : dbm > -72 ? 2 : 1;
    }

    public void setColor(int value) {
        color = value;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float x = getWidth() / 2f, y = getHeight() - 2 * d;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(2.1f * d);
        for (int i = 1; i <= 3; i++) {
            paint.setColor(color);
            paint.setAlpha(i <= bars ? 255 : 60);
            if (i == 1) {
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(x, y - d, 1.7f * d, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                float r = (i - 1) * 4.6f * d;
                c.drawArc(x - r, y - r, x + r, y + r, 225, 90, false, paint);
            }
        }
    }
}
