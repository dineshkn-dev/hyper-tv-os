package dev.hyper.launcher;

import android.app.Activity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.Dropdown;
import dev.hyper.launcher.ui.Ui;

/** Password entry for a network that hasn't been joined before. */
final class WifiPassword {

    private WifiPassword() {}

    static void show(Activity a, View anchor, WifiSwitcher.Network network) {
        Dropdown panel = new Dropdown(a, anchor, 440);
        TextView title = Ui.text(a, "Join “" + network.ssid + "”", 16, Ui.WHITE);
        title.setTypeface(Ui.medium());
        title.setSingleLine(true);
        panel.add(title, 0);

        StringBuilder password = new StringBuilder();
        boolean[] visible = {false};
        LinearLayout line = new LinearLayout(a);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView field = Ui.text(a, "", 15, Ui.WHITE);
        field.setSingleLine(true);
        field.setEllipsize(android.text.TextUtils.TruncateAt.START);
        field.setGravity(android.view.Gravity.CENTER_VERTICAL);
        field.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
        field.setBackground(Ui.rounded(a, 0x1FFFFFFF, 12));
        line.addView(field, new LinearLayout.LayoutParams(0, Ui.dp(a, 38), 1f));
        TextView reveal = Ui.pill(a, "Show", Ui.GLASS);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, Ui.dp(a, 36));
        rp.setMarginStart(Ui.dp(a, 10));
        line.addView(reveal, rp);
        Ui.unclip(line);
        panel.add(line, 12);

        Runnable draw = () -> {
            boolean empty = password.length() == 0;
            field.setText(empty ? "Password" : visible[0] ? password.toString()
                    : "•".repeat(password.length()));
            field.setTextColor(empty ? Ui.FAINT : Ui.WHITE);
        };
        draw.run();
        reveal.setOnClickListener(v -> {
            visible[0] = !visible[0];
            reveal.setText(visible[0] ? "Hide" : "Show");
            draw.run();
        });

        SearchKeyboard keyboard = new SearchKeyboard(a, new SearchKeyboard.Listener() {
            @Override public void type(char ch) {
                if (password.length() < 63) password.append(ch);
                draw.run();
            }
            @Override public void erase() {
                if (password.length() > 0) password.setLength(password.length() - 1);
                draw.run();
            }
            @Override public void done() {
                if (password.length() < 8) {
                    HyperToast.show(a, R.drawable.ic_lock,
                            "Wi-Fi passwords have at least 8 characters");
                    return;
                }
                panel.close();
                HyperToast.show(a, R.drawable.ic_wifi, "Connecting to " + network.ssid + "…");
                new WifiSwitcher(a).join(network, password.toString(), error ->
                        HyperToast.show(a.getApplicationContext(),
                                error == null ? R.drawable.ic_wifi : R.drawable.ic_wifi_off,
                                error == null ? "Connected to " + network.ssid : error));
            }
        }, true);
        panel.add(keyboard, 12);
        panel.focus(keyboard.first()).show();
    }
}
