package dev.hyper.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Compact in-theme feedback for launcher maintenance actions. */
final class HyperToast {
    private HyperToast() {}

    static void memoryResult(Context context, long freedMb) {
        String message = freedMb > 0
                ? "Freed " + freedMb + " MB of RAM"
                : "Memory is already optimized";

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.HORIZONTAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(context, 16), dp(context, 11), dp(context, 20),
                dp(context, 11));
        panel.setElevation(dp(context, 8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xF216180F);
        background.setCornerRadius(dp(context, 14));
        background.setStroke(dp(context, 1), 0xFF485B20);
        panel.setBackground(background);

        View accent = new View(context);
        GradientDrawable marker = new GradientDrawable();
        marker.setColor(0xFFC8FF3D);
        marker.setCornerRadius(dp(context, 2));
        accent.setBackground(marker);
        panel.addView(accent, new LinearLayout.LayoutParams(dp(context, 3),
                dp(context, 30)));

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        copyParams.setMarginStart(dp(context, 12));
        panel.addView(copy, copyParams);

        TextView title = new TextView(context);
        title.setText("HYPER OS  ·  PERFORMANCE");
        title.setTextColor(0xFFC8FF3D);
        title.setTextSize(9);
        title.setLetterSpacing(0.1f);
        title.setIncludeFontPadding(false);
        copy.addView(title);

        TextView detail = new TextView(context);
        detail.setText(message);
        detail.setTextColor(Color.WHITE);
        detail.setTextSize(13);
        detail.setIncludeFontPadding(false);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(context, 4);
        copy.addView(detail, detailParams);

        Toast toast = new Toast(context);
        toast.setDuration(Toast.LENGTH_SHORT);
        toast.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0,
                dp(context, 44));
        toast.setView(panel);
        toast.show();
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
