package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/** Design tokens and small view helpers shared by every launcher screen. */
public final class Ui {

    public static final int BLACK = 0xFF000000;
    public static final int WHITE = 0xFFFFFFFF;
    public static final int TEXT = 0xFFFFFFFF;
    public static final int DIM = 0xFFD1D1D6;
    public static final int FAINT = 0xFF8E8E93;
    public static final int SURFACE = 0xFF1C1C1E;
    public static final int GLASS = 0x1FFFFFFF;
    public static final int HAIRLINE = 0x33FFFFFF;
    /** Resting fill for controls that sit on artwork: dark, so it never hazes. */
    public static final int SMOKE = 0x8C000000;

    public static final long MOTION_MS = 240;
    public static final Interpolator EASE = new PathInterpolator(0.16f, 1f, 0.3f, 1f);

    private Ui() {}

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static Typeface medium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static void zoom(View v, boolean focused, float scale) {
        float s = focused ? scale : 1f;
        v.animate().scaleX(s).scaleY(s).translationZ(focused ? dp(v.getContext(), 10) : 0)
                .setDuration(MOTION_MS).setInterpolator(EASE).start();
    }

    /** Lets focus zoom and shadows draw outside every ancestor's bounds. */
    public static void unclip(ViewGroup g) {
        g.setClipChildren(false);
        g.setClipToPadding(false);
    }

    /** A focusable capsule that turns solid white with black content when focused. */
    public static TextView pill(Context c, CharSequence label, int restColor) {
        TextView t = text(c, label, 13, TEXT);
        t.setTypeface(medium());
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(dp(c, 16), 0, dp(c, 16), 0);
        t.setMinHeight(dp(c, 36));
        t.setHeight(dp(c, 36));
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(rounded(c, restColor, 18));
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(rounded(c, has ? WHITE : restColor, 18));
            t.setTextColor(has ? BLACK : TEXT);
            android.graphics.drawable.Drawable[] icons = t.getCompoundDrawablesRelative();
            if (icons[0] != null) icons[0].setTint(has ? BLACK : TEXT);
            zoom(t, has, 1.06f);
        });
        return t;
    }

    public static void setIcon(TextView t, int res, boolean hasLabel) {
        Context c = t.getContext();
        android.graphics.drawable.Drawable d = c.getDrawable(res).mutate();
        d.setTint(TEXT);
        d.setBounds(0, 0, dp(c, 17), dp(c, 17));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(hasLabel ? dp(c, 7) : 0);
        if (!hasLabel) {
            t.setPadding(dp(c, 10), 0, dp(c, 10), 0);
            t.setWidth(dp(c, 37));
        }
    }
}
