package dev.hyper.launcher.update;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.IntentFilter;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;

import dev.hyper.launcher.Prefs;
import dev.hyper.launcher.R;
import dev.hyper.launcher.ui.Ui;

/**
 * Optional accessibility service. It confirms Android's install dialog for this
 * app's own updates, behind a progress screen, and presses Home when the TV
 * wakes. It sees only the system installer, and acts on it only for a short
 * while after Hyper itself has started an update.
 */
public final class InstallHelper extends AccessibilityService {

    /** How long after starting an install a confirmation may be pressed. */
    private static final long ARMED_MS = 30_000;
    /** If nothing could be pressed by now, uncover the dialog for the user. */
    private static final long GIVE_UP_MS = 12_000;
    /** The longest the cover stays up once confirmed. */
    private static final long INSTALL_MS = 90_000;
    private static final String[] CONFIRM = {
            "android:id/button1",
            "com.android.packageinstaller:id/ok_button",
            "com.google.android.packageinstaller:id/ok_button"};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static InstallHelper running;
    private static long armedUntil;

    private View cover;
    private final Runnable look = this::confirm;
    private final Runnable uncover = this::stop;
    private final Runnable home = this::goHome;
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) homeSoon();
            else MAIN.removeCallbacks(home);
        }
    };
    private boolean watching;
    /** Some TVs switch to their own input a few seconds after waking. */
    private static final long[] HOME_AFTER_MS = {300, 5_000};
    private static final long JUST_BOOTED_MS = 2 * 60_000L;

    /** Whether the user has switched the helper on. */
    public static boolean enabled(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (on == null) return false;
        ComponentName me = new ComponentName(c, InstallHelper.class);
        for (String name : on.split(":"))
            if (me.equals(ComponentName.unflattenFromString(name))) return true;
        return false;
    }

    /** Called just before Hyper hands its own update to the installer. */
    static void arm(String version) {
        MAIN.post(() -> {
            if (running == null) return;
            armedUntil = SystemClock.elapsedRealtime() + ARMED_MS;
            running.cover(version);
        });
    }

    /** The install ended or failed. */
    static void disarm() {
        MAIN.post(() -> {
            if (running != null) running.stop();
        });
    }

    @Override protected void onServiceConnected() {
        running = this;
        // The system reconnects us right after an update, and lets us open Home.
        Updates.returnHome(this);
        if (!watching) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            registerReceiver(power, filter);
            watching = true;
        }
        if (SystemClock.elapsedRealtime() < JUST_BOOTED_MS) homeSoon();
    }

    private void homeSoon() {
        MAIN.removeCallbacks(home);
        for (long after : HOME_AFTER_MS) MAIN.postDelayed(home, after);
    }

    private void goHome() {
        // Never over an update being installed.
        if (cover == null && Prefs.of(this).getBoolean(Prefs.WAKE_HOME, true))
            performGlobalAction(GLOBAL_ACTION_HOME);
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        MAIN.removeCallbacks(home);
        if (watching) unregisterReceiver(power);
        watching = false;
        stop();
        running = null;
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (SystemClock.elapsedRealtime() >= armedUntil) return;
        MAIN.removeCallbacks(look);
        MAIN.postDelayed(look, 250);
    }

    @Override public void onInterrupt() {}

    private void confirm() {
        if (SystemClock.elapsedRealtime() >= armedUntil) return;
        AccessibilityNodeInfo window = getRootInActiveWindow();
        if (window == null || window.getPackageName() == null
                || !window.getPackageName().toString().endsWith(".packageinstaller")) return;
        // Only a dialog naming this app.
        if (window.findAccessibilityNodeInfosByText(getString(R.string.app_name)).isEmpty()) return;
        for (String id : CONFIRM) {
            List<AccessibilityNodeInfo> found = window.findAccessibilityNodeInfosByViewId(id);
            for (AccessibilityNodeInfo button : found) {
                if (button.isEnabled()
                        && button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    armedUntil = 0;
                    MAIN.removeCallbacks(uncover);
                    MAIN.postDelayed(uncover, INSTALL_MS);
                    return;
                }
            }
        }
    }

    /** A full-screen progress page over the installer. */
    private void cover(String version) {
        if (cover == null) {
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setGravity(Gravity.CENTER);
            page.setBackgroundColor(Ui.BLACK);
            TextView title = Ui.text(this, "Installing Hyper TV OS " + version, 24, Ui.WHITE);
            title.setTypeface(Ui.medium());
            title.setGravity(Gravity.CENTER);
            page.addView(title, new LinearLayout.LayoutParams(-1, -2));
            ProgressBar bar = new ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(true);
            bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.WHITE));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 360), -2);
            lp.topMargin = Ui.dp(this, 24);
            page.addView(bar, lp);
            TextView about = Ui.text(this, "Keep the TV on.", 13, Ui.DIM);
            about.setGravity(Gravity.CENTER);
            about.setPadding(0, Ui.dp(this, 18), 0, 0);
            page.addView(about, new LinearLayout.LayoutParams(-1, -2));
            // Not touchable, so the installer underneath stays readable to us.
            getSystemService(WindowManager.class).addView(page, new WindowManager.LayoutParams(
                    -1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.OPAQUE));
            cover = page;
        }
        MAIN.removeCallbacks(uncover);
        MAIN.postDelayed(uncover, GIVE_UP_MS);
    }

    private void stop() {
        armedUntil = 0;
        MAIN.removeCallbacks(look);
        MAIN.removeCallbacks(uncover);
        if (cover != null) {
            getSystemService(WindowManager.class).removeView(cover);
            cover = null;
        }
    }
}
