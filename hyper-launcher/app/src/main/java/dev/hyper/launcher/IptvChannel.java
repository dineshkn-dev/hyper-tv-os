package dev.hyper.launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** A single live channel parsed from an iptv-org M3U playlist. */
final class IptvChannel {

    int number;                 // 1-based channel number, assigned after sort
    String tvgId;
    String name;
    String logoUrl;
    String streamUrl;
    String userAgent;           // may be null
    final Set<String> categories = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    final Set<String> languages = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    /** Display name used in the guide rows. */
    String displayName() {
        return name == null || name.isEmpty() ? tvgId : name;
    }

    /** Compact secondary label shown under the channel name. */
    String subtitle() {
        List<String> parts = new ArrayList<>();
        if (!categories.isEmpty()) parts.add(String.join(" · ", categories));
        if (!languages.isEmpty()) parts.add(String.join(" · ", languages));
        return String.join("  |  ", parts);
    }

    /** First category for grid badges, or "General" fallback. */
    String primaryCategory() {
        return categories.isEmpty() ? "General" : categories.iterator().next();
    }

    /** First language for badges, or null. */
    String primaryLanguage() {
        return languages.isEmpty() ? null : languages.iterator().next();
    }

    /** Lowercase searchable text. */
    String searchBlob() {
        StringBuilder sb = new StringBuilder();
        sb.append(displayName().toLowerCase(Locale.ROOT));
        sb.append(' ').append(tvgId == null ? "" : tvgId.toLowerCase(Locale.ROOT));
        for (String c : categories) sb.append(' ').append(c.toLowerCase(Locale.ROOT));
        for (String l : languages) sb.append(' ').append(l.toLowerCase(Locale.ROOT));
        return sb.toString();
    }
}
