package dev.hyper.launcher.ambient.domain;

/** Normalized story model. The preview repository supplies local sample items. */
public final class NewsArticle {
    public final String id;
    public final String title;
    public final String source;
    public final String sourceUrl;
    public final String imageUrl;
    public final String publishedAt;
    public final long processedAt;
    public final NewsCategory category;
    public final String summary;
    public final String whyItMatters;
    public final double importanceScore;

    public NewsArticle(String id, String title, String source, String sourceUrl,
                       String publishedAt, NewsCategory category, String summary,
                       String whyItMatters, double importanceScore) {
        this(id, title, source, sourceUrl, null, publishedAt, category, summary,
                whyItMatters, importanceScore, System.currentTimeMillis());
    }

    public NewsArticle(String id, String title, String source, String sourceUrl,
                       String imageUrl, String publishedAt, NewsCategory category,
                       String summary, String whyItMatters, double importanceScore,
                       long processedAt) {
        this.id = id;
        this.title = title;
        this.source = source;
        this.sourceUrl = sourceUrl;
        this.imageUrl = imageUrl;
        this.publishedAt = publishedAt;
        this.processedAt = processedAt;
        this.category = category;
        this.summary = summary;
        this.whyItMatters = whyItMatters;
        this.importanceScore = importanceScore;
    }
}
