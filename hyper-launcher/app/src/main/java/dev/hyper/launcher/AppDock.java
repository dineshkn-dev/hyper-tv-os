package dev.hyper.launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Ui;

/**
 * Favourite apps resting on a frosted shelf, in the manner of the Apple TV
 * dock. It hugs its apps, and scrolls once there are more than fit.
 */
final class AppDock extends FrameLayout {

    static final int PER_SCREEN = 6;
    static final int PAD_DP = 16;

    final List<View> cards = new ArrayList<>();
    private final HorizontalScrollView scroll;
    private final LinearLayout strip;

    /** Tile width at which a full dock spans exactly the safe area. */
    static int tileWidth(Context c) {
        int usable = c.getResources().getDisplayMetrics().widthPixels
                - Ui.dp(c, HomeRow.EDGE_DP + PAD_DP) * 2;
        return (usable - Ui.dp(c, HomeRow.GAP_DP) * (PER_SCREEN - 1)) / PER_SCREEN;
    }

    AppDock(Context c) {
        super(c);
        Ui.unclip(this);
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x2EFFFFFF, 0x17FFFFFF});
        glass.setCornerRadius(Ui.dp(c, 26));
        glass.setStroke(Ui.dp(c, 1), 0x24FFFFFF);

        // The scroller clips at the glass edge; its padding leaves room for zoom.
        scroll = new HorizontalScrollView(c) {
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(
                    android.graphics.Rect rect) {
                return 0;
            }
        };
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setBackground(glass);
        scroll.setClipToOutline(true);
        strip = new LinearLayout(c);
        Ui.unclip(strip);
        int pad = Ui.dp(c, PAD_DP);
        strip.setPadding(pad, pad, pad, Ui.dp(c, 8));
        scroll.addView(strip);
        addView(scroll, new LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        int edge = Ui.dp(c, HomeRow.EDGE_DP);
        setPadding(edge, 0, edge, 0);
    }

    void add(AppCard card, Runnable onFocus) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (!cards.isEmpty()) lp.setMarginStart(Ui.dp(getContext(), HomeRow.GAP_DP));
        strip.addView(card, lp);
        cards.add(card);
        card.setOnFocusChangeListener((v, has) -> {
            if (!has) return;
            scroll.post(() -> scroll.smoothScrollTo(
                    v.getLeft() - (scroll.getWidth() - v.getWidth()) / 2, 0));
            onFocus.run();
        });
    }
}
