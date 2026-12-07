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

import dev.hyper.launcher.HyperToast;
import dev.hyper.launcher.Prefs;
import dev.hyper.launcher.R;
import dev.hyper.launcher.ui.Ui;

/**
 * Live view of the home recorder: four cameras at a time, OK for one full screen,
 * left and right to move on. Streams run only while this screen is open.
 */
public final class CamerasActivity extends Activity {

    /** Four fill two by two, six three by two, more four by two. */
    private int perPage() {
        return channels <= 4 ? 4 : channels <= 6 ? 6 : 8;
    }

    private int columns() {
        return perPage() / 2;
    }

    private FrameLayout root;
    private Recorder recorder;
    private boolean mainGrid;
    private int audioChannel;
    private final java.util.List<CameraTile> tiles = new java.util.ArrayList<>();
    private int channels, page, single, focus = 1;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Android 17 asks before an app may reach devices on the home network.
        if (android.os.Build.VERSION.SDK_INT >= 37
                && checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{
                    android.Manifest.permission.ACCESS_LOCAL_NETWORK}, 61);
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
        // The grid uses the light sub streams. Several full-size pictures at
        // once strain the TV and the recorder, so main streams in the grid are
        // an option, up to eight cameras. Full screen always uses the main stream.
        mainGrid = Prefs.of(this).getBoolean(CameraStore.MAIN_GRID, false) && channels <= 8;
        if (single > channels) single = 0;
        focus = Math.min(focus, channels);
        show();
    }

    private void show() {
        root.removeAllViews();
        tiles.clear();
        if (single > 0) {
            CameraTile tile = new CameraTile(this, recorder, single, false);
            tiles.add(tile);
            tile.setAudible(single == audioChannel);
            tile.setFocusable(true);
            tile.setClickable(true);
            tile.setOnLongClickListener(v -> {
                toggleSound(tile);
                return true;
            });
            root.addView(tile);
            tile.requestFocus();
            tile.setForeground(null);
            return;
        }
        int per = perPage(), across = columns();
        page = (focus - 1) / per;
        int pages = (channels + per - 1) / per;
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
        TextView hint = Ui.text(this, "OK: full screen   Hold OK: sound", 10, Ui.FAINT);
        head.addView(hint);
        sound = Ui.text(this, "", 11, Ui.WHITE);
        Ui.setIcon(sound, R.drawable.ic_volume, true);
        sound.setPadding(Ui.dp(this, 14), 0, 0, 0);
        head.addView(sound);
        TextView gear = Ui.pill(this, "Settings", Ui.GLASS);
        Ui.setIcon(gear, R.drawable.ic_settings, true);
        gear.setOnClickListener(v -> setup());
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.setMarginStart(Ui.dp(this, 14));
        head.addView(gear, gp);
        showSoundLabel();
        column.addView(head, new LinearLayout.LayoutParams(-1, Ui.dp(this, 40)));
        int first = page * per + 1;
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < across; i++) {
                int channel = first + r * across + i;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                lp.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                if (channel > channels) {
                    row.addView(new android.view.View(this), lp);
                    continue;
                }
                CameraTile tile = new CameraTile(this, recorder, channel, !mainGrid);
                tiles.add(tile);
                tile.setAudible(channel == audioChannel);
                tile.setId(100 + channel);
                tile.setFocusable(true);
                tile.setClickable(true);
                tile.setOnClickListener(v -> {
                    single = focus = channel;
                    show();
                });
                tile.setOnLongClickListener(v -> {
                    toggleSound(tile);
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

    private TextView sound;

    private void showSoundLabel() {
        if (sound == null) return;
        sound.setVisibility(audioChannel > 0 ? android.view.View.VISIBLE : android.view.View.GONE);
        sound.setText("Camera " + audioChannel);
    }

    /** Sound from one camera at a time; holding OK on it again turns it off. */
    private void toggleSound(CameraTile tile) {
        audioChannel = audioChannel == tile.channel() ? 0 : tile.channel();
        for (CameraTile t : tiles) t.setAudible(t.channel() == audioChannel);
        showSoundLabel();
        String message = audioChannel == 0 ? "Sound off"
                : tile.hasAudio() ? "Sound on, camera " + audioChannel
                : "No sound in this camera's stream. Turn audio on for it on the recorder";
        HyperToast.show(this, R.drawable.ic_volume, message);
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
            int per = perPage(), across = columns();
            int column = ((focus - 1) % per) % across;
            int next = right && column == across - 1 ? focus + per - across + 1
                    : left && column == 0 ? focus - per + across - 1 : 0;
            if (next >= 1 && next <= channels) {
                focus = next;
                show();
                return true;
            }
            if (right && column == across - 1 && (page + 1) * per < channels) {
                focus = (page + 1) * per + 1;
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
