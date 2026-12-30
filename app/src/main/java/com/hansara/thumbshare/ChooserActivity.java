package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import java.io.File;
import android.graphics.BitmapFactory;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChooserActivity extends Activity {
    private Prefs prefs;
    private Intent incomingIntent;
    private boolean isShareMode;
    private boolean alwaysOpen = false;
    private boolean isExpanded = false;
    private int waFilterMode;
    private int touchSlop;
    private ExecutorService executor;
    private Handler mainHandler;

    private FrameLayout rootLayout;
    private LinearLayout sheet;

    // Share mode: vertical 3-row grid that pulls up to stick to top
    private ScrollView gridScrollView;
    private GridLayout appGrid;
    private TextView expandToggleBtn;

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

    // Drag gesture tracking (Share mode expand/collapse, Open With swipe-down dismiss)
    private float dragStartY;
    private boolean dragHandled;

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

        isShareMode = IntentForwarder.isShareIntent(incomingIntent);
        boolean forceChooser = incomingIntent.getBooleanExtra("thumbshare_force_chooser", false);

        // If Open With has a remembered "Always" default, forward immediately
        if (!isShareMode && !forceChooser) {
            String typeKey = IntentForwarder.getOpenTypeKey(incomingIntent);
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

        executor = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());

        buildUi();
        loadTargetsAsync();
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();

        // Full-screen translucent scrim; tapping outside dismisses
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.TRANSPARENT);
        rootLayout.setOnClickListener(v -> finishClean());

        // Bottom sheet container anchored to thumb zone
        sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 22));
        sheet.setClickable(true);
        int padH = UiHelper.dp(this, 14);
        int padV = UiHelper.dp(this, 10);
        sheet.setPadding(padH, padV, padH, padV);

        // Draggable top area: handle + header
        LinearLayout dragHeaderZone = new LinearLayout(this);
        dragHeaderZone.setOrientation(LinearLayout.VERTICAL);

        View handle = new View(this);
        handle.setBackground(UiHelper.roundRect(Color.parseColor("#555555"), 4, 0, 0, this));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 42), UiHelper.dp(this, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.topMargin = UiHelper.dp(this, 2);
        handleLp.bottomMargin = UiHelper.dp(this, 8);
        handle.setLayoutParams(handleLp);
        dragHeaderZone.addView(handle);

        // Compact header: Mode + Intent summary + (Expand button in Share mode only) + Customize
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiHelper.dp(this, 2), 0, UiHelper.dp(this, 2), UiHelper.dp(this, 8));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView modeBadge = new TextView(this);
        modeBadge.setText(isShareMode ? "SHARE" : "OPEN WITH");
        modeBadge.setTextColor(accent);
        modeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        modeBadge.setLetterSpacing(0.1f);
        titleCol.addView(modeBadge);

        TextView descTv = new TextView(this);
        descTv.setText(IntentForwarder.describeIntent(incomingIntent));
        descTv.setTextColor(UiHelper.TEXT_PRIMARY);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        descTv.setMaxLines(1);
        descTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(descTv);
        header.addView(titleCol);

        // Only Share mode expands to top; Open With stays compact and scrolls horizontally as sets
        if (isShareMode) {
            expandToggleBtn = UiHelper.makeChipButton(this, "▲ Full", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
            expandToggleBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            expandToggleBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6), UiHelper.dp(this, 10), UiHelper.dp(this, 6));
            LinearLayout.LayoutParams expLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            expLp.rightMargin = UiHelper.dp(this, 6);
            expandToggleBtn.setLayoutParams(expLp);
            expandToggleBtn.setOnClickListener(v -> setExpanded(!isExpanded));
            header.addView(expandToggleBtn);
        }

        TextView settingsBtn = UiHelper.makeChipButton(this, "Customize", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        settingsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        settingsBtn.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6), UiHelper.dp(this, 10), UiHelper.dp(this, 6));
        settingsBtn.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finishClean();
        });
        header.addView(settingsBtn);
        dragHeaderZone.addView(header);

        attachSheetDragListener(dragHeaderZone);
        sheet.addView(dragHeaderZone);

        // WhatsApp & WA Business frequent contacts bar (top position option, Share mode)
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

        // Bottom-positioned WhatsApp & WA Business strip (default: closest to thumb)
        if (prefs.getWaBarPosition() == Prefs.WA_POS_BOTTOM && waContainer != null) {
            sheet.addView(UiHelper.makeDivider(this));
            sheet.addView(waContainer);
        }

        rootLayout.addView(sheet);
        applySheetState(false);
        setContentView(rootLayout);
    }

    private void buildShareGridSection() {
        gridScrollView = new ScrollView(this) {
            private float startY;
            private boolean interceptPull;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = ev.getRawY();
                        interceptPull = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        float dy = ev.getRawY() - startY;
                        if (!isExpanded && dy < -UiHelper.dp(ChooserActivity.this, 28)) {
                            interceptPull = true;
                            return true;
                        }
                        if (isExpanded && getScrollY() == 0 && dy > UiHelper.dp(ChooserActivity.this, 48)) {
                            interceptPull = true;
                            return true;
                        }
                        break;
                }
                return super.onInterceptTouchEvent(ev);
            }

            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (interceptPull) {
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP
                            || ev.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        float dy = ev.getRawY() - startY;
                        interceptPull = false;
                        if (!isExpanded && dy < -UiHelper.dp(ChooserActivity.this, 28)) {
                            setExpanded(true);
                        } else if (isExpanded && dy > UiHelper.dp(ChooserActivity.this, 48)) {
                            setExpanded(false);
                        }
                    }
                    return true;
                }
                if (!isExpanded) {
                    return true;
                }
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
        sheet.addView(gridScrollView);
    }

    private void buildOpenWithHorizontalSetsSection() {
        sheet.addView(statusLabel);

        openPagerScroll = new HorizontalScrollView(this);
        openPagerScroll.setHorizontalScrollBarEnabled(false);
        openPagerScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        openPagerScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        openPagesContainer = new LinearLayout(this);
        openPagesContainer.setOrientation(LinearLayout.HORIZONTAL);
        openPagerScroll.addView(openPagesContainer);

        // Snap cleanly to horizontal sets on finger release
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

        // Page indicator dots for horizontal sets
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

    private void attachSheetDragListener(View dragZone) {
        dragZone.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragStartY = event.getRawY();
                    dragHandled = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dy = event.getRawY() - dragStartY;
                    if (Math.abs(dy) > touchSlop) {
                        dragHandled = true;
                    }
                    if (isShareMode && !isExpanded) {
                        sheet.setTranslationY(Math.max(-UiHelper.dp(this, 72), dy));
                    } else {
                        // In Open With mode (never expands) or Expanded Share mode, allow downward drag only
                        sheet.setTranslationY(Math.max(0f, dy));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    float totalDy = event.getRawY() - dragStartY;
                    sheet.animate().translationY(0f).setDuration(140).start();
                    int threshold = UiHelper.dp(this, 36);
                    if (isShareMode) {
                        if (!dragHandled) {
                            setExpanded(!isExpanded);
                        } else if (!isExpanded && totalDy < -threshold) {
                            setExpanded(true);
                        } else if (isExpanded && totalDy > threshold) {
                            setExpanded(false);
                        } else if (!isExpanded && totalDy > UiHelper.dp(this, 64)) {
                            finishClean();
                        }
                    } else {
                        // Open With: swipe down dismisses; never expands
                        if (totalDy > UiHelper.dp(this, 56)) {
                            finishClean();
                        }
                    }
                    return true;
            }
            return false;
        });
    }

    private void setExpanded(boolean expanded) {
        if (!isShareMode) return;
        if (this.isExpanded == expanded) return;
        this.isExpanded = expanded;
        AutoTransition transition = new AutoTransition();
        transition.setDuration(180);
        TransitionManager.beginDelayedTransition(rootLayout, transition);
        applySheetState(true);
    }

    private void applySheetState(boolean updateGridHeight) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int align = prefs.getThumbAlignment();

        if (isShareMode && isExpanded) {
            FrameLayout.LayoutParams fullLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            fullLp.setMargins(0, UiHelper.dp(this, 4), 0, 0);
            fullLp.gravity = Gravity.TOP;
            sheet.setLayoutParams(fullLp);
            sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 14));
            if (expandToggleBtn != null) expandToggleBtn.setText("▼ 3 Rows");

            if (gridScrollView != null) {
                gridScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
                gridScrollView.setVerticalScrollBarEnabled(true);
            }
        } else {
            int sheetWidth = (align == Prefs.ALIGN_FULL)
                    ? ViewGroup.LayoutParams.MATCH_PARENT
                    : (int) (screenW * 0.84f);
            FrameLayout.LayoutParams colLp = new FrameLayout.LayoutParams(
                    sheetWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
            int sideMargin = UiHelper.dp(this, 8);
            int bottomMargin = UiHelper.dp(this, Math.max(8, prefs.getBottomOffsetDp()));
            colLp.setMargins(sideMargin, UiHelper.dp(this, 24), sideMargin, bottomMargin);

            if (align == Prefs.ALIGN_RIGHT_THUMB) {
                colLp.gravity = Gravity.BOTTOM | Gravity.END;
            } else if (align == Prefs.ALIGN_LEFT_THUMB) {
                colLp.gravity = Gravity.BOTTOM | Gravity.START;
            } else {
                colLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            }
            sheet.setLayoutParams(colLp);
            sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 22));
            if (expandToggleBtn != null) expandToggleBtn.setText("▲ Full");

            if (gridScrollView != null) {
                gridScrollView.scrollTo(0, 0);
                gridScrollView.setVerticalScrollBarEnabled(false);
                if (updateGridHeight) {
                    applyCollapsedRowHeight();
                }
            }
        }
    }

    private void applyCollapsedRowHeight() {
        if (!isShareMode || isExpanded || gridScrollView == null) return;
        int cols = Math.max(1, prefs.getGridColumns());
        int totalRows = (currentTargets.size() + cols - 1) / cols;
        int maxRows = prefs.getCollapsedRows();

        if (totalRows <= 0) {
            gridScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }

        int visibleRows = Math.min(totalRows, maxRows);
        int estRowHeight = estimateSingleRowHeightPx();
        if (appGrid != null && appGrid.getChildCount() > 0 && appGrid.getChildAt(0).getHeight() > 0) {
            estRowHeight = appGrid.getChildAt(0).getHeight();
        }

        int targetH = estRowHeight * visibleRows;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int maxAllowed = (int) (dm.heightPixels * 0.52f);
        targetH = Math.min(targetH, maxAllowed);

        gridScrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, targetH));
    }

    private int estimateSingleRowHeightPx() {
        int iconPx = UiHelper.dp(this, prefs.getIconSizeDp());
        int spacingPx = UiHelper.dp(this, prefs.getIconSpacingDp());
        int labelPx = prefs.isShowLabels() ? UiHelper.dp(this, 20) : 0;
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

        // 1. Saved frequent contacts (filtered by All / WA / WA Biz)
        List<WhatsAppContact> contacts = prefs.getWhatsAppContacts();
        if (prefs.isWaSortByFrequency()) {
            Collections.sort(contacts, (a, b) -> Integer.compare(b.shareCount, a.shareCount));
        }
        for (WhatsAppContact c : contacts) {
            if (waFilterMode == Prefs.WA_FILTER_PERSONAL && c.useBusiness) continue;
            if (waFilterMode == Prefs.WA_FILTER_BUSINESS && !c.useBusiness) continue;
            waContactsRow.addView(createContactChip(c, avatarSize, itemPad));
        }

        // 2. Always-visible direct WhatsApp & WhatsApp Business quick-share buttons
        if (waFilterMode == Prefs.WA_FILTER_ALL || waFilterMode == Prefs.WA_FILTER_PERSONAL) {
            waContactsRow.addView(createWhatsAppAppChip(false, avatarSize, itemPad));
        }
        if (waFilterMode == Prefs.WA_FILTER_ALL || waFilterMode == Prefs.WA_FILTER_BUSINESS) {
            waContactsRow.addView(createWhatsAppAppChip(true, avatarSize, itemPad));
        }

        // 3. Show Sync shortcut only if WhatsApp notification sync isn't enabled yet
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
        Bitmap bmp = avatarFile.exists() ? BitmapFactory.decodeFile(avatarFile.getAbsolutePath()) : null;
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

        android.graphics.drawable.Drawable appIcon = null;
        try {
            appIcon = getPackageManager().getApplicationIcon(pkg);
        } catch (Exception ignored) {}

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
        executor.execute(() -> {
            List<TargetApp> targets = IntentForwarder.resolveTargets(this, incomingIntent, isShareMode, false);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                currentTargets = targets;
                renderTargets();
            });
        });
    }

    private void renderTargets() {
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
        appGrid.post(this::applyCollapsedRowHeight);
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

        // Refine page widths once HorizontalScrollView finishes measuring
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
        glp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        cell.setLayoutParams(glp);

        FrameLayout iconFrame = new FrameLayout(this);
        iconFrame.setLayoutParams(new LinearLayout.LayoutParams(
                iconPx + UiHelper.dp(this, 6), iconPx + UiHelper.dp(this, 6)));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(app.icon);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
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
                prefs.setOpenDefault(IntentForwarder.getOpenTypeKey(incomingIntent), app.getKey());
            }
            if (IntentForwarder.launchTarget(this, incomingIntent, app.packageName, app.activityName)) {
                finishClean();
            }
        });

        cell.setOnLongClickListener(v -> {
            showQuickArrangeDialog(app, position);
            return true;
        });

        return cell;
    }

    private void showQuickArrangeDialog(TargetApp app, int position) {
        String[] options = new String[]{
                app.pinned ? "Unpin" : "Pin to Top",
                "Move Earlier",
                "Move Later",
                "Hide from Menu",
                "App Info"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(app.label)
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        Set<String> pinned = prefs.getPinnedApps(isShareMode);
                        if (app.pinned) pinned.remove(app.getKey());
                        else pinned.add(app.getKey());
                        prefs.setPinnedApps(isShareMode, pinned);
                        loadTargetsAsync();
                    } else if (which == 1 && position > 0) {
                        swapAndSaveOrder(position, position - 1);
                    } else if (which == 2 && position < currentTargets.size() - 1) {
                        swapAndSaveOrder(position, position + 1);
                    } else if (which == 3) {
                        Set<String> hidden = prefs.getHiddenApps(isShareMode);
                        hidden.add(app.getKey());
                        prefs.setHiddenApps(isShareMode, hidden);
                        Toast.makeText(this, "Hidden " + app.label, Toast.LENGTH_SHORT).show();
                        loadTargetsAsync();
                    } else if (which == 4) {
                        Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + app.packageName));
                        info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(info);
                        finishClean();
                    }
                })
                .show();
    }

    private void swapAndSaveOrder(int from, int to) {
        Collections.swap(currentTargets, from, to);
        List<String> keys = new ArrayList<>();
        for (TargetApp t : currentTargets) keys.add(t.getKey());
        prefs.setAppOrder(isShareMode, keys);
        renderTargets();
    }

    private void finishClean() {
        finishAndRemoveTask();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
