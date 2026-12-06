package dev.hyper.launcher.cameras;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Plays one camera's sound: G.711 is expanded directly, AAC goes through the
 * TV's decoder. Writes never wait, so a slow speaker drops sound, not video.
 */
final class AudioPlayer {

    private static final String AAC = "audio/mp4a-latm";

    private final boolean aac, alaw;
    private final int sizeBits, indexBits;
    private final AudioTrack track;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private MediaCodec decoder;
    private short[] pcm = new short[0];

    AudioPlayer(RtspSession s) throws IOException {
        aac = "AAC".equals(s.audioCodec);
        alaw = "PCMA".equals(s.audioCodec);
        sizeBits = s.audioSizeBits;
        indexBits = s.audioIndexBits;
        int channels = s.audioChannels == 2 ? AudioFormat.CHANNEL_OUT_STEREO
                : AudioFormat.CHANNEL_OUT_MONO;
        int least = AudioTrack.getMinBufferSize(s.audioRate, channels,
                AudioFormat.ENCODING_PCM_16BIT);
        if (least <= 0) throw new IOException("No audio output");
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(s.audioRate).setChannelMask(channels).build())
                .setBufferSizeInBytes(Math.max(least, s.audioRate))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
        if (aac) {
            try {
                MediaFormat format = MediaFormat.createAudioFormat(AAC, s.audioRate,
                        s.audioChannels);
                format.setByteBuffer("csd-0", ByteBuffer.wrap(s.audioConfig));
                decoder = MediaCodec.createDecoderByType(AAC);
                decoder.configure(format, null, null, 0);
                decoder.start();
            } catch (IOException | RuntimeException e) {
                track.release();
                if (decoder != null) decoder.release();
                throw new IOException("This TV can't play that sound");
            }
        }
        track.play();
    }

    /** One RTP packet of sound. */
    void feed(byte[] p) {
        if (p.length < 14 || (p[0] & 0xC0) != 0x80) return;
        int at = 12 + (p[0] & 15) * 4;
        if ((p[0] & 0x10) != 0) {
            if (p.length < at + 4) return;
            at += 4 + (((p[at + 2] & 255) << 8) | (p[at + 3] & 255)) * 4;
        }
        int end = p.length - ((p[0] & 0x20) != 0 ? p[p.length - 1] & 255 : 0);
        if (end - at < 1) return;
        try {
            if (aac) units(p, at, end);
            else expand(p, at, end);
        } catch (IllegalStateException | IllegalArgumentException ignored) {
            // A hiccup in the decoder or speaker: skip this packet.
        }
    }

    private void expand(byte[] p, int at, int end) {
        int n = end - at;
        if (pcm.length < n) pcm = new short[n];
        for (int i = 0; i < n; i++) pcm[i] = alaw ? a(p[at + i]) : mu(p[at + i]);
        track.write(pcm, 0, n, AudioTrack.WRITE_NON_BLOCKING);
    }

    private static short mu(byte b) {
        int u = ~b & 255;
        int sample = (((u & 15) << 3) + 0x84) << ((u >> 4) & 7);
        sample -= 0x84;
        return (short) ((u & 0x80) != 0 ? -sample : sample);
    }

    private static short a(byte b) {
        int v = (b & 255) ^ 0x55;
        int t = (v & 15) << 4, segment = (v & 0x70) >> 4;
        if (segment == 0) t += 8;
        else t = (t + 0x108) << (segment - 1);
        return (short) ((v & 0x80) != 0 ? t : -t);
    }

    /** AAC in RTP: a list of access-unit headers, then the units themselves. */
    private void units(byte[] p, int at, int end) {
        int per = sizeBits + indexBits;
        if (per <= 0 || end - at < 2) return;
        int headerBits = ((p[at] & 255) << 8) | (p[at + 1] & 255);
        int data = at + 2 + (headerBits + 7) / 8, bit = (at + 2) * 8;
        for (int i = 0; i < headerBits / per; i++) {
            int size = bits(p, bit, sizeBits);
            bit += per;
            if (size <= 0 || data + size > end) return;
            decode(p, data, size);
            data += size;
        }
    }

    private static int bits(byte[] p, int from, int count) {
        int v = 0;
        for (int i = 0; i < count; i++) {
            int at = from + i;
            v = (v << 1) | ((p[at >> 3] >> (7 - (at & 7))) & 1);
        }
        return v;
    }

    private void decode(byte[] p, int at, int size) {
        int in = decoder.dequeueInputBuffer(5_000);
        if (in >= 0) {
            ByteBuffer buffer = decoder.getInputBuffer(in);
            buffer.clear();
            if (size <= buffer.capacity()) {
                buffer.put(p, at, size);
                decoder.queueInputBuffer(in, 0, size, System.nanoTime() / 1000, 0);
            } else {
                decoder.queueInputBuffer(in, 0, 0, 0, 0);
            }
        }
        for (int out; (out = decoder.dequeueOutputBuffer(info, 0))
                != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
            if (out < 0) continue;
            ByteBuffer sound = decoder.getOutputBuffer(out);
            byte[] raw = new byte[info.size];
            sound.position(info.offset);
            sound.get(raw);
            decoder.releaseOutputBuffer(out, false);
            track.write(raw, 0, raw.length, AudioTrack.WRITE_NON_BLOCKING);
        }
    }

    void close() {
        try {
            track.stop();
        } catch (IllegalStateException ignored) {
        }
        track.release();
        if (decoder != null) {
            try {
                decoder.stop();
            } catch (IllegalStateException ignored) {
            }
            decoder.release();
        }
    }
}
