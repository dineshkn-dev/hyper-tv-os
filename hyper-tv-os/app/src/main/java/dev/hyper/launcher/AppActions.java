package dev.hyper.launcher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;

import java.util.List;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Popover;

/** Launching, pinning and managing apps, shared by Home and the app library. */
final class AppActions {

    private AppActions() {}

    static void launch(Activity a, AppEntry app) {
        try {
            a.startActivity(app.intent);
        } catch (Exception e) {
            HyperToast.show(a, R.drawable.ic_info, "Couldn't open " + app.label);
        }
    }

    /**
     * The hold-OK / Menu popover. {@code changed} runs after pins are edited;
     * {@code move} starts reordering and is null where order can't be changed.
     */
    static void showMenu(Activity a, AppCard card, AppEntry app, Runnable changed,
                         Runnable move) {
        SharedPreferences prefs = Prefs.of(a);
        List<String> pins = PinnedApps.load(prefs);
        boolean pinned = pins.contains(app.pkg);
        Popover menu = new Popover(a, card.art, card.art, app.label.toString())
                .item(R.drawable.ic_play, "Open", () -> launch(a, app));
        if (move != null && pinned) menu.item(R.drawable.ic_move, "Move", move);
        menu.item(R.drawable.ic_pin, pinned ? "Remove from Home" : "Add to Home", () -> {
            if (!pins.remove(app.pkg)) {
                if (pins.size() >= PinnedApps.MAX) {
                    HyperToast.show(a, R.drawable.ic_pin,
                            "Home is full (" + PinnedApps.MAX + " apps)");
                    return;
                }
                pins.add(app.pkg);
            }
            PinnedApps.save(prefs, pins);
            HyperToast.show(a, R.drawable.ic_pin,
                    app.label + (pinned ? " removed from Home" : " added to Home"));
            changed.run();
        });
        menu.item(R.drawable.ic_info, "App info", () -> open(a, new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", app.pkg, null))));
        if (app.userInstalled)
            menu.destructive(R.drawable.ic_delete, "Uninstall", () -> open(a,
                    new Intent(Intent.ACTION_DELETE,
                            Uri.fromParts("package", app.pkg, null))));
        menu.show();
    }

    static void open(Activity a, Intent intent) {
        try {
            a.startActivity(intent);
        } catch (Exception e) {
            HyperToast.show(a, R.drawable.ic_info, "Not available on this TV");
        }
    }
}
