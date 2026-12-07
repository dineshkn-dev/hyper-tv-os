package dev.hyper.launcher.update;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import dev.hyper.launcher.ui.Ui;

/** "An update is ready": what changed, and install now, later or never. */
public final class UpdatePrompt {

    private static final int NOTE_LINES = 9;
    private static boolean showing;

    private UpdatePrompt() {}

    public static void show(Activity a, Updates.Ready update) {
        if (showing || a.isFinishing() || a.isDestroyed()) return;
        Dialog dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(Ui.dp(a, 28), Ui.dp(a, 24), Ui.dp(a, 28), Ui.dp(a, 22));
        GradientDrawable bg = Ui.rounded(a, 0xFC141416, 24);
        bg.setStroke(Ui.dp(a, 1), Ui.HAIRLINE);
        panel.setBackground(bg);
        Ui.unclip(panel);

        TextView title = Ui.text(a, "Hyper TV OS " + update.version + " is ready", 22, Ui.WHITE);
        title.setTypeface(Ui.medium());
        panel.addView(title);
        TextView about = Ui.text(a, "You have " + Updates.installed(a)
                + ". Installing takes under a minute"
                + (InstallHelper.enabled(a) || android.os.Build.VERSION.SDK_INT >= 31 ? ""
                        : ". Android will ask you to confirm")
                + ", and your pins and settings are kept.", 12, Ui.DIM);
        about.setPadding(0, Ui.dp(a, 10), 0, 0);
        panel.addView(about);
        String notes = plain(update.notes);
        if (!notes.isEmpty()) {
            TextView changes = Ui.text(a, notes, 12, 0xFF9C9CA3);
            changes.setMaxLines(NOTE_LINES);
            changes.setEllipsize(android.text.TextUtils.TruncateAt.END);
            changes.setLineSpacing(Ui.dp(a, 3), 1f);
            changes.setPadding(0, Ui.dp(a, 14), 0, 0);
            panel.addView(changes);
        }

        LinearLayout buttons = new LinearLayout(a);
        Ui.unclip(buttons);
        buttons.setPadding(0, Ui.dp(a, 22), 0, 0);
        TextView now = button(a, buttons, "Update now");
        TextView later = button(a, buttons, "Remind me tomorrow");
        TextView skip = button(a, buttons, "Skip this version");
        now.setOnClickListener(v -> {
            dialog.dismiss();
            install(a, update);
        });
        later.setOnClickListener(v -> {
            Updates.snooze(a);
            dialog.dismiss();
        });
        skip.setOnClickListener(v -> {
            Updates.skip(a, update.version);
            dialog.dismiss();
        });
        panel.addView(buttons);

        FrameLayout root = new FrameLayout(a);
        Ui.unclip(root);
        root.addView(panel, new FrameLayout.LayoutParams(Ui.dp(a, 540), -2, Gravity.CENTER));
        dialog.setContentView(root);
        // Back means "not now", the same as the middle button.
        dialog.setOnCancelListener(d -> Updates.snooze(a));
        dialog.setOnDismissListener(d -> showing = false);
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        w.setDimAmount(0.74f);
        showing = true;
        dialog.show();
        // "Later" holds focus, so a stray OK press never starts an install.
        later.post(later::requestFocus);
    }

    private static TextView button(Activity a, LinearLayout row, String label) {
        TextView t = Ui.pill(a, label, Ui.GLASS);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(Ui.dp(a, 10));
        row.addView(t, lp);
        return t;
    }

    private static void install(Activity a, Updates.Ready update) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, "Allow Hyper TV OS to install apps, then press Update again",
                    Toast.LENGTH_LONG).show();
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Exception e) {
                a.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            }
            return;
        }
        Toast.makeText(a, "Preparing the update…", Toast.LENGTH_SHORT).show();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                Updates.install(app, update);
            } catch (Exception e) {
                android.util.Log.w("HyperUpdate", "Could not start install", e);
                a.runOnUiThread(() -> Toast.makeText(app, "Couldn't start the update",
                        Toast.LENGTH_LONG).show());
            }
        }, "update-install").start();
    }

    /** Release notes are Markdown; keep the words and drop the punctuation. */
    private static String plain(String markdown) {
        return markdown.replace("\r", "")
                .replaceAll("(?m)^#+\\s*", "")
                .replaceAll("(?m)^\\s*[-*]\\s+", "•  ")
                .replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1")
                .replaceAll("[*`]", "")
                .replaceAll("\n{2,}", "\n")
                .trim();
    }
}
