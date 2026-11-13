package dev.hyper.launcher.ambient.data;

import android.content.Context;

import dev.hyper.launcher.ambient.domain.NewsArticle;
import java.util.List;

/** Local-cache-first news repository shared by the preview screen and DreamService. */
public interface NewsRepository {
    interface RefreshCallback {
        void onStoriesUpdated(List<NewsArticle> stories);
    }

    List<NewsArticle> getStories(Context context);
    void refreshIfDue(Context context, RefreshCallback callback);
}
