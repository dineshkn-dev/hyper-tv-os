package dev.hyper.launcher.cameras;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.Ui;

/** One camera's picture with its name and state. Plays only while on screen. */
final class CameraTile extends FrameLayout implements TextureView.SurfaceTextureListener {

    private final Recorder recorder;
    private final int channel;
    private final boolean small;
    private final TextView state, name;
    private VideoStream stream;
    private Surface surface;

    CameraTile(Context c, Recorder recorder, int channel, boolean small) {
        super(c);
        this.recorder = recorder;
        this.channel = channel;
        this.small = small;
        int rim = Ui.dp(c, 2);
        setPadding(rim, rim, rim, rim);
        // Drawn with the rest of the screen: some TVs have too few video planes
        // to show several surfaces at once.
        TextureView picture = new TextureView(c);
        picture.setSurfaceTextureListener(this);
        addView(picture, new LayoutParams(-1, -1));
        state = Ui.text(c, "", 12, Ui.DIM);
        state.setGravity(Gravity.CENTER);
        state.setBackground(Ui.rounded(c, Ui.SMOKE, 8));
        state.setPadding(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 6));
        state.setVisibility(GONE);
        addView(state, new LayoutParams(-2, -2, Gravity.CENTER));
        name = Ui.text(c, "Camera " + channel, 11, Ui.WHITE);
        name.setBackground(Ui.rounded(c, Ui.SMOKE, 8));
        name.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 8), Ui.dp(c, 4));
        LayoutParams lp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        lp.setMargins(Ui.dp(c, 8), 0, 0, Ui.dp(c, 8));
        addView(name, lp);
        setContentDescription("Camera " + channel);
        setDefaultFocusHighlightEnabled(false);
        frame(false);
    }

    int channel() {
        return channel;
    }

    @Override protected void onFocusChanged(boolean has, int direction,
                                            android.graphics.Rect previous) {
        super.onFocusChanged(has, direction, previous);
        frame(has);
    }

    private void frame(boolean focused) {
        GradientDrawable g = Ui.rounded(getContext(), 0, 4);
        g.setStroke(Ui.dp(getContext(), 2), focused ? Ui.WHITE : 0x22FFFFFF);
        setForeground(g);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
        surface = new Surface(texture);
        stream = new VideoStream(recorder, channel, small, surface,
                (message, sub) -> post(() -> {
                    // Says which stream is on screen, so a fallback is visible.
                    if (message == null)
                        name.setText("Camera " + channel + (sub ? "  ·  SD" : "  ·  HD"));
                    state.setText(message);
                    state.setVisibility(message == null ? GONE : VISIBLE);
                }));
        stream.start();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {}

    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        if (stream != null) stream.end();
        stream = null;
        if (surface != null) surface.release();
        surface = null;
        return true;
    }
}
