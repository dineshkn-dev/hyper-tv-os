package dev.hyper.launcher;

import android.view.View;

/** One page shown under the top bar. */
interface Tab {
    View view();

    /** Moves focus into the page; false if there is nothing to focus. */
    boolean enter();

    /** Handles a D-pad press made on {@code focus}; false means "leave to the top bar". */
    boolean move(int keyCode, View focus);

    /** Called as the page comes on or goes off screen. */
    default void visible(boolean shown) {}

    /** Closes anything open inside the page; true if Back was used up. */
    default boolean back() {
        return false;
    }

    /** The launcher is going behind something else: stop work, keep the place. */
    default void paused() {}

    /** Back in front with this page still showing. */
    default void resumed() {}
}
