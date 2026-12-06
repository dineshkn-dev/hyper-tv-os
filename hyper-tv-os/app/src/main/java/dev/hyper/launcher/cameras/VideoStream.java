package dev.hyper.launcher.cameras;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.view.Surface;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * Plays one camera onto a surface on its own thread: RTP packets are rebuilt
 * into frames and handed straight to the hardware decoder, with no buffering.
 * Lost connections are retried; refused sign-ins are not.
 */
final class VideoStream extends Thread {

    interface Listener {
        /** Null once pictures are showing. Called off the main thread. */
        void status(String message);
    }

    /** Unread bytes that mean this camera is lagging, in the order of a second of video. */
    private static final int BEHIND = 160 * 1024;

    /** Decoders are made one at a time: several starting together can exhaust the TV's video memory. */
    private static final Object DECODERS = new Object();
    /** Connections are opened one at a time too: a recorder under strain can answer with rubbish. */
    private static final Object CONNECTING = new Object();

    private final Recorder recorder;
    private final int channel;
    /** Whether the low-resolution sub stream is playing, by choice or fallback. */
    private boolean sub;
    private final Surface surface;
    private final Listener listener;
    private volatile boolean stopped;
    private volatile boolean audible;
    /** Whether this stream carries sound the TV can play. */
    volatile boolean hasAudio;
    private AudioPlayer player;
    private boolean soundFailed;
    private volatile RtspSession session;

    private MediaCodec decoder;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private final ByteArrayOutputStream frame = new ByteArrayOutputStream(64 * 1024);
    private final ByteArrayOutputStream fragment = new ByteArrayOutputStream(64 * 1024);
    private final byte[][] sets = new byte[3][];
    private boolean fragmenting, waiting, showing;
    private long timestamp = -1;
    private int expected = -1, behind;
    private long lastPicture;

    VideoStream(Recorder recorder, int channel, boolean small, Surface surface,
                Listener listener) {
        super("camera-" + channel);
        this.recorder = recorder;
        this.channel = channel;
        this.sub = small;
        this.surface = surface;
        this.listener = listener;
    }

    /** Sound on or off for this camera. Takes effect with the next sound packet. */
    void setAudible(boolean on) {
        if (on) soundFailed = false;
        audible = on;
    }

    private void sound(RtspSession s, byte[] packet) {
        if (!audible) {
            closePlayer();
            return;
        }
        if (player == null && !soundFailed) {
            try {
                player = new AudioPlayer(s);
            } catch (IOException | RuntimeException e) {
                soundFailed = true;
            }
        }
        if (player != null) player.feed(packet);
    }

    private void closePlayer() {
        AudioPlayer p = player;
        player = null;
        if (p != null) p.close();
    }

    /** Stops and waits briefly, so the surface is free when this returns. */
    void end() {
        stopped = true;
        RtspSession s = session;
        // Closing a socket is allowed here and unblocks the reader at once.
        if (s != null) s.close();
        interrupt();
        try {
            join(700);
        } catch (InterruptedException ignored) {
        }
    }

    @Override public void run() {
        long delay = 2_000;
        int misses = 0, failures = 0;
        while (!stopped) {
            listener.status("Connecting…");
            boolean playing = false;
            showing = false;
            try (RtspSession s = new RtspSession(recorder)) {
                session = s;
                if (stopped) break;
                s.audio = packet -> sound(s, packet);
                synchronized (CONNECTING) {
                    s.play(recorder.path(channel, sub));
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        break;
                    }
                }
                hasAudio = s.audioCodec != null;
                hevc = s.hevc;
                playing = true;
                reset();
                long began = System.nanoTime();
                behind = 0;
                for (byte[] set : s.parameters) keep(set, s.hevc);
                while (!stopped) {
                    // Behind the live picture: let go of the old video and
                    // pick up again at the next key frame.
                    if (s.backlog() > BEHIND) {
                        frame.reset();
                        fragmenting = false;
                        waiting = true;
                    }
                    receive(s.packet(), s.hevc);
                    // Left on for hours, a picture must not quietly freeze.
                    if (showing && System.nanoTime() - lastPicture > 20_000_000_000L)
                        throw new IOException("Picture stopped");
                    if (showing) {
                        delay = 2_000;
                        misses = failures = 0;
                    }
                    // A main stream the TV can't keep up with, or never shows.
                    if (!sub && (behind >= 4
                            || !showing && System.nanoTime() - began > 25_000_000_000L)) {
                        sub = true;
                        break;
                    }
                }
            } catch (RtspSession.Refused | RtspSession.Unplayable e) {
                // A main stream the TV can't play falls back to the sub stream.
                note(e);
                if (!sub && e instanceof RtspSession.Unplayable) {
                    sub = true;
                    continue;
                }
                if (!stopped) listener.status(e.getMessage());
                return;
            } catch (IllegalArgumentException | IllegalStateException e) {
                if (stopped) break;
                note(e);
                if (!sub) {
                    sub = true;
                    continue;
                }
                // One failed start is routine while the others are starting.
                listener.status(++failures < 3 ? "Connecting…"
                        : "The TV can't decode this stream right now");
            } catch (IOException e) {
                // A main stream that fails before showing anything: the recorder
                // or the TV can't carry it, so this camera settles for the sub stream.
                if (!sub && !showing && ++misses >= 2) {
                    note(e);
                    sub = true;
                    continue;
                }
                if (!stopped) {
                    note(e);
                    listener.status(++failures < 3 ? "Connecting…" : "No connection. Retrying…");
                }
            } finally {
                closePlayer();
                hasAudio = false;
                release();
            }
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                return;
            }
            delay = Math.min(30_000, delay * 2);
        }
    }

    /** Width and height from an H.264 sequence parameter set, or null if it can't be read. */
    private static int[] size(byte[] nal) {
        try {
            // Undo the escape bytes that keep start codes out of the data.
            byte[] r = new byte[nal.length];
            int n = 0;
            for (int i = 1; i < nal.length; i++) {
                if (i > 2 && nal[i] == 3 && nal[i - 1] == 0 && nal[i - 2] == 0) continue;
                r[n++] = nal[i];
            }
            int[] at = {24};   // profile, constraints and level are skipped
            int profile = r[0] & 255, chroma = 1;
            ue(r, at);
            if (profile == 100 || profile == 110 || profile == 122 || profile == 244
                    || profile == 44 || profile == 83 || profile == 86 || profile == 118
                    || profile == 128 || profile == 138 || profile == 139 || profile == 134
                    || profile == 135) {
                chroma = ue(r, at);
                if (chroma == 3) at[0]++;
                ue(r, at);
                ue(r, at);
                at[0]++;
                if (bit(r, at) == 1) return null;   // scaling lists: not handled
            }
            ue(r, at);
            int poc = ue(r, at);
            if (poc == 0) ue(r, at);
            else if (poc == 1) {
                at[0]++;
                ue(r, at);
                ue(r, at);
                for (int i = ue(r, at); i > 0; i--) ue(r, at);
            }
            ue(r, at);
            at[0]++;
            int width = (ue(r, at) + 1) * 16, height = (ue(r, at) + 1) * 16;
            int frameOnly = bit(r, at);
            if (frameOnly == 0) at[0]++;
            height *= 2 - frameOnly;
            at[0]++;
            if (bit(r, at) == 1) {
                int unitX = chroma == 3 ? 1 : 2, unitY = (chroma == 3 ? 1 : 2) * (2 - frameOnly);
                width -= (ue(r, at) + ue(r, at)) * unitX;
                height -= (ue(r, at) + ue(r, at)) * unitY;
            }
            return width >= 64 && height >= 64 && width <= 4096 && height <= 4096
                    ? new int[]{width, height} : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int bit(byte[] r, int[] at) {
        int i = at[0]++;
        return (r[i >> 3] >> (7 - (i & 7))) & 1;
    }

    private static int ue(byte[] r, int[] at) {
        int zeros = 0;
        while (bit(r, at) == 0) {
            if (++zeros > 31) throw new IllegalStateException();
        }
        int v = 0;
        for (int i = 0; i < zeros; i++) v = (v << 1) | bit(r, at);
        return (1 << zeros) - 1 + v;
    }

    /** Why a camera restarted, for finding trouble from the TV's log. */
    private void note(Exception e) {
        android.util.Log.i("HyperCam", "camera " + channel + (sub ? " sub" : " main")
                + (hevc ? " h265" : "") + ": " + e + " at "
                + (e.getStackTrace().length > 1 ? e.getStackTrace()[1] : "?")
                + " / " + (e.getStackTrace().length > 2 ? e.getStackTrace()[2] : "?"));
    }

    private boolean hevc;

    private void reset() {
        java.util.Arrays.fill(sets, null);
        frame.reset();
        fragmenting = false;
        waiting = true;
        showing = false;
        timestamp = -1;
        expected = -1;
    }

    private void release() {
        MediaCodec d = decoder;
        decoder = null;
        if (d == null) return;
        try {
            d.stop();
        } catch (IllegalStateException ignored) {
        }
        d.release();
    }

    private void receive(byte[] p, boolean hevc) throws IOException {
        if (p.length < 14 || (p[0] & 0xC0) != 0x80) return;
        int at = 12 + (p[0] & 15) * 4;
        if ((p[0] & 0x10) != 0) {
            if (p.length < at + 4) return;
            at += 4 + (((p[at + 2] & 255) << 8) | (p[at + 3] & 255)) * 4;
        }
        int end = p.length - ((p[0] & 0x20) != 0 ? p[p.length - 1] & 255 : 0);
        if (end - at < 3) return;
        int number = ((p[2] & 255) << 8) | (p[3] & 255);
        if (expected >= 0 && number != expected) {
            frame.reset();
            fragmenting = false;
            waiting = true;
        }
        expected = (number + 1) & 0xFFFF;
        long time = ((p[4] & 255L) << 24) | ((p[5] & 255) << 16) | ((p[6] & 255) << 8) | (p[7] & 255);
        if (time != timestamp) {
            submit(hevc);
            timestamp = time;
        }
        int type = hevc ? (p[at] >> 1) & 63 : p[at] & 31;
        if (type == (hevc ? 49 : 28)) {            // a piece of a large unit
            int head = hevc ? 2 : 1;
            int flags = p[at + head] & 255;
            if ((flags & 0x80) != 0) {
                fragment.reset();
                fragmenting = true;
                if (hevc) {
                    fragment.write((p[at] & 0x81) | ((flags & 63) << 1));
                    fragment.write(p[at + 1]);
                } else {
                    fragment.write((p[at] & 0xE0) | (flags & 31));
                }
            }
            if (!fragmenting) return;
            fragment.write(p, at + head + 1, end - at - head - 1);
            if (fragment.size() > 2 << 20) fragmenting = false;
            else if ((flags & 0x40) != 0) {
                fragmenting = false;
                unit(fragment.toByteArray(), hevc);
            }
        } else if (type == (hevc ? 48 : 24)) {     // several small units together
            for (int i = at + (hevc ? 2 : 1); i + 2 <= end; ) {
                int size = ((p[i] & 255) << 8) | (p[i + 1] & 255);
                i += 2;
                if (size == 0 || i + size > end) break;
                unit(java.util.Arrays.copyOfRange(p, i, i + size), hevc);
                i += size;
            }
        } else {
            unit(java.util.Arrays.copyOfRange(p, at, end), hevc);
        }
        if ((p[1] & 0x80) != 0) submit(hevc);
    }

    /** Remembers parameter sets, which the decoder needs before any picture. */
    private boolean keep(byte[] nal, boolean hevc) {
        if (nal.length < 2) return false;
        int type = hevc ? (nal[0] >> 1) & 63 : nal[0] & 31;
        int slot = hevc ? type - 32 : type == 7 ? 0 : type == 8 ? 1 : -1;
        if (slot < 0 || slot > 2) return false;
        sets[slot] = nal;
        return true;
    }

    private void unit(byte[] nal, boolean hevc) {
        if (keep(nal, hevc)) return;
        int type = hevc ? (nal[0] >> 1) & 63 : nal[0] & 31;
        boolean key = hevc ? type >= 16 && type <= 21 : type == 5;
        if (key) {
            // Repeat the parameter sets ahead of every key frame.
            if (frame.size() == 0) for (byte[] set : sets) if (set != null) start(set);
            waiting = false;
        }
        if (!waiting) start(nal);
    }

    private void start(byte[] nal) {
        frame.write(0);
        frame.write(0);
        frame.write(0);
        frame.write(1);
        frame.write(nal, 0, nal.length);
    }

    private void submit(boolean hevc) throws IOException {
        if (frame.size() == 0) return;
        byte[] data = frame.toByteArray();
        frame.reset();
        if (decoder == null) {
            if (sets[0] == null || sets[1] == null) {
                waiting = true;
                return;
            }
            String mime = hevc ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC;
            int[] size = hevc ? null : size(sets[0]);
            MediaFormat format = MediaFormat.createVideoFormat(mime,
                    size != null ? size[0] : sub ? 704 : 1920,
                    size != null ? size[1] : sub ? 576 : 1080);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, sub ? 512 * 1024 : 2 << 20);
            format.setInteger("low-latency", 1);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);   // real time
            synchronized (DECODERS) {
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(format, surface, null, 0);
                decoder.start();
                try {
                    Thread.sleep(150);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        // A decoder that is still starting up can be briefly full. Dropping a
        // frame then would leave the picture waiting for the next key frame.
        int in = decoder.dequeueInputBuffer(10_000);
        for (int tries = 0; in < 0 && tries < 60 && !stopped; tries++) {
            drain(0);
            in = decoder.dequeueInputBuffer(10_000);
        }
        if (in >= 0) {
            ByteBuffer buffer = decoder.getInputBuffer(in);
            if (data.length <= buffer.capacity()) {
                buffer.put(data);
                decoder.queueInputBuffer(in, 0, data.length, System.nanoTime() / 1000, 0);
            } else {
                decoder.queueInputBuffer(in, 0, 0, 0, 0);
                waiting = true;
            }
        } else {
            waiting = true;   // fallen behind: resume from the next key frame
            behind++;
        }
        drain(4_000);
    }

    /**
     * Shows the newest decoded picture and skips any older ones, so the screen
     * never trails the camera. Waits a moment for the picture just queued.
     */
    private void drain(long waitUs) {
        int newest = -1;
        for (int out; (out = decoder.dequeueOutputBuffer(info, newest < 0 ? waitUs : 0))
                != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
            if (out < 0) continue;
            if (newest >= 0) decoder.releaseOutputBuffer(newest, false);
            newest = out;
        }
        if (newest < 0) return;
        decoder.releaseOutputBuffer(newest, true);
        lastPicture = System.nanoTime();
        if (!showing) {
            showing = true;
            listener.status(null);
        }
    }
}
