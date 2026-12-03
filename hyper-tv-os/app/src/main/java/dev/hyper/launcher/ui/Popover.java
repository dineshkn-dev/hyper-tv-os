package dev.hyper.launcher.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Contextual menu in the tvOS manner: the screen recedes, the source item stays
 * lifted, and a frosted list grows out of it. Focus is trapped in the list and
 * Back returns to the source.
 */
public final class Popover {

    private static final int WIDTH_DP = 250;
    private static final int ROW_DP = 40;
    private static final int DANGER = 0xFFFF6961;

    private static final class Item {
        int icon;
        CharSequence label;
        boolean checked, danger;
        Runnable run;
    }

    private final Activity activity;
    private final View anchor;
    private final String title;
    private final List<Item> items = new ArrayList<>();
    private View lift;

    /** {@code lifted} is redrawn above the scrim; pass null to leave it behind. */
    public Popover(Activity a, View anchor, View lifted, String title) {
        activity = a;
        this.anchor = anchor;
        this.lift = lifted;
        this.title = title;
    }

    public Popover item(int icon, CharSequence label, Runnable run) {
        return add(icon, label, false, false, run);
    }

    public Popover destructive(int icon, CharSequence label, Runnable run) {
        return add(icon, label, false, true, run);
    }

    public Popover choice(CharSequence label, boolean checked, Runnable run) {
        return add(0, label, checked, false, run);
    }

    private Popover add(int icon, CharSequence label, boolean checked, boolean danger,
                        Runnable run) {
        Item i = new Item();
        i.icon = icon;
        i.label = label;
        i.checked = checked;
        i.danger = danger;
        i.run = run;
        items.add(i);
        return this;
    }

    public void show() {
        if (activity.isFinishing() || activity.isDestroyed() || items.isEmpty()) return;
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(activity);
        Ui.unclip(root);

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(8);
        panel.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = Ui.rounded(activity, 0xFC141416, 20);
        bg.setStroke(dp(1), Ui.HAIRLINE);
        panel.setBackground(bg);
        panel.setElevation(dp(24));
        Ui.unclip(panel);
        if (title != null) {
            TextView heading = Ui.text(activity, title, 11, Ui.DIM);
            heading.setSingleLine(true);
            heading.setPadding(dp(12), dp(6), dp(12), dp(8));
            panel.addView(heading);
        }

        View first = null, checked = null;
        List<View> rows = new ArrayList<>();
        for (Item item : items) {
            View row = row(item, dialog);
            panel.addView(row, new LinearLayout.LayoutParams(-1, dp(ROW_DP)));
            rows.add(row);
            if (first == null) first = row;
            if (item.checked) checked = row;
        }
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            if (row.getId() == View.NO_ID) row.setId(View.generateViewId());
        }
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            int self = row.getId();
            row.setNextFocusLeftId(self);
            row.setNextFocusRightId(self);
            row.setNextFocusUpId(i == 0 ? self : rows.get(i - 1).getId());
            row.setNextFocusDownId(i == rows.size() - 1 ? self : rows.get(i + 1).getId());
        }

        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        float scale = anchor.getScaleX();
        int aw = Math.round(anchor.getWidth() * scale);
        int ah = Math.round(anchor.getHeight() * scale);
        int screenW = activity.getResources().getDisplayMetrics().widthPixels;
        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        int width = dp(WIDTH_DP);
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int height = Math.min(panel.getMeasuredHeight(), screenH - dp(32));

        // Beside the item when there is room, so it never covers its own source.
        int x = at[0] + aw + dp(16);
        boolean left = x + width > screenW - dp(24);
        if (left) x = at[0] - width - dp(16);
        x = Math.max(dp(24), Math.min(x, screenW - width - dp(24)));
        int y = at[1] + ah / 2 - height / 2;
        y = Math.max(dp(16), Math.min(y, screenH - height - dp(16)));

        if (lift != null) {
            ImageView ghost = new ImageView(activity);
            ghost.setImageBitmap(snapshot(lift));
            ghost.setElevation(dp(18));
            int[] g = new int[2];
            lift.getLocationOnScreen(g);
            float s = lift.getScaleX();
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(
                    lift.getWidth(), lift.getHeight(), Gravity.TOP | Gravity.LEFT);
            // Position the unscaled view so that scaling about its centre lines up.
            glp.leftMargin = Math.round(g[0] + lift.getWidth() * (s - 1) / 2f);
            glp.topMargin = Math.round(g[1] + lift.getHeight() * (s - 1) / 2f);
            ghost.setScaleX(s);
            ghost.setScaleY(s);
            root.addView(ghost, glp);
            ghost.animate().scaleX(s * 1.05f).scaleY(s * 1.05f)
                    .setDuration(320).setInterpolator(Ui.EASE).start();
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                width, height, Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = x;
        lp.topMargin = y;
        root.addView(panel, lp);
        dialog.setContentView(root);

        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        WindowManager.LayoutParams attrs = w.getAttributes();
        attrs.dimAmount = 0.74f;
        w.setAttributes(attrs);
        w.setWindowAnimations(android.R.style.Animation_Toast);

        panel.setPivotX(left ? width : 0);
        panel.setPivotY(height / 2f);
        panel.setAlpha(0f);
        panel.setScaleX(0.86f);
        panel.setScaleY(0.86f);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(300).setInterpolator(Ui.EASE).start();
        dialog.show();
        View start = checked != null ? checked : first;
        start.post(start::requestFocus);
    }

    private View row(Item item, Dialog dialog) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), 0);
        row.setFocusable(true);
        row.setClickable(true);
        int rest = item.danger ? DANGER : Ui.TEXT;
        TextView label = Ui.text(activity, item.label, 14, rest);
        label.setSingleLine(true);
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView icon = null;
        if (item.icon != 0 || item.checked) {
            icon = new ImageView(activity);
            icon.setImageResource(item.checked ? dev.hyper.launcher.R.drawable.ic_check
                    : item.icon);
            icon.setColorFilter(rest);
            row.addView(icon, new LinearLayout.LayoutParams(dp(17), dp(17)));
        }
        ImageView glyph = icon;
        row.setOnFocusChangeListener((v, has) -> {
            row.setBackground(has ? Ui.rounded(activity, Ui.WHITE, 13) : null);
            int color = has ? (item.danger ? 0xFFD70015 : Ui.BLACK) : rest;
            label.setTextColor(color);
            label.setTypeface(has ? Ui.medium() : android.graphics.Typeface.DEFAULT);
            if (glyph != null) glyph.setColorFilter(color);
            Ui.zoom(row, has, 1.02f);
        });
        row.setOnClickListener(v -> {
            dialog.dismiss();
            item.run.run();
        });
        return row;
    }

    private static Bitmap snapshot(View v) {
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        android.graphics.Path clip = new android.graphics.Path();
        float r = Ui.dp(v.getContext(), 12);
        clip.addRoundRect(0, 0, v.getWidth(), v.getHeight(), r, r,
                android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        v.draw(c);
        return b;
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }
}
