package dev.hyper.launcher;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * Apps publish Continue Watching art at card size, which looks soft behind the
 * whole screen. Where an image server is known to resize from the address, this
 * asks it for the same picture at 720p: much sharper than a card, and quick to draw.
 */
final class LargerArt {

    /** JioHotstar: .../image/upload/f_auto,w_544/... */
    private static final Pattern HOTSTAR_WIDTH = Pattern.compile("(/image/upload/[^/]*?\\bw_)\\d+");

    private LargerArt() {}

    /** The full-screen version of {@code uri}, or {@code uri} itself when unknown. */
    static String of(String uri) {
        try {
            String host = URI.create(uri).getHost();
            if (host != null && host.endsWith(".hotstarext.com"))
                return HOTSTAR_WIDTH.matcher(uri).replaceFirst("$11280");
        } catch (IllegalArgumentException ignored) {
        }
        return uri;
    }
}
