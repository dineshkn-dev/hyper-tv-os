package dev.hyper.launcher.livetv;

import java.util.List;
import java.util.Map;

/** One channel from the bundled list, with its stream URLs in the order to try them. */
public final class Channel {

    /** One stream URL and the HTTP headers it needs. */
    public static final class Source {
        public final String url;
        public final Map<String, String> headers;

        Source(String url, Map<String, String> headers) {
            this.url = url;
            this.headers = headers;
        }
    }

    public final int number;
    public final String name;
    public final String group;
    public final String logo;
    public final List<Source> sources;

    Channel(int number, String name, String group, String logo, List<Source> sources) {
        this.number = number;
        this.name = name;
        this.group = group;
        this.logo = logo;
        this.sources = sources;
    }

    /** Identity that survives list updates, which may renumber channels. */
    String key() {
        return group + "/" + name;
    }
}
