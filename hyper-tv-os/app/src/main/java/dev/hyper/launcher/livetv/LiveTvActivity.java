package dev.hyper.launcher.livetv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.PlayerView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.hyper.launcher.BitmapLoader;
import dev.hyper.launcher.ui.Ui;

/**
 * Live TV, full screen. Up and down or the channel keys change channel, OK tries a
 * failed channel again or resumes a paused one. The player exists only while this screen is visible.
 */
@OptIn(markerClass = UnstableApi.class)
public final class LiveTvActivity extends Activity {

    private static final long BANNER_MS = 4000;
    /** The list was tested with this one, and some hosts refuse unknown players. */
    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) ExoPlayerLib/1.8";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable hideBanner = () -> fadeBanner(0);

    private FrameLayout root;
    private PlayerView picture;
    private TextView message, number, name, groupLabel;
    private LinearLayout banner;
    private ImageView logo;

    private ChannelStore store;
    private String group;
    private ExoPlayer player;
    private Events events;

    private final Tuner tuner = new Tuner(new Tuner.Output() {
        @Override public void load(Channel channel, Channel.Source source, int attempt) {
            open(channel, source, attempt);
        }

        @Override public void unavailable(Channel channel) {
            clearPlayer();
            showMessage("This channel is not available\nPress OK to try again", 0);
            root.setKeepScreenOn(false);
        }
    }, new Tuner.Timer() {
        private Runnable waiting;

        @Override public void start(long ms, Runnable task) {
            cancel();
            waiting = task;
            main.postDelayed(task, ms);
        }

        @Override public void cancel() {
            if (waiting != null) main.removeCallbacks(waiting);
            waiting = null;
        }
    });

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BLACK);
        picture = new PlayerView(this);
        picture.setUseController(false);
        picture.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        // The remote belongs to this screen, not to the video.
        picture.setFocusable(false);
        root.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        message = Ui.text(this, "", 18, Ui.DIM);
        message.setGravity(Gravity.CENTER);
        message.setLineSpacing(Ui.dp(this, 8), 1);
        message.setVisibility(View.GONE);
        root.addView(message, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        buildBanner();
        setContentView(root);

        store = ChannelLoader.load(this);
    }

    private void buildBanner() {
        banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setPadding(Ui.dp(this, 24), Ui.dp(this, 16), Ui.dp(this, 28), Ui.dp(this, 16));
        banner.setBackground(Ui.rounded(this, 0xD91C1C1E, 20));
        banner.setAlpha(0);
        number = Ui.text(this, "", 28, Ui.WHITE);
        number.setTypeface(Ui.medium());
        banner.addView(number);
        logo = new ImageView(this);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 44));
        lp.setMarginStart(Ui.dp(this, 20));
        banner.addView(logo, lp);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        name = Ui.text(this, "", 20, Ui.WHITE);
        name.setTypeface(Ui.medium());
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setMaxWidth(Ui.dp(this, 480));
        words.addView(name);
        groupLabel = Ui.text(this, "", 12, Ui.DIM);
        groupLabel.setPadding(0, Ui.dp(this, 6), 0, 0);
        words.addView(groupLabel);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, -2);
        wp.setMarginStart(Ui.dp(this, 20));
        banner.addView(words, wp);
        FrameLayout.LayoutParams bp =
                new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        bp.setMargins(Ui.dp(this, 48), 0, Ui.dp(this, 48), Ui.dp(this, 36));
        root.addView(banner, bp);
    }

    @Override protected void onStart() {
        super.onStart();
        Channel channel = tuner.channel() != null ? tuner.channel() : store.last();
        if (channel == null) {
            showMessage("There are no channels", 0);
            return;
        }
        player = new ExoPlayer.Builder(this).build();
        // Takes audio focus, so music in another app stops.
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        picture.setPlayer(player);
        play(group != null ? group : channel.group, channel);
    }

    @Override protected void onStop() {
        super.onStop();
        tuner.stop();
        main.removeCallbacks(hideBanner);
        root.setKeepScreenOn(false);
        if (player == null) return;
        picture.setPlayer(null);
        player.release();
        player = null;
        events = null;
    }

    // What the channel list needs.

    ChannelStore store() {
        return store;
    }

    /** The selected channel, which may still be loading. Null when there are none. */
    Channel channel() {
        return tuner.channel();
    }

    /** The group that up and down move through. Null when there are no channels. */
    String group() {
        return group;
    }

    /** Plays a channel now. Up and down then move through the given group. */
    void play(String inGroup, Channel channel) {
        group = inGroup;
        announce(channel);
        tuner.play(channel);
    }

    /** Moves through the group, and loads once the remote rests. */
    void zap(int delta) {
        List<Channel> list = store.inGroup(group);
        Channel current = tuner.channel();
        if (list.isEmpty() && current != null) {
            // The last favourite was removed while watching it.
            group = current.group;
            list = store.inGroup(group);
        }
        Channel next = store.step(list, current, delta);
        if (next == null) return;
        announce(next);
        tuner.zap(next);
    }

    /**
     * Tries a failed channel again, or resumes one that another app's sound paused.
     * False when there was nothing to do.
     */
    boolean retry() {
        if (tuner.gaveUp()) {
            play(group, tuner.channel());
            return true;
        }
        if (player == null || player.getPlayWhenReady()) return false;
        player.play();
        return true;
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (player == null) return super.onKeyDown(code, event);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                zap(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                zap(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (event.getRepeatCount() == 0) retry();
                return true;
            default:
                return super.onKeyDown(code, event);
        }
    }

    // Playback.

    private void open(Channel channel, Channel.Source source, int attempt) {
        showLogo(channel);
        // Below the loading spinner, which sits in the middle.
        if (source != channel.sources.get(0)) showMessage("Trying another source", 56);
        Map<String, String> headers = new HashMap<>();
        headers.put("User-Agent", USER_AGENT);
        headers.putAll(source.headers);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(headers);
        if (events != null) player.removeListener(events);
        events = new Events(attempt);
        player.addListener(events);
        // Every source is HLS, including the few whose address does not say so.
        player.setMediaSource(new HlsMediaSource.Factory(http)
                .createMediaSource(MediaItem.fromUri(source.url)));
        player.prepare();
        player.play();
        keepScreenOn();
    }

    /**
     * On while playing or trying to, which the tuner limits to 15 s per source, so a
     * short stall cannot start the screensaver. Off when paused by another app.
     */
    private void keepScreenOn() {
        root.setKeepScreenOn(player.getPlayWhenReady() && player.getPlaybackSuppressionReason()
                == Player.PLAYBACK_SUPPRESSION_REASON_NONE);
    }

    private void clearPlayer() {
        if (events != null) player.removeListener(events);
        events = null;
        player.stop();
        player.clearMediaItems();
    }

    /** Reports one load to the tuner, under its attempt number. */
    private final class Events implements Player.Listener {
        private final int attempt;
        private boolean frame;

        Events(int attempt) {
            this.attempt = attempt;
        }

        @Override public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_BUFFERING) tuner.buffering(attempt);
            else if (state == Player.STATE_READY) check();
            // A live stream has no end, so this one went off the air.
            else if (state == Player.STATE_ENDED) tuner.failed(attempt);
        }

        @Override public void onPlayWhenReadyChanged(boolean play, int reason) {
            keepScreenOn();
        }

        @Override public void onPlaybackSuppressionReasonChanged(int reason) {
            keepScreenOn();
        }

        @Override public void onRenderedFirstFrame() {
            frame = true;
            check();
        }

        @Override public void onTracksChanged(Tracks tracks) {
            // Without this, a format the TV cannot decode would play as sound only.
            if (tracks.containsType(C.TRACK_TYPE_VIDEO)
                    && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO, true))
                tuner.failed(attempt);
        }

        @Override public void onPlayerError(PlaybackException error) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                // Fell too far behind the broadcast: rejoin it. The stall clock still runs.
                tuner.buffering(attempt);
                player.seekToDefaultPosition();
                player.prepare();
                return;
            }
            Log.w("LiveTv", "Stream failed: " + error.getErrorCodeName());
            tuner.failed(attempt);
        }

        /** Counts as playing once a frame is shown, or at once for sound without video. */
        private void check() {
            if (player.getPlaybackState() != Player.STATE_READY) return;
            if (!frame && player.getCurrentTracks().containsType(C.TRACK_TYPE_VIDEO)) return;
            if (!tuner.playing(attempt)) return;
            message.setVisibility(View.GONE);
            store.setLast(tuner.channel());
        }
    }

    // Banner and message.

    private void announce(Channel channel) {
        message.setVisibility(View.GONE);
        number.setText(String.valueOf(channel.number));
        name.setText(channel.name);
        groupLabel.setText(group);
        logo.setTag(null);
        logo.setVisibility(View.GONE);
        fadeBanner(1);
        main.removeCallbacks(hideBanner);
        main.postDelayed(hideBanner, BANNER_MS);
    }

    /** Called on load, not on every key press, so holding a key fetches nothing. */
    private void showLogo(Channel channel) {
        // The tag tells a late picture that the banner has moved on.
        logo.setTag(channel);
        BitmapLoader.load(this, channel.logo, Ui.dp(this, 72), Ui.dp(this, 44), bitmap -> {
            if (logo.getTag() == channel) setLogo(bitmap);
        });
    }

    private void setLogo(Bitmap bitmap) {
        logo.setImageBitmap(bitmap);
        logo.setVisibility(bitmap == null ? View.GONE : View.VISIBLE);
    }

    private void fadeBanner(float alpha) {
        banner.animate().alpha(alpha).setDuration(Ui.MOTION_MS).setInterpolator(Ui.EASE).start();
    }

    private void showMessage(String text, int belowCentreDp) {
        message.setText(text);
        message.setTranslationY(Ui.dp(this, belowCentreDp));
        message.setVisibility(View.VISIBLE);
    }
}
