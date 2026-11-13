package dev.hyper.launcher.ambient.data;

import dev.hyper.launcher.ambient.domain.NewsCategory;

/** An RSS endpoint and the category it contributes to the ambient rotation. */
public final class NewsSource {
    public final String name;
    public final String feedUrl;
    public final NewsCategory category;

    public NewsSource(String name, String feedUrl, NewsCategory category) {
        this.name = name;
        this.feedUrl = feedUrl;
        this.category = category;
    }
}
