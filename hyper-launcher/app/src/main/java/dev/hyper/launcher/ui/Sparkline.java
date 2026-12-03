package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/** The recent history of one reading as a filled line. Redraws only on new data. */
public final class Sparkline extends View {

    private static final int POINTS = 45;

    private final float[] values = new float[POINTS];
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path(), area = new Path();
    private final int color;
    private final float floor;
    private int count;

    /** {@code floor} is the smallest full-scale value, so noise stays small. */
    public Sparkline(Context c, int color, float floor) {
        super(c);
        this.color = color;
        this.floor = floor;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(color);
    }

    public void add(float value) {
        if (count == POINTS) System.arraycopy(values, 1, values, 0, --count);
        values[count++] = value;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        fill.setShader(new LinearGradient(0, 0, 0, h,
                (color & 0x00FFFFFF) | 0x55000000, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        float grid = getHeight() - 1;
        line.setAlpha(30);
        c.drawLine(0, grid, getWidth(), grid, line);
        line.setAlpha(255);
        if (count < 2) return;
        float top = floor;
        for (int i = 0; i < count; i++) top = Math.max(top, values[i] * 1.15f);
        float step = getWidth() / (float) (POINTS - 1), start = getWidth() - step * (count - 1);
        path.rewind();
        for (int i = 0; i < count; i++) {
            float x = start + i * step;
            float y = getHeight() - 2 - values[i] / top * (getHeight() - 6);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        area.set(path);
        area.lineTo(getWidth(), getHeight());
        area.lineTo(start, getHeight());
        area.close();
        c.drawPath(area, fill);
        c.drawPath(path, line);
    }
}
