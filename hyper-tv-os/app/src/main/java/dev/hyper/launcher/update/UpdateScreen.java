package dev.hyper.launcher.update;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import dev.hyper.launcher.ui.Ui;

/**
 * The power-on update: checks, downloads and installs while showing each step.
 * Back always leaves it. Where Android insists on a confirmation, it appears
 * over this screen.
 */
public final class UpdateScreen {

    private static final long NETWORK_WAIT_MS = 30_000;
    private static final long CONFIRM_HINT_MS = 8_000;

    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Dialog dialog;
    private final TextView title, detail;
    private final ProgressBar bar;
    private volatile boolean closed;

    private UpdateScreen(Activity a) {
        activity = a;
        dialog = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setBackgroundColor(Ui.BLACK);
        title = Ui.text(a, "", 24, Ui.WHITE);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        page.addView(title, new LinearLayout.LayoutParams(-1, -2));
        bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(ColorStateList.valueOf(Ui.WHITE));
        bar.setIndeterminateTintList(ColorStateList.valueOf(Ui.WHITE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 360), -2);
        lp.topMargin = Ui.dp(a, 24);
        page.addView(bar, lp);
        detail = Ui.text(a, "", 13, Ui.DIM);
        detail.setGravity(Gravity.CENTER);
        detail.setPadding(Ui.dp(a, 48), Ui.dp(a, 18), Ui.dp(a, 48), 0);
        page.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        dialog.setContentView(page);
        dialog.setOnDismissListener(d -> {
            closed = true;
            InstallReceiver.listener = null;
            main.removeCallbacksAndMessages(null);
        });
        Window w = dialog.getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /** Runs the whole procedure; leaves by itself when there is nothing to do. */
    public static void start(Activity a) {
        if (a.isFinishing() || a.isDestroyed()) return;
        UpdateScreen s = new UpdateScreen(a);
        s.step("Checking for updates", "Press Back to skip.");
        s.dialog.show();
        new Thread(s::run, "update-boot").start();
    }

    private void run() {
        Context app = activity.getApplicationContext();
        try {
            // Wi-Fi is often still joining just after power-on.
            long until = System.currentTimeMillis() + NETWORK_WAIT_MS;
            ConnectivityManager net = app.getSystemService(ConnectivityManager.class);
            while (!closed && net.getActiveNetwork() == null
                    && System.currentTimeMillis() < until) Thread.sleep(500);
            if (closed) return;
            Updates.Ready found;
            try {
                found = Updates.check(app, percent -> main.post(() -> {
                    step("Downloading the update", percent + "%  ·  Press Back to skip.");
                    bar.setIndeterminate(false);
                    bar.setProgress(percent);
                }));
            } catch (Exception offline) {
                android.util.Log.w("HyperUpdate", "Power-on check failed", offline);
                // An update fetched earlier can still be installed.
                found = Updates.ready(app);
            }
            Updates.Ready update = found;
            main.post(() -> {
                if (closed) return;
                if (update == null || update.version.equals(Updates.skipped(app))) close();
                else install(update);
            });
        } catch (InterruptedException e) {
            main.post(this::close);
        }
    }

    private void install(Updates.Ready update) {
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            close();
            UpdatePrompt.show(activity, update);
            return;
        }
        Context app = activity.getApplicationContext();
        step("Installing Hyper TV OS " + update.version,
                "Keep the TV on. Home returns when it's done.");
        bar.setIndeterminate(true);
        InstallReceiver.listener = succeeded -> {
            if (succeeded) return;
            step("Not updated", "Your current version is unchanged.");
            bar.setVisibility(android.view.View.INVISIBLE);
            main.postDelayed(this::close, 4_000);
        };
        main.postDelayed(() -> detail.setText(
                "If Android asks, choose Install. Press Back to leave this screen."),
                CONFIRM_HINT_MS);
        new Thread(() -> {
            try {
                Updates.install(app, update);
            } catch (Exception e) {
                android.util.Log.w("HyperUpdate", "Could not start install", e);
                main.post(() -> {
                    if (InstallReceiver.listener != null) InstallReceiver.listener.done(false);
                });
            }
        }, "update-install").start();
    }

    private void step(String what, String about) {
        title.setText(what);
        detail.setText(about);
    }

    private void close() {
        if (!closed && !activity.isDestroyed()) dialog.dismiss();
    }
}
