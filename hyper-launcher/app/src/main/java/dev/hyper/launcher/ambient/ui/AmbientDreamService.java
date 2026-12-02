package dev.hyper.launcher.ambient.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextClock;
import android.widget.TextView;

import dev.hyper.launcher.R;
import dev.hyper.launcher.ambient.data.NewsRepository;
import dev.hyper.launcher.ambient.data.RssNewsRepository;
import dev.hyper.launcher.ambient.data.StoryImageCache;
import dev.hyper.launcher.ambient.domain.NewsArticle;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;

/** Android's native idle/screensaver entry point for Hyper News. */
public final class AmbientDreamService extends DreamService {
    private static final int BG = Color.rgb(0, 0, 0);
    private static final int TEXT = 0xFFF2F3F4;
    private static final int MUTED = 0xFF9BA5AF;
    private static final int ACCENT = 0xFFFFFFFF;
    private static final long ROTATE_MS = 15_000L;
    private static final int STORIES_PER_PAGE = 5;
    private static final long REFRESH_CHECK_MS = 5L * 60L * 1000L;

    private final NewsRepository repository = new RssNewsRepository();
    private List<NewsArticle> stories = new java.util.ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int storyIndex;
    private int selectedStoryIndex;
    private boolean detailsVisible;
    private boolean dreaming;
    private boolean navigating;
    private ImageView storyImage;
    private TextView sourceAction;
    private View timerProgress;
    private LinearLayout storyBoardHost;
    private TextView storySourceLabel;
    private final List<GradientDrawable> visibleCardBorders = new ArrayList<>();
    private final List<Integer> visibleStoryIndices = new ArrayList<>();
    private final Runnable rotate = new Runnable() {
        @Override public void run() {
            if (!detailsVisible && !navigating && !stories.isEmpty()) {
                storyIndex = (storyIndex + STORIES_PER_PAGE) % stories.size();
                selectedStoryIndex = storyIndex;
                updateStoryBoard(true);
                startTimerProgress();
            }
            if (dreaming && !navigating && !detailsVisible) handler.postDelayed(this, ROTATE_MS);
        }
    };
    private final Runnable resetNavigation = () -> {
        navigating = false;
        detailsVisible = false;
        selectedStoryIndex = 0;
        int previousPage = storyIndex;
        storyIndex = 0;
        if (storyBoardHost == null) render();
        else if (previousPage != storyIndex) updateStoryBoard(true);
        else updateStorySelection();
        handler.removeCallbacks(rotate);
        startTimerProgress();
        if (dreaming) handler.postDelayed(rotate, ROTATE_MS);
    };
    private final Runnable refreshCheck = new Runnable() {
        @Override public void run() {
            if (!dreaming) return;
            repository.refreshIfDue(AmbientDreamService.this, latest -> {
                replaceStories(latest);
                if (dreaming) render();
            });
            handler.postDelayed(this, REFRESH_CHECK_MS);
        }
    };

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(false);
    }

    @Override public void onDreamingStarted() {
        super.onDreamingStarted();
        dreaming = true;
        navigating = false;
        selectedStoryIndex = 0;
        stories = new java.util.ArrayList<>(repository.getStories(this));
        render();
        repository.refreshIfDue(this, latest -> {
            replaceStories(latest);
            if (dreaming) render();
        });
        handler.postDelayed(rotate, ROTATE_MS);
        handler.postDelayed(refreshCheck, REFRESH_CHECK_MS);
    }

    @Override public void onDreamingStopped() {
        dreaming = false;
        handler.removeCallbacks(rotate);
        handler.removeCallbacks(refreshCheck);
        handler.removeCallbacks(resetNavigation);
        super.onDreamingStopped();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN
                || (event.getRepeatCount() > 0 && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_LEFT
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_RIGHT
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_UP
                && event.getKeyCode() != KeyEvent.KEYCODE_DPAD_DOWN))
            return super.dispatchKeyEvent(event);
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE
                || keyCode == KeyEvent.KEYCODE_HOME) {
            if (detailsVisible) {
                detailsVisible = false;
                render();
                return true;
            }
            wakeUp();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_INFO) {
            detailsVisible = !detailsVisible;
            pauseRotation();
            render();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (detailsVisible && sourceAction != null && sourceAction.hasFocus())
                openArticle(current());
            else openArticle(selectedArticle());
            return true;
        }
        if (detailsVisible) return super.dispatchKeyEvent(event);
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            navigateFeed(keyCode);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void pauseRotation() {
        navigating = true;
        handler.removeCallbacks(rotate);
        handler.removeCallbacks(resetNavigation);
        if (timerProgress != null) {
            timerProgress.animate().cancel();
            timerProgress.setVisibility(View.INVISIBLE);
        }
        handler.postDelayed(resetNavigation, 5_000L);
    }

    private void navigateFeed(int direction) {
        if (stories.isEmpty()) return;
        pauseRotation();
        int slot = Math.floorMod(selectedStoryIndex - storyIndex, STORIES_PER_PAGE);
        int target;
        int nextPage = (storyIndex + STORIES_PER_PAGE) % stories.size();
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
        if (stories.isEmpty()) return current();
        selectedStoryIndex = Math.floorMod(selectedStoryIndex, stories.size());
        return stories.get(selectedStoryIndex);
    }

    private void openArticle(NewsArticle article) {
        if (article == null || article.sourceUrl == null) {
            if (!stories.isEmpty()) storyIndex = selectedStoryIndex % stories.size();
            detailsVisible = true;
            pauseRotation();
            render();
            return;
        }
        try {
            android.content.Intent open = new android.content.Intent(
                    android.content.Intent.ACTION_VIEW, android.net.Uri.parse(article.sourceUrl));
            open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            navigating = true;
            handler.removeCallbacks(resetNavigation);
            wakeUp();
            handler.postDelayed(() -> {
                try { startActivity(open); } catch (Exception ignored) { }
            }, 350L);
        } catch (Exception ignored) { }
    }

    private NewsArticle current() {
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

    private void render() {
        NewsArticle article = current();
        FrameLayout root = new FrameLayout(this);
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF101010, BG, 0xFF050505});
        root.setBackground(background);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(62), dp(26), dp(62), dp(24));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_bolt_logo);
        logo.setPadding(dp(12), dp(12), dp(12), dp(12));
        brand.addView(logo, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout brandName = new LinearLayout(this);
        brandName.setGravity(Gravity.CENTER_VERTICAL);
        TextView hyper = label("HYPER", 11, 0xFFF5F5F5);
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
        top.addView(brand, new LinearLayout.LayoutParams(0, dp(54), 1f));
        LinearLayout time = new LinearLayout(this);
        time.setOrientation(LinearLayout.VERTICAL);
        time.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("h:mm a");
        clock.setTextColor(TEXT);
        clock.setTextSize(32);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setGravity(Gravity.RIGHT);
        time.addView(clock, wrap());
        TextView date = label(new SimpleDateFormat("EEEE  ·  MMMM d", Locale.getDefault())
                .format(new Date()).toUpperCase(Locale.getDefault()), 9, MUTED);
        date.setLetterSpacing(0.1f);
        date.setPadding(0, dp(3), 0, 0);
        time.addView(date, wrap());
        top.addView(time, wrap());
        page.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
        View line = new View(this);
        line.setBackgroundColor(0xFF242424);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lineLp.topMargin = dp(15);
        page.addView(line, lineLp);

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        middle.setGravity(Gravity.CENTER);
        middle.setPadding(dp(18), dp(4), dp(18), dp(4));
        page.addView(middle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (!detailsVisible) {
            storyBoardHost = middle;
            middle.addView(buildMultiStoryScreen(article), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
        storyBoardHost = null;
        middle.setPadding(dp(88), dp(4), dp(88), dp(4));
        TextView category = label(article.category.label.toUpperCase(Locale.getDefault()), 12, ACCENT);
        category.setLetterSpacing(0.24f);
        middle.addView(category, wrap());
        TextView headline = text(article.title, detailsVisible ? 33 : 38, TEXT,
                Typeface.create("sans-serif-light", Typeface.NORMAL));
        headline.setGravity(Gravity.CENTER);
        headline.setMaxLines(3);
        headline.setLineSpacing(dp(2), 1.02f);
        headline.setPadding(0, dp(17), 0, dp(13));
        middle.addView(headline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (detailsVisible) {
            addDetail(middle, "SOURCE  ·  " + article.source + "  ·  " + article.publishedAt);
            addDetail(middle, "THE STORY  ·  " + article.summary);
            sourceAction = label(article.sourceUrl == null
                    ? "SOURCE LINK UNAVAILABLE IN PREVIEW"
                    : "OPEN " + article.source.toUpperCase(Locale.getDefault()) + "  ↗",
                    12, article.sourceUrl == null ? MUTED : ACCENT);
            sourceAction.setFocusable(article.sourceUrl != null);
            sourceAction.setClickable(article.sourceUrl != null);
            sourceAction.setPadding(0, dp(18), 0, dp(8));
            middle.addView(sourceAction, wrap());
        } else {
            TextView summary = text(article.summary, 18, 0xFFD1D6DB,
                    Typeface.create("sans-serif", Typeface.NORMAL));
            summary.setGravity(Gravity.CENTER);
            summary.setMaxLines(3);
            summary.setLineSpacing(dp(3), 1.08f);
            LinearLayout.LayoutParams summaryLp = wrap();
            summaryLp.leftMargin = dp(54);
            summaryLp.rightMargin = dp(54);
            middle.addView(summary, summaryLp);
        }
        LinearLayout why = new LinearLayout(this);
        why.setOrientation(LinearLayout.VERTICAL);
        why.setGravity(Gravity.CENTER);
        why.setPadding(dp(22), dp(13), dp(22), dp(13));
        GradientDrawable whyBg = new GradientDrawable();
        whyBg.setColor(0x101F1F1F);
        whyBg.setCornerRadius(dp(10));
        why.setBackground(whyBg);
        TextView whyLabel = label("WHY IT MATTERS", 10, MUTED);
        whyLabel.setLetterSpacing(0.2f);
        why.addView(whyLabel, wrap());
        TextView whyBody = text(article.whyItMatters, 14, 0xFFADB7BF,
                Typeface.create("sans-serif", Typeface.NORMAL));
        whyBody.setGravity(Gravity.CENTER);
        whyBody.setMaxLines(2);
        whyBody.setPadding(0, dp(7), 0, 0);
        why.addView(whyBody, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams whyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        whyLp.leftMargin = dp(105);
        whyLp.rightMargin = dp(105);
        whyLp.topMargin = dp(15);
        middle.addView(why, whyLp);
        }

        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        TextView preview = label(article.source.toUpperCase(Locale.getDefault())
                + (article.sourceUrl == null ? "  ·  PREVIEW" : "  ·  OPEN IN DETAILS"), 9, MUTED);
        storySourceLabel = preview;
        preview.setLetterSpacing(0.13f);
        footer.addView(preview, new LinearLayout.LayoutParams(0, dp(30), 1f));
        TextView hint = label(detailsVisible ? "OK  OPEN STORY  ·  BACK  RETURN"
                : "ARROWS  BROWSE STORIES     OK  OPEN STORY", 9, MUTED);
        hint.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        footer.addView(hint, wrap());
        page.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        timerProgress = new View(this);
        timerProgress.setBackgroundColor(ACCENT);
        timerProgress.setPivotX(0f);
        timerProgress.setScaleX(0f);
        if (navigating || detailsVisible) timerProgress.setVisibility(View.INVISIBLE);
        page.addView(timerProgress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
        root.addView(page);
        setContentView(root);
        if (!navigating && !detailsVisible) startTimerProgress();
        middle.setAlpha(0f);
        middle.setTranslationX(dp(24));
        middle.animate().alpha(1f).translationX(0).setDuration(520L)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
    }

    /** Updates only the story board; the screen chrome stays attached during D-pad browsing. */
    private void updateStoryBoard(boolean animate) {
        if (storyBoardHost == null || stories.isEmpty()) return;
        LinearLayout board = buildMultiStoryScreen(stories.get(storyIndex));
        storyBoardHost.removeAllViews();
        storyBoardHost.addView(board, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (storySourceLabel != null) {
            NewsArticle lead = stories.get(storyIndex);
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

    private void updateStorySelection() {
        for (int i = 0; i < visibleCardBorders.size(); i++) {
            boolean selected = visibleStoryIndices.get(i) == selectedStoryIndex;
            visibleCardBorders.get(i).setStroke(dp(selected ? 2 : 1),
                    selected ? ACCENT : 0xFF303030);
        }
    }

    private void startTimerProgress() {
        if (timerProgress == null || navigating || detailsVisible) return;
        timerProgress.animate().cancel();
        timerProgress.setVisibility(View.VISIBLE);
        timerProgress.setScaleX(0f);
        timerProgress.animate().scaleX(1f).setDuration(ROTATE_MS)
                .setInterpolator(new android.view.animation.LinearInterpolator()).start();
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
        TextView headline = text(lead.title, 30, TEXT,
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
        TextView title = text(article.title, 12, TEXT,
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

    private void addDetail(LinearLayout parent, String value) {
        TextView detail = text(value, 16, 0xFFD1D6DB,
                Typeface.create("sans-serif", Typeface.NORMAL));
        detail.setMaxLines(3);
        detail.setPadding(0, dp(10), 0, dp(4));
        parent.addView(detail, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private TextView label(String value, float size, int color) {
        return text(value, size, color, Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    private TextView text(String value, float size, int color, Typeface face) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
