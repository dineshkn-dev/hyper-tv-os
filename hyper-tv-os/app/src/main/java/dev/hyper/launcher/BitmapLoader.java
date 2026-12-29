package dev.hyper.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Image loader for Watch Next art and channel logos.
 *  Two-level cache: memory LRU + on-disk cache in the cache directory. */
public final class BitmapLoader {

    public interface Callback {
        void onBitmap(Bitmap bitmap);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) (Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final long MAX_CACHE_BYTES = 6L * 1024 * 1024;

    private BitmapLoader() {}

    public static void load(Context ctx, String uri, int reqW, int reqH, Callback cb) {
        if (uri == null || uri.isEmpty()) {
            cb.onBitmap(null);
            return;
        }
        final String key = key(uri, reqW);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            cb.onBitmap(cached);
            return;
        }
        final Context app = ctx.getApplicationContext();
        final int w = Math.max(1, reqW);
        final int h = Math.max(1, reqH);
        POOL.execute(() -> {
            Bitmap bitmap = decode(app, uri, w, h);
            if (bitmap != null) CACHE.put(key, bitmap);
            final Bitmap result = bitmap;
            MAIN.post(() -> cb.onBitmap(result));
        });
    }

    /** Decodes on the calling thread without keeping the result. */
    static Bitmap read(Context ctx, String uri, int reqW, int reqH) {
        return decode(ctx.getApplicationContext(), uri, reqW, reqH);
    }

    private static final ExecutorService AHEAD = Executors.newSingleThreadExecutor();

    /**
     * Fetches pictures to disk before they are asked for, one at a time. Nothing
     * is decoded, and ones already there cost a file check. An address always
     * names the same picture, so these never go stale: new art has a new address.
     */
    static void prefetch(Context ctx, java.util.List<String> uris) {
        Context app = ctx.getApplicationContext();
        AHEAD.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            for (String uri : uris) {
                File f = diskFile(app, uri);
                if (f != null && !f.exists()) bytes(app, uri);
            }
        });
    }

    private static String key(String uri, int width) {
        return width + "|" + uri;
    }

    private static Bitmap decode(Context ctx, String uri, int reqW, int reqH) {
        try {
            byte[] data = bytes(ctx, uri);
            if (data == null || data.length == 0 || data.length > MAX_CACHE_BYTES)
                return null;

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(new ByteArrayInputStream(data), null, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= reqW
                    && bounds.outHeight / (sample * 2) >= reqH)
                sample *= 2;

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeStream(new ByteArrayInputStream(data), null, opts);
        } catch (Exception | OutOfMemoryError ignored) {
            return null;
        }
    }

    /** Returns image bytes from disk cache or network (network result is cached). */
    private static byte[] bytes(Context ctx, String uri) {
        File f = diskFile(ctx, uri);
        if (f != null && f.exists()) {
            // Recently used pictures are the last to be trimmed.
            f.setLastModified(System.currentTimeMillis());
            try {
                return java.nio.file.Files.readAllBytes(f.toPath());
            } catch (Exception ignored) {}
        }
        byte[] data;
        try {
            try (InputStream in = open(ctx, uri)) {
                if (in == null) return null;
                data = readAll(in);
            }
        } catch (Exception e) {
            return null;
        }
        if (data != null && f != null && data.length > 0 && data.length <= MAX_CACHE_BYTES) {
            try {
                File dir = f.getParentFile();
                if (dir != null) dir.mkdirs();
                // Renamed into place, so another thread never reads half a picture.
                File part = File.createTempFile("art", ".part", dir);
                try (FileOutputStream out = new FileOutputStream(part)) {
                    out.write(data);
                }
                if (!part.renameTo(f)) part.delete();
            } catch (Exception ignored) {}
        }
        return data;
    }

    private static File diskFile(Context ctx, String uri) {
        try {
            String scheme = Uri.parse(uri).getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                return null;
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] hash = md.digest(uri.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(Character.forDigit((b >> 4) & 0xF, 16))
                    .append(Character.forDigit(b & 0xF, 16));
            return new File(Housekeeping.artDir(ctx), sb + ".img");
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(64 * 1024);
        byte[] buf = new byte[16384];
        int n;
        long total = 0;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_CACHE_BYTES) return null;
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static InputStream open(Context ctx, String uri) throws Exception {
        Uri u = Uri.parse(uri);
        String scheme = u.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            HttpURLConnection c = (HttpURLConnection) new URL(uri).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setInstanceFollowRedirects(true);
            return c.getInputStream();
        }
        return ctx.getContentResolver().openInputStream(u);
    }
}
