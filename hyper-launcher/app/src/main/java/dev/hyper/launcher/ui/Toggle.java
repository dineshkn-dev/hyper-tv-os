package dev.hyper.launcher.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** A sliding switch drawn to match the launcher; state is set, not focused. */
public final class Toggle extends FrameLayout {

    private static final int ON = 0xFF34C759;
    private final View knob;
    private boolean on, focusedRow;

    public Toggle(Context c, boolean initial) {
        super(c);
        knob = new View(c);
        knob.setBackground(Ui.rounded(c, Ui.WHITE, 10));
        knob.setElevation(Ui.dp(c, 2));
        LayoutParams lp = new LayoutParams(Ui.dp(c, 18), Ui.dp(c, 18), Gravity.CENTER_VERTICAL);
        lp.leftMargin = Ui.dp(c, 3);
        addView(knob, lp);
        on = initial;
        knob.setTranslationX(on ? Ui.dp(c, 18) : 0);
        paint();
    }

    public void set(boolean value) {
        on = value;
        knob.animate().translationX(on ? Ui.dp(getContext(), 18) : 0)
                .setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
        paint();
    }

    /** Keeps the off track visible on a white focused row. */
    public void onRowFocus(boolean focused) {
        focusedRow = focused;
        paint();
    }

    private void paint() {
        setBackground(Ui.rounded(getContext(),
                on ? ON : focusedRow ? 0x33000000 : 0x40FFFFFF, 12));
    }
}
