package dev.hyper.launcher;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Persists the apps pinned to Home, in pin order. */
final class PinnedApps {

    static final int MAX = 12;
    private static final int SEEDED = 6;

    private PinnedApps() {}

    static List<String> load(SharedPreferences prefs) {
        List<String> out = new ArrayList<>();
        for (String raw : prefs.getString("pinned", "").split("\n")) {
            String pkg = raw.trim();
            if (!pkg.isEmpty() && !out.contains(pkg)) out.add(pkg);
        }
        return out;
    }

    static void save(SharedPreferences prefs, List<String> pinned) {
        prefs.edit().putString("pinned", String.join("\n", pinned))
                .putBoolean("pinsSeeded", true).apply();
    }

    /** The pinned apps that are still installed; seeds a first set once. */
    static List<AppEntry> resolve(SharedPreferences prefs, List<AppEntry> apps) {
        if (!prefs.getBoolean("pinsSeeded", false) && !apps.isEmpty()
                && load(prefs).isEmpty()) {
            List<String> first = new ArrayList<>();
            for (int i = 0; i < Math.min(SEEDED, apps.size()); i++) first.add(apps.get(i).pkg);
            save(prefs, first);
        }
        List<AppEntry> out = new ArrayList<>();
        for (String pkg : load(prefs))
            for (AppEntry app : apps)
                if (app.pkg.equals(pkg)) {
                    out.add(app);
                    break;
                }
        return out;
    }
}
