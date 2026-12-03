package dev.hyper.launcher;

import android.content.Context;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.Ui;

/** A titled, horizontally scrolling strip of cards that remembers its position. */
final class HomeRow extends LinearLayout {

    static final int EDGE_DP = 48;
    static final int GAP_DP = 14;
    /** Cards that fit across the screen without any being cut off. */
    static final int APPS_PER_SCREEN = 7;
    static final int WATCH_PER_SCREEN = 4;

    /** Card width at which {@code count} cards exactly fill the safe area. */
    static int cardWidth(Context c, int count) {
        int usable = c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, EDGE_DP) * 2;
        return (usable - Ui.dp(c, GAP_DP) * (count - 1)) / count;
    }

    private final HorizontalScrollView scroll;
    private final TextView label;
    private final LinearLayout strip;
    final List<View> cards = new ArrayList<>();
    private final List<String> keys = new ArrayList<>();
    int remembered;

    HomeRow(Context c, String title) {
        super(c);
        setOrientation(VERTICAL);
        Ui.unclip(this);
        label = Ui.text(c, title, 13, Ui.DIM);
        label.setTypeface(Ui.medium());
        label.setPadding(Ui.dp(c, EDGE_DP), 0, 0, 0);
        addView(label);

        scroll = new HorizontalScrollView(c) {
            // Scrolling is decided only by the focus listener below.
            @Override protected int computeScrollDeltaToGetChildRectOnScreen(
                    android.graphics.Rect rect) {
                return 0;
            }
        };
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFocusable(false);
        Ui.unclip(scroll);
        strip = new LinearLayout(c);
        Ui.unclip(strip);
        strip.setPadding(Ui.dp(c, EDGE_DP), Ui.dp(c, 11), Ui.dp(c, EDGE_DP), Ui.dp(c, 6));
        scroll.addView(strip);
        addView(scroll, new LayoutParams(-1, -2));
    }

    void setTitle(String title) {
        label.setText(title);
    }

    void clear() {
        strip.removeAllViews();
        cards.clear();
        keys.clear();
    }

    void add(String key, View card, Runnable onFocus) {
        int index = cards.size();
        LayoutParams lp = new LayoutParams(-2, -2);
        if (index > 0) lp.setMarginStart(Ui.dp(getContext(), GAP_DP));
        strip.addView(card, lp);
        cards.add(card);
        keys.add(key);
        card.setOnFocusChangeListener((v, has) -> {
            if (!has) return;
            int at = cards.indexOf(v);
            remembered = at;
            // Keep exactly one whole card before the focused one.
            scroll.post(() -> scroll.smoothScrollTo(at == 0 ? 0
                    : v.getLeft() - v.getWidth() - Ui.dp(getContext(), GAP_DP + EDGE_DP), 0));
            onFocus.run();
        });
    }

    List<String> keys() {
        return keys;
    }

    /**
     * Moves {@code held} one place by relocating its neighbour, so the held card
     * never leaves the window (and so never loses focus). The last card
     * ("All apps") stays put.
     */
    void shift(View held, int delta) {
        int from = cards.indexOf(held);
        int to = from + delta;
        if (to < 0 || to >= cards.size() - 1) return;
        View other = cards.get(to);
        float step = held.getWidth() + Ui.dp(getContext(), GAP_DP);
        swap(from, to);
        strip.removeView(other);
        strip.addView(other, from);
        margins();
        slide(other, delta * step);
        slide(held, -delta * step);
        remembered = to;
        scroll.post(() -> scroll.smoothScrollTo(to == 0 ? 0
                : to * (int) step - (int) step, 0));
    }

    /** Restores a previous key order, keeping {@code held} attached. */
    void reorder(List<String> order, View held) {
        int target = order.indexOf(keys.get(cards.indexOf(held)));
        while (cards.indexOf(held) > target) shift(held, -1);
        while (cards.indexOf(held) < target) shift(held, 1);
    }

    private void swap(int a, int b) {
        java.util.Collections.swap(cards, a, b);
        java.util.Collections.swap(keys, a, b);
    }

    private void margins() {
        for (int i = 0; i < strip.getChildCount(); i++) {
            LayoutParams lp = (LayoutParams) strip.getChildAt(i).getLayoutParams();
            lp.setMarginStart(i == 0 ? 0 : Ui.dp(getContext(), GAP_DP));
            strip.getChildAt(i).setLayoutParams(lp);
        }
    }

    private void slide(View v, float from) {
        v.setTranslationX(from);
        v.animate().translationX(0).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
    }

    int indexOf(String key) {
        return keys.indexOf(key);
    }

    String rememberedKey() {
        return keyAt(remembered);
    }

    /** Points the row back at {@code key} after a rebuild. */
    void remember(String key) {
        int i = indexOf(key);
        if (i >= 0) remembered = i;
        View v = target();
        if (v == null) return;
        int index = remembered;
        scroll.post(() -> scroll.scrollTo(index == 0 ? 0
                : v.getLeft() - v.getWidth() - Ui.dp(getContext(), GAP_DP + EDGE_DP), 0));
    }

    String keyAt(int i) {
        return i >= 0 && i < keys.size() ? keys.get(i) : null;
    }

    View target() {
        if (cards.isEmpty()) return null;
        remembered = Math.max(0, Math.min(remembered, cards.size() - 1));
        return cards.get(remembered);
    }

    void rewind() {
        remembered = 0;
        scroll.scrollTo(0, 0);
    }
}
