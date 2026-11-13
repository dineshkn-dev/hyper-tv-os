package dev.hyper.launcher.ambient.data;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small disk cache and bounded, asynchronous loader for RSS thumbnails. */
public final class StoryImageCache {
    private static final int MAX_IMAGE_BYTES = 2_500_000;
    private static final int MAX_DIMENSION = 1440;
    private static final int MAX_FILES = 32;
    private static final int MAX_ARTICLE_HTML_BYTES = 400_000;
    private static final String IMAGE_PREFS = "ambient_image_sources";
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);

    private StoryImageCache() { }

    public static void load(Context context, String imageUrl, ImageView target) {
        load(context, imageUrl, null, target);
    }

    public static void load(Context context, String imageUrl, String articleUrl, ImageView target) {
        if (target == null) return;
        final String resolvedUrl = displayResolution(imageUrl);
        final String token = resolvedUrl == null ? "page:" + articleUrl : resolvedUrl;
        target.setTag(token);
        target.setImageDrawable(placeholder());
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            Bitmap bitmap = null;
            try {
                File dir = new File(app.getCacheDir(), "ambient-story-images");
                if (!dir.exists()) dir.mkdirs();
                String selectedUrl = resolvedUrl;
                if (!validImageUrl(selectedUrl) && validPageUrl(articleUrl))
                    selectedUrl = findArticleImage(app, articleUrl);
                if (validImageUrl(selectedUrl)) {
                    File file = new File(dir, hash(selectedUrl) + ".img");
                    if (!file.isFile() || file.length() == 0) {
                        try { download(selectedUrl, file); }
                        catch (Exception ignored) {
                            if (validPageUrl(articleUrl)) {
                                String pageImage = findArticleImage(app, articleUrl);
                                if (validImageUrl(pageImage) && !pageImage.equals(selectedUrl)) {
                                    selectedUrl = pageImage;
                                    file = new File(dir, hash(selectedUrl) + ".img");
                                    if (!file.isFile() || file.length() == 0) download(selectedUrl, file);
                                }
                            }
                        }
                    }
                    if (file.isFile()) {
                        file.setLastModified(System.currentTimeMillis());
                        bitmap = decodeScaled(file);
                        if (bitmap == null) file.delete();
                        trim(dir);
                    }
                }
            } catch (Exception ignored) { }
            Bitmap result = bitmap;
            target.post(() -> {
                if (token.equals(target.getTag()) && result != null) target.setImageBitmap(result);
            });
        });
    }

    private static android.graphics.drawable.Drawable placeholder() {
        GradientDrawable fallback = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF202020, 0xFF090909});
        fallback.setCornerRadius(8f);
        return fallback;
    }

    private static boolean validImageUrl(String value) {
        return value != null && value.startsWith("https://");
    }

    private static boolean validPageUrl(String value) {
        return value != null && value.startsWith("https://");
    }

    private static String findArticleImage(Context context, String articleUrl) throws Exception {
        String cached = context.getSharedPreferences(IMAGE_PREFS, Context.MODE_PRIVATE)
                .getString(hash(articleUrl), null);
        if (cached != null) return validImageUrl(cached) ? cached : null;
        HttpURLConnection connection = null;
        InputStream input = null;
        try {
            connection = (HttpURLConnection) new URL(articleUrl).openConnection();
            connection.setConnectTimeout(4_000);
            connection.setReadTimeout(5_000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; HyperNewsTV/1.0)");
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) return null;
            String type = connection.getContentType();
            if (type != null && !type.toLowerCase(java.util.Locale.US).contains("html")) return null;
            input = connection.getInputStream();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int total = 0, count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_ARTICLE_HTML_BYTES) break;
                output.write(buffer, 0, count);
            }
            String html = output.toString("UTF-8");
            String image = extractMetaImage(html, articleUrl);
            if (!validImageUrl(image)) {
                // Publishers such as The Hindu sometimes expose only a generic
                // site image. Remember that result so every rotation does not
                // refetch the same page.
                context.getSharedPreferences(IMAGE_PREFS, Context.MODE_PRIVATE).edit()
                        .putString(hash(articleUrl), "").apply();
                return null;
            }
            context.getSharedPreferences(IMAGE_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(hash(articleUrl), image).apply();
            return image;
        } finally {
            if (input != null) try { input.close(); } catch (Exception ignored) { }
            if (connection != null) connection.disconnect();
        }
    }

    private static String extractMetaImage(String html, String articleUrl) {
        Matcher tags = Pattern.compile("(?is)<meta\\b[^>]*>").matcher(html);
        while (tags.find()) {
            String tag = tags.group();
            if (!tag.matches("(?is).*?(?:property|name)\\s*=\\s*['\\\"](?:og:image|twitter:image)(?:secure_url)?['\\\"].*"))
                continue;
            Matcher content = Pattern.compile("(?is)content\\s*=\\s*['\\\"]([^'\\\"]+)").matcher(tag);
            if (!content.find()) continue;
            String value = content.group(1).replace("&amp;", "&").replace("&#038;", "&");
            try {
                value = new URL(new URL(articleUrl), value).toExternalForm();
            } catch (Exception ignored) { }
            if (!validImageUrl(value)) continue;
            String lower = value.toLowerCase(java.util.Locale.US);
            if (lower.contains("/theme/images/og-image") || lower.contains("logo")) continue;
            return value;
        }
        return null;
    }

    private static String displayResolution(String imageUrl) {
        // BBC RSS supplies a 240 px rendition. Its image CDN serves the same
        // image at this width for the TV backdrop, without fetching article pages.
        if (imageUrl != null && imageUrl.startsWith("https://ichef.bbci.co.uk/"))
            return imageUrl.replace("/standard/240/", "/standard/1024/");
        return imageUrl;
    }

    private static void download(String imageUrl, File file) throws Exception {
        HttpURLConnection connection = null;
        InputStream input = null;
        FileOutputStream output = null;
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            connection = (HttpURLConnection) new URL(imageUrl).openConnection();
            connection.setConnectTimeout(6_000);
            connection.setReadTimeout(8_000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "HyperNewsTV/1.0 RSS reader");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new java.io.IOException("Image HTTP " + status);
            String type = connection.getContentType();
            if (type == null || !type.toLowerCase(java.util.Locale.US).startsWith("image/"))
                throw new java.io.IOException("Not an image");
            int length = connection.getContentLength();
            if (length > MAX_IMAGE_BYTES) throw new java.io.IOException("Image too large");
            input = connection.getInputStream();
            output = new FileOutputStream(temp);
            byte[] buffer = new byte[16 * 1024];
            int total = 0, n;
            while ((n = input.read(buffer)) != -1) {
                total += n;
                if (total > MAX_IMAGE_BYTES) throw new java.io.IOException("Image too large");
                output.write(buffer, 0, n);
            }
            output.getFD().sync();
            output.close();
            output = null;
            if (!temp.renameTo(file)) throw new java.io.IOException("Image cache write failed");
        } finally {
            if (input != null) try { input.close(); } catch (Exception ignored) { }
            if (output != null) try { output.close(); } catch (Exception ignored) { }
            if (connection != null) connection.disconnect();
            if (temp.exists()) temp.delete();
        }
    }

    private static Bitmap decodeScaled(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= MAX_DIMENSION
                || bounds.outHeight / (sample * 2) >= MAX_DIMENSION) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private static void trim(File directory) {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".img"));
        if (files == null || files.length <= MAX_FILES) return;
        Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < files.length - MAX_FILES; i++) files[i].delete();
    }

    private static String hash(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 16; i++) out.append(String.format(java.util.Locale.US, "%02x", digest[i]));
        return out.toString();
    }
}
