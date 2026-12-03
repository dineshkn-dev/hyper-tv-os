package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A category in the settings sidebar; stays marked while its page is open. */
public class SidebarItem extends LinearLayout {

    private final GradientDrawable fill;
    private final ImageView icon;
    private final TextView name;
    private boolean current;

    public SidebarItem(Context c, int iconRes, String title) {
        super(c);
        setGravity(Gravity.CENTER_VERTICAL);
        setFocusable(true);
        setClickable(true);
        setDefaultFocusHighlightEnabled(false);
        setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
        fill = Ui.rounded(c, 0, 21);
        setBackground(fill);
        icon = new ImageView(c);
        icon.setImageResource(iconRes);
        addView(icon, new LayoutParams(Ui.dp(c, 17), Ui.dp(c, 17)));
        name = Ui.text(c, title, 13, Ui.TEXT);
        name.setTypeface(Ui.medium());
        name.setPadding(Ui.dp(c, 12), 0, 0, 0);
        addView(name);
        paint();
    }

    public void setCurrent(boolean value) {
        current = value;
        paint();
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        paint();
        animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f)
                .setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
    }

    private void paint() {
        boolean has = isFocused();
        fill.setColor(has ? 0x42FFFFFF : current ? 0x17FFFFFF : 0);
        fill.setStroke(Ui.dp(getContext(), 1), has ? 0x4DFFFFFF : 0);
        int color = has || current ? Ui.WHITE : 0xFF9C9CA3;
        name.setTextColor(color);
        icon.setColorFilter(color);
    }
}
