package dev.hyper.launcher;

import android.content.Context;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import dev.hyper.launcher.ui.Ui;

/** Short feedback as a floating capsule at the top of the screen. */
public final class HyperToast {
    private HyperToast() {}

    @SuppressWarnings("deprecation")
    public static void show(Context c, int icon, CharSequence message) {
        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 20), Ui.dp(c, 8));
        pill.setBackground(Ui.rounded(c, 0xF2F5F5F7, 28));
        ImageView badge = new ImageView(c);
        badge.setImageResource(icon);
        badge.setColorFilter(Ui.WHITE);
        badge.setPadding(Ui.dp(c, 7), Ui.dp(c, 7), Ui.dp(c, 7), Ui.dp(c, 7));
        badge.setBackground(Ui.rounded(c, Ui.BLACK, 16));
        pill.addView(badge, new LinearLayout.LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32)));
        TextView text = Ui.text(c, message, 13, Ui.BLACK);
        text.setTypeface(Ui.medium());
        text.setPadding(Ui.dp(c, 12), 0, 0, 0);
        pill.addView(text);
        Toast toast = new Toast(c.getApplicationContext());
        toast.setDuration(Toast.LENGTH_SHORT);
        toast.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, Ui.dp(c, 24));
        toast.setView(pill);
        toast.show();
    }
}
