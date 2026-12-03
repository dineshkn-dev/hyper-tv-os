package dev.hyper.launcher.ambient.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import dev.hyper.launcher.R;
import dev.hyper.launcher.ambient.data.NewsRepository;
import dev.hyper.launcher.ambient.data.RssNewsRepository;
import dev.hyper.launcher.ambient.data.StoryImageCache;
import dev.hyper.launcher.ambient.domain.NewsArticle;

import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

/** D-pad-first Hyper News ambient display. */
public final class AmbientActivity extends Activity {
    private static final int BG = Color.rgb(0, 0, 0);
    private static final int PRIMARY = 0xFFF2F3F4;
    private static final int MUTED = 0xFF9BA5AF;
    private static final int ACCENT = 0xFFFFFFFF;
    private static final long STORY_INTERVAL_MS = 15_000L;
    private static final int STORIES_PER_PAGE = 5;
    private static final long NAVIGATION_IDLE_MS = 5_000L;
    private static final long REFRESH_CHECK_MS = 5L * 60L * 1000L;
    private static final long FADE_MS = 420L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final NewsRepository repository = new RssNewsRepository();
    private List<NewsArticle> stories = new java.util.ArrayList<>();
    private int storyIndex;
    private boolean detailsVisible;
    private boolean extraInfoVisible;
    private boolean navigating;
    private int selectedStoryIndex;
    private FrameLayout root;
    private View storyContent;
    private ImageView storyImage;
    private View timerProgress;
    private FrameLayout storyBoardHost;
    private TextView storySourceLabel;
    private final List<GradientDrawable> visibleCardBorders = new ArrayList<>();
    private final List<Integer> visibleStoryIndices = new ArrayList<>();
    private int renderedStoryPage = -1;

    private final Runnable rotateStory = new Runnable() {
        @Override public void run() {
            if (detailsVisible || isFinishing()) return;
            storyIndex = (storyIndex + STORIES_PER_PAGE) % stories.size();
            selectedStoryIndex = storyIndex;
            updateStoryBoard(true);
            startTimerProgress();
            if (!navigating && !detailsVisible) handler.postDelayed(this, STORY_INTERVAL_MS);
        }
    };
    private final Runnable resetNavigation = () -> {
        navigating = false;
        detailsVisible = false;
        extraInfoVisible = false;
        selectedStoryIndex = 0;
        int previousPage = storyIndex;
        storyIndex = 0;
        if (storyBoardHost == null) showStory(true);
        else if (previousPage != storyIndex) updateStoryBoard(true);
        else updateStorySelection();
        startTimerProgress();
        handler.removeCallbacks(rotateStory);
        if (!isFinishing()) handler.postDelayed(rotateStory, STORY_INTERVAL_MS);
    };
    private final Runnable refreshCheck = new Runnable() {
        @Override public void run() {
            repository.refreshIfDue(AmbientActivity.this, latest -> {
                replaceStories(latest);
                showStory(true);
            });
            handler.postDelayed(this, REFRESH_CHECK_MS);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        stories = new java.util.ArrayList<>(repository.getStories(this));
        repository.refreshIfDue(this, latest -> {
            replaceStories(latest);
            showStory(true);
        });
        holdAwake();
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        showStory(false);
    }

    /** Keeps the screen on while watching, but lets an unattended TV sleep. */
    private static final long AWAKE_MS = 30L * 60L * 1000L;
    private final Runnable letSleep = () ->
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

    private void holdAwake() {
        handler.removeCallbacks(letSleep);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        handler.postDelayed(letSleep, AWAKE_MS);
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        holdAwake();
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(rotateStory);
        if (navigating) {
            handler.removeCallbacks(resetNavigation);
            handler.postDelayed(resetNavigation, NAVIGATION_IDLE_MS);
        } else handler.postDelayed(rotateStory, STORY_INTERVAL_MS);
        handler.removeCallbacks(refreshCheck);
        handler.postDelayed(refreshCheck, REFRESH_CHECK_MS);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(rotateStory);
        handler.removeCallbacks(refreshCheck);
        handler.removeCallbacks(resetNavigation);
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN
                || (event.getRepeatCount() > 0 && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_LEFT
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_RIGHT
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_UP
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_DOWN))
            return super.dispatchKeyEvent(event);
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_HOME) {
            if (detailsVisible) {
                detailsVisible = false;
                extraInfoVisible = false;
                showStory(true);
            } else finish();
            return true;
        }
        if (key == KeyEvent.KEYCODE_INFO) {
            extraInfoVisible = !extraInfoVisible;
            if (detailsVisible) showDetails(); else {
                pauseRotationForNavigation();
                detailsVisible = true;
                showDetails();
            }
            return true;
        }
        if (detailsVisible) return super.dispatchKeyEvent(event);
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
            navigateFeed(key);
            return true;
        }
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
            openArticle(selectedArticle());
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void pauseRotationForNavigation() {
        navigating = true;
        handler.removeCallbacks(rotateStory);
        handler.removeCallbacks(resetNavigation);
        if (timerProgress != null) {
            timerProgress.animate().cancel();
            timerProgress.setVisibility(View.INVISIBLE);
        }
        handler.postDelayed(resetNavigation, NAVIGATION_IDLE_MS);
    }

    private void navigateFeed(int direction) {
        if (stories.isEmpty()) return;
        pauseRotationForNavigation();
        int slot = Math.floorMod(selectedStoryIndex - storyIndex, STORIES_PER_PAGE);
        int nextPage = (storyIndex + STORIES_PER_PAGE) % stories.size();
        int target;
        switch (direction) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                target = slot == 0 ? storyIndex + 1
                        : slot == 1 || slot == 3 ? storyIndex + slot + 1 : nextPage;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                target = slot == 0 ? (storyIndex - 1 + stories.size()) % stories.size()
                        : slot == 2 ? storyIndex + 1
                        : slot == 4 ? storyIndex + 3 : storyIndex;
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                target = slot == 0 || slot == 1 ? storyIndex + 3
                        : slot == 2 ? storyIndex + 4 : nextPage;
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                target = slot == 1 || slot == 2 ? storyIndex
                        : slot == 3 ? storyIndex + 1
                        : slot == 4 ? storyIndex + 2 : storyIndex;
                break;
            default: return;
        }
        selectedStoryIndex = Math.floorMod(target, stories.size());
        int previousPage = storyIndex;
        storyIndex = (selectedStoryIndex / STORIES_PER_PAGE) * STORIES_PER_PAGE;
        if (storyIndex != previousPage) updateStoryBoard(true);
        else updateStorySelection();
    }

    private NewsArticle selectedArticle() {
        if (stories.isEmpty()) return currentArticle();
        selectedStoryIndex = Math.floorMod(selectedStoryIndex, stories.size());
        return stories.get(selectedStoryIndex);
    }

    private void openArticle(NewsArticle article) {
        if (article == null || article.sourceUrl == null) {
            if (!stories.isEmpty()) storyIndex = selectedStoryIndex % stories.size();
            detailsVisible = true;
            pauseRotationForNavigation();
            showDetails();
            return;
        }
        try {
            pauseRotationForNavigation();
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(article.sourceUrl)));
        } catch (Exception ignored) { }
    }

    private NewsArticle currentArticle() {
        if (stories.isEmpty()) stories = new java.util.ArrayList<>(repository.getStories(this));
        storyIndex = (storyIndex + stories.size()) % stories.size();
        return stories.get(storyIndex);
    }

    private void replaceStories(List<NewsArticle> latest) {
        String currentId = stories.isEmpty() ? null
                : stories.get(selectedStoryIndex % stories.size()).id;
        int previousIndex = selectedStoryIndex;
        stories = new java.util.ArrayList<>(latest);
        selectedStoryIndex = Math.floorMod(previousIndex, Math.max(1, stories.size()));
        if (currentId != null) {
            for (int i = 0; i < stories.size(); i++) {
                if (currentId.equals(stories.get(i).id)) {
                    selectedStoryIndex = i;
                    break;
                }
            }
        }
        storyIndex = (selectedStoryIndex / STORIES_PER_PAGE) * STORIES_PER_PAGE;
    }

    private void showStory(boolean animate) {
        detailsVisible = false;
        root = makeRoot();
        addStoryBackdrop(root);
        LinearLayout page = page();
        page.addView(header(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        NewsArticle article = currentArticle();
        FrameLayout center = new FrameLayout(this);
        storyBoardHost = center;
        renderedStoryPage = storyIndex;
        LinearLayout story = buildMultiStoryScreen(article);
        storyContent = story;
        LinearLayout.LayoutParams centerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        centerLp.topMargin = dp(14);
        centerLp.bottomMargin = dp(8);
        page.addView(center, centerLp);
        center.addView(story, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout footer = footer(article);
        page.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        View progress = new View(this);
        timerProgress = progress;
        progress.setBackgroundColor(ACCENT);
        progress.setPivotX(0f);
        progress.setScaleX(0f);
        if (navigating || detailsVisible) progress.setVisibility(View.INVISIBLE);
        page.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
        root.addView(page);
        setContentView(root);
        if (!navigating && !detailsVisible) startTimerProgress();
        if (animate) {
            story.setAlpha(0f);
            story.setTranslationX(dp(24));
            story.animate().alpha(1f).translationX(0).setDuration(FADE_MS)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    /** Updates the story board in place, leaving the header, footer, clock and timer mounted. */
    private void updateStoryBoard(boolean animate) {
        if (storyBoardHost == null || stories.isEmpty()) return;
        LinearLayout board = buildMultiStoryScreen(stories.get(storyIndex));
        storyBoardHost.removeAllViews();
        storyBoardHost.addView(board, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        storyContent = board;
        renderedStoryPage = storyIndex;
        NewsArticle lead = stories.get(storyIndex);
        if (storySourceLabel != null) {
            storySourceLabel.setText(lead.source.toUpperCase(Locale.getDefault())
                    + (lead.sourceUrl == null ? "  ·  PREVIEW" : "  ·  OPEN IN DETAILS"));
        }
        if (animate) {
            board.setAlpha(0f);
            board.setTranslationX(dp(18));
            board.animate().alpha(1f).translationX(0).setDuration(220L)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    private void startTimerProgress() {
        if (timerProgress == null || navigating || detailsVisible) return;
        timerProgress.animate().cancel();
        timerProgress.setVisibility(View.VISIBLE);
        timerProgress.setScaleX(0f);
        timerProgress.animate().scaleX(1f).setDuration(STORY_INTERVAL_MS)
                .setInterpolator(new android.view.animation.LinearInterpolator()).start();
    }

    private void updateStorySelection() {
        for (int i = 0; i < visibleCardBorders.size(); i++) {
            boolean selected = visibleStoryIndices.get(i) == selectedStoryIndex;
            visibleCardBorders.get(i).setStroke(dp(selected ? 2 : 1),
                    selected ? ACCENT : 0xFF303030);
        }
    }

    private LinearLayout buildMultiStoryScreen(NewsArticle lead) {
        visibleCardBorders.clear();
        visibleStoryIndices.clear();
        LinearLayout board = new LinearLayout(this);
        board.setOrientation(LinearLayout.HORIZONTAL);
        board.setGravity(Gravity.CENTER_VERTICAL);
        board.setClipChildren(false);

        LinearLayout feature = new LinearLayout(this);
        feature.setOrientation(LinearLayout.VERTICAL);
        feature.setGravity(Gravity.CENTER_VERTICAL);
        feature.setPadding(dp(32), dp(26), dp(34), dp(26));
        GradientDrawable featureBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF171717, 0xFF080808});
        featureBg.setCornerRadius(dp(16));
        boolean featureSelected = selectedStoryIndex == storyIndex;
        FrameLayout featureFrame = new FrameLayout(this);
        featureFrame.setBackground(featureBg);
        featureFrame.setClipToOutline(true);
        featureFrame.setFocusable(true);
        featureFrame.setClickable(true);
        featureFrame.setOnClickListener(v -> openArticle(lead));
        ImageView leadImage = new ImageView(this);
        leadImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        featureFrame.addView(leadImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View leadScrim = new View(this);
        leadScrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x44000000, 0xB8000000, 0xF0000000}));
        featureFrame.addView(leadScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        feature.setBackgroundColor(Color.TRANSPARENT);
        feature.setFocusable(true);
        feature.setClickable(false);
        featureFrame.addView(feature, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        GradientDrawable featureBorder = new GradientDrawable();
        featureBorder.setColor(Color.TRANSPARENT);
        featureBorder.setCornerRadius(dp(16));
        featureBorder.setStroke(dp(featureSelected ? 4 : 1),
                featureSelected ? ACCENT : 0xFF303030);
        View featureOutline = new View(this);
        featureOutline.setBackground(featureBorder);
        featureOutline.setClickable(false);
        featureOutline.setFocusable(false);
        featureFrame.addView(featureOutline, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        visibleCardBorders.add(featureBorder);
        visibleStoryIndices.add(storyIndex);
        StoryImageCache.load(this, lead.imageUrl, lead.sourceUrl, leadImage);
        TextView eyebrow = label("TOP STORY   /   " + lead.category.label.toUpperCase(Locale.getDefault()),
                10, ACCENT);
        eyebrow.setLetterSpacing(0.1f);
        feature.addView(eyebrow, wrap());
        TextView headline = text(lead.title, 30, PRIMARY,
                Typeface.create("sans-serif-light", Typeface.NORMAL));
        headline.setMaxLines(4);
        headline.setLineSpacing(dp(1), 1.02f);
        headline.setPadding(0, dp(18), 0, dp(14));
        feature.addView(headline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView summary = text(lead.summary, 15, 0xFFD1D9E4,
                Typeface.create("sans-serif", Typeface.NORMAL));
        summary.setMaxLines(3);
        summary.setLineSpacing(dp(2), 1.04f);
        feature.addView(summary, wrap());
        View accent = new View(this);
        GradientDrawable accentBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{ACCENT, 0x00FFFFFF});
        accentBg.setCornerRadius(dp(2));
        accent.setBackground(accentBg);
        LinearLayout.LayoutParams accentLp = new LinearLayout.LayoutParams(dp(112), dp(3));
        accentLp.topMargin = dp(22);
        feature.addView(accent, accentLp);
        LinearLayout.LayoutParams featureLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 0.92f);
        featureLp.rightMargin = dp(16);
        board.addView(featureFrame, featureLp);

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1.08f);
        board.addView(grid, gridLp);
        for (int row = 0; row < 2; row++) {
            LinearLayout rowView = new LinearLayout(this);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (row == 1) rowLp.topMargin = dp(12);
            grid.addView(rowView, rowLp);
            for (int col = 0; col < 2; col++) {
                int offset = row * 2 + col + 1;
                if (offset >= stories.size()) break;
                int globalIndex = (storyIndex + offset) % stories.size();
                NewsArticle item = stories.get(globalIndex);
                LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (col == 0) cardLp.rightMargin = dp(12);
                rowView.addView(secondaryStory(item, globalIndex), cardLp);
            }
        }
        return board;
    }

    private View secondaryStory(NewsArticle article, int globalIndex) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(10), dp(10), dp(10), dp(12));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xFF111111);
        cardBg.setCornerRadius(dp(13));
        boolean selected = selectedStoryIndex == globalIndex;
        cardBg.setStroke(dp(selected ? 2 : 1), selected ? ACCENT : 0xFF303030);
        visibleCardBorders.add(cardBg);
        visibleStoryIndices.add(globalIndex);
        card.setBackground(cardBg);
        card.setClipToOutline(true);
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(v -> {
            selectedStoryIndex = globalIndex;
            storyIndex = (selectedStoryIndex / STORIES_PER_PAGE) * STORIES_PER_PAGE;
            openArticle(article);
        });

        FrameLayout photoFrame = new FrameLayout(this);
        photoFrame.setBackgroundColor(0xFF151515);
        ImageView thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photoFrame.addView(thumb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams photoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.05f);
        card.addView(photoFrame, photoLp);

        TextView category = label(article.category.label.toUpperCase(Locale.getDefault()), 8, ACCENT);
        category.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams categoryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        categoryLp.topMargin = dp(9);
        card.addView(category, categoryLp);
        TextView title = text(article.title, 12, PRIMARY,
                Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setMaxLines(2);
        title.setLineSpacing(0, 1f);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(4);
        card.addView(title, titleLp);
        StoryImageCache.load(this, article.imageUrl, article.sourceUrl, thumb);
        return card;
    }

    private void showDetails() {
        storyBoardHost = null;
        NewsArticle article = currentArticle();
        root = makeRoot();
        addStoryBackdrop(root);
        LinearLayout page = page();
        page.addView(header(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setPadding(dp(112), dp(8), dp(112), dp(8));
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        contentLp.topMargin = dp(8);
        page.addView(content, contentLp);

        TextView cat = label(article.category.label.toUpperCase(Locale.getDefault()), 12, ACCENT);
        cat.setLetterSpacing(0.22f);
        content.addView(cat, wrap());
        TextView headline = text(article.title, 34, PRIMARY,
                Typeface.create("sans-serif-light", Typeface.NORMAL));
        headline.setMaxLines(3);
        headline.setPadding(0, dp(14), 0, dp(10));
        content.addView(headline, wrap());
        TextView source = text(article.source + "  ·  " + article.publishedAt, 13, MUTED,
                Typeface.create("sans-serif-medium", Typeface.NORMAL));
        content.addView(source, wrap());
        addDetailBlock(content, "THE STORY", article.summary);
        addDetailBlock(content, "WHY IT MATTERS", article.whyItMatters);

        TextView sourceAction = text(article.sourceUrl == null
                ? "OPEN SOURCE  ·  AVAILABLE WITH LIVE NEWS"
                : "OPEN " + article.source.toUpperCase(Locale.getDefault()) + "  ↗",
                12, article.sourceUrl == null ? 0xFF67727A : ACCENT,
                Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sourceAction.setLetterSpacing(0.12f);
        sourceAction.setPadding(0, dp(18), 0, dp(8));
        if (article.sourceUrl != null) {
            sourceAction.setFocusable(true);
            sourceAction.setOnClickListener(v -> {
                try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(article.sourceUrl))); }
                catch (Exception ignored) { }
            });
        }
        content.addView(sourceAction, wrap());
        if (extraInfoVisible) {
            TextView info = text("Preview edition · Importance "
                    + Math.round(article.importanceScore * 100), 11, MUTED,
                    Typeface.create("sans-serif", Typeface.NORMAL));
            content.addView(info, wrap());
        }

        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("BACK  ·  RETURN TO HYPER NEWS", 10, MUTED);
        back.setLetterSpacing(0.12f);
        footer.addView(back, new LinearLayout.LayoutParams(0, dp(28), 1f));
        page.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        root.addView(page);
        setContentView(root);
        // Story photos stay inside the supporting cards; the page remains image-free.
    }

    private void addDetailBlock(LinearLayout parent, String heading, String body) {
        TextView h = label(heading, 10, MUTED);
        h.setLetterSpacing(0.18f);
        h.setPadding(0, dp(17), 0, dp(6));
        parent.addView(h, wrap());
        TextView b = text(body, 17, 0xFFD1D6DB,
                Typeface.create("sans-serif", Typeface.NORMAL));
        b.setMaxLines(3);
        b.setLineSpacing(dp(2), 1.05f);
        parent.addView(b, wrap());
    }

    private LinearLayout footer(NewsArticle article) {
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView source = label(article.source.toUpperCase(Locale.getDefault())
                + (article.sourceUrl == null ? "  ·  PREVIEW" : "  ·  OPEN IN DETAILS"), 9, MUTED);
        storySourceLabel = source;
        source.setLetterSpacing(0.13f);
        footer.addView(source, new LinearLayout.LayoutParams(0, dp(30), 1f));

        TextView hints = label("ARROWS  BROWSE STORIES     OK  OPEN STORY",
                9, MUTED);
        hints.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        hints.setLetterSpacing(0.04f);
        footer.addView(hints, new LinearLayout.LayoutParams(0, dp(30), 1f));
        return footer;
    }

    private LinearLayout header() {
        LinearLayout h = new LinearLayout(this);
        h.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_bolt_logo);
        logo.setPadding(dp(12), dp(12), dp(12), dp(12));
        brand.addView(logo, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout brandName = new LinearLayout(this);
        brandName.setGravity(Gravity.CENTER_VERTICAL);
        TextView hyper = label("HYPER", 11, PRIMARY);
        hyper.setLetterSpacing(0.2f);
        hyper.setIncludeFontPadding(false);
        TextView news = label("NEWS", 11, ACCENT);
        news.setLetterSpacing(0.2f);
        news.setIncludeFontPadding(false);
        brandName.addView(hyper, wrap());
        LinearLayout.LayoutParams newsLp = wrap();
        newsLp.leftMargin = dp(7);
        brandName.addView(news, newsLp);
        LinearLayout.LayoutParams brandNameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(46));
        brandNameLp.leftMargin = dp(9);
        brand.addView(brandName, brandNameLp);
        h.addView(brand, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("h:mm a");
        clock.setTextColor(PRIMARY);
        clock.setTextSize(32);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setGravity(Gravity.RIGHT);
        right.addView(clock, wrap());
        TextView date = label(new java.text.SimpleDateFormat("EEEE  ·  MMMM d",
                Locale.getDefault()).format(new java.util.Date()).toUpperCase(Locale.getDefault()),
                9, MUTED);
        date.setLetterSpacing(0.1f);
        date.setPadding(0, dp(3), 0, 0);
        right.addView(date, wrap());
        h.addView(right, wrap());
        return h;
    }

    private LinearLayout page() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(62), dp(26), dp(62), dp(24));
        p.setClipToPadding(false);
        return p;
    }

    private FrameLayout makeRoot() {
        FrameLayout frame = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF101010, BG, 0xFF050505});
        frame.setBackground(background);
        return frame;
    }

    private void addStoryBackdrop(FrameLayout frame) {
        // Deliberately no full-screen article photography.
    }

    private TextView label(String value, float size, int color) {
        TextView v = text(value, size, color,
                Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    private TextView text(String value, float size, int color, Typeface face) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setTypeface(face);
        v.setIncludeFontPadding(false);
        return v;
    }

    private LinearLayout.LayoutParams centeredWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL);
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
