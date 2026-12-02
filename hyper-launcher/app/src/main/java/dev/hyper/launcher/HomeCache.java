package dev.hyper.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The last Home contents, so a cold start can draw its rows on the first frame.
 * It is only a head start: Home always reloads behind it and replaces whatever
 * changed. Artwork and app availability are re-read from the system, so removed
 * or disabled apps never come back from the cache.
 */
final class HomeCache {

    static final class Snapshot {
        final List<AppEntry> apps = new ArrayList<>();
        final List<WatchNextItem> watchNext = new ArrayList<>();
    }

    private HomeCache() {}

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences("home_cache", Context.MODE_PRIVATE);
    }

    static void save(Context c, List<AppEntry> pinned, List<WatchNextItem> watchNext) {
        try {
            JSONArray apps = new JSONArray();
            for (AppEntry a : pinned)
                apps.put(new JSONObject()
                        .put("pkg", a.pkg)
                        .put("label", a.label.toString())
                        .put("intent", a.intent.toUri(Intent.URI_INTENT_SCHEME))
                        .put("user", a.userInstalled));
            JSONArray next = new JSONArray();
            for (WatchNextItem w : watchNext)
                next.put(new JSONObject()
                        .put("title", w.title).put("meta", w.meta)
                        .put("episode", w.episodeLabel).put("description", w.description)
                        .put("genres", w.genres).put("pkg", w.packageName)
                        .put("image", w.imageUri).put("intent", w.intentUri)
                        .put("duration", w.durationMs).put("last", w.lastEngagement)
                        .put("progress", w.progress));
            store(c).edit().putString("apps", apps.toString())
                    .putString("next", next.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Fast enough for the main thread: it only touches the apps on Home. */
    static Snapshot load(Context c, boolean wantWatchNext) {
        Snapshot out = new Snapshot();
        PackageManager pm = c.getPackageManager();
        try {
            JSONArray apps = new JSONArray(store(c).getString("apps", "[]"));
            for (int i = 0; i < apps.length(); i++) {
                try {
                    JSONObject o = apps.getJSONObject(i);
                    Intent intent = Intent.parseUri(o.getString("intent"),
                            Intent.URI_INTENT_SCHEME);
                    ComponentName component = intent.getComponent();
                    if (component == null) continue;
                    ActivityInfo info = pm.getActivityInfo(component, 0);
                    if (!info.applicationInfo.enabled) continue;
                    out.apps.add(new AppEntry(o.getString("pkg"), o.getString("label"),
                            info.loadIcon(pm), info.loadBanner(pm), intent,
                            o.getBoolean("user")));
                } catch (Exception gone) {
                    // Uninstalled since the snapshot: leave it out.
                }
            }
            if (!wantWatchNext) return out;
            JSONArray next = new JSONArray(store(c).getString("next", "[]"));
            // Many entries share an app: read each app's artwork only once.
            Map<String, Drawable[]> art = new HashMap<>();
            for (int i = 0; i < next.length(); i++) {
                try {
                    JSONObject o = next.getJSONObject(i);
                    String pkg = o.getString("pkg");
                    Drawable[] found = art.get(pkg);
                    if (found == null) {
                        found = new Drawable[2];
                        if (!pkg.isEmpty()) {
                            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                            if (!ai.enabled) continue;
                            found[0] = pm.getApplicationIcon(ai);
                            found[1] = pm.getApplicationBanner(ai);
                        }
                        art.put(pkg, found);
                    }
                    out.watchNext.add(new WatchNextItem(o.getString("title"),
                            o.getString("meta"), o.getString("episode"),
                            o.getString("description"), o.getString("genres"), pkg,
                            o.getString("image"), o.getString("intent"),
                            o.getLong("duration"), o.getLong("last"),
                            (float) o.getDouble("progress"), found[0], found[1]));
                } catch (Exception gone) {
                    // Its app is no longer there.
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
