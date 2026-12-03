package dev.hyper.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongConsumer;

/** Kills cached background processes and reports the freed memory. */
final class MemoryOptimizer {

    private MemoryOptimizer() {}

    static void sweep(Context ctx, LongConsumer done) {
        Handler handler = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            // Yield to the animation on screen: reclaiming memory is not urgent.
            android.os.Process.setThreadPriority(
                    android.os.Process.THREAD_PRIORITY_BACKGROUND);
            ActivityManager am =
                    (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo();
            try { am.getMemoryInfo(before); } catch (Exception ignored) { }

            Set<String> pkgs = new HashSet<>();
            PackageManager pm = ctx.getPackageManager();
            List<PackageInfo> pis = Build.VERSION.SDK_INT >= 33
                    ? pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(0))
                    : pm.getInstalledPackages(0);
            for (PackageInfo pi : pis) pkgs.add(pi.packageName);
            pkgs.remove(ctx.getPackageName());
            for (String p : pkgs) {
                try { am.killBackgroundProcesses(p); } catch (Exception ignored) { }
            }

            // Give the system a moment to release what was closed. Deliberately no
            // forcing: allocating memory to squeeze out more only strains the TV.
            SystemClock.sleep(1200);

            ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
            try { am.getMemoryInfo(after); } catch (Exception ignored) { }
            final long freed =
                    Math.max(0, after.availMem - before.availMem) / (1024 * 1024);
            handler.post(() -> done.accept(freed));
        }, "optimize").start();
    }
}
