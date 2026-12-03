package dev.hyper.launcher;

import android.app.ActivityManager;
import android.content.Context;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.function.Consumer;

/**
 * Reads the launcher's own cost and the TV's state every two seconds on a
 * low-priority thread. It runs only between {@link #start} and {@link #stop}.
 */
final class PerformanceSampler {

    static final class Sample {
        /** Percent of the whole processor, all cores together. */
        float cpu, cpuSinceStart;
        int appMemoryMb, threads;
        long tvFreeMb, tvTotalMb;
        long storageBytes, receivedBytes;
        /** Degrees C, or NaN when the TV doesn't let apps read it. */
        float temperature = Float.NaN;
        /** PowerManager thermal status, or -1 when unavailable. */
        int thermal = -1;
    }

    private static final long PERIOD_MS = 2000;

    private final Context context;
    private final Consumer<Sample> listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private long lastCpu, lastAt;

    PerformanceSampler(Context c, Consumer<Sample> listener) {
        context = c.getApplicationContext();
        this.listener = listener;
    }

    void start() {
        if (thread != null) return;
        HandlerThread t = new HandlerThread("perf", Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        thread = t;
        Handler worker = new Handler(t.getLooper());
        lastCpu = Process.getElapsedCpuTime();
        lastAt = SystemClock.elapsedRealtime();
        worker.postDelayed(new Runnable() {
            @Override public void run() {
                Sample s = read();
                main.post(() -> {
                    if (thread == t) listener.accept(s);
                });
                worker.postDelayed(this, PERIOD_MS);
            }
        }, 600);
    }

    void stop() {
        if (thread == null) return;
        thread.quit();
        thread = null;
    }

    private Sample read() {
        Sample s = new Sample();
        int cores = Runtime.getRuntime().availableProcessors();
        long cpu = Process.getElapsedCpuTime(), now = SystemClock.elapsedRealtime();
        s.cpu = percent(cpu - lastCpu, now - lastAt, cores);
        lastCpu = cpu;
        lastAt = now;
        s.cpuSinceStart = percent(cpu, now - Process.getStartElapsedRealtime(), cores);

        Debug.MemoryInfo mine = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mine);
        s.appMemoryMb = mine.getTotalPss() / 1024;
        String[] tasks = new File("/proc/self/task").list();
        s.threads = tasks == null ? 0 : tasks.length;

        ActivityManager.MemoryInfo tv = new ActivityManager.MemoryInfo();
        context.getSystemService(ActivityManager.class).getMemoryInfo(tv);
        s.tvFreeMb = tv.availMem >> 20;
        s.tvTotalMb = tv.totalMem >> 20;
        s.storageBytes = Housekeeping.size(context.getDataDir());
        s.receivedBytes = TrafficStats.getUidRxBytes(Process.myUid());
        if (Build.VERSION.SDK_INT >= 29)
            s.thermal = context.getSystemService(PowerManager.class).getCurrentThermalStatus();
        s.temperature = hottest();
        return s;
    }

    private static float percent(long cpuMs, long wallMs, int cores) {
        return wallMs <= 0 ? 0 : Math.max(0, cpuMs * 100f / wallMs / cores);
    }

    private static float hottest() {
        float best = Float.NaN;
        for (int i = 0; i < 8; i++) {
            try (BufferedReader r = new BufferedReader(new FileReader(
                    "/sys/class/thermal/thermal_zone" + i + "/temp"))) {
                float v = Float.parseFloat(r.readLine().trim());
                if (v > 1000) v /= 1000;
                if (v > 0 && v < 150 && !(v <= best)) best = v;
            } catch (Exception ignored) {
            }
        }
        return best;
    }
}
