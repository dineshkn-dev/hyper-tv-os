package dev.hyper.launcher.cameras;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.Prefs;
import dev.hyper.launcher.ui.Ui;

/**
 * Live view of the home recorder: four cameras at a time, OK for one full screen,
 * left and right to move on. Streams run only while this screen is open.
 */
public final class CamerasActivity extends Activity {

    private static final int PER_PAGE = 4;

    private FrameLayout root;
    private Recorder recorder;
    private boolean hdGrid;
    private int channels, page, single, focus = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BLACK);
        setContentView(root);
    }

    @Override protected void onStart() {
        super.onStart();
        if (!CameraStore.configured(this)) {
            // Coming back after "Remove cameras" just leaves.
            if (recorder == null) startActivity(new Intent(this, CameraSetupActivity.class));
            finish();
        } else {
            open();
        }
    }

    @Override protected void onStop() {
        super.onStop();
        // Ends every stream.
        root.removeAllViews();
    }

    private void open() {
        try {
            recorder = new Recorder(CameraStore.address(this), CameraStore.user(this),
                    CameraStore.password(this), CameraStore.style(this));
        } catch (Exception unreadable) {
            startActivity(new Intent(this, CameraSetupActivity.class));
            finish();
            return;
        }
        channels = CameraStore.channels(this);
        hdGrid = Prefs.of(this).getBoolean(CameraStore.HD_GRID, false);
        if (single > channels) single = 0;
        focus = Math.min(focus, channels);
        show();
    }

    private void show() {
        root.removeAllViews();
        if (single > 0) {
            CameraTile tile = new CameraTile(this, recorder, single, false);
            tile.setFocusable(true);
            root.addView(tile);
            tile.requestFocus();
            tile.setForeground(null);
            return;
        }
        page = (focus - 1) / PER_PAGE;
        int pages = (channels + PER_PAGE - 1) / PER_PAGE;
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int edge = Ui.dp(this, 20);
        column.setPadding(edge, edge / 2, edge, edge / 2);
        TextView title = Ui.text(this, pages > 1 ? "Cameras  ·  " + (page + 1) + " of " + pages
                : "Cameras", 16, Ui.WHITE);
        title.setTypeface(Ui.medium());
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView hint = Ui.text(this, "OK: full screen   Menu or hold OK: setup", 10, Ui.FAINT);
        head.addView(hint);
        column.addView(head, new LinearLayout.LayoutParams(-1, Ui.dp(this, 28)));
        int first = page * PER_PAGE + 1;
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 2; i++) {
                int channel = first + r * 2 + i;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                if (channel > channels) {
                    row.addView(new android.view.View(this), lp);
                    continue;
                }
                CameraTile tile = new CameraTile(this, recorder, channel, !hdGrid);
                tile.setId(100 + channel);
                tile.setFocusable(true);
                tile.setClickable(true);
                tile.setOnClickListener(v -> {
                    single = focus = channel;
                    show();
                });
                tile.setOnLongClickListener(v -> {
                    setup();
                    return true;
                });
                tile.setOnFocusChangeListener((v, has) -> {
                    if (has) focus = channel;
                });
                row.addView(tile, lp);
            }
            column.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        root.addView(column);
        int wanted = focus;
        column.post(() -> {
            android.view.View v = column.findViewById(100 + wanted);
            if (v != null) v.requestFocus();
        });
    }

    private void setup() {
        startActivity(new Intent(this, CameraSetupActivity.class)
                .putExtra(CameraSetupActivity.FROM_VIEWER, true));
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (recorder == null) return super.onKeyDown(code, event);
        if (code == KeyEvent.KEYCODE_MENU) {
            setup();
            return true;
        }
        boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT, right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (left || right) {
            if (single > 0) {
                single = focus = (single - 1 + (right ? 1 : channels - 1)) % channels + 1;
                show();
                return true;
            }
            // At the grid's edge, move to the neighbouring page.
            int column = (focus - 1) % 2;
            int next = right && column == 1 ? focus + PER_PAGE - 1
                    : left && column == 0 ? focus - PER_PAGE + 1 : 0;
            if (next >= 1 && next <= channels) {
                focus = next;
                show();
                return true;
            }
            if (right && column == 1 && (page + 1) * PER_PAGE < channels) {
                focus = (page + 1) * PER_PAGE + 1;
                show();
                return true;
            }
        }
        return super.onKeyDown(code, event);
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (single > 0) {
            single = 0;
            show();
        } else {
            super.onBackPressed();
        }
    }
}
