package dev.hyper.launcher.cameras;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Where the recorder is and how it names its streams. */
final class Recorder {

    static final int PORT = 554;
    /** CP Plus and Dahua name streams one way, Hikvision-built recorders another. */
    static final int STYLES = 2;

    final String address, user, password;
    final int style;

    Recorder(String address, String user, String password, int style) {
        this.address = address;
        this.user = user;
        this.password = password;
        this.style = style;
    }

    /** The path of a camera, counted from 1; {@code small} asks for the sub stream. */
    String path(int channel, boolean small) {
        return style == 0
                ? "/cam/realmonitor?channel=" + channel + "&subtype=" + (small ? 1 : 0)
                : "/Streaming/Channels/" + (channel * 100 + (small ? 2 : 1));
    }

    static String host(String address) {
        int colon = address.lastIndexOf(':');
        return colon < 0 ? address : address.substring(0, colon);
    }

    static int port(String address) throws IOException {
        int colon = address.lastIndexOf(':');
        if (colon < 0) return PORT;
        try {
            int port = Integer.parseInt(address.substring(colon + 1));
            if (port > 0 && port < 65536) return port;
        } catch (NumberFormatException ignored) {
        }
        throw new IOException("That port number isn't valid");
    }

    /**
     * Video and sign-in travel unencrypted, so only addresses on the home network
     * (or a private VPN) are ever contacted. Blocking: resolves names.
     */
    static InetSocketAddress local(String address) throws IOException {
        if (!address.matches("[A-Za-z0-9.\\-]+(:\\d{1,5})?"))
            throw new IOException("Enter an address like 192.168.1.20");
        InetAddress ip = InetAddress.getByName(host(address));
        byte[] b = ip.getAddress();
        boolean vpn = b.length == 4 && (b[0] & 255) == 100 && (b[1] & 192) == 64;
        if (!(ip.isSiteLocalAddress() || ip.isLinkLocalAddress() || ip.isLoopbackAddress() || vpn))
            throw new IOException("Only addresses on your own network are allowed");
        return new InetSocketAddress(ip, port(address));
    }

    /** Devices on this network that answer on the video port. Blocking. */
    static List<String> find() throws Exception {
        List<String> found = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(32);
        for (NetworkInterface net : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            for (InetAddress mine : Collections.list(net.getInetAddresses())) {
                if (!(mine instanceof Inet4Address) || !mine.isSiteLocalAddress()) continue;
                byte[] base = mine.getAddress();
                for (int i = 1; i < 255; i++) {
                    byte[] b = base.clone();
                    b[3] = (byte) i;
                    InetAddress ip = InetAddress.getByAddress(b);
                    if (ip.equals(mine)) continue;
                    pool.execute(() -> {
                        try (Socket s = new Socket()) {
                            s.connect(new InetSocketAddress(ip, PORT), 400);
                            found.add(ip.getHostAddress());
                        } catch (IOException ignored) {
                        }
                    });
                }
            }
        }
        pool.shutdown();
        pool.awaitTermination(20, TimeUnit.SECONDS);
        List<String> out = new ArrayList<>(found);
        Collections.sort(out);
        return out;
    }
}
