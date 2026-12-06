package dev.hyper.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.hyper.launcher.ambient.ui.AmbientActivity;
import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Popover;
import dev.hyper.launcher.ui.SettingsRow;
import dev.hyper.launcher.ui.SidebarItem;
import dev.hyper.launcher.ui.Toggle;
import dev.hyper.launcher.ui.Ui;
import dev.hyper.launcher.update.InstallHelper;
import dev.hyper.launcher.update.UpdatePrompt;
import dev.hyper.launcher.update.Updates;
import dev.hyper.launcher.weather.CityPicker;
import dev.hyper.launcher.weather.WeatherRepository;

/**
 * Launcher preferences: categories on the left, the chosen category's settings
 * grouped into cards on the right.
 */
public final class LauncherSettingsActivity extends Activity {

    private static final int[] TIMEOUTS = {60_000, 120_000, 300_000, 600_000,
            900_000, 1_800_000, 3_600_000};

    private static final int PAGES = 5;

    private final List<SidebarItem> sidebar = new ArrayList<>();
    private final List<View> rows = new ArrayList<>();
    /** Re-reads live values on the open page. */
    private final List<Runnable> refreshers = new ArrayList<>();
    private LinearLayout page;
    private ScrollView scroll;
    private TextView heading, summary;
    private LinearLayout card;
    private int open = -1;
    private int lastRow;
    private List<AppEntry> favourites = new ArrayList<>();
    private LinearLayout preview;
    private PerformancePage monitor;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        Ui.unclip(root);
        root.addView(buildSidebar(), new LinearLayout.LayoutParams(dp(252), -1));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(34), dp(38), dp(56), dp(48));
        Ui.unclip(page);
        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1f));

        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                new int[]{0xFF17171F, 0xFF07070A, 0xFF000000});
        backdrop.setDither(true);
        getWindow().setBackgroundDrawable(backdrop);
        setContentView(root);

        show(0);
        sidebar.get(0).post(sidebar.get(0)::requestFocus);
        loadFavourites();
    }

    @Override protected void onResume() {
        super.onResume();
        for (Runnable r : refreshers) r.run();
        if (monitor != null) monitor.setRunning(true);
    }

    private View buildSidebar() {
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        Ui.unclip(side);
        side.setPadding(dp(34), dp(38), dp(14), dp(24));
        GradientDrawable panel = Ui.rounded(this, 0x0DFFFFFF, 0);
        side.setBackground(panel);
        TextView title = Ui.text(this, "Settings", 26, Ui.WHITE);
        title.setTypeface(Ui.medium());
        title.setPadding(dp(14), 0, 0, dp(24));
        side.addView(title);
        category(side, R.drawable.ic_home, "Home screen");
        category(side, R.drawable.ic_apps, "App labels");
        category(side, R.drawable.ic_display, "Screensaver");
        category(side, R.drawable.ic_settings, "System");
        category(side, R.drawable.ic_bolt, "Performance");
        side.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        // A shortcut rather than a page: reachable from every category.
        SidebarItem system = new SidebarItem(this, R.drawable.ic_display, "TV settings");
        system.setOnClickListener(v ->
                AppActions.open(this, new Intent(Settings.ACTION_SETTINGS)));
        LinearLayout.LayoutParams shortcut = new LinearLayout.LayoutParams(-1, dp(42));
        shortcut.bottomMargin = dp(12);
        side.addView(system, shortcut);
        sidebar.add(system);
        TextView version = Ui.text(this, "Hyper TV OS " + version(), 11, Ui.FAINT);
        version.setPadding(dp(14), 0, 0, 0);
        side.addView(version);
        return side;
    }

    private void category(LinearLayout side, int icon, String title) {
        int index = sidebar.size();
        SidebarItem item = new SidebarItem(this, icon, title) {
            @Override protected void onFocusChanged(boolean has, int direction,
                                                    android.graphics.Rect previous) {
                super.onFocusChanged(has, direction, previous);
                if (has) show(index);
            }
        };
        item.setOnClickListener(v -> enterPage());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(42));
        lp.bottomMargin = dp(6);
        side.addView(item, lp);
        sidebar.add(item);
    }

    /* ---------------- pages ---------------- */

    private void show(int index) {
        if (index == open) return;
        open = index;
        lastRow = 0;
        for (int i = 0; i < sidebar.size(); i++) sidebar.get(i).setCurrent(i == index);
        page.removeAllViews();
        rows.clear();
        refreshers.clear();
        preview = null;
        monitor = null;
        card = null;
        heading = Ui.text(this, "", 26, Ui.WHITE);
        heading.setTypeface(Ui.medium());
        page.addView(heading);
        summary = Ui.text(this, "", 12, 0xFF9C9CA3);
        summary.setPadding(0, dp(9), 0, dp(6));
        page.addView(summary);
        if (index == 0) homePage();
        else if (index == 1) labelsPage();
        else if (index == 2) screensaverPage();
        else if (index == 3) systemPage();
        else performancePage();
        scroll.scrollTo(0, 0);
        // The page's blocks rise into place one after another.
        for (int i = 0; i < page.getChildCount(); i++) {
            View v = page.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(14));
            v.animate().alpha(1f).translationY(0).setStartDelay(i * 35L)
                    .setDuration(320).setInterpolator(Ui.EASE).start();
        }
    }

    private void title(String name, String about) {
        heading.setText(name);
        summary.setText(about);
    }

    private void homePage() {
        title("Home screen", "What appears when you press the Home button.");
        group("WHEN THE TV WAKES");
        toggle("Open Home", "Whatever was on before. Needs Hyper switched on in Accessibility.",
                Prefs.WAKE_HOME, true, null);
        group("CONTENT");
        toggle("Continue watching", "Unfinished shows and films from your apps.",
                Prefs.CONTINUE, false, null);
        group("TOP BAR");
        toggle("Weather and air quality",
                "Local conditions, located approximately through your network.",
                Prefs.WEATHER, true, null);
        TextView city = value(cityName());
        add("Weather location", "Set your town if the automatic guess is wrong.",
                SettingsRow.disclosure(this, city, R.drawable.ic_chevron_right),
                () -> CityPicker.show(this, () -> {
                    city.setText(cityName());
                    WeatherRepository.refresh(this, () -> { });
                }));
        toggle("Clock seconds", "Show seconds beside the time.", Prefs.SECONDS, false, null);
        toggle("Eco dashboard", "Screen time and carbon estimate, behind the leaf button.",
                Prefs.ECO, true, null);
    }

    private void labelsPage() {
        title("App labels", "Names under app tiles. The focused app always shows its name.");
        preview = new LinearLayout(this);
        preview.setGravity(Gravity.CENTER);
        preview.setBackground(Ui.rounded(this, 0x0FFFFFFF, 18));
        preview.setPadding(dp(16), dp(18), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(112));
        lp.topMargin = dp(14);
        page.addView(preview, lp);
        group("ALWAYS SHOW NAMES");
        toggle("On Home", "Under every tile in Your apps.",
                Prefs.HOME_LABELS, false, () -> drawPreview(Prefs.HOME_LABELS));
        toggle("On the Apps tab", "Under every tile in the dock and grid.",
                Prefs.APPS_LABELS, false, () -> drawPreview(Prefs.APPS_LABELS));
        // The sample follows whichever switch is focused.
        String[] keys = {Prefs.HOME_LABELS, Prefs.APPS_LABELS};
        for (int i = 0; i < rows.size(); i++) {
            String key = keys[i];
            rows.get(i).setOnFocusChangeListener((v, has) -> {
                if (has) drawPreview(key);
            });
        }
        drawPreview(Prefs.HOME_LABELS);
    }

    private void drawPreview(String key) {
        if (preview == null) return;
        preview.removeAllViews();
        boolean on = Prefs.of(this).getBoolean(key, false);
        for (int i = 0; i < Math.min(4, favourites.size()); i++) {
            AppEntry app = favourites.get(i);
            AppCard tile = new AppCard(this, dp(92), app.label);
            if (on) tile.showCaptionAlways();
            tile.setApp(app.banner, app.icon);
            tile.setFocusable(false);
            tile.setClickable(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(7), 0, dp(7), 0);
            preview.addView(tile, lp);
        }
    }

    private void screensaverPage() {
        title("Screensaver", "Hyper News shows headlines while the TV is idle.");
        group("TIMING");
        TextView delay = value("");
        refreshers.add(() -> delay.setText(format(delay())));
        delay.setText(format(delay()));
        add("Start delay", "Idle time before it starts. Also changes TV sleep timing.",
                SettingsRow.disclosure(this, delay, R.drawable.ic_chevron_right),
                () -> chooseDelay(delay));
        group("TRY IT");
        add("Preview Hyper News", "Open the screensaver now.",
                SettingsRow.disclosure(this, null, R.drawable.ic_chevron_right),
                () -> startActivity(new Intent(this, AmbientActivity.class)));
    }

    private void systemPage() {
        title("System", "The state of your TV, and shortcuts to look after it.");
        LinearLayout stats = new LinearLayout(this);
        TextView memory = stat(stats, "Memory free");
        TextView storage = stat(stats, "Storage free");
        TextView network = stat(stats, "Network");
        Runnable read = () -> {
            memory.setText(freeMemory());
            storage.setText(freeStorage());
            String ssid = new WifiSwitcher(this).currentSsid();
            network.setText(ssid.isEmpty() ? "—" : ssid);
        };
        read.run();
        refreshers.add(read);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        page.addView(stats, lp);
        group("UPDATES");
        toggle("Check automatically",
                "Installs when the TV starts; while it is on, shows a banner.",
                Updates.AUTO, true, () -> Updates.schedule(this));
        TextView helper = value("");
        Runnable state = () -> helper.setText(InstallHelper.enabled(this) ? "On" : "Off");
        state.run();
        refreshers.add(state);
        add("Install without asking",
                "Device Preferences, Accessibility, Hyper updates.",
                SettingsRow.disclosure(this, helper, R.drawable.ic_chevron_right),
                () -> AppActions.open(this, new Intent(Settings.ACTION_SETTINGS)));
        TextView current = value(Updates.installed(this));
        add("Check for updates", "Get the latest release now.",
                SettingsRow.disclosure(this, current, R.drawable.ic_chevron_right),
                () -> checkNow(current));
        group("CAMERAS");
        toggle("Camera button", "In the top bar, opening your cameras live.",
                dev.hyper.launcher.cameras.CameraStore.SHOWN, true, null);
        toggle("Main streams in the grid", "Sharper, but heavy on the TV and the recorder. Full screen always uses the main stream.",
                dev.hyper.launcher.cameras.CameraStore.MAIN_GRID, false, null);
        TextView recorder = value("");
        Runnable linked = () -> recorder.setText(
                dev.hyper.launcher.cameras.CameraStore.configured(this) ? "Connected" : "Set up");
        linked.run();
        refreshers.add(linked);
        add("Camera recorder", "Address, sign-in and number of cameras.",
                SettingsRow.disclosure(this, recorder, R.drawable.ic_chevron_right),
                () -> startActivity(new Intent(this,
                        dev.hyper.launcher.cameras.CameraSetupActivity.class)));
        group("MAINTENANCE");
        add("Optimize memory", "Close background apps to free memory.",
                SettingsRow.disclosure(this, null, R.drawable.ic_chevron_right),
                () -> OptimizeOverlay.run(this, read));
        add("Permissions", "What Hyper TV OS may use, and switches still off.",
                SettingsRow.disclosure(this, null, R.drawable.ic_chevron_right),
                () -> startActivity(new Intent(this, SetupActivity.class)));
        add("TV settings", "Picture, sound, network, accounts and everything else.",
                SettingsRow.disclosure(this, null, R.drawable.ic_chevron_right),
                () -> AppActions.open(this, new Intent(Settings.ACTION_SETTINGS)));
    }

    private void performancePage() {
        title("Performance", "What this launcher costs your TV, measured live.");
        monitor = new PerformancePage(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        page.addView(monitor, lp);
    }

    @Override protected void onPause() {
        super.onPause();
        if (monitor != null) monitor.setRunning(false);
    }

    /* ---------------- building blocks ---------------- */

    /** Starts a captioned card; following rows are added into it. */
    private void group(String caption) {
        TextView t = Ui.text(this, caption, 10, Ui.FAINT);
        t.setTypeface(Ui.medium());
        t.setLetterSpacing(0.14f);
        t.setPadding(dp(6), dp(20), 0, dp(9));
        page.addView(t);
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable bg = Ui.rounded(this, 0x0FFFFFFF, 18);
        bg.setStroke(dp(1), 0x12FFFFFF);
        card.setBackground(bg);
        Ui.unclip(card);
        page.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private View add(String title, String about, View accessory, Runnable action) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(0x14FFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, 1);
            lp.setMargins(dp(16), 0, dp(16), 0);
            card.addView(line, lp);
        }
        SettingsRow row = new SettingsRow(this, title, about, accessory);
        row.setOnClickListener(v -> action.run());
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        rows.add(row);
        return row;
    }

    private void toggle(String title, String about, String key, boolean fallback,
                        Runnable after) {
        Toggle t = new Toggle(this, Prefs.of(this).getBoolean(key, fallback));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(24)));
        add(title, about, t, () -> {
            boolean on = !Prefs.of(this).getBoolean(key, fallback);
            Prefs.of(this).edit().putBoolean(key, on).apply();
            t.set(on);
            if (after != null) after.run();
        });
    }

    private TextView value(String s) {
        return Ui.text(this, s, 13, 0xFFC7C7CC);
    }

    private TextView stat(LinearLayout into, String name) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(18), dp(15), dp(18), dp(15));
        tile.setBackground(Ui.rounded(this, 0x0FFFFFFF, 18));
        tile.addView(Ui.text(this, name, 11, 0xFF9C9CA3));
        TextView v = Ui.text(this, "", 19, Ui.WHITE);
        v.setTypeface(Ui.medium());
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setPadding(0, dp(9), 0, 0);
        tile.addView(v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (into.getChildCount() > 0) lp.setMarginStart(dp(10));
        into.addView(tile, lp);
        return v;
    }

    /* ---------------- navigation ---------------- */

    private void enterPage() {
        if (!rows.isEmpty()) rows.get(Math.min(lastRow, rows.size() - 1)).requestFocus();
    }

    /** Sidebar and page are two columns; LEFT and RIGHT are the only way across. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        View focus = getCurrentFocus();
        int at = rows.indexOf(focus);
        if (code == KeyEvent.KEYCODE_BACK && at >= 0) {
            if (e.getAction() == KeyEvent.ACTION_UP) leavePage(at);
            return true;
        }
        if (code < KeyEvent.KEYCODE_DPAD_UP || code > KeyEvent.KEYCODE_DPAD_RIGHT)
            return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int step = code == KeyEvent.KEYCODE_DPAD_UP ? -1
                : code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : 0;
        if (at >= 0) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) leavePage(at);
            else if (step != 0 && at + step >= 0 && at + step < rows.size())
                focusRow(at + step);
        } else {
            int side = sidebar.indexOf(focus);
            if (side < 0) sidebar.get(open).requestFocus();
            // The TV settings shortcut has no page of its own to step into.
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT && side < PAGES) enterPage();
            else if (step != 0 && side + step >= 0 && side + step < sidebar.size())
                sidebar.get(side + step).requestFocus();
        }
        return true;
    }

    private void leavePage(int from) {
        lastRow = from;
        sidebar.get(open).requestFocus();
        scroll.smoothScrollTo(0, 0);
    }

    private void focusRow(int index) {
        View row = rows.get(index);
        row.requestFocus();
        scroll.post(() -> {
            android.graphics.Rect r = new android.graphics.Rect(
                    0, 0, row.getWidth(), row.getHeight());
            scroll.offsetDescendantRectToMyCoords(row, r);
            int target = index == 0 ? 0 : Math.max(0, r.bottom + dp(40) - scroll.getHeight());
            scroll.smoothScrollTo(0, target);
        });
    }

    /* ---------------- values ---------------- */

    private void loadFavourites() {
        new Thread(() -> {
            List<AppEntry> apps = AppCatalog.visible(getApplicationContext());
            runOnUiThread(() -> {
                favourites = PinnedApps.resolve(Prefs.of(this), apps);
                if (preview != null) drawPreview(Prefs.HOME_LABELS);
            });
        }, "settings-apps").start();
    }

    private String freeMemory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.availMem / (1024 * 1024) + " MB";
    }

    private String freeStorage() {
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        return String.format(Locale.getDefault(), "%.1f GB",
                fs.getAvailableBytes() / 1_000_000_000f);
    }

    private String cityName() {
        String chosen = WeatherRepository.chosenCity(this);
        return chosen == null ? "Automatic" : chosen;
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void checkNow(TextView status) {
        status.setText("Checking…");
        android.content.Context app = getApplicationContext();
        new Thread(() -> {
            try {
                Updates.Ready found = Updates.check(app);
                runOnUiThread(() -> {
                    status.setText(found == null ? "Up to date" : found.version + " ready");
                    if (found != null) UpdatePrompt.show(this, found);
                });
            } catch (Exception e) {
                android.util.Log.w("HyperUpdate", "Check failed", e);
                runOnUiThread(() -> status.setText("Couldn't check"));
            }
        }, "update-check").start();
    }

    private int delay() {
        return Settings.System.getInt(getContentResolver(),
                Settings.System.SCREEN_OFF_TIMEOUT, 600_000);
    }

    private static String format(int ms) {
        int minutes = ms / 60_000;
        if (minutes < 1) return ms / 1000 + " seconds";
        if (minutes < 60) return minutes == 1 ? "1 minute" : minutes + " minutes";
        int hours = minutes / 60;
        return hours == 1 ? "1 hour" : hours + " hours";
    }

    private void chooseDelay(TextView value) {
        if (!Settings.System.canWrite(this)) {
            HyperToast.show(this, R.drawable.ic_info,
                    "Allow Hyper TV OS to modify system settings first");
            AppActions.open(this, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        Popover menu = new Popover(this, value, null, "Start after");
        for (int ms : TIMEOUTS)
            menu.choice(format(ms), ms == delay(), () -> {
                Settings.System.putInt(getContentResolver(),
                        Settings.System.SCREEN_OFF_TIMEOUT, ms);
                value.setText(format(delay()));
            });
        menu.show();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
