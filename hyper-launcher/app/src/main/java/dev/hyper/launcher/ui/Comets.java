package dev.hyper.launcher.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;

/**
 * A batch of tapered, fading strokes drawn as one GPU mesh: far cheaper than
 * hundreds of antialiased lines, and the soft tails hide the aliasing.
 * Hardware drawing of vertex colours needs Android 10; older versions get lines.
 */
final class Comets {

    private final float[] points;
    private final int[] colors;
    private final Paint paint = new Paint();
    private int count;

    Comets(int capacity) {
        points = new float[capacity * 6];
        colors = new int[capacity * 6];
    }

    void clear() {
        count = 0;
    }

    /** A triangle: {@code width} wide and solid at the head, vanishing at the tail. */
    void add(float headX, float headY, float tailX, float tailY, float width, int color) {
        float dx = headX - tailX, dy = headY - tailY;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (length < 0.5f || (count + 1) * 6 > points.length) return;
        float nx = -dy / length * width / 2, ny = dx / length * width / 2;
        int n = count++ * 6;
        points[n] = headX + nx;
        points[n + 1] = headY + ny;
        points[n + 2] = headX - nx;
        points[n + 3] = headY - ny;
        points[n + 4] = tailX;
        points[n + 5] = tailY;
        // Colours are one per vertex, so they sit at the matching third.
        int v = n / 2;
        colors[v] = color;
        colors[v + 1] = color;
        colors[v + 2] = color & 0x00FFFFFF;
    }

    void draw(Canvas c) {
        if (count == 0) return;
        if (Build.VERSION.SDK_INT < 29) {
            for (int i = 0; i < count; i++) {
                int n = i * 6;
                paint.setColor(colors[n / 2]);
                paint.setStrokeWidth(2f);
                c.drawLine((points[n] + points[n + 2]) / 2, (points[n + 1] + points[n + 3]) / 2,
                        points[n + 4], points[n + 5], paint);
            }
            return;
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, count * 6, points, 0,
                null, 0, colors, 0, null, 0, 0, paint);
    }
}
