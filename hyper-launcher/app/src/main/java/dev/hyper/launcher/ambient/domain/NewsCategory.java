package dev.hyper.launcher.ambient.domain;

/** Categories used by Hyper News navigation and story balancing. */
public enum NewsCategory {
    INDIA("India"),
    WORLD("World"),
    TECHNOLOGY("Technology"),
    BUSINESS("Business"),
    SCIENCE("Science"),
    SPORTS("Sports"),
    ENTERTAINMENT("Entertainment");

    public final String label;

    NewsCategory(String label) {
        this.label = label;
    }
}
