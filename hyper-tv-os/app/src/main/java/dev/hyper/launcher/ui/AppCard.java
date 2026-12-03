package dev.hyper.launcher.ui;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A 16:9 tile with an optional caption. Focus is shown by zoom, shadow and
 * the caption only. Used for apps, watch-next entries and "All apps".
 */
public final class AppCard extends LinearLayout {

    public final FrameLayout art;
    public final ImageView image;
    private final TextView caption;
    private boolean captionAlways;

    public AppCard(Context c, int widthPx, CharSequence label) {
        super(c);
        setOrientation(VERTICAL);
        Ui.unclip(this);
        setFocusable(true);
        setClickable(true);
        setContentDescription(label);
        int h = Math.round(widthPx * 9f / 16f);

        art = new FrameLayout(c);
        art.setBackground(Ui.rounded(c, Ui.SURFACE, 12));
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(c, 12));
            }
        });
        art.setClipToOutline(true);
        art.setDuplicateParentStateEnabled(true);
        image = new ImageView(c);
        art.addView(image, new FrameLayout.LayoutParams(-1, -1));
        addView(art, new LayoutParams(widthPx, h));

        caption = Ui.text(c, label, 12, Ui.TEXT);
        caption.setGravity(Gravity.CENTER_HORIZONTAL);
        caption.setSingleLine(true);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.setAlpha(0f);
        LayoutParams lp = new LayoutParams(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, 10);
        addView(caption, lp);
    }

    public AppCard showCaptionAlways() {
        captionAlways = true;
        caption.setAlpha(0.65f);
        return this;
    }

    public void setCaption(CharSequence s) {
        caption.setText(s);
    }

    /** Banner fills the card; apps without one get their icon centred. */
    public void setApp(Drawable banner, Drawable icon) {
        if (banner != null) {
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageDrawable(banner);
        } else {
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int p = Ui.dp(getContext(), 14);
            image.setPadding(p, p, p, p);
            image.setImageDrawable(icon);
        }
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        Ui.zoom(art, has, 1.12f);
        caption.animate().alpha(has ? 1f : captionAlways ? 0.65f : 0f)
                .translationY(has ? Ui.dp(getContext(), 5) : 0)
                .setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
    }
}
