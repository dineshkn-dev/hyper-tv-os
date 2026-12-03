package dev.hyper.launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Ui;

/**
 * An "Up Next" card: full-bleed artwork, a shaded foot carrying a play mark,
 * the saved position and time left, and the title underneath.
 */
final class WatchCard {

    private WatchCard() {}

    static AppCard create(Context c, int width, WatchNextItem item) {
        AppCard card = new AppCard(c, width, item.title).showCaptionAlways();
        card.setApp(item.appBanner, item.appIcon);
        BitmapLoader.load(c, item.imageUri, width, width * 9 / 16, bmp -> {
            if (bmp == null) return;
            card.image.setPadding(0, 0, 0, 0);
            card.image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.image.setImageBitmap(bmp);
        });

        View shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x73000000, 0x00000000}));
        card.art.addView(shade, new FrameLayout.LayoutParams(
                -1, width * 9 / 16 / 2, Gravity.BOTTOM));

        LinearLayout foot = new LinearLayout(c);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        ImageView play = new ImageView(c);
        play.setImageResource(R.drawable.ic_play);
        play.setColorFilter(Ui.WHITE);
        foot.addView(play, new LinearLayout.LayoutParams(Ui.dp(c, 11), Ui.dp(c, 11)));
        if (item.progress > 0) {
            int length = Ui.dp(c, 42);
            FrameLayout track = new FrameLayout(c);
            track.setBackground(Ui.rounded(c, 0x66FFFFFF, 2));
            View fill = new View(c);
            fill.setBackground(Ui.rounded(c, Ui.WHITE, 2));
            track.addView(fill, new FrameLayout.LayoutParams(
                    Math.max(Ui.dp(c, 4), Math.round(length * item.progress)), -1));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(length, Ui.dp(c, 4));
            tp.setMarginStart(Ui.dp(c, 7));
            foot.addView(track, tp);
        }
        TextView label = Ui.text(c, label(item), 10, Ui.WHITE);
        label.setTypeface(Ui.medium());
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(Ui.dp(c, 7));
        foot.addView(label, lp);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        fp.setMargins(Ui.dp(c, 10), 0, Ui.dp(c, 10), Ui.dp(c, 9));
        card.art.addView(foot, fp);
        return card;
    }

    private static String label(WatchNextItem item) {
        if (item.progress <= 0 || item.durationMs <= 0)
            return item.episodeLabel.equals("WATCHING") ? "Watch" : item.episodeLabel;
        long minutes = Math.max(1, Math.round(item.durationMs * (1 - item.progress) / 60000f));
        return minutes < 60 ? minutes + "m left"
                : minutes / 60 + "h " + minutes % 60 + "m left";
    }
}
