package dev.hyper.launcher.eco;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns Android's usage events into per-day screen time. Android only keeps
 * events for a few days, so finished totals are remembered on the TV. Nothing
 * leaves the device. Call off the main thread.
 */
public final class UsageRepository {

    public static final int DAYS = 7;

    public static final class Day {
        public long start;
        /** Time any app was in front: what the TV's power draw is based on. */
        public long screenMs;
        public long streamingMs;
        /** Per app, launcher and system screens left out. */
        public final Map<String, Long> apps = new HashMap<>();
        public boolean known;
        /** Android's events start part-way through this day. */
        public boolean partial;
    }

    private static final Set<String> STREAMING = new HashSet<>(Arrays.asList(
            "com.google.android.youtube.tv", "com.google.android.youtube.tvmusic",
            "com.netflix.ninja", "com.amazon.amazonvideo.livingroom", "in.startv.hotstar",
            "com.apple.atve.androidtv.appletv", "com.graymatrix.did"));

    private UsageRepository() {}

    @SuppressWarnings("deprecation")
    public static boolean hasAccess(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), c.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** The last {@link #DAYS} days, oldest first; the final entry is today. */
    public static List<Day> load(Context c) {
        List<Day> days = new ArrayList<>();
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_MONTH, -(DAYS - 1));
        for (int i = 0; i < DAYS; i++) {
            Day d = new Day();
            d.start = cal.getTimeInMillis();
            days.add(d);
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        read(c, days);
        remember(c, days);
        return days;
    }

    private static void read(Context c, List<Day> days) {
        long now = System.currentTimeMillis();
        UsageStatsManager usm = c.getSystemService(UsageStatsManager.class);
        // Start a day early so a session running over midnight is seen.
        UsageEvents events = usm.queryEvents(days.get(0).start - 86_400_000L, now);
        if (events == null) return;
        UsageEvents.Event e = new UsageEvents.Event();
        String front = null;
        long since = 0, earliest = Long.MAX_VALUE;
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            int type = e.getEventType();
            long at = e.getTimeStamp();
            // 1 resumed, 2 paused, 16 screen off, 26 device shutting down.
            if (type == 1) {
                earliest = Math.min(earliest, at);
                if (front != null) add(c, days, front, since, at);
                front = e.getPackageName();
                since = at;
            } else if (front != null && (type == 16 || type == 26
                    || (type == 2 && front.equals(e.getPackageName())))) {
                add(c, days, front, since, at);
                front = null;
            }
        }
        if (front != null) add(c, days, front, since, now);
        for (Day d : days)
            if (d.start + 86_400_000L > earliest) {
                d.known = true;
                d.partial = d.start < earliest;
            }
    }

    private static void add(Context c, List<Day> days, String pkg, long from, long to) {
        for (Day d : days) {
            long overlap = Math.min(to, d.start + 86_400_000L) - Math.max(from, d.start);
            if (overlap <= 0) continue;
            d.screenMs += overlap;
            if (isStreaming(c, pkg)) d.streamingMs += overlap;
            if (isShown(c, pkg)) d.apps.merge(pkg, overlap, Long::sum);
        }
    }

    private static boolean isStreaming(Context c, String pkg) {
        if (STREAMING.contains(pkg)) return true;
        try {
            return c.getPackageManager().getApplicationInfo(pkg, 0).category
                    == ApplicationInfo.CATEGORY_VIDEO;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Apps a person opens; the launcher and system plumbing aren't "screen time". */
    private static boolean isShown(Context c, String pkg) {
        if (pkg.equals(c.getPackageName())) return false;
        PackageManager pm = c.getPackageManager();
        return pm.getLeanbackLaunchIntentForPackage(pkg) != null
                || pm.getLaunchIntentForPackage(pkg) != null;
    }

    /** Keeps whichever total is larger: events age out and would shrink a day. */
    private static void remember(Context c, List<Day> days) {
        SharedPreferences store = c.getSharedPreferences("eco", Context.MODE_PRIVATE);
        SharedPreferences.Editor edit = store.edit();
        for (Day d : days) {
            String key = "day" + d.start;
            try {
                String saved = store.getString(key, null);
                if (saved != null) {
                    JSONObject o = new JSONObject(saved);
                    if (o.getLong("screen") > d.screenMs) {
                        d.screenMs = o.getLong("screen");
                        d.streamingMs = o.getLong("stream");
                        d.apps.clear();
                        JSONObject apps = o.getJSONObject("apps");
                        for (Iterator<String> it = apps.keys(); it.hasNext(); ) {
                            String pkg = it.next();
                            d.apps.put(pkg, apps.getLong(pkg));
                        }
                    }
                    d.known = true;
                    d.partial = o.optBoolean("partial", false);
                }
                if (d.screenMs > 0)
                    edit.putString(key, new JSONObject()
                            .put("screen", d.screenMs).put("stream", d.streamingMs)
                            .put("partial", d.partial)
                            .put("apps", new JSONObject(d.apps)).toString());
            } catch (Exception ignored) {
            }
        }
        long oldest = days.get(0).start;
        for (String key : store.getAll().keySet())
            if (key.startsWith("day") && Long.parseLong(key.substring(3)) < oldest)
                edit.remove(key);
        edit.apply();
    }
}
