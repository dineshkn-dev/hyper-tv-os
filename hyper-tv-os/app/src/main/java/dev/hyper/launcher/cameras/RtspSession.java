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

    boolean hevc;
    /** Parameter sets from the description, as bare NAL units. */
    final List<byte[]> parameters = new ArrayList<>();

    RtspSession(Recorder recorder) {
        this.recorder = recorder;
    }

    /** Connects and asks for the stream's description. */
    String describe(String path) throws IOException {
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
        String control = null;
        boolean video = false, supported = false;
        for (String line : sdp.split("\r?\n")) {
            if (line.startsWith("m=")) video = line.startsWith("m=video");
            if (!video) continue;
            String upper = line.toUpperCase(Locale.ROOT);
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
        }
        if (!supported) throw new Unplayable("Set this camera's stream to H.264 on the recorder");
        String track = control == null || control.equals("*") ? url
                : control.startsWith("rtsp://") ? control
                : url.endsWith("/") ? url + control : url + "/" + control;
        Response setup = request("SETUP", track,
                "Transport: RTP/AVP/TCP;unicast;interleaved=0-1\r\n");
        String s = setup.headers.get("session");
        if (s == null) throw new IOException("Recorder gave no session");
        session = s.split(";")[0].trim();
        Matcher timeout = Pattern.compile("timeout=(\\d+)").matcher(s);
        if (timeout.find())
            keepAliveEvery = Math.max(5, Integer.parseInt(timeout.group(1)) / 2) * 1000L;
        request("PLAY", url, "Range: npt=0.000-\r\n");
        keptAlive = System.currentTimeMillis();
    }

    /** The next video RTP packet. */
    byte[] packet() throws IOException {
        while (true) {
            if (System.currentTimeMillis() - keptAlive > keepAliveEvery) {
                keptAlive = System.currentTimeMillis();
                send("GET_PARAMETER", url, "");
            }
            int first = in.read();
            if (first < 0) throw new EOFException("Recorder closed the connection");
            if (first == '$') {
                int channel = in.readUnsignedByte();
                byte[] data = new byte[in.readUnsignedShort()];
                in.readFully(data);
                if (channel == 0) return data;
            } else {
                response((char) first);   // the answer to a keep-alive
            }
        }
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
        if (!status.startsWith("RTSP/") || parts.length < 2)
            throw new IOException("That device isn't speaking RTSP");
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
