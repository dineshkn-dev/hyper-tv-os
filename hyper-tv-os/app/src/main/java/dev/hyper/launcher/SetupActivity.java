package dev.hyper.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import dev.hyper.launcher.ui.SettingsRow;
import dev.hyper.launcher.ui.Ui;
import dev.hyper.launcher.update.InstallHelper;

/**
 * Everything the launcher needs access to, in one place. Opens on first launch:
 * Android's permission questions come up straight away, and the switches that
 * live in TV settings are listed below with their current state.
 */
public final class SetupActivity extends Activity {

    private static final String DONE = "setupDone";
    private static final int REQ = 50;
    private static final String TV = "android.permission.READ_TV_LISTINGS";
    private static final String[] RUNTIME = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            TV,
            Manifest.permission.RECORD_AUDIO};

    private final List<Runnable> refreshers = new ArrayList<>();
    private LinearLayout page;

    static boolean needed(Context c) {
        return !Prefs.of(c).getBoolean(DONE, false);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(150), dp(34), dp(150), dp(40));
        Ui.unclip(page);
        scroll.addView(page);
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{0xFF17171F, 0xFF07070A, 0xFF000000});
        getWindow().setBackgroundDrawable(backdrop);
        setContentView(scroll);

        TextView title = Ui.text(this, "Set up Hyper TV OS", 26, Ui.WHITE);
        title.setTypeface(Ui.medium());
        page.addView(title);
        TextView about = Ui.text(this, "Allow what you want to use. Anything skipped can be "
                + "turned on later from Settings, System, Permissions.", 12, 0xFF9C9CA3);
        about.setPadding(0, dp(10), 0, dp(10));
        page.addView(about);

        row("Wi-Fi names, microphone and Continue watching",
                "Android asks for each of these.",
                () -> granted(Manifest.permission.ACCESS_FINE_LOCATION)
                        && granted(Manifest.permission.RECORD_AUDIO) && granted(TV),
                this::askMissing);
        row("Install updates", "Lets Hyper install its own new versions.",
                () -> getPackageManager().canRequestPackageInstalls(),
                () -> special(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, true,
                        "Apps, Security and restrictions, Unknown sources"));
        // Android 12 and newer need no helper to update; it still opens Home on wake.
        row(android.os.Build.VERSION.SDK_INT >= 31 ? "Open Home on wake"
                        : "Install without asking",
                "Optional. In TV settings: Device Preferences, Accessibility, Hyper updates.",
                () -> InstallHelper.enabled(this),
                () -> special(Settings.ACTION_SETTINGS, false,
                        "Device Preferences, Accessibility, Hyper updates"));
        row("Screen time", "For the Eco dashboard.", this::usageAllowed,
                () -> special(Settings.ACTION_USAGE_ACCESS_SETTINGS, false,
                        "Apps, Special app access, Usage access"));
        row("Screensaver timing", "Lets Settings change when the screensaver starts.",
                () -> Settings.System.canWrite(this),
                () -> special(Settings.ACTION_MANAGE_WRITE_SETTINGS, true,
                        "Apps, Special app access, Modify system settings"));

        TextView done = Ui.pill(this, "Continue to Home", Ui.GLASS);
        done.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(20);
        page.addView(done, lp);

        if (b == null && needed(this)) askMissing();
        Prefs.of(this).edit().putBoolean(DONE, true).apply();
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        // Someone who allows TV listings expects the row they unlock.
        if (granted(TV) && !Prefs.of(this).contains(Prefs.CONTINUE))
            Prefs.of(this).edit().putBoolean(Prefs.CONTINUE, true).apply();
        refresh();
    }

    private void row(String title, String about, BooleanSupplier allowed, Runnable ask) {
        TextView state = Ui.text(this, "", 13, 0xFFC7C7CC);
        refreshers.add(() -> state.setText(allowed.getAsBoolean() ? "Allowed" : "Allow"));
        SettingsRow row = new SettingsRow(this, title, about,
                SettingsRow.disclosure(this, state, R.drawable.ic_chevron_right));
        row.setOnClickListener(v -> ask.run());
        page.addView(row, new LinearLayout.LayoutParams(-1, -2));
        if (refreshers.size() == 1) row.post(row::requestFocus);
    }

    /**
     * Asks only for what is still missing. Asking again for location that is already
     * allowed makes Android offer a background upgrade with nothing but "Deny".
     */
    private void askMissing() {
        List<String> missing = new ArrayList<>();
        boolean located = granted(Manifest.permission.ACCESS_FINE_LOCATION);
        for (String p : RUNTIME) {
            boolean location = p.equals(Manifest.permission.ACCESS_COARSE_LOCATION)
                    || p.equals(Manifest.permission.ACCESS_FINE_LOCATION);
            if (!granted(p) && !(location && located)) missing.add(p);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), REQ);
    }

    private void refresh() {
        for (Runnable r : refreshers) r.run();
    }

    /** Opens the TV's screen for a switch, falling back to its main settings. */
    private void special(String action, boolean forThisApp, String path) {
        Intent intent = new Intent(action);
        if (forThisApp) intent.setData(Uri.parse("package:" + getPackageName()));
        try {
            startActivity(intent);
        } catch (Exception missing) {
            HyperToast.show(this, R.drawable.ic_info, "Go to " + path);
            AppActions.open(this, new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("deprecation")
    private boolean usageAllowed() {
        return getSystemService(AppOpsManager.class).checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName())
                == AppOpsManager.MODE_ALLOWED;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
