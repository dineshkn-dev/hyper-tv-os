package dev.hyper.launcher.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * A frosted panel that unfolds from a top-bar control. Content cascades in,
 * Back folds it away again and focus returns to the control that opened it.
 */
public final class Dropdown {

    private final Activity activity;
    private final View anchor;
    private final Dialog dialog;
    private final int widthDp;
    public final LinearLayout body;
    private View initial;
    private boolean closing;

    public Dropdown(Activity a, View anchor, int widthDp) {
        activity = a;
        this.anchor = anchor;
        this.widthDp = widthDp;
        dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFC1A1A1D, 0xFC0A0A0C});
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), Ui.HAIRLINE);
        body.setBackground(bg);
        body.setElevation(dp(22));
        Ui.unclip(body);
    }

    public Dropdown add(View v, int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topMarginDp);
        body.addView(v, lp);
        return this;
    }

    /** Runs once the panel has gone, however it was closed. */
    public Dropdown onDismiss(Runnable r) {
        dialog.setOnDismissListener(d -> r.run());
        return this;
    }

    public Dropdown focus(View v) {
        initial = v;
        return this;
    }

    public void show() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        FrameLayout root = new FrameLayout(activity);
        Ui.unclip(root);
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        float s = anchor.getScaleX();
        int anchorWidth = Math.round(anchor.getWidth() * s);
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int width = dp(widthDp);
        // Right-aligned with its control, kept inside the safe area.
        int x = Math.max(dp(24), Math.min(at[0] + anchorWidth - width, screen - width - dp(32)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                width, -2, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = x;
        lp.topMargin = at[1] + Math.round(anchor.getHeight() * s) + dp(10);
        root.addView(body, lp);
        if (initial == null) {
            body.setFocusable(true);
            body.setOnClickListener(v -> close());
            initial = body;
        }
        dialog.setContentView(root);
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != KeyEvent.KEYCODE_BACK) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) close();
            return true;
        });

        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.setWindowAnimations(0);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        WindowManager.LayoutParams attrs = w.getAttributes();
        attrs.dimAmount = 0.52f;
        w.setAttributes(attrs);

        body.setPivotX(Math.max(0, Math.min(width, at[0] + anchorWidth / 2f - x)));
        body.setPivotY(0);
        body.setAlpha(0f);
        body.setScaleX(0.7f);
        body.setScaleY(0.5f);
        body.setTranslationY(-dp(8));
        body.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0)
                .setDuration(380).setInterpolator(Ui.EASE).start();
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(-dp(10));
            child.animate().alpha(1f).translationY(0).setStartDelay(70 + i * 45L)
                    .setDuration(320).setInterpolator(Ui.EASE).start();
        }
        dialog.show();
        initial.post(initial::requestFocus);
    }

    public void close() {
        if (closing) return;
        closing = true;
        body.animate().alpha(0f).scaleX(0.85f).scaleY(0.7f).translationY(-dp(8))
                .setDuration(170).withEndAction(() -> {
                    if (!activity.isDestroyed()) dialog.dismiss();
                }).start();
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }
}
