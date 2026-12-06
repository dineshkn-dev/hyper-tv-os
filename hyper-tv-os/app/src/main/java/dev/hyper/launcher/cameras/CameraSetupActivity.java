package dev.hyper.launcher.cameras;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.R;
import dev.hyper.launcher.ui.Ui;

/**
 * The recorder's address and sign-in, typed on the TV. Guidance on the left, the
 * form on the right. Nothing is saved until the recorder has accepted it.
 */
public final class CameraSetupActivity extends Activity {

    static final String FROM_VIEWER = "fromViewer";
    private static final int[] COUNTS = {1, 4, 6, 8, 16};
    private static final int CARD = 0x0FFFFFFF, QUIET = 0xFF9C9CA3;
    private static final int GOOD = 0xFF32D74B, BAD = 0xFFFF6961;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<TextView> chips = new ArrayList<>();
    private EditText address, user, password;
    private TextView status, save;
    private int channels;
    private boolean busy;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Keeps the form out of screenshots, recordings and the recent apps view.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setBackgroundDrawable(new GradientDrawable(
                GradientDrawable.Orientation.TR_BL,
                new int[]{0xFF1A2233, 0xFF0A0B10, 0xFF000000}));
        channels = CameraStore.channels(this);
        boolean saved = CameraStore.configured(this);

        LinearLayout screen = new LinearLayout(this);
        Ui.unclip(screen);
        screen.addView(guide(saved), new LinearLayout.LayoutParams(dp(360), -1));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout form = column();
        form.setPadding(dp(16), dp(26), dp(56), dp(30));
        scroll.addView(form);
        screen.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(screen);

        caption(form, "RECORDER", 0);
        LinearLayout where = new LinearLayout(this);
        where.setGravity(Gravity.CENTER_VERTICAL);
        Ui.unclip(where);
        LinearLayout box = column();
        address = field(box, "Address", "192.168.1.20",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setText(CameraStore.address(this));
        where.addView(box, new LinearLayout.LayoutParams(0, -2, 1));
        TextView find = Ui.pill(this, "Find", Ui.GLASS);
        find.setContentDescription("Find on this network");
        find.setOnClickListener(v -> find());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(10));
        where.addView(find, lp);
        form.addView(where, wide(0));
        user = field(form, "Username", "viewer",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        user.setText(CameraStore.user(this));
        password = field(form, "Password", saved ? "Saved. Leave empty to keep it" : "Required",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);

        caption(form, "NUMBER OF CAMERAS", 14);
        LinearLayout row = new LinearLayout(this);
        Ui.unclip(row);
        for (int n : COUNTS) {
            TextView chip = Ui.text(this, String.valueOf(n), 14, Ui.WHITE);
            chip.setTypeface(Ui.medium());
            chip.setGravity(Gravity.CENTER);
            chip.setFocusable(true);
            chip.setClickable(true);
            chip.setDefaultFocusHighlightEnabled(false);
            chip.setContentDescription(n + " cameras");
            chip.setTag(n);
            chip.setOnFocusChangeListener((v, has) -> {
                paint(chip);
                Ui.zoom(chip, has, 1.08f);
            });
            chip.setOnClickListener(v -> {
                channels = n;
                for (TextView c : chips) paint(c);
            });
            chips.add(chip);
            paint(chip);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, dp(40), 1);
            if (chips.size() > 1) cp.setMarginStart(dp(8));
            row.addView(chip, cp);
        }
        form.addView(row, wide(6));

        status = Ui.text(this, "", 12, Ui.DIM);
        status.setMinHeight(dp(18));
        form.addView(status, wide(14));

        LinearLayout buttons = new LinearLayout(this);
        Ui.unclip(buttons);
        save = Ui.pill(this, saved ? "Save changes" : "Connect", 0x59FFFFFF);
        save.setOnClickListener(v -> save());
        buttons.addView(save);
        if (saved) {
            TextView remove = Ui.pill(this, "Remove recorder", Ui.GLASS);
            remove.setOnClickListener(v -> confirmRemove());
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.setMarginStart(dp(10));
            buttons.addView(remove, rp);
        }
        form.addView(buttons, wide(8));
        address.requestFocus();
    }

    /** What the screen is for, and what to set on the recorder. */
    private LinearLayout guide(boolean saved) {
        LinearLayout side = column();
        side.setPadding(dp(48), dp(36), dp(24), dp(24));
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_camera);
        icon.setPadding(dp(13), dp(13), dp(13), dp(13));
        icon.setBackground(Ui.rounded(this, 0x26FFFFFF, 16));
        side.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView title = Ui.text(this, "Cameras", 28, Ui.WHITE);
        title.setTypeface(Ui.medium());
        side.addView(title, wide(18));
        TextView state = Ui.text(this, saved ? "●  Recorder saved" : "●  Not connected yet",
                12, saved ? GOOD : QUIET);
        side.addView(state, wide(10));
        TextView heading = Ui.text(this, "ON YOUR RECORDER", 10, Ui.FAINT);
        heading.setTypeface(Ui.medium());
        heading.setLetterSpacing(0.14f);
        side.addView(heading, wide(28));
        String[] steps = {"Turn on RTSP (port 554)", "Create a view-only user",
                "Set video to H.264, Smart Codec off"};
        for (int i = 0; i < steps.length; i++) {
            LinearLayout line = new LinearLayout(this);
            TextView number = Ui.text(this, String.valueOf(i + 1), 11, Ui.WHITE);
            number.setGravity(Gravity.CENTER);
            number.setBackground(Ui.rounded(this, Ui.GLASS, 11));
            line.addView(number, new LinearLayout.LayoutParams(dp(22), dp(22)));
            TextView what = Ui.text(this, steps[i], 12, Ui.DIM);
            what.setPadding(dp(10), dp(4), 0, 0);
            line.addView(what, new LinearLayout.LayoutParams(0, -2, 1));
            side.addView(line, wide(12));
        }
        TextView privacy = Ui.text(this, "Your details stay on this TV, and only your own "
                + "network is contacted.", 11, QUIET);
        privacy.setLineSpacing(dp(2), 1f);
        side.addView(privacy, wide(24));
        return side;
    }

    private void caption(LinearLayout form, String words, int top) {
        TextView t = Ui.text(this, words, 10, Ui.FAINT);
        t.setTypeface(Ui.medium());
        t.setLetterSpacing(0.14f);
        t.setPadding(dp(4), 0, 0, dp(2));
        form.addView(t, wide(top));
    }

    /** A labelled card that lights up with focus; OK brings up the keyboard. */
    private EditText field(LinearLayout parent, String label, String hint, int type) {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable fill = Ui.rounded(this, CARD, 14);
        card.setBackground(fill);
        TextView name = Ui.text(this, label, 10, QUIET);
        card.addView(name);
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setTextSize(15);
        e.setTextColor(Ui.WHITE);
        e.setHintTextColor(0xFF6C6C72);
        e.setBackground(null);
        e.setPadding(0, dp(5), 0, 0);
        e.setContentDescription(label);
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        // Moving past a field shouldn't throw the keyboard over the form.
        e.setShowSoftInputOnFocus(false);
        e.setOnClickListener(v -> getSystemService(InputMethodManager.class).showSoftInput(e, 0));
        e.setOnFocusChangeListener((v, has) -> {
            fill.setColor(has ? 0x33FFFFFF : CARD);
            fill.setStroke(dp(1), has ? 0xB3FFFFFF : 0);
            name.setTextColor(has ? Ui.WHITE : QUIET);
        });
        card.addView(e, new LinearLayout.LayoutParams(-1, -2));
        parent.addView(card, wide(8));
        return e;
    }

    private void paint(TextView chip) {
        boolean chosen = (Integer) chip.getTag() == channels, focused = chip.isFocused();
        GradientDrawable g = Ui.rounded(this, focused ? Ui.WHITE : chosen ? 0x4DFFFFFF : CARD, 12);
        if (chosen) g.setStroke(dp(2), Ui.WHITE);
        chip.setBackground(g);
        chip.setTextColor(focused ? Ui.BLACK : Ui.WHITE);
        chip.setSelected(chosen);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        Ui.unclip(l);
        return l;
    }

    private LinearLayout.LayoutParams wide(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(top);
        return lp;
    }

    private void say(String message, int color) {
        status.setText(message);
        status.setTextColor(color);
    }

    private void confirmRemove() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Remove recorder?")
                .setMessage("The address and sign-in are erased from this TV.")
                .setPositiveButton("Remove", (d, w) -> {
                    CameraStore.remove(this);
                    finish();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void find() {
        if (busy) return;
        busy = true;
        say("Looking for recorders…", Ui.DIM);
        new Thread(() -> {
            List<String> found = null;
            try {
                found = Recorder.find();
            } catch (Exception ignored) {
            }
            List<String> hosts = found;
            main.post(() -> {
                busy = false;
                if (isDestroyed() || isFinishing()) return;
                if (hosts == null || hosts.isEmpty()) {
                    say("None found. Check that the recorder is on and RTSP is enabled.", BAD);
                    return;
                }
                say("", Ui.DIM);
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Devices offering video")
                        .setItems(hosts.toArray(new String[0]), (d, i) -> {
                            address.setText(hosts.get(i));
                            user.requestFocus();
                        })
                        .show();
            });
        }, "camera-find").start();
    }

    private void save() {
        if (busy) return;
        String where = address.getText().toString().trim();
        String who = user.getText().toString().trim();
        String typed = password.getText().toString();
        if (where.isEmpty() || who.isEmpty() || who.contains("\"")) {
            say("Enter the address and username.", BAD);
            return;
        }
        // A saved password is only ever sent to the recorder it was typed for.
        boolean same = CameraStore.configured(this) && where.equals(CameraStore.address(this))
                && who.equals(CameraStore.user(this));
        String secret = typed;
        if (typed.isEmpty() && same) {
            try {
                secret = CameraStore.password(this);
            } catch (Exception ignored) {
            }
        }
        if (secret.isEmpty()) {
            say("Enter the password.", BAD);
            return;
        }
        String word = secret;
        busy = true;
        say("Checking with the recorder…", Ui.DIM);
        new Thread(() -> {
            String problem = null;
            int style = 0;
            for (; style < Recorder.STYLES; style++) {
                Recorder r = new Recorder(where, who, word, style);
                try (RtspSession s = new RtspSession(r)) {
                    s.describe(r.path(1, true));
                    problem = null;
                    break;
                } catch (RtspSession.Refused e) {
                    // One attempt only: repeated failures can lock the account.
                    problem = e.getMessage();
                    break;
                } catch (java.net.UnknownHostException e) {
                    problem = "That address wasn't found";
                    break;
                } catch (java.net.SocketException | java.net.SocketTimeoutException e) {
                    problem = "Couldn't reach the recorder";
                    break;
                } catch (IOException e) {
                    problem = e.getMessage();
                }
            }
            String failed = problem;
            int found = style;
            main.post(() -> {
                busy = false;
                if (isDestroyed() || isFinishing()) return;
                if (failed != null) {
                    say(failed, BAD);
                    return;
                }
                try {
                    CameraStore.save(this, where, who, word, channels, found);
                } catch (Exception e) {
                    say("This TV couldn't store the password securely.", BAD);
                    return;
                }
                finish();
                if (!getIntent().getBooleanExtra(FROM_VIEWER, false))
                    startActivity(new Intent(this, CamerasActivity.class));
            });
        }, "camera-check").start();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
