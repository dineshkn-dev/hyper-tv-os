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
        /**
         * A null message means pictures are showing, from the sub stream if
         * {@code sub}. Called off the main thread.
         */
        void status(String message, boolean sub);
    }

    private final Recorder recorder;
    private final int channel;
    /** Whether the low-resolution sub stream is playing, by choice or fallback. */
    private boolean sub;
    private final Surface surface;
    private final Listener listener;
    private volatile boolean stopped;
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
        int misses = 0;
        while (!stopped) {
            report("Connecting…");
            boolean playing = false;
            showing = false;
            try (RtspSession s = new RtspSession(recorder)) {
                session = s;
                if (stopped) break;
                s.play(recorder.path(channel, sub));
                playing = true;
                reset();
                long began = System.nanoTime();
                behind = 0;
                for (byte[] set : s.parameters) keep(set, s.hevc);
                while (!stopped) {
                    receive(s.packet(), s.hevc);
                    // Left on for hours, a picture must not quietly freeze.
                    if (showing && System.nanoTime() - lastPicture > 20_000_000_000L)
                        throw new IOException("Picture stopped");
                    if (showing) {
                        delay = 2_000;
                        misses = 0;
                    }
                    // A main stream the TV can't keep up with, or never shows.
                    if (!sub && (behind >= 4
                            || !showing && System.nanoTime() - began > 12_000_000_000L)) {
                        sub = true;
                        break;
                    }
                }
            } catch (RtspSession.Refused | RtspSession.Unplayable e) {
                // A main stream the TV can't play falls back to the sub stream.
                if (!sub && e instanceof RtspSession.Unplayable) {
                    sub = true;
                    continue;
                }
                if (!stopped) report(e.getMessage());
                return;
            } catch (IllegalArgumentException | IllegalStateException e) {
                if (stopped) break;
                if (!sub) {
                    sub = true;
                    continue;
                }
                report("The TV can't decode this stream right now");
            } catch (IOException e) {
                // A main stream that keeps dropping before any picture.
                if (!sub && playing && !showing && ++misses >= 2) sub = true;
                if (!stopped) report("No connection. Retrying…");
            } finally {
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

    private void report(String message) {
        listener.status(message, sub);
    }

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
            MediaFormat format = MediaFormat.createVideoFormat(mime,
                    sub ? 704 : 1920, sub ? 576 : 1080);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, sub ? 512 * 1024 : 2 << 20);
            format.setInteger("low-latency", 1);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(format, surface, null, 0);
            decoder.start();
        }
        // A decoder that is still starting up can be briefly full. Dropping a
        // frame then would leave the picture waiting for the next key frame.
        int in = decoder.dequeueInputBuffer(10_000);
        for (int tries = 0; in < 0 && tries < 60 && !stopped; tries++) {
            drain();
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
        drain();
    }

    private void drain() {
        for (int out; (out = decoder.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
            if (out < 0) continue;
            decoder.releaseOutputBuffer(out, true);
            lastPicture = System.nanoTime();
            if (!showing) {
                showing = true;
                report(null);
            }
        }
    }
}
