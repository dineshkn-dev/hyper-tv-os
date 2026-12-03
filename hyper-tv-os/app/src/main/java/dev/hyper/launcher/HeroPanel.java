package dev.hyper.launcher;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import dev.hyper.launcher.ui.Ui;

/** Large title block describing whatever currently holds focus on Home. */
final class HeroPanel extends LinearLayout {

    private final TextView eyebrow, title, meta, description;

    HeroPanel(Context c) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.BOTTOM);
        setPadding(Ui.dp(c, HomeRow.EDGE_DP), 0, Ui.dp(c, HomeRow.EDGE_DP), Ui.dp(c, 12));
        eyebrow = line(11, Ui.DIM, 1);
        eyebrow.setLetterSpacing(0.14f);
        title = line(32, Ui.WHITE, 1);
        title.setTypeface(Ui.medium());
        title.setIncludeFontPadding(true);
        meta = line(12, Ui.TEXT, 1);
        description = line(13, Ui.DIM, 2);
        description.setLines(2);
        description.setLineSpacing(Ui.dp(c, 3), 1f);
    }

    private TextView line(float sp, int color, int lines) {
        TextView t = Ui.text(getContext(), "", sp, color);
        t.setMaxLines(lines);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LayoutParams lp = new LayoutParams(Ui.dp(getContext(), 470), -2);
        lp.topMargin = Ui.dp(getContext(), 6);
        addView(t, lp);
        return t;
    }

    /** Lines never overlap, so fading needs no offscreen buffer. */
    @Override public boolean hasOverlappingRendering() {
        return false;
    }

    void show(String kicker, String heading, String facts, String body) {
        eyebrow.setText(kicker.toUpperCase(Locale.getDefault()));
        title.setText(heading);
        meta.setText(facts);
        meta.setVisibility(facts.isEmpty() ? INVISIBLE : VISIBLE);
        description.setText(body);
        setAlpha(0.35f);
        animate().alpha(1f).setDuration(Ui.MOTION_MS).start();
    }
}
