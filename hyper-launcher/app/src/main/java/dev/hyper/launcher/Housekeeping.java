package dev.hyper.launcher;

import android.content.Context;

import java.io.File;
import java.util.Arrays;

/** Keeps the app's footprint on the TV's flash storage small. */
final class Housekeeping {

    /** Downloaded artwork is trimmed back to this, oldest first. */
    static final long ART_LIMIT = 24L * 1024 * 1024;

    private Housekeeping() {}

    /** Runs once per process, off the main thread. */
    static void run(Context context) {
        Context c = context.getApplicationContext();
        new Thread(() -> {
            android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_LOWEST);
            // Left behind by the removed Live TV feature and the old art cache.
            delete(new File(c.getFilesDir(), "imgcache"));
            delete(new File(c.getFilesDir(), "iptv_channels.json"));
            c.deleteSharedPreferences("iptv");
            trim(artDir(c), ART_LIMIT);
        }, "housekeeping").start();
    }

    /** In the cache directory, so the system may also reclaim it when short. */
    static File artDir(Context c) {
        return new File(c.getCacheDir(), "art");
    }

    static long size(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] children = f.listFiles();
        if (children != null)
            for (File child : children) total += size(child);
        return total;
    }

    private static void trim(File dir, long limit) {
        File[] files = dir.listFiles();
        if (files == null) return;
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        long kept = 0;
        for (File f : files) {
            kept += f.length();
            if (kept > limit) delete(f);
        }
    }

    private static void delete(File f) {
        File[] children = f.listFiles();
        if (children != null)
            for (File child : children) delete(child);
        if (f.exists() && !f.delete()) f.deleteOnExit();
    }
}
