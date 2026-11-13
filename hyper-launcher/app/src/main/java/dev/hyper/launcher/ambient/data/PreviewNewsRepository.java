package dev.hyper.launcher.ambient.data;

import dev.hyper.launcher.ambient.domain.NewsArticle;
import dev.hyper.launcher.ambient.domain.NewsCategory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local-only preview content. Replace with a feed-backed repository in a later milestone. */
public final class PreviewNewsRepository {
    private static final String SOURCE = "Hyper News · Preview";
    private final List<NewsArticle> articles;

    public PreviewNewsRepository() {
        List<NewsArticle> sample = new ArrayList<>();
        sample.add(article("in-1", NewsCategory.INDIA,
                "A new chapter for India's semiconductor ambitions",
                "A sample briefing explores how long-term investment and skills programmes could support a domestic chip industry.",
                "A stronger local supply chain could give manufacturers more options and help build high-value engineering skills.", 0.95));
        sample.add(article("world-1", NewsCategory.WORLD,
                "Cities are rethinking how streets handle summer heat",
                "Across several regions, planners are testing more shade, cooler surfaces and expanded green spaces.",
                "Street design affects daily comfort, public health and how well neighbourhoods cope with extreme heat.", 0.82));
        sample.add(article("tech-1", NewsCategory.TECHNOLOGY,
                "Smaller AI models are bringing more work onto devices",
                "Newer compact models can handle selected tasks locally, reducing the need to send every request to a data centre.",
                "More on-device processing may improve response time and give people clearer control over where data is handled.", 0.91));
        sample.add(article("biz-1", NewsCategory.BUSINESS,
                "Battery storage is becoming a bigger part of power planning",
                "Utilities are adding storage projects to help balance renewable generation with changing demand.",
                "Reliable storage can make clean power more useful after sunset and during short periods of peak demand.", 0.80));
        sample.add(article("science-1", NewsCategory.SCIENCE,
                "Researchers map a new route to healthier urban rivers",
                "A sample research update looks at how monitoring and habitat restoration can work together in city waterways.",
                "Healthier rivers support local wildlife and can make nearby public spaces more resilient.", 0.77));
        sample.add(article("sports-1", NewsCategory.SPORTS,
                "A new generation of athletes is changing the training playbook",
                "Teams are combining recovery, careful workload planning and performance data across the season.",
                "Smarter training can help athletes stay available and make competition more consistent over time.", 0.72));
        sample.add(article("ent-1", NewsCategory.ENTERTAINMENT,
                "Regional storytelling finds a wider audience on screen",
                "More productions are bringing local languages and settings to viewers across different markets.",
                "A wider range of stories can create new opportunities for artists and audiences alike.", 0.70));
        articles = Collections.unmodifiableList(sample);
    }

    public List<NewsArticle> getArticles() {
        return articles;
    }

    public List<NewsArticle> forCategory(NewsCategory category) {
        List<NewsArticle> result = new ArrayList<>();
        for (NewsArticle article : articles)
            if (article.category == category) result.add(article);
        return result;
    }

    private NewsArticle article(String id, NewsCategory category, String title,
                                String summary, String why, double importance) {
        return new NewsArticle(id, title, SOURCE, null, "Preview edition", category,
                summary, why, importance);
    }
}
