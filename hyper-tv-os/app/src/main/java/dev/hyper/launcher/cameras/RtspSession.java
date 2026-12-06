package dev.hyper.launcher.cameras;

import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Just enough RTSP to watch one video track over a single TCP connection, with
 * digest sign-in. The password itself is never sent.
 */
final class RtspSession implements Closeable {

    /** The recorder refused the username or password. Never retried: it may lock the account. */
    static final class Refused extends IOException {
        Refused() {
            super("Username or password not accepted");
        }
    }

    /** Retrying won't help. */
    static final class Unplayable extends IOException {
        Unplayable(String why) {
            super(why);
        }
    }

    private static final class Response {
        int code;
        final Map<String, String> headers = new HashMap<>();
        final List<String> challenges = new ArrayList<>();
        String body = "";
    }

    private final Recorder recorder;
    private final Socket socket = new Socket();
    private DataInputStream in;
    private OutputStream out;
    private int sequence;
    private String realm, nonce, qop, opaque, session, url;
    private long keepAliveEvery = 25_000, keptAlive;
    // Kept for the log when the stream stops making sense.
    private int frames, lastChannel, lastLength, replies;
    private long playedAt;

    boolean hevc;
    /** The camera's sound, if its stream carries a kind the TV can play. */
    String audioCodec;
    int audioRate = 8000, audioChannels = 1, audioSizeBits = 13, audioIndexBits = 3;
    byte[] audioConfig;
    /** Receives each sound packet, on the reading thread. */
    java.util.function.Consumer<byte[]> audio;
    private int audioChannel = 2;
    /** Parameter sets from the description, as bare NAL units. */
    final List<byte[]> parameters = new ArrayList<>();

    RtspSession(Recorder recorder) {
        this.recorder = recorder;
    }

    /** Connects and asks for the stream's description. */
    String describe(String path) throws IOException {
        // A small receive buffer: a backlog is old video, and the recorder
        // should be the one to drop it.
        socket.setReceiveBufferSize(128 * 1024);
        socket.setTcpNoDelay(true);
        socket.connect(Recorder.local(recorder.address), 6_000);
        socket.setSoTimeout(10_000);
        in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 64 * 1024));
        out = socket.getOutputStream();
        url = "rtsp://" + Recorder.host(recorder.address) + ":"
                + Recorder.port(recorder.address) + path;
        Response r = request("DESCRIBE", url, "Accept: application/sdp\r\n");
        String base = r.headers.get("content-base");
        if (base != null) url = base;
        return r.body;
    }

    /** Starts the video; {@link #packet} then delivers it. */
    void play(String path) throws IOException {
        String sdp = describe(path);
        String control = null, soundControl = null, codec = null, kind = "";
        boolean supported = false, soundSeen = false;
        for (String line : sdp.split("\r?\n")) {
            if (line.startsWith("m=")) {
                kind = line.startsWith("m=video") ? "video"
                        : line.startsWith("m=audio") && !soundSeen ? "audio" : "";
                if (kind.equals("audio")) {
                    soundSeen = true;
                    String[] f = line.split(" ");
                    String type = f.length > 3 ? f[3] : "";
                    codec = type.equals("0") ? "PCMU" : type.equals("8") ? "PCMA" : null;
                }
                continue;
            }
            String upper = line.toUpperCase(Locale.ROOT);
            if (kind.equals("video")) {
                if (upper.startsWith("A=RTPMAP:")) {
                    hevc = upper.contains("H265") || upper.contains("HEVC");
                    supported = hevc || upper.contains("H264");
                } else if (line.startsWith("a=control:")) {
                    control = line.substring(10).trim();
                } else if (line.startsWith("a=fmtp:")) {
                    Matcher m = Pattern.compile("sprop-(?:parameter-sets|vps|sps|pps)=([^;\\s]+)")
                            .matcher(line);
                    while (m.find())
                        for (String set : m.group(1).split(","))
                            parameters.add(Base64.decode(set, Base64.DEFAULT));
                }
            } else if (kind.equals("audio")) {
                if (upper.startsWith("A=RTPMAP:")) {
                    Matcher m = Pattern.compile("(?i)a=rtpmap:\\d+\\s+([^/\\s]+)/(\\d+)(?:/(\\d+))?")
                            .matcher(line);
                    if (m.find()) {
                        String name = m.group(1).toUpperCase(Locale.ROOT);
                        codec = name.equals("PCMA") || name.equals("PCMU") ? name
                                : name.equals("MPEG4-GENERIC") ? "AAC" : null;
                        audioRate = Integer.parseInt(m.group(2));
                        audioChannels = m.group(3) == null ? 1 : Integer.parseInt(m.group(3));
                    }
                } else if (line.startsWith("a=control:")) {
                    soundControl = line.substring(10).trim();
                } else if (line.startsWith("a=fmtp:")) {
                    Matcher config = Pattern.compile("(?i)config=([0-9a-f]+)").matcher(line);
                    if (config.find()) audioConfig = hex(config.group(1));
                    Matcher size = Pattern.compile("(?i)sizelength=(\\d+)").matcher(line);
                    if (size.find()) audioSizeBits = Integer.parseInt(size.group(1));
                    Matcher index = Pattern.compile("(?i)indexlength=(\\d+)").matcher(line);
                    if (index.find()) audioIndexBits = Integer.parseInt(index.group(1));
                }
            }
        }
        if (!supported) throw new Unplayable("Set this camera's stream to H.264 on the recorder");
        Response setup = request("SETUP", trackUrl(control),
                "Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n");
        String s = setup.headers.get("session");
        if (s == null) throw new IOException("Recorder gave no session");
        session = s.split(";")[0].trim();
        Matcher timeout = Pattern.compile("timeout=(\\d+)").matcher(s);
        if (timeout.find())
            keepAliveEvery = Math.max(5, Integer.parseInt(timeout.group(1)) / 2) * 1000L;
        boolean playable = "PCMA".equals(codec) || "PCMU".equals(codec)
                || "AAC".equals(codec) && audioConfig != null && audioSizeBits > 0
                        && audioSizeBits <= 16 && audioIndexBits >= 0 && audioIndexBits <= 8;
        if (playable && audioRate >= 8000 && audioRate <= 48000 && audioChannels >= 1
                && audioChannels <= 2) {
            try {
                Response sound = request("SETUP", trackUrl(soundControl),
                        "Transport: RTP/AVP/TCP;unicast;interleaved=2-3\r\n");
                Matcher on = Pattern.compile("interleaved=(\\d+)")
                        .matcher(String.valueOf(sound.headers.get("transport")));
                if (on.find()) audioChannel = Integer.parseInt(on.group(1));
                audioCodec = codec;
            } catch (EOFException | Refused | java.net.SocketException
                     | java.io.InterruptedIOException e) {
                throw e;
            } catch (IOException e) {
                audioCodec = null;   // the picture goes on without sound
            }
        }
        request("PLAY", url, "Range: npt=0.000-\r\n");
        keptAlive = playedAt = System.currentTimeMillis();
    }

    private String trackUrl(String control) {
        return control == null || control.equals("*") ? url
                : control.startsWith("rtsp://") ? control
                : url.endsWith("/") ? url + control : url + "/" + control;
    }

    private static byte[] hex(String s) {
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++)
            out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return out;
    }

    /** Bytes already received but not yet read: how far behind the live picture is. */
    int backlog() throws IOException {
        return in.available();
    }

    /** The next video RTP packet; sound packets go to {@link #audio} meanwhile. */
    byte[] packet() throws IOException {
        while (true) {
            if (System.currentTimeMillis() - keptAlive > keepAliveEvery) {
                keptAlive = System.currentTimeMillis();
                send("GET_PARAMETER", url, "");
            }
            int first = in.read();
            if (first < 0) throw new EOFException("Recorder closed the connection");
            if (first == '$') {
                // Some recorders now and then leave the stream a few bytes out.
                // A real frame header is followed by RTP or RTCP, so anything
                // else is skipped until one is found, rather than giving up.
                in.mark(8);
                int channel = in.readUnsignedByte();
                int length = in.readUnsignedShort();
                int kind = in.read();
                in.reset();
                if (channel > Math.max(3, audioChannel + 1) || length < 8 || (kind & 0xC0) != 0x80) {
                    skipped(1);
                    continue;
                }
                in.readUnsignedByte();
                byte[] data = new byte[in.readUnsignedShort()];
                in.readFully(data);
                frames++;
                lost = 0;
                lastChannel = channel;
                lastLength = data.length;
                if (channel == 0) return data;
                if (channel == audioChannel && audioCodec != null && audio != null)
                    audio.accept(data);
            } else if (first == 'R' && answer()) {
                replies++;
                response((char) first);   // the answer to a keep-alive
            } else {
                skipped(1);
            }
        }
    }

    private int lost;

    /** Whether "RTSP/" follows the R just read; the stream is left as it was. */
    private boolean answer() throws IOException {
        in.mark(8);
        boolean yes = in.read() == 'T' && in.read() == 'S' && in.read() == 'P' && in.read() == '/';
        in.reset();
        return yes;
    }

    private void skipped(int bytes) throws IOException {
        if (lost == 0)
            android.util.Log.i("HyperCam", "stream out of step after " + frames
                    + " frames; looking for the next one");
        lost += bytes;
        if (lost > 256 * 1024) throw new IOException("That device isn't speaking RTSP");
    }

    private Response request(String method, String target, String headers) throws IOException {
        send(method, target, headers);
        Response r = reply();
        if (r.code == 401) {
            boolean answered = nonce != null;
            for (String challenge : r.challenges) {
                if (!challenge.regionMatches(true, 0, "Digest", 0, 6)) continue;
                boolean stale = challenge.toLowerCase(Locale.ROOT).contains("stale=true");
                if (answered && !stale) throw new Refused();
                realm = value(challenge, "realm");
                nonce = value(challenge, "nonce");
                qop = value(challenge, "qop");
                opaque = value(challenge, "opaque");
            }
            if (nonce == null)
                throw new Unplayable("Turn on digest sign-in for RTSP on the recorder");
            send(method, target, headers);
            r = reply();
            if (r.code == 401) throw new Refused();
        }
        if (r.code == 404) throw new Unplayable("The recorder has no such camera stream");
        if (r.code != 200) throw new IOException("Recorder answered " + r.code);
        return r;
    }

    private void send(String method, String target, String headers) throws IOException {
        StringBuilder q = new StringBuilder(method).append(' ').append(target)
                .append(" RTSP/1.0\r\nCSeq: ").append(++sequence)
                .append("\r\nUser-Agent: HyperTVOS\r\n");
        if (session != null) q.append("Session: ").append(session).append("\r\n");
        if (nonce != null) q.append("Authorization: ").append(digest(method, target)).append("\r\n");
        q.append(headers).append("\r\n");
        out.write(q.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private Response reply() throws IOException {
        while (true) {
            int first = in.read();
            if (first < 0) throw new EOFException("Recorder closed the connection");
            if (first != '$') return response((char) first);
            in.readUnsignedByte();
            in.readFully(new byte[in.readUnsignedShort()]);
        }
    }

    private Response response(char first) throws IOException {
        Response r = new Response();
        String status = first + line();
        String[] parts = status.split(" ");
        if (!status.startsWith("RTSP/") || parts.length < 2) {
            // What arrived instead, for the log: server data only, nothing of ours.
            StringBuilder seen = new StringBuilder();
            for (int i = 0; i < Math.min(40, status.length()); i++)
                seen.append(String.format(Locale.ROOT, "%02x ", (int) status.charAt(i) & 255));
            android.util.Log.i("HyperCam", "unexpected bytes: " + seen + "after " + frames
                    + " frames, last on channel " + lastChannel + " of " + lastLength
                    + " bytes, " + replies + " replies, " + (System.currentTimeMillis() - playedAt)
                    + " ms in, keep-alive every " + keepAliveEvery + " ms, audio " + audioCodec);
            throw new IOException("That device isn't speaking RTSP");
        }
        try {
            r.code = Integer.parseInt(parts[1]);
            int length = 0, count = 0;
            for (String h; !(h = line()).isEmpty(); ) {
                if (++count > 60) throw new IOException("Reply too long");
                int colon = h.indexOf(':');
                if (colon < 0) continue;
                String name = h.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String v = h.substring(colon + 1).trim();
                if (name.equals("www-authenticate")) r.challenges.add(v);
                else r.headers.put(name, v);
                if (name.equals("content-length")) length = Integer.parseInt(v);
            }
            if (length < 0 || length > 64 * 1024) throw new IOException("Reply too long");
            byte[] body = new byte[length];
            in.readFully(body);
            r.body = new String(body, StandardCharsets.UTF_8);
        } catch (NumberFormatException e) {
            throw new IOException("Unreadable reply");
        }
        return r;
    }

    private String line() throws IOException {
        StringBuilder s = new StringBuilder();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new EOFException("Recorder closed the connection");
            if (s.length() > 2048) throw new IOException("Reply too long");
            if (c != '\r') s.append((char) c);
        }
        return s.toString();
    }

    private static String value(String challenge, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=(?:\"([^\"]*)\"|([^,\\s]+))",
                Pattern.CASE_INSENSITIVE).matcher(challenge);
        return !m.find() ? null : m.group(1) != null ? m.group(1) : m.group(2);
    }

    private String digest(String method, String target) throws IOException {
        String a1 = md5(recorder.user + ":" + realm + ":" + recorder.password);
        String a2 = md5(method + ":" + target);
        StringBuilder h = new StringBuilder("Digest username=\"").append(recorder.user)
                .append("\", realm=\"").append(realm).append("\", nonce=\"").append(nonce)
                .append("\", uri=\"").append(target).append('"');
        if (qop != null && qop.contains("auth")) {
            String count = String.format(Locale.ROOT, "%08x", sequence);
            String mine = md5(count + System.nanoTime()).substring(0, 16);
            h.append(", qop=auth, nc=").append(count).append(", cnonce=\"").append(mine)
                    .append("\", response=\"")
                    .append(md5(a1 + ":" + nonce + ":" + count + ":" + mine + ":auth:" + a2));
        } else {
            h.append(", response=\"").append(md5(a1 + ":" + nonce + ":" + a2));
        }
        h.append('"');
        if (opaque != null) h.append(", opaque=\"").append(opaque).append('"');
        return h.toString();
    }

    private static String md5(String s) throws IOException {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("MD5")
                    .digest(s.getBytes(StandardCharsets.UTF_8)))
                hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    @Override public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }
}
