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

/** One camera's picture, with its state until video shows. Plays only while on screen. */
final class CameraTile extends FrameLayout implements TextureView.SurfaceTextureListener {

    private final Recorder recorder;
    private final int channel;
    private final boolean small;
    private final TextView state;
    private VideoStream stream;
    private boolean audible;
    private final Runnable showState;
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
        showState = () -> state.setVisibility(VISIBLE);
        addView(state, new LayoutParams(-2, -2, Gravity.CENTER));
        setContentDescription("Camera " + channel);
        setDefaultFocusHighlightEnabled(false);
        frame(false);
    }

    int channel() {
        return channel;
    }

    void setAudible(boolean on) {
        audible = on;
        if (stream != null) stream.setAudible(on);
    }

    boolean hasAudio() {
        return stream != null && stream.hasAudio;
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
                message -> post(() -> {
                    removeCallbacks(showState);
                    if (message == null) {
                        state.setVisibility(GONE);
                        return;
                    }
                    state.setText(message);
                    // A quick reconnect isn't worth a flash over the picture.
                    if (message.startsWith("Connecting")) postDelayed(showState, 3_000);
                    else state.setVisibility(VISIBLE);
                }));
        stream.setAudible(audible);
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
