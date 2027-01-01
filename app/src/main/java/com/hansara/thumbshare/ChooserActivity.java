package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ChooserActivity extends Activity {
    private Prefs prefs;
    private Intent incomingIntent;
    private boolean isShareMode;
    private boolean alwaysOpen = false;
    private boolean isExpanded = false;
    private int waFilterMode;
    private int touchSlop;
    private Handler mainHandler;
    private volatile boolean destroyed = false;
    private final Map<String, ImageView> iconViews = new HashMap<>();
    private final Map<String, TextView> labelViews = new HashMap<>();

    private FrameLayout rootLayout;
    private DraggableSheetLayout sheet;

    // Live drag-and-drop action bar (Pin / Hide drop targets shown while dragging an icon)
    private LinearLayout dragDropBar;
    private TextView dropPinZone;
    private TextView dropHideZone;

    // Share mode: vertical 3-row grid that pulls up from ANYWHERE on the sheet to stick to top
    private ScrollView gridScrollView;
    private ValueAnimator heightAnimator;
    private GridLayout appGrid;

    // Open With mode: non-expanding horizontal paged sets
    private HorizontalScrollView openPagerScroll;
    private LinearLayout openPagesContainer;
    private LinearLayout pageDotsRow;
    private int currentOpenPage = 0;
    private int totalOpenPages = 1;
    private int cachedPageWidth = 0;
    private float pagerDownX = 0f;

    private TextView statusLabel;
    private LinearLayout waContainer;
    private LinearLayout waContactsRow;
    private TextView filterAllBtn;
    private TextView filterWaBtn;
    private TextView filterBizBtn;
    private TextView justOnceBtn;
    private TextView alwaysBtn;
    private List<TargetApp> currentTargets = new ArrayList<>();

    /**
     * Custom sheet container that intercepts vertical swipe-up / swipe-down anywhere
     * on the menu (including the middle of the 3-row icon grid) without breaking
     * taps, long-press drag-and-drop, or horizontal scrolling.
     */
    private class DraggableSheetLayout extends LinearLayout {
        private float downX;
        private float downY;
        private boolean interceptingVertical = false;

        public DraggableSheetLayout(Context context) {
            super(context);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    interceptingVertical = false;
                    return false;

                case MotionEvent.ACTION_MOVE:
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    boolean verticalDominant = Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.25f;
                    if (!verticalDominant) return false;

                    if (isShareMode) {
                        if (!isExpanded) {
                            // Collapsed 3-row Share menu: swipe UP anywhere -> expand; swipe DOWN -> dismiss
                            interceptingVertical = true;
                            return true;
                        } else {
                            // Expanded Share menu: swipe DOWN only when grid is scrolled to the very top
                            boolean atTop = (gridScrollView == null || gridScrollView.getScrollY() <= 0);
                            if (dy > touchSlop && atTop) {
                                interceptingVertical = true;
                                return true;
                            }
                        }
                    } else {
                        // Open With mode: never expands; swipe DOWN anywhere -> dismiss
                        if (dy > touchSlop) {
                            interceptingVertical = true;
                            return true;
                        }
                    }
                    return false;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    interceptingVertical = false;
                    return false;
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!interceptingVertical) {
                return true; // Consume stray taps inside sheet so scrim doesn't dismiss
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    float dy = ev.getRawY() - downY;
                    // Only translate downward for dismiss/collapse feedback; upward drag triggers smooth height animation
                    if (dy > 0f) {
                        setTranslationY(dy * 0.65f);
                    } else {
                        setTranslationY(0f);
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float totalDy = ev.getRawY() - downY;
                    interceptingVertical = false;
                    animate().translationY(0f).setDuration(140).start();

                    int expandThreshold = UiHelper.dp(ChooserActivity.this, 36);
                    int dismissThreshold = UiHelper.dp(ChooserActivity.this, 64);
                    if (isShareMode) {
                        if (!isExpanded && totalDy < -expandThreshold) {
                            setExpanded(true);
                        } else if (isExpanded && totalDy > expandThreshold) {
                            setExpanded(false);
                        } else if (!isExpanded && totalDy > dismissThreshold) {
                            finishClean();
                        }
                    } else {
                        if (totalDy > dismissThreshold) {
                            finishClean();
                        }
                    }
                    return true;
            }
            return true;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        waFilterMode = prefs.getWaFilterMode();
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        incomingIntent = getIntent();
        if (incomingIntent == null || incomingIntent.getAction() == null) {
            finishClean();
            return;
        }

        // Unwrap android.intent.action.CHOOSER (used by Android apps calling Intent.createChooser)
        Intent originalChooserIntent = null;
        if (Intent.ACTION_CHOOSER.equals(incomingIntent.getAction())) {
            originalChooserIntent = incomingIntent;
            Intent inner = incomingIntent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (inner == null) {
                finishClean();
                return;
            }
            if (inner.getClipData() == null && incomingIntent.getClipData() != null) {
                inner.setClipData(incomingIntent.getClipData());
            }
            if (incomingIntent.getBooleanExtra("thumbshare_force_chooser", false)) {
                inner.putExtra("thumbshare_force_chooser", true);
            }
            incomingIntent = inner;
        }

        isShareMode = IntentForwarder.isShareIntent(incomingIntent);
        boolean forceChooser = incomingIntent.getBooleanExtra("thumbshare_force_chooser", false);

        // If Open With is disabled, hand non-share intents straight to the native Android/MIUI system Open With menu
        if (!isShareMode && !forceChooser && !prefs.isOpenWithEnabled()) {
            IntentForwarder.forwardToSystemChooser(this, incomingIntent, originalChooserIntent);
            finishClean();
            return;
        }

        // If launched from MainActivity's Open With setup probe (user picked ThumbShare -> Always), confirm & return cleanly
        if (!isShareMode && !forceChooser
                && incomingIntent.getData() != null
                && DummyFileProvider.AUTHORITY.equals(incomingIntent.getData().getAuthority())) {
            Toast.makeText(this, "ThumbShare set as Open With menu ✓", Toast.LENGTH_SHORT).show();
            finishClean();
            return;
        }

        // If Open With has a remembered "Always" default, forward immediately
        if (!isShareMode && !forceChooser) {
            String typeKey = IntentForwarder.getOpenTypeKey(this, incomingIntent);
            Map<String, String> defaults = prefs.getOpenDefaults();
            String savedComp = defaults.get(typeKey);
            if (savedComp != null && savedComp.contains("/")) {
                String[] parts = savedComp.split("/", 2);
                if (IntentForwarder.launchTarget(this, incomingIntent, parts[0], parts[1])) {
                    finishClean();
                    return;
                }
            }
        }

        mainHandler = new Handler(Looper.getMainLooper());

        // Resolve app list synchronously from fast cache (<20ms) so apps render on Frame 1 alongside WhatsApp
        currentTargets = IntentForwarder.resolveTargetsFast(this, incomingIntent, isShareMode, false);

        buildUi();
        renderTargets();
        loadMissingIconsAsync();
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();

        // Full-screen translucent scrim; tapping outside dismisses
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.TRANSPARENT);
        rootLayout.setOnClickListener(v -> finishClean());

        // Bottom sheet container anchored to thumb zone
        sheet = new DraggableSheetLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 22));
        sheet.setClickable(true);
        int padH = UiHelper.dp(this, 14);
        int padV = UiHelper.dp(this, 10);
        sheet.setPadding(padH, padV, padH, padV);

        // Minimal drag handle bar (no Full / Customize clutter buttons)
        View handle = new View(this);
        handle.setBackground(UiHelper.roundRect(Color.parseColor("#555555"), 4, 0, 0, this));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 42), UiHelper.dp(this, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = UiHelper.dp(this, 2);
        handleLp.bottomMargin = UiHelper.dp(this, 8);
        handle.setLayoutParams(handleLp);
        sheet.addView(handle);

        // Clean minimal header: Mode + Intent summary only
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(UiHelper.dp(this, 2), 0, UiHelper.dp(this, 2), UiHelper.dp(this, 8));

        TextView modeBadge = new TextView(this);
        modeBadge.setText(isShareMode ? "SHARE" : "OPEN WITH");
        modeBadge.setTextColor(accent);
        modeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        modeBadge.setLetterSpacing(0.1f);
        header.addView(modeBadge);

        TextView descTv = new TextView(this);
        descTv.setText(IntentForwarder.describeIntent(incomingIntent));
        descTv.setTextColor(UiHelper.TEXT_PRIMARY);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        descTv.setMaxLines(1);
        descTv.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(descTv);
        sheet.addView(header);

        // Hidden-by-default Drop Action Bar shown while long-press dragging an app icon
        dragDropBar = buildDragDropBar(accent);
        dragDropBar.setVisibility(View.GONE);
        sheet.addView(dragDropBar);

        // WhatsApp & WA Business frequent contacts/groups bar (top position default)
        waContainer = buildWhatsAppStrip();
        if (prefs.getWaBarPosition() == Prefs.WA_POS_TOP && waContainer != null) {
            sheet.addView(waContainer);
            sheet.addView(UiHelper.makeDivider(this));
        }

        statusLabel = new TextView(this);
        statusLabel.setText("Loading apps…");
        statusLabel.setTextColor(UiHelper.TEXT_SECONDARY);
        statusLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusLabel.setGravity(Gravity.CENTER);
        statusLabel.setPadding(0, UiHelper.dp(this, 24), 0, UiHelper.dp(this, 24));

        if (isShareMode) {
            buildShareGridSection();
        } else {
            buildOpenWithHorizontalSetsSection();
        }

        // Open With: Just Once / Always toggle bar
        if (!isShareMode) {
            sheet.addView(UiHelper.makeDivider(this));
            LinearLayout modeRow = new LinearLayout(this);
            modeRow.setOrientation(LinearLayout.HORIZONTAL);
            modeRow.setGravity(Gravity.CENTER);

            justOnceBtn = UiHelper.makeChipButton(this, "Just Once", accent, Color.WHITE);
            alwaysBtn = UiHelper.makeChipButton(this, "Always", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);

            LinearLayout.LayoutParams btnLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            btnLp1.rightMargin = UiHelper.dp(this, 6);
            justOnceBtn.setLayoutParams(btnLp1);

            LinearLayout.LayoutParams btnLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            btnLp2.leftMargin = UiHelper.dp(this, 6);
            alwaysBtn.setLayoutParams(btnLp2);

            justOnceBtn.setOnClickListener(v -> {
                alwaysOpen = false;
                updateAlwaysToggle(accent);
            });
            alwaysBtn.setOnClickListener(v -> {
                alwaysOpen = true;
                updateAlwaysToggle(accent);
            });

            modeRow.addView(justOnceBtn);
            modeRow.addView(alwaysBtn);
            sheet.addView(modeRow);
        }

        // Optional bottom WhatsApp strip if user switched it to bottom in settings
        if (prefs.getWaBarPosition() == Prefs.WA_POS_BOTTOM && waContainer != null) {
            sheet.addView(UiHelper.makeDivider(this));
            sheet.addView(waContainer);
        }

        rootLayout.addView(sheet);
        applySheetState(false);
        setContentView(rootLayout);
    }

    private LinearLayout buildDragDropBar(int accent) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(0, UiHelper.dp(this, 2), 0, UiHelper.dp(this, 8));

        dropPinZone = UiHelper.makeChipButton(this, "★ Drop here to Pin / Unpin", UiHelper.BG_ELEVATED, accent);
        dropHideZone = UiHelper.makeChipButton(this, "✕ Drop here to Hide", UiHelper.BG_ELEVATED, UiHelper.DANGER_RED);

        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pLp.rightMargin = UiHelper.dp(this, 6);
        dropPinZone.setLayoutParams(pLp);

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        hLp.leftMargin = UiHelper.dp(this, 6);
        dropHideZone.setLayoutParams(hLp);

        dropPinZone.setOnDragListener((v, event) -> {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    dropPinZone.setBackground(UiHelper.roundRect(accent, 18, accent, 2, this));
                    dropPinZone.setTextColor(Color.WHITE);
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    dropPinZone.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 18, UiHelper.BORDER_SUBTLE, 1, this));
                    dropPinZone.setTextColor(accent);
                    return true;
                case DragEvent.ACTION_DROP:
                    Object state = event.getLocalState();
                    if (state instanceof TargetApp) {
                        TargetApp dragged = (TargetApp) state;
                        Set<String> pinned = prefs.getPinnedApps(isShareMode);
                        if (dragged.pinned) {
                            pinned.remove(dragged.getKey());
                            Toast.makeText(this, "Unpinned " + dragged.label, Toast.LENGTH_SHORT).show();
                        } else {
                            pinned.add(dragged.getKey());
                            Toast.makeText(this, "Pinned " + dragged.label + " to top", Toast.LENGTH_SHORT).show();
                        }
                        prefs.setPinnedApps(isShareMode, pinned);
                        loadTargetsAsync();
                    }
                    return true;
            }
            return false;
        });

        dropHideZone.setOnDragListener((v, event) -> {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    dropHideZone.setBackground(UiHelper.roundRect(UiHelper.DANGER_RED, 18, UiHelper.DANGER_RED, 2, this));
                    dropHideZone.setTextColor(Color.WHITE);
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    dropHideZone.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 18, UiHelper.BORDER_SUBTLE, 1, this));
                    dropHideZone.setTextColor(UiHelper.DANGER_RED);
                    return true;
                case DragEvent.ACTION_DROP:
                    Object state = event.getLocalState();
                    if (state instanceof TargetApp) {
                        TargetApp dragged = (TargetApp) state;
                        Set<String> hidden = prefs.getHiddenApps(isShareMode);
                        hidden.add(dragged.getKey());
                        prefs.setHiddenApps(isShareMode, hidden);
                        Toast.makeText(this, "Hidden " + dragged.label, Toast.LENGTH_SHORT).show();
                        loadTargetsAsync();
                    }
                    return true;
            }
            return false;
        });

        bar.addView(dropPinZone);
        bar.addView(dropHideZone);
        return bar;
    }

    private void buildShareGridSection() {
        gridScrollView = new ScrollView(this) {
            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                // In collapsed 3-row mode, disable internal scroll so upward swipe from middle expands cleanly
                if (!isExpanded) return false;
                return super.onTouchEvent(ev);
            }
        };
        gridScrollView.setVerticalScrollBarEnabled(false);

        LinearLayout gridWrap = new LinearLayout(this);
        gridWrap.setOrientation(LinearLayout.VERTICAL);
        gridWrap.addView(statusLabel);

        appGrid = new GridLayout(this);
        appGrid.setColumnCount(prefs.getGridColumns());
        appGrid.setUseDefaultMargins(false);
        gridWrap.addView(appGrid);

        gridScrollView.addView(gridWrap);
        gridScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, computeCollapsedGridHeightPx()));
        sheet.addView(gridScrollView);
    }

    private void buildOpenWithHorizontalSetsSection() {
        sheet.addView(statusLabel);

        openPagerScroll = new HorizontalScrollView(this);
        openPagerScroll.setHorizontalScrollBarEnabled(false);
        openPagerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        openPagerScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, computeCollapsedGridHeightPx()));

        openPagesContainer = new LinearLayout(this);
        openPagesContainer.setOrientation(LinearLayout.HORIZONTAL);
        openPagerScroll.addView(openPagesContainer);

        openPagerScroll.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    pagerDownX = event.getRawX();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (cachedPageWidth > 0 && totalOpenPages > 1) {
                        float dx = pagerDownX - event.getRawX();
                        int targetPage = currentOpenPage;
                        int flickThreshold = UiHelper.dp(this, 36);
                        if (dx > flickThreshold) {
                            targetPage = Math.min(totalOpenPages - 1, currentOpenPage + 1);
                        } else if (dx < -flickThreshold) {
                            targetPage = Math.max(0, currentOpenPage - 1);
                        } else {
                            targetPage = Math.round((float) openPagerScroll.getScrollX() / cachedPageWidth);
                            targetPage = Math.max(0, Math.min(totalOpenPages - 1, targetPage));
                        }
                        snapToOpenPage(targetPage);
                        return true;
                    }
                    break;
            }
            return false;
        });

        sheet.addView(openPagerScroll);

        pageDotsRow = new LinearLayout(this);
        pageDotsRow.setOrientation(LinearLayout.HORIZONTAL);
        pageDotsRow.setGravity(Gravity.CENTER);
        pageDotsRow.setPadding(0, UiHelper.dp(this, 6), 0, UiHelper.dp(this, 2));
        pageDotsRow.setVisibility(View.GONE);
        sheet.addView(pageDotsRow);
    }

    private void snapToOpenPage(int pageIndex) {
        currentOpenPage = Math.max(0, Math.min(totalOpenPages - 1, pageIndex));
        if (openPagerScroll != null && cachedPageWidth > 0) {
            openPagerScroll.post(() -> openPagerScroll.smoothScrollTo(currentOpenPage * cachedPageWidth, 0));
        }
        renderPageDots();
    }

    private void renderPageDots() {
        if (pageDotsRow == null) return;
        pageDotsRow.removeAllViews();
        if (totalOpenPages <= 1) {
            pageDotsRow.setVisibility(View.GONE);
            return;
        }
        pageDotsRow.setVisibility(View.VISIBLE);
        int accent = prefs.getAccentColor();
        for (int i = 0; i < totalOpenPages; i++) {
            final int idx = i;
            View dot = new View(this);
            boolean active = (i == currentOpenPage);
            int w = UiHelper.dp(this, active ? 16 : 6);
            int h = UiHelper.dp(this, 6);
            dot.setBackground(UiHelper.roundRect(active ? accent : Color.parseColor("#4A4A4A"), 4, 0, 0, this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
            lp.setMargins(UiHelper.dp(this, 3), 0, UiHelper.dp(this, 3), 0);
            dot.setLayoutParams(lp);
            dot.setOnClickListener(v -> snapToOpenPage(idx));
            pageDotsRow.addView(dot);
        }
    }

    private void setExpanded(boolean expanded) {
        if (!isShareMode || gridScrollView == null) return;
        if (this.isExpanded == expanded) return;
        this.isExpanded = expanded;

        if (heightAnimator != null) {
            heightAnimator.cancel();
        }
        sheet.animate().cancel();
        sheet.setTranslationY(0f);

        int startH = gridScrollView.getHeight();
        if (startH <= 0) startH = computeCollapsedGridHeightPx();
        int targetH = expanded ? computeExpandedGridHeightPx() : computeCollapsedGridHeightPx();

        // Keep the box width, margins, and corner radius identical—only animate grid height (zero horizontal jitter)
        gridScrollView.setVerticalScrollBarEnabled(expanded);
        if (!expanded) {
            gridScrollView.scrollTo(0, 0);
        }

        heightAnimator = ValueAnimator.ofInt(startH, targetH);
        heightAnimator.setDuration(190);
        heightAnimator.setInterpolator(new DecelerateInterpolator());
        heightAnimator.addUpdateListener(anim -> {
            int val = (Integer) anim.getAnimatedValue();
            ViewGroup.LayoutParams lp = gridScrollView.getLayoutParams();
            if (lp != null && lp.height != val) {
                lp.height = val;
                gridScrollView.setLayoutParams(lp);
            }
        });
        heightAnimator.start();
    }

    private void applySheetState(boolean updateGridHeight) {
        applySheetContainerParams();
        if (gridScrollView != null) {
            gridScrollView.setVerticalScrollBarEnabled(isExpanded);
            if (!isExpanded) {
                gridScrollView.scrollTo(0, 0);
                if (updateGridHeight) {
                    applyCollapsedRowHeight();
                }
            }
        }
    }

    private void applySheetContainerParams() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int align = prefs.getThumbAlignment();

        // Keep box width, margins, and corner radius constant in both collapsed & expanded states
        boolean fullWidth = (align == Prefs.ALIGN_FULL);
        int sheetWidth = fullWidth ? ViewGroup.LayoutParams.MATCH_PARENT : (int) (screenW * 0.84f);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                sheetWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        int sideMargin = UiHelper.dp(this, 8);
        int bottomMargin = UiHelper.dp(this, Math.max(8, prefs.getBottomOffsetDp()));
        lp.setMargins(sideMargin, UiHelper.dp(this, 8), sideMargin, bottomMargin);

        if (fullWidth) {
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        } else if (align == Prefs.ALIGN_RIGHT_THUMB) {
            lp.gravity = Gravity.BOTTOM | Gravity.END;
        } else {
            lp.gravity = Gravity.BOTTOM | Gravity.START;
        }
        sheet.setLayoutParams(lp);
        sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 22));
    }

    private int computeCollapsedGridHeightPx() {
        int maxRows = Math.max(1, prefs.getCollapsedRows());
        int rowHeight = estimateSingleRowHeightPx();
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxAllowed = (int) (dm.heightPixels * 0.52f);
        return Math.min(rowHeight * maxRows, maxAllowed);
    }

    private int computeExpandedGridHeightPx() {
        int rootH = rootLayout != null && rootLayout.getHeight() > 0
                ? rootLayout.getHeight()
                : getResources().getDisplayMetrics().heightPixels;
        int sheetNonGridH = 0;
        if (sheet != null && gridScrollView != null && sheet.getHeight() > 0) {
            sheetNonGridH = Math.max(0, sheet.getHeight() - gridScrollView.getHeight());
        } else {
            sheetNonGridH = UiHelper.dp(this, waContainer != null ? 190 : 90);
        }
        int bottomMargin = UiHelper.dp(this, Math.max(8, prefs.getBottomOffsetDp()));
        int topSafe = UiHelper.dp(this, 28);
        return Math.max(computeCollapsedGridHeightPx(), rootH - sheetNonGridH - bottomMargin - topSafe);
    }

    private void applyCollapsedRowHeight() {
        if (!isShareMode || isExpanded || gridScrollView == null) return;
        int targetH = computeCollapsedGridHeightPx();
        ViewGroup.LayoutParams lp = gridScrollView.getLayoutParams();
        if (lp == null) {
            gridScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, targetH));
        } else if (lp.height != targetH) {
            lp.height = targetH;
            gridScrollView.setLayoutParams(lp);
        }
    }

    private int estimateSingleRowHeightPx() {
        int iconPx = UiHelper.dp(this, prefs.getIconSizeDp());
        int spacingPx = UiHelper.dp(this, prefs.getIconSpacingDp());
        int labelPx = 0;
        if (prefs.isShowLabels()) {
            float spPx = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP, 11f, getResources().getDisplayMetrics());
            labelPx = (int) Math.ceil(spPx * 1.45f) + UiHelper.dp(this, 5);
        }
        return iconPx + UiHelper.dp(this, 6) + (spacingPx * 2) + labelPx;
    }

    private int computeOpenPageWidth() {
        if (openPagerScroll != null && openPagerScroll.getWidth() > 0) {
            return openPagerScroll.getWidth();
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int sheetW = (prefs.getThumbAlignment() == Prefs.ALIGN_FULL)
                ? dm.widthPixels - UiHelper.dp(this, 16)
                : (int) (dm.widthPixels * 0.84f);
        return Math.max(UiHelper.dp(this, 200), sheetW - UiHelper.dp(this, 28));
    }

    private void updateAlwaysToggle(int accent) {
        if (justOnceBtn == null || alwaysBtn == null) return;
        if (alwaysOpen) {
            alwaysBtn.setBackground(UiHelper.roundRect(accent, 18, accent, 1, this));
            alwaysBtn.setTextColor(Color.WHITE);
            justOnceBtn.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 18, UiHelper.BORDER_SUBTLE, 1, this));
            justOnceBtn.setTextColor(UiHelper.TEXT_SECONDARY);
        } else {
            justOnceBtn.setBackground(UiHelper.roundRect(accent, 18, accent, 1, this));
            justOnceBtn.setTextColor(Color.WHITE);
            alwaysBtn.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 18, UiHelper.BORDER_SUBTLE, 1, this));
            alwaysBtn.setTextColor(UiHelper.TEXT_SECONDARY);
        }
    }

    private LinearLayout buildWhatsAppStrip() {
        if (!isShareMode) return null;

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(UiHelper.dp(this, 2), 0, UiHelper.dp(this, 2), UiHelper.dp(this, 6));

        TextView label = new TextView(this);
        label.setText("WHATSAPP & WA BIZ");
        label.setTextColor(UiHelper.TEXT_SECONDARY);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        label.setLetterSpacing(0.08f);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topRow.addView(label);

        filterAllBtn = makeFilterPill("All");
        filterWaBtn = makeFilterPill("WA");
        filterBizBtn = makeFilterPill("WA Biz");

        filterAllBtn.setOnClickListener(v -> {
            waFilterMode = Prefs.WA_FILTER_ALL;
            prefs.setWaFilterMode(waFilterMode);
            populateWhatsAppRow();
        });
        filterWaBtn.setOnClickListener(v -> {
            waFilterMode = Prefs.WA_FILTER_PERSONAL;
            prefs.setWaFilterMode(waFilterMode);
            populateWhatsAppRow();
        });
        filterBizBtn.setOnClickListener(v -> {
            waFilterMode = Prefs.WA_FILTER_BUSINESS;
            prefs.setWaFilterMode(waFilterMode);
            populateWhatsAppRow();
        });

        topRow.addView(filterAllBtn);
        topRow.addView(filterWaBtn);
        topRow.addView(filterBizBtn);
        wrapper.addView(topRow);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);

        waContactsRow = new LinearLayout(this);
        waContactsRow.setOrientation(LinearLayout.HORIZONTAL);
        waContactsRow.setGravity(Gravity.CENTER_VERTICAL);
        hsv.addView(waContactsRow);
        wrapper.addView(hsv);

        populateWhatsAppRow();
        return wrapper;
    }

    private TextView makeFilterPill(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiHelper.dp(this, 8), UiHelper.dp(this, 3), UiHelper.dp(this, 8), UiHelper.dp(this, 3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiHelper.dp(this, 4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void updateFilterPillStyles() {
        int accent = prefs.getAccentColor();
        styleFilterPill(filterAllBtn, waFilterMode == Prefs.WA_FILTER_ALL, accent, Color.WHITE);
        styleFilterPill(filterWaBtn, waFilterMode == Prefs.WA_FILTER_PERSONAL, UiHelper.WA_GREEN, Color.parseColor("#121212"));
        styleFilterPill(filterBizBtn, waFilterMode == Prefs.WA_FILTER_BUSINESS, UiHelper.WA_BIZ_AMBER, Color.parseColor("#121212"));
    }

    private void styleFilterPill(TextView tv, boolean active, int activeBg, int activeFg) {
        if (tv == null) return;
        if (active) {
            tv.setBackground(UiHelper.roundRect(activeBg, 10, activeBg, 1, this));
            tv.setTextColor(activeFg);
        } else {
            tv.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 10, UiHelper.BORDER_SUBTLE, 1, this));
            tv.setTextColor(UiHelper.TEXT_SECONDARY);
        }
    }

    private void populateWhatsAppRow() {
        if (waContactsRow == null) return;
        updateFilterPillStyles();
        waContactsRow.removeAllViews();

        int avatarSize = UiHelper.dp(this, Math.max(42, Math.min(54, prefs.getIconSizeDp())));
        int itemPad = UiHelper.dp(this, 6);

        List<WhatsAppContact> contacts = prefs.getWhatsAppContacts();
        if (prefs.isWaSortByFrequency()) {
            Collections.sort(contacts, (a, b) -> Integer.compare(b.shareCount, a.shareCount));
        }
        for (WhatsAppContact c : contacts) {
            if (waFilterMode == Prefs.WA_FILTER_PERSONAL && c.useBusiness) continue;
            if (waFilterMode == Prefs.WA_FILTER_BUSINESS && !c.useBusiness) continue;
            waContactsRow.addView(createContactChip(c, avatarSize, itemPad));
        }

        if (waFilterMode == Prefs.WA_FILTER_ALL || waFilterMode == Prefs.WA_FILTER_PERSONAL) {
            waContactsRow.addView(createWhatsAppAppChip(false, avatarSize, itemPad));
        }
        if (waFilterMode == Prefs.WA_FILTER_ALL || waFilterMode == Prefs.WA_FILTER_BUSINESS) {
            waContactsRow.addView(createWhatsAppAppChip(true, avatarSize, itemPad));
        }

        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean synced = flat != null && flat.contains(getPackageName());
        if (!synced) {
            waContactsRow.addView(createSyncWhatsAppChip(avatarSize, itemPad));
        }
    }

    private LinearLayout createContactChip(WhatsAppContact c, int avatarSize, int itemPad) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(itemPad, UiHelper.dp(this, 2), itemPad, UiHelper.dp(this, 2));

        FrameLayout avWrap = new FrameLayout(this);
        int wrapSize = avatarSize + UiHelper.dp(this, 6);
        avWrap.setLayoutParams(new LinearLayout.LayoutParams(wrapSize, wrapSize));

        int ringColor = c.useBusiness ? UiHelper.WA_BIZ_AMBER : UiHelper.WA_GREEN;
        int fillColor = c.useBusiness ? UiHelper.WA_BIZ_BG : UiHelper.WA_GREEN_BG;

        File avatarFile = new File(new File(getCacheDir(), "wa_avatars"),
                WaNotificationListener.avatarFileName(c.getJid(), c.useBusiness));
        Bitmap bmp = AppIconCache.getWaAvatarCached(avatarFile);
        if (bmp != null) {
            FrameLayout ring = new FrameLayout(this);
            ring.setBackground(UiHelper.circle(fillColor, ringColor, 2, this));
            int padImg = UiHelper.dp(this, 3);
            ring.setPadding(padImg, padImg, padImg, padImg);
            FrameLayout.LayoutParams rLp = new FrameLayout.LayoutParams(avatarSize, avatarSize);
            rLp.gravity = Gravity.CENTER;
            ring.setLayoutParams(rLp);

            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setOval(0, 0, view.getWidth(), view.getHeight());
                }
            });
            ring.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            avWrap.addView(ring);
        } else {
            TextView avatar = new TextView(this);
            avatar.setText(c.getInitials());
            avatar.setTextColor(Color.WHITE);
            avatar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(UiHelper.circle(fillColor, ringColor, 2, this));
            FrameLayout.LayoutParams avLp = new FrameLayout.LayoutParams(avatarSize, avatarSize);
            avLp.gravity = Gravity.CENTER;
            avatar.setLayoutParams(avLp);
            avWrap.addView(avatar);
        }

        TextView cornerBadge = new TextView(this);
        cornerBadge.setText(c.isGroup ? (c.useBusiness ? "B·G" : "WA·G") : (c.useBusiness ? "B" : "WA"));
        cornerBadge.setTextColor(Color.parseColor("#121212"));
        cornerBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
        cornerBadge.setGravity(Gravity.CENTER);
        cornerBadge.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 1), UiHelper.dp(this, 4), UiHelper.dp(this, 1));
        cornerBadge.setBackground(UiHelper.roundRect(ringColor, 8, UiHelper.BG_SURFACE, 1, this));
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.gravity = Gravity.BOTTOM | Gravity.END;
        cornerBadge.setLayoutParams(bLp);
        avWrap.addView(cornerBadge);

        item.addView(avWrap);

        TextView nameTv = new TextView(this);
        nameTv.setText(c.name);
        nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 68), ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = UiHelper.dp(this, 3);
        nameTv.setLayoutParams(nLp);
        item.addView(nameTv);

        item.setOnClickListener(v -> {
            if (IntentForwarder.shareToWhatsAppContact(this, incomingIntent, c, prefs)) {
                finishClean();
            }
        });

        item.setOnLongClickListener(v -> {
            String altApp = c.useBusiness ? "WhatsApp (Personal)" : "WhatsApp Business";
            String defApp = c.useBusiness ? "WhatsApp Business" : "WhatsApp (Personal)";
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(c.name + " (" + defApp + ")")
                    .setItems(new String[]{
                            "Send via " + defApp,
                            "Send via " + altApp
                    }, (d, which) -> {
                        boolean useBiz = (which == 0) ? c.useBusiness : !c.useBusiness;
                        if (IntentForwarder.shareToWhatsAppContact(this, incomingIntent, c, prefs, useBiz)) {
                            finishClean();
                        }
                    })
                    .show();
            return true;
        });

        return item;
    }

    private LinearLayout createWhatsAppAppChip(boolean isBusiness, int avatarSize, int itemPad) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(itemPad, UiHelper.dp(this, 2), itemPad, UiHelper.dp(this, 2));

        FrameLayout avWrap = new FrameLayout(this);
        int wrapSize = avatarSize + UiHelper.dp(this, 6);
        avWrap.setLayoutParams(new LinearLayout.LayoutParams(wrapSize, wrapSize));

        int ringColor = isBusiness ? UiHelper.WA_BIZ_AMBER : UiHelper.WA_GREEN;
        int fillColor = isBusiness ? UiHelper.WA_BIZ_BG : UiHelper.WA_GREEN_BG;
        String pkg = isBusiness ? IntentForwarder.PKG_WHATSAPP_BUSINESS : IntentForwarder.PKG_WHATSAPP;

        Drawable appIcon = AppIconCache.getAppIconCached(this, pkg);

        if (appIcon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(appIcon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(avatarSize, avatarSize);
            ivLp.gravity = Gravity.CENTER;
            iv.setLayoutParams(ivLp);
            avWrap.addView(iv);
        } else {
            TextView fallback = new TextView(this);
            fallback.setText(isBusiness ? "B" : "WA");
            fallback.setTextColor(ringColor);
            fallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            fallback.setGravity(Gravity.CENTER);
            fallback.setBackground(UiHelper.circle(fillColor, ringColor, 2, this));
            FrameLayout.LayoutParams fLp = new FrameLayout.LayoutParams(avatarSize, avatarSize);
            fLp.gravity = Gravity.CENTER;
            fallback.setLayoutParams(fLp);
            avWrap.addView(fallback);
        }

        TextView cornerBadge = new TextView(this);
        cornerBadge.setText(isBusiness ? "B" : "WA");
        cornerBadge.setTextColor(Color.parseColor("#121212"));
        cornerBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
        cornerBadge.setGravity(Gravity.CENTER);
        cornerBadge.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 1), UiHelper.dp(this, 4), UiHelper.dp(this, 1));
        cornerBadge.setBackground(UiHelper.roundRect(ringColor, 8, UiHelper.BG_SURFACE, 1, this));
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.gravity = Gravity.BOTTOM | Gravity.END;
        cornerBadge.setLayoutParams(bLp);
        avWrap.addView(cornerBadge);

        item.addView(avWrap);

        TextView nameTv = new TextView(this);
        nameTv.setText(isBusiness ? "WA Business" : "WhatsApp");
        nameTv.setTextColor(UiHelper.TEXT_PRIMARY);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        nameTv.setMaxLines(1);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 68), ViewGroup.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = UiHelper.dp(this, 3);
        nameTv.setLayoutParams(nLp);
        item.addView(nameTv);

        item.setOnClickListener(v -> {
            if (IntentForwarder.shareToWhatsAppApp(this, incomingIntent, isBusiness)) {
                finishClean();
            }
        });
        return item;
    }

    private LinearLayout createSyncWhatsAppChip(int avatarSize, int itemPad) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setPadding(itemPad, UiHelper.dp(this, 2), itemPad, UiHelper.dp(this, 2));

        FrameLayout avWrap = new FrameLayout(this);
        int wrapSize = avatarSize + UiHelper.dp(this, 6);
        avWrap.setLayoutParams(new LinearLayout.LayoutParams(wrapSize, wrapSize));

        TextView icon = new TextView(this);
        icon.setText("↻");
        icon.setTextColor(prefs.getAccentColor());
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(UiHelper.circle(UiHelper.BG_ELEVATED, prefs.getAccentColor(), 1, this));
        FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(avatarSize, avatarSize);
        pLp.gravity = Gravity.CENTER;
        icon.setLayoutParams(pLp);
        avWrap.addView(icon);
        item.addView(avWrap);

        TextView lbl = new TextView(this);
        lbl.setText("Sync WA");
        lbl.setTextColor(UiHelper.TEXT_SECONDARY);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 60), ViewGroup.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = UiHelper.dp(this, 3);
        lbl.setLayoutParams(lLp);
        item.addView(lbl);

        item.setOnClickListener(v -> {
            try {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
            finishClean();
        });
        return item;
    }

    private void loadTargetsAsync() {
        currentTargets = IntentForwarder.resolveTargetsFast(this, incomingIntent, isShareMode, false);
        renderTargets();
        loadMissingIconsAsync();
    }

    /**
     * Loads any uncached icons/labels in parallel on a 4-thread pool,
     * prioritizing the visible collapsed rows / first page first.
     */
    private void loadMissingIconsAsync() {
        if (currentTargets == null || currentTargets.isEmpty()) return;
        final List<TargetApp> snapshot = new ArrayList<>(currentTargets);
        final int visibleFirst = Math.min(snapshot.size(),
                Math.max(1, prefs.getGridColumns()) * Math.max(1, prefs.getCollapsedRows()));
        final PackageManager pm = getPackageManager();

        // Priority 1: visible first 3 rows / first page
        for (int i = 0; i < visibleFirst; i++) {
            scheduleTargetLoad(snapshot.get(i), pm);
        }
        // Priority 2: remaining off-screen apps (ready before user expands)
        for (int i = visibleFirst; i < snapshot.size(); i++) {
            scheduleTargetLoad(snapshot.get(i), pm);
        }
    }

    private void scheduleTargetLoad(final TargetApp app, final PackageManager pm) {
        if (app.icon != null && !app.labelNeedsResolve) return;
        final String key = app.getKey();
        AppIconCache.getPool().execute(() -> {
            if (destroyed) return;
            Drawable loadedIcon = app.icon;
            if (loadedIcon == null) {
                loadedIcon = AppIconCache.loadIconBlocking(ChooserActivity.this, key, app.resolveInfo, pm);
            }
            String resolvedLabel = null;
            if (app.labelNeedsResolve && app.resolveInfo != null) {
                try {
                    CharSequence lbl = app.resolveInfo.loadLabel(pm);
                    if (lbl != null && lbl.length() > 0) {
                        resolvedLabel = lbl.toString();
                        AppIconCache.putLabel(ChooserActivity.this, key, resolvedLabel);
                    }
                } catch (Throwable ignored) {}
            }

            final Drawable finalIcon = loadedIcon;
            final String finalLabel = resolvedLabel;
            if (finalIcon == null && finalLabel == null) return;

            mainHandler.post(() -> {
                if (destroyed || isFinishing() || isDestroyed()) return;
                if (finalIcon != null) {
                    app.icon = finalIcon;
                    ImageView iv = iconViews.get(key);
                    if (iv != null) {
                        iv.setBackground(null);
                        iv.setImageDrawable(finalIcon);
                    }
                }
                if (finalLabel != null) {
                    app.label = finalLabel;
                    app.labelNeedsResolve = false;
                    TextView tv = labelViews.get(key);
                    if (tv != null) {
                        tv.setText(finalLabel);
                    }
                }
            });
        });
    }

    private void renderTargets() {
        iconViews.clear();
        labelViews.clear();
        if (currentTargets.isEmpty()) {
            statusLabel.setText("No matching apps found");
            statusLabel.setVisibility(View.VISIBLE);
            if (appGrid != null) appGrid.removeAllViews();
            if (openPagesContainer != null) openPagesContainer.removeAllViews();
            if (pageDotsRow != null) pageDotsRow.setVisibility(View.GONE);
            return;
        }
        statusLabel.setVisibility(View.GONE);

        if (isShareMode) {
            renderShareGrid();
        } else {
            renderOpenWithHorizontalSets();
        }
    }

    private void renderShareGrid() {
        appGrid.removeAllViews();
        int cols = prefs.getGridColumns();
        appGrid.setColumnCount(cols);

        for (int idx = 0; idx < currentTargets.size(); idx++) {
            appGrid.addView(createAppCell(currentTargets.get(idx), idx, 0));
        }

        applyCollapsedRowHeight();
    }

    private void renderOpenWithHorizontalSets() {
        openPagesContainer.removeAllViews();
        int cols = Math.max(1, prefs.getGridColumns());
        int rowsPerSet = Math.max(1, prefs.getCollapsedRows());
        int perSet = cols * rowsPerSet;

        cachedPageWidth = computeOpenPageWidth();
        int cellWidth = cachedPageWidth / cols;
        totalOpenPages = (currentTargets.size() + perSet - 1) / perSet;
        if (currentOpenPage >= totalOpenPages) currentOpenPage = 0;

        for (int page = 0; page < totalOpenPages; page++) {
            GridLayout pageGrid = new GridLayout(this);
            pageGrid.setColumnCount(cols);
            pageGrid.setUseDefaultMargins(false);
            pageGrid.setLayoutParams(new LinearLayout.LayoutParams(
                    cachedPageWidth, ViewGroup.LayoutParams.WRAP_CONTENT));

            int start = page * perSet;
            int end = Math.min(start + perSet, currentTargets.size());
            for (int idx = start; idx < end; idx++) {
                pageGrid.addView(createAppCell(currentTargets.get(idx), idx, cellWidth));
            }
            openPagesContainer.addView(pageGrid);
        }

        renderPageDots();

        openPagerScroll.post(() -> {
            int measured = openPagerScroll.getWidth();
            if (measured > 0 && Math.abs(measured - cachedPageWidth) > 4) {
                cachedPageWidth = measured;
                renderOpenWithHorizontalSets();
            } else if (currentOpenPage > 0) {
                openPagerScroll.scrollTo(currentOpenPage * cachedPageWidth, 0);
            }
        });
    }

    private LinearLayout createAppCell(TargetApp app, int position, int fixedWidthPx) {
        int iconPx = UiHelper.dp(this, prefs.getIconSizeDp());
        int spacingPx = UiHelper.dp(this, prefs.getIconSpacingDp());
        boolean showLabels = prefs.isShowLabels();
        int accent = prefs.getAccentColor();

        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(spacingPx / 2, spacingPx, spacingPx / 2, spacingPx);

        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        if (fixedWidthPx > 0) {
            glp.width = fixedWidthPx;
        } else {
            glp.width = 0;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        }
        glp.height = estimateSingleRowHeightPx();
        cell.setLayoutParams(glp);

        FrameLayout iconFrame = new FrameLayout(this);
        iconFrame.setLayoutParams(new LinearLayout.LayoutParams(
                iconPx + UiHelper.dp(this, 6), iconPx + UiHelper.dp(this, 6)));

        ImageView iv = new ImageView(this);
        if (app.icon != null) {
            iv.setImageDrawable(app.icon);
        } else {
            iv.setBackground(UiHelper.circle(UiHelper.BG_ELEVATED, UiHelper.BORDER_SUBTLE, 1, this));
        }
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconViews.put(app.getKey(), iv);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(iconPx, iconPx);
        ivLp.gravity = Gravity.CENTER;
        iv.setLayoutParams(ivLp);
        iconFrame.addView(iv);

        if (app.pinned) {
            View pinDot = new View(this);
            pinDot.setBackground(UiHelper.circle(accent, UiHelper.BG_SURFACE, 1, this));
            FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(
                    UiHelper.dp(this, 8), UiHelper.dp(this, 8));
            dotLp.gravity = Gravity.TOP | Gravity.END;
            pinDot.setLayoutParams(dotLp);
            iconFrame.addView(pinDot);
        }
        cell.addView(iconFrame);

        if (showLabels) {
            TextView tv = new TextView(this);
            tv.setText(app.label);
            if (app.labelNeedsResolve) {
                labelViews.put(app.getKey(), tv);
            }
            tv.setTextColor(UiHelper.TEXT_PRIMARY);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tvLp.topMargin = UiHelper.dp(this, 4);
            tv.setLayoutParams(tvLp);
            cell.addView(tv);
        }

        cell.setOnClickListener(v -> {
            if (!isShareMode && alwaysOpen) {
                prefs.setOpenDefault(IntentForwarder.getOpenTypeKey(this, incomingIntent), app.getKey());
            }
            if (IntentForwarder.launchTarget(this, incomingIntent, app.packageName, app.activityName)) {
                finishClean();
            }
        });

        // Home-screen style long-press & drag-and-drop placement
        cell.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ClipData clip = ClipData.newPlainText("app_key", app.getKey());
            View.DragShadowBuilder shadow = new View.DragShadowBuilder(iconFrame);
            v.setAlpha(0.35f);
            dragDropBar.setVisibility(View.VISIBLE);
            v.startDragAndDrop(clip, shadow, app, 0);
            return true;
        });

        cell.setOnDragListener((targetView, event) -> {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    targetView.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 12, accent, 2, this));
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                    targetView.setBackground(null);
                    return true;
                case DragEvent.ACTION_DROP:
                    targetView.setBackground(null);
                    Object state = event.getLocalState();
                    if (state instanceof TargetApp) {
                        TargetApp dragged = (TargetApp) state;
                        moveAppToPosition(dragged, position);
                    }
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:
                    targetView.setBackground(null);
                    targetView.setAlpha(1.0f);
                    dragDropBar.setVisibility(View.GONE);
                    return true;
            }
            return false;
        });

        return cell;
    }

    private void moveAppToPosition(TargetApp dragged, int targetPos) {
        int fromIdx = -1;
        for (int i = 0; i < currentTargets.size(); i++) {
            if (currentTargets.get(i).getKey().equals(dragged.getKey())) {
                fromIdx = i;
                break;
            }
        }
        if (fromIdx < 0 || fromIdx == targetPos || targetPos < 0 || targetPos >= currentTargets.size()) {
            return;
        }
        TargetApp item = currentTargets.remove(fromIdx);
        currentTargets.add(targetPos, item);

        // If dropped into/out of pinned region, sync pinned state smoothly
        List<String> keys = new ArrayList<>();
        for (TargetApp t : currentTargets) {
            keys.add(t.getKey());
        }
        prefs.setAppOrder(isShareMode, keys);
        renderTargets();
    }

    private void finishClean() {
        finishAndRemoveTask();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        super.onDestroy();
        if (heightAnimator != null) heightAnimator.cancel();
        iconViews.clear();
        labelViews.clear();
    }
}
