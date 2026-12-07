package dev.hyper.launcher.update;

import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

import dev.hyper.launcher.HomeActivity;

/**
 * Self-update from the project's GitHub releases. A new release is downloaded
 * and checked in the background. It is installed when the user chooses, or when
 * the TV starts or wakes; before Android 12 it asks them to confirm unless they
 * have switched on {@link InstallHelper}.
 */
public final class Updates {

    private static final String LATEST =
            "https://api.github.com/repos/dineshkn-dev/hyper-tv-os/releases/latest";
    private static final int JOB = 71;
    private static final long INTERVAL = 12 * 60 * 60 * 1000L;
    private static final long SNOOZE = 24 * 60 * 60 * 1000L;

    public static final String AUTO = "updateAuto";

    /** A downloaded, verified release waiting to be installed. */
    public static final class Ready {
        public final String version, notes;
        final File apk;
        Ready(String version, String notes, File apk) {
            this.version = version;
            this.notes = notes;
            this.apk = apk;
        }
    }

    /** Download progress, from 0 to 100. */
    interface Progress {
        void at(int percent);
    }

    private Updates() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("hyper", Context.MODE_PRIVATE);
    }

    public static boolean automatic(Context c) {
        return prefs(c).getBoolean(AUTO, true);
    }

    /** Keeps the periodic background check in step with the setting. */
    public static void schedule(Context c) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (!automatic(c)) {
            jobs.cancel(JOB);
        } else if (jobs.getPendingJob(JOB) == null) {
            jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateJob.class))
                    .setPeriodic(INTERVAL)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build());
        }
    }

    /** True when the last successful check is older than the schedule allows. */
    public static boolean due(Context c) {
        long since = System.currentTimeMillis() - prefs(c).getLong("updateChecked", 0);
        return automatic(c) && (since < 0 || since > INTERVAL);
    }

    /**
     * Looks for a newer release and downloads it. Blocking: call off the main
     * thread. Returns null when this build is current.
     */
    public static Ready check(Context c) throws Exception {
        return check(c, percent -> { });
    }

    static synchronized Ready check(Context c, Progress progress) throws Exception {
        JSONObject release = new JSONObject(new String(fetch(LATEST), "UTF-8"));
        String version = release.getString("tag_name").replaceFirst("^v", "");
        if (!newer(version, installed(c))) {
            clear(c);
            prefs(c).edit().putLong("updateChecked", System.currentTimeMillis()).apply();
            return null;
        }
        String name = "hyper-tv-os-" + version + ".apk";
        String apkUrl = null, sumsUrl = null;
        long size = 0;
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            if (a.getString("name").equals(name)) {
                apkUrl = a.getString("browser_download_url");
                size = a.optLong("size");
            }
            if (a.getString("name").equals("SHA256SUMS.txt"))
                sumsUrl = a.getString("browser_download_url");
        }
        if (apkUrl == null || sumsUrl == null)
            throw new IOException("Release " + version + " is missing its files");
        String expected = null;
        for (String line : new String(fetch(sumsUrl), "UTF-8").split("\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length == 2 && parts[1].equals(name)) expected = parts[0];
        }
        if (expected == null) throw new IOException("No checksum for " + name);

        File apk = file(c);
        if (!apk.exists() || !expected.equalsIgnoreCase(sha256(apk))) {
            File part = new File(apk.getPath() + ".part");
            try (InputStream in = open(apkUrl); OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[16 * 1024];
                long done = 0;
                int shown = -1;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    done += n;
                    int percent = size > 0 ? (int) Math.min(100, done * 100 / size) : 0;
                    if (percent != shown) progress.at(shown = percent);
                }
            }
            if (!expected.equalsIgnoreCase(sha256(part)) || !part.renameTo(apk)) {
                part.delete();
                throw new IOException("Download did not match its checksum");
            }
        }
        PackageInfo info = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        if (info == null || !c.getPackageName().equals(info.packageName)) {
            apk.delete();
            throw new IOException("Downloaded file is not Hyper TV OS");
        }
        String notes = release.isNull("body") ? "" : release.getString("body");
        prefs(c).edit()
                .putString("updateVersion", version)
                .putString("updateNotes", notes)
                .putLong("updateChecked", System.currentTimeMillis())
                .apply();
        return new Ready(version, notes, apk);
    }

    /** The release already downloaded, if it is still newer than this build. */
    public static Ready ready(Context c) {
        String version = prefs(c).getString("updateVersion", "");
        File apk = file(c);
        if (version.isEmpty() || !apk.exists() || !newer(version, installed(c))) return null;
        return new Ready(version, prefs(c).getString("updateNotes", ""), apk);
    }

    /** Whether to raise the prompt unasked, honouring "later" and "skip". */
    public static boolean shouldPrompt(Context c, Ready r) {
        if (r == null || !automatic(c)) return false;
        if (r.version.equals(prefs(c).getString("updateSkipped", ""))) return false;
        long wait = prefs(c).getLong("updateSnoozed", 0) - System.currentTimeMillis();
        return wait <= 0 || wait > SNOOZE;
    }

    static String skipped(Context c) {
        return prefs(c).getString("updateSkipped", "");
    }

    /**
     * True once after each start of the TV. Standby doesn't restart Android,
     * so {@link #slept} marks that case.
     */
    public static boolean poweredOn(Context c) {
        int boot = android.provider.Settings.Global.getInt(c.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 0);
        boolean fresh = boot != prefs(c).getInt("updateBoot", -1)
                || prefs(c).getBoolean("updateSlept", false);
        if (fresh) prefs(c).edit().putInt("updateBoot", boot)
                .putBoolean("updateSlept", false).apply();
        return fresh && automatic(c);
    }

    public static void slept(Context c) {
        prefs(c).edit().putBoolean("updateSlept", true).apply();
    }

    static void snooze(Context c) {
        prefs(c).edit().putLong("updateSnoozed", System.currentTimeMillis() + SNOOZE).apply();
    }

    static void skip(Context c, String version) {
        prefs(c).edit().putString("updateSkipped", version).apply();
    }

    /** Non-null exactly once, on the first launch after the version changed. */
    public static String justUpdated(Context c) {
        String now = installed(c), before = prefs(c).getString("updateSeen", "");
        if (now.equals(before)) return null;
        prefs(c).edit().putString("updateSeen", now).apply();
        if (before.isEmpty()) return null;
        clear(c);
        return now;
    }

    private static final long RETURN_MS = 3 * 60 * 1000L;

    /**
     * Installing closes the app, and some TVs then show whatever was behind it.
     * Just after Hyper has updated itself, this brings Home back. Safe to call
     * more than once; {@link #returned} ends it.
     */
    @SuppressWarnings("deprecation")
    static void returnHome(Context c) {
        try {
            PackageInfo me = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            long age = System.currentTimeMillis() - me.lastUpdateTime;
            if (age < 0 || age > RETURN_MS
                    || me.lastUpdateTime == prefs(c).getLong("updateReturned", 0)
                    || !c.getPackageName().equals(c.getPackageManager()
                            .getInstallerPackageName(c.getPackageName()))) return;
            c.startActivity(new Intent(c, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            android.util.Log.w("HyperUpdate", "Could not reopen Home", e);
        }
    }

    /** Home is on screen, so there is nothing left to bring back. */
    public static void returned(Context c) {
        try {
            prefs(c).edit().putLong("updateReturned", c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), 0).lastUpdateTime).apply();
        } catch (Exception ignored) {
        }
    }

    /** Hands the APK to Android's installer, which asks the user to confirm. */
    static void install(Context c, Ready r) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        // From Android 12 an app may update itself without a confirmation.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            params.setRequireUserAction(
                    PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(r.apk);
                 OutputStream out = session.openWrite("base.apk", 0, r.apk.length())) {
                copy(in, out);
                session.fsync(out);
            }
            // Mutable: the installer adds its status to this intent.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent status = PendingIntent.getBroadcast(c, id,
                    new Intent(c, InstallReceiver.class), flags);
            InstallHelper.arm(r.version);
            session.commit(status.getIntentSender());
        } catch (IOException | RuntimeException e) {
            InstallHelper.disarm();
            installer.abandonSession(id);
            throw e;
        }
    }

    public static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    /** Compares dotted version numbers; anything unparsable is never newer. */
    static boolean newer(String candidate, String current) {
        try {
            String[] a = candidate.split("\\."), b = current.split("\\.");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                int x = i < a.length ? Integer.parseInt(a[i]) : 0;
                int y = i < b.length ? Integer.parseInt(b[i]) : 0;
                if (x != y) return x > y;
            }
        } catch (NumberFormatException ignored) {
        }
        return false;
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "update.apk");
    }

    private static void clear(Context c) {
        file(c).delete();
        prefs(c).edit().remove("updateVersion").remove("updateNotes").apply();
    }

    private static InputStream open(String url) throws IOException {
        if (!url.startsWith("https://")) throw new IOException("Refusing insecure download");
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        h.setRequestProperty("User-Agent", "HyperTVOS");
        if (h.getResponseCode() != 200)
            throw new IOException("Server answered " + h.getResponseCode());
        return h.getInputStream();
    }

    private static byte[] fetch(String url) throws IOException {
        try (InputStream in = open(url)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return out.toByteArray();
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }

    private static String sha256(File f) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b & 0xff));
        return hex.toString();
    }
}
