package dev.hyper.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Launcher preference file and keys. */
public final class Prefs {

    /** Whether waking the TV should land on Home. Needs the accessibility helper. */
    public static final String WAKE_HOME = "homeOnWake";
    static final String CONTINUE = "continueWatching";
    static final String SECONDS = "clockSeconds";
    static final String WEATHER = "homeWeather";
    static final String ECO = "ecoDashboard";
    static final String HOME_LABELS = "homeAppLabels";
    static final String APPS_LABELS = "appsTabLabels";

    private Prefs() {}

    public static SharedPreferences of(Context c) {
        return c.getSharedPreferences("hyper", Context.MODE_PRIVATE);
    }

    static Set<String> hidden(Context c) {
        Set<String> out = new HashSet<>();
        for (String p : of(c).getString("hidden", "").split("\n"))
            if (!p.trim().isEmpty()) out.add(p.trim());
        return out;
    }
}
