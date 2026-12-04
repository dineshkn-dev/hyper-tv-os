package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.TextClock;

/**
 * A right-aligned clock that never jitters: every digit gets the same cell,
 * whatever the TV's font does.
 */
public final class SteadyClock extends TextClock {

    public SteadyClock(Context c) {
        super(c);
    }

    /** The width this clock needs to show {@code text}. */
    public float widthOf(CharSequence text) {
        Paint p = getPaint();
        float cell = cell(p), width = 0;
        for (int i = 0; i < text.length(); i++) width += advance(p, text, i, cell);
        return width;
    }

    @Override protected void onDraw(Canvas canvas) {
        Paint p = getPaint();
        p.setColor(getCurrentTextColor());
        CharSequence text = getText();
        float cell = cell(p);
        float x = getWidth() - getPaddingRight() - widthOf(text);
        for (int i = 0; i < text.length(); i++) {
            float advance = advance(p, text, i, cell);
            float own = p.measureText(text, i, i + 1);
            canvas.drawText(text, i, i + 1, x + (advance - own) / 2f, getBaseline(), p);
            x += advance;
        }
    }

    private static float advance(Paint p, CharSequence text, int i, float cell) {
        return Character.isDigit(text.charAt(i)) ? cell : p.measureText(text, i, i + 1);
    }

    private static float cell(Paint p) {
        float widest = 0;
        for (char d = '0'; d <= '9'; d++)
            widest = Math.max(widest, p.measureText(String.valueOf(d)));
        return widest;
    }
}
