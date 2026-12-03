package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One setting: name, an explanation under it, and an accessory on the right.
 * Focus is a raised pane of frost, matching the top bar.
 */
public final class SettingsRow extends LinearLayout {

    private final GradientDrawable fill;
    private final TextView detail;

    public SettingsRow(Context c, String title, String explanation, View accessory) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setPadding(Ui.dp(c, 16), Ui.dp(c, 13), Ui.dp(c, 16), Ui.dp(c, 13));
        setMinimumHeight(Ui.dp(c, 62));
        fill = Ui.rounded(c, 0, 14);
        setBackground(fill);

        LinearLayout words = new LinearLayout(c);
        words.setOrientation(VERTICAL);
        TextView name = Ui.text(c, title, 14, Ui.TEXT);
        name.setTypeface(Ui.medium());
        words.addView(name);
        detail = Ui.text(c, explanation, 11, 0xFF9C9CA3);
        detail.setPadding(0, Ui.dp(c, 6), 0, 0);
        detail.setLineSpacing(Ui.dp(c, 2), 1f);
        words.addView(detail);
        LayoutParams lp = new LayoutParams(0, -2, 1f);
        lp.setMarginEnd(Ui.dp(c, 16));
        addView(words, lp);
        if (accessory != null) addView(accessory);
    }

    /** A value with a chevron, or just the chevron when {@code value} is null. */
    public static LinearLayout disclosure(Context c, TextView value, int chevron) {
        LinearLayout box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER_VERTICAL);
        if (value != null) box.addView(value);
        ImageView arrow = new ImageView(c);
        arrow.setImageResource(chevron);
        arrow.setColorFilter(0xFF9C9CA3);
        LayoutParams lp = new LayoutParams(Ui.dp(c, 13), Ui.dp(c, 13));
        lp.setMarginStart(Ui.dp(c, 10));
        box.addView(arrow, lp);
        return box;
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        fill.setColor(has ? 0x33FFFFFF : 0);
        fill.setStroke(Ui.dp(getContext(), 1), has ? 0x47FFFFFF : 0);
        detail.setTextColor(has ? 0xFFE5E5EA : 0xFF9C9CA3);
        animate().scaleX(has ? 1.01f : 1f).scaleY(has ? 1.01f : 1f)
                .setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
    }
}
