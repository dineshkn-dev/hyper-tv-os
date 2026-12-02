package dev.hyper.launcher;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.KeyEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Ui;

/**
 * tvOS-style reordering: the picked card wiggles, its neighbours dim and slide
 * out of the way, OK drops it and Back puts everything where it was.
 */
final class AppMover {

    private final HomeRow row;
    private final List<String> original = new ArrayList<>();
    private AppCard card;
    private ObjectAnimator wiggle;

    AppMover(HomeRow row) {
        this.row = row;
    }

    boolean active() {
        return card != null;
    }

    void start(AppCard picked) {
        card = picked;
        original.clear();
        original.addAll(row.keys());
        picked.requestFocus();
        wiggle = ObjectAnimator.ofFloat(picked.art, View.ROTATION, -1.8f, 1.8f);
        wiggle.setDuration(130);
        wiggle.setRepeatCount(ValueAnimator.INFINITE);
        wiggle.setRepeatMode(ValueAnimator.REVERSE);
        wiggle.start();
        dim(true);
    }

    /** Consumes every key while a card is in hand. */
    void handle(KeyEvent e, Runnable saved, Runnable cancelled) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_BACK) {
            if (!down) {
                row.reorder(original, card);
                end();
                cancelled.run();
            }
        } else if (!down) {
            return;
        } else if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            row.shift(card, -1);
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            row.shift(card, 1);
        } else if ((code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                && e.getRepeatCount() == 0) {
            end();
            saved.run();
        }
    }

    void end() {
        if (card == null) return;
        wiggle.cancel();
        card.art.setRotation(0);
        dim(false);
        card = null;
    }

    private void dim(boolean on) {
        for (View v : row.cards)
            v.animate().alpha(on && v != card ? 0.45f : 1f)
                    .setDuration(Ui.MOTION_MS).start();
    }
}
