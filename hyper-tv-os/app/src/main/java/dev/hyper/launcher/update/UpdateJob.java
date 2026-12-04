package dev.hyper.launcher.update;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** The scheduled check: finds and downloads a release without showing anything. */
public final class UpdateJob extends JobService {

    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            boolean failed = false;
            try {
                Updates.check(getApplicationContext());
            } catch (Exception e) {
                android.util.Log.w("HyperUpdate", "Scheduled check failed", e);
                failed = true;
            }
            jobFinished(params, failed);
        }, "update-check").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return true;
    }
}
