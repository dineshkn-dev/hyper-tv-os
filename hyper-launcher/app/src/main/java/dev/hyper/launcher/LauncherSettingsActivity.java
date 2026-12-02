package dev.hyper.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import dev.hyper.launcher.ambient.ui.AmbientActivity;
import dev.hyper.launcher.ui.Popover;
import dev.hyper.launcher.ui.Toggle;
import dev.hyper.launcher.ui.Ui;

/**
 * Launcher preferences: one centred column of grouped rows, with a line of
 * explanation for whichever is focused.
 */
public final class LauncherSettingsActivity extends Activity {

    private static final int[] TIMEOUTS = {60_000, 120_000, 300_000, 600_000,
            900_000, 1_800_000, 3_600_000};
    private static final int BLUE = 0xFF0A84FF, TEAL = 0xFF30B0C7, GREEN = 0xFF30D158,
            ORANGE = 0xFFFF9F0A, INDIGO = 0xFF5E5CE6, PINK = 0xFFFF375F, GREY = 0xFF8E8E93;

    /** A row's badge, name and explanation. */
    private static final class Info {
        final int icon, tint;
        final String title, text;
        Info(int icon, int tint, String title, String text) {
            this.icon = icon;
            this.tint = tint;
            this.title = title;
            this.text = text;
        }
    }

    private LinearLayout list;
    private ScrollView scroll;
    private TextView footnote;
    private View firstRow;
    private TextView delayValue;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = Ui.text(this, "Settings", 26, Ui.WHITE);
        title.setTypeface(Ui.medium());
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(30), 0, dp(8));
        root.addView(title, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), 0, dp(16), dp(24));
        Ui.unclip(list);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(dp(600), 0, 1f));
        // One quiet line explains whatever is focused.
        footnote = Ui.text(this, "", 12, Ui.FAINT);
        footnote.setGravity(Gravity.CENTER);
        footnote.setSingleLine(true);
        footnote.setPadding(dp(48), dp(12), dp(48), dp(18));
        root.addView(footnote, new LinearLayout.LayoutParams(-1, -2));
        getWindow().setBackgroundDrawable(
                new android.graphics.drawable.ColorDrawable(Ui.BLACK));
        setContentView(root);
        build();
        firstRow.post(firstRow::requestFocus);
    }

    @Override protected void onResume() {
        super.onResume();
        delayValue.setText(format(delay()));
    }

    private void build() {
        section("HOME SCREEN");
        toggle(new Info(R.drawable.ic_play, BLUE, "Continue watching",
                "Pick up shows and films from your apps in a row on Home."),
                Prefs.CONTINUE, false);
        toggle(new Info(R.drawable.ic_cloud, TEAL, "Weather and air quality",
                "Shows local conditions, using your approximate location from your network."),
                Prefs.WEATHER, true);
        toggle(new Info(R.drawable.ic_clock, ORANGE, "Clock seconds",
                "Adds seconds to the clock on Home."), Prefs.SECONDS, false);

        section("SCREENSAVER");
        View[] delayRow = new View[1];
        Info delayInfo = new Info(R.drawable.ic_clock, INDIGO, "Start delay",
                "How long the TV waits while idle. This also changes the TV sleep timing.");
        delayValue = Ui.text(this, "", 13, Ui.DIM);
        delayRow[0] = row(delayInfo, delayValue, () -> chooseDelay(delayRow[0]));
        row(new Info(R.drawable.ic_display, PINK, "Preview Hyper News",
                "See the news screensaver now."), chevron(),
                () -> startActivity(new Intent(this, AmbientActivity.class)));

        section("MAINTENANCE");
        TextView free = Ui.text(this, freeMemory(), 13, Ui.DIM);
        row(new Info(R.drawable.ic_bolt, GREEN, "Optimize memory",
                "Closes background apps to free up memory."), free,
                () -> OptimizeOverlay.run(this, () -> free.setText(freeMemory())));
        row(new Info(R.drawable.ic_settings, GREY, "TV settings",
                "Picture, sound, network, accounts and everything else on the TV."), chevron(),
                () -> AppActions.open(this, new Intent(Settings.ACTION_SETTINGS)));
        TextView about = Ui.text(this, "Hyper OS " + version(), 11, Ui.FAINT);
        about.setGravity(Gravity.CENTER);
        about.setPadding(0, dp(20), 0, 0);
        list.addView(about, new LinearLayout.LayoutParams(-1, -2));
    }

    private String freeMemory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.availMem / (1024 * 1024) + " MB free";
    }

    private ImageView chevron() {
        ImageView c = new ImageView(this);
        c.setImageResource(R.drawable.ic_chevron_right);
        c.setColorFilter(Ui.DIM);
        c.setLayoutParams(new LinearLayout.LayoutParams(dp(14), dp(14)));
        return c;
    }

    private void section(String name) {
        TextView t = Ui.text(this, name, 10, Ui.FAINT);
        t.setLetterSpacing(0.14f);
        t.setTypeface(Ui.medium());
        t.setPadding(dp(14), dp(list.getChildCount() == 0 ? 8 : 22), 0, dp(5));
        list.addView(t);
    }

    private void toggle(Info info, String key, boolean fallback) {
        Toggle t = new Toggle(this, Prefs.of(this).getBoolean(key, fallback));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(24)));
        row(info, t, () -> {
            boolean on = !Prefs.of(this).getBoolean(key, fallback);
            Prefs.of(this).edit().putBoolean(key, on).apply();
            t.set(on);
        });
    }

    private View row(Info info, View accessory, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setClickable(true);
        row.setPadding(dp(12), 0, dp(16), 0);
        GradientDrawable fill = Ui.rounded(this, 0xFF121214, 15);
        row.setBackground(fill);
        ImageView icon = new ImageView(this);
        icon.setImageResource(info.icon);
        icon.setColorFilter(Ui.WHITE);
        icon.setPadding(dp(6), dp(6), dp(6), dp(6));
        icon.setBackground(Ui.rounded(this, info.tint, 8));
        row.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        TextView name = Ui.text(this, info.title, 14, Ui.TEXT);
        name.setPadding(dp(14), 0, 0, 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(accessory);
        row.setOnFocusChangeListener((v, has) -> {
            fill.setColor(has ? Ui.WHITE : 0xFF121214);
            name.setTextColor(has ? Ui.BLACK : Ui.TEXT);
            name.setTypeface(has ? Ui.medium() : android.graphics.Typeface.DEFAULT);
            if (accessory instanceof TextView)
                ((TextView) accessory).setTextColor(has ? Ui.FAINT : Ui.DIM);
            if (accessory instanceof Toggle) ((Toggle) accessory).onRowFocus(has);
            Ui.zoom(row, has, 1.03f);
            if (!has) return;
            footnote.setText(info.text);
            scroll.post(() -> scroll.smoothScrollTo(0,
                    row.getTop() - (scroll.getHeight() - row.getHeight()) / 2));
        });
        row.setOnClickListener(v -> action.run());
        // Left and right have nowhere to go from a single column.
        row.setId(View.generateViewId());
        row.setNextFocusLeftId(row.getId());
        row.setNextFocusRightId(row.getId());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46));
        lp.topMargin = dp(6);
        list.addView(row, lp);
        if (firstRow == null) firstRow = row;
        return row;
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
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

    private void chooseDelay(View row) {
        if (!Settings.System.canWrite(this)) {
            HyperToast.show(this, R.drawable.ic_info,
                    "Allow Hyper OS to modify system settings first");
            AppActions.open(this, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        Popover menu = new Popover(this, row, null, "Start after");
        for (int ms : TIMEOUTS)
            menu.choice(format(ms), ms == delay(), () -> {
                Settings.System.putInt(getContentResolver(),
                        Settings.System.SCREEN_OFF_TIMEOUT, ms);
                delayValue.setText(format(delay()));
            });
        menu.show();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
