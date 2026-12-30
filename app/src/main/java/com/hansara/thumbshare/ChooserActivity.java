package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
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
    private int waFilterMode;
    private ExecutorService executor;
    private Handler mainHandler;

    private GridLayout appGrid;
    private TextView statusLabel;
    private LinearLayout waContainer;
    private LinearLayout waContactsRow;
    private TextView filterAllBtn;
    private TextView filterWaBtn;
    private TextView filterBizBtn;
    private TextView justOnceBtn;
    private TextView alwaysBtn;
    private List<TargetApp> currentTargets = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        waFilterMode = prefs.getWaFilterMode();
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
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenH = dm.heightPixels;
        int screenW = dm.widthPixels;
        int maxSheetH = (int) (screenH * (prefs.getSheetHeightPercent() / 100f));

        // Full-screen translucent scrim; tapping outside dismisses
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.TRANSPARENT);
        root.setOnClickListener(v -> finishClean());

        // Bottom sheet container anchored to thumb zone
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiHelper.sheetBg(this, UiHelper.BG_SURFACE, 22));
        sheet.setClickable(true);
        int padH = UiHelper.dp(this, 14);
        int padV = UiHelper.dp(this, 12);
        sheet.setPadding(padH, padV, padH, padV);

        int align = prefs.getThumbAlignment();
        int sheetWidth = (align == Prefs.ALIGN_FULL)
                ? ViewGroup.LayoutParams.MATCH_PARENT
                : (int) (screenW * 0.84f);

        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                sheetWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        int sideMargin = UiHelper.dp(this, 8);
        int bottomMargin = UiHelper.dp(this, Math.max(8, prefs.getBottomOffsetDp()));
        sheetLp.setMargins(sideMargin, UiHelper.dp(this, 24), sideMargin, bottomMargin);

        if (align == Prefs.ALIGN_RIGHT_THUMB) {
            sheetLp.gravity = Gravity.BOTTOM | Gravity.END;
        } else if (align == Prefs.ALIGN_LEFT_THUMB) {
            sheetLp.gravity = Gravity.BOTTOM | Gravity.START;
        } else {
            sheetLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        }
        sheet.setLayoutParams(sheetLp);

        // Drag handle pill
        View handle = new View(this);
        handle.setBackground(UiHelper.roundRect(Color.parseColor("#4A4A4A"), 4, 0, 0, this));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                UiHelper.dp(this, 36), UiHelper.dp(this, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = UiHelper.dp(this, 10);
        handle.setLayoutParams(handleLp);
        handle.setOnClickListener(v -> finishClean());
        sheet.addView(handle);

        // Compact header: Mode + Intent summary + Customize button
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

        TextView settingsBtn = UiHelper.makeChipButton(this, "Customize", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        settingsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        settingsBtn.setOnClickListener(v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            finishClean();
        });
        header.addView(settingsBtn);
        sheet.addView(header);

        // WhatsApp & WA Business frequent contacts bar
        waContainer = buildWhatsAppStrip();
        if (prefs.getWaBarPosition() == Prefs.WA_POS_TOP && waContainer != null) {
            sheet.addView(waContainer);
            sheet.addView(UiHelper.makeDivider(this));
        }

        // Scrollable App Grid (capped to thumb-zone height)
        ScrollView scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        int reservedH = UiHelper.dp(this, waContainer != null ? 195 : 110);
        int gridMaxH = Math.max(UiHelper.dp(this, 140), maxSheetH - reservedH);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout gridWrap = new LinearLayout(this);
        gridWrap.setOrientation(LinearLayout.VERTICAL);

        statusLabel = new TextView(this);
        statusLabel.setText("Loading apps…");
        statusLabel.setTextColor(UiHelper.TEXT_SECONDARY);
        statusLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusLabel.setGravity(Gravity.CENTER);
        statusLabel.setPadding(0, UiHelper.dp(this, 24), 0, UiHelper.dp(this, 24));
        gridWrap.addView(statusLabel);

        appGrid = new GridLayout(this);
        appGrid.setColumnCount(prefs.getGridColumns());
        appGrid.setUseDefaultMargins(false);
        gridWrap.addView(appGrid);

        scrollView.addView(gridWrap);
        scrollView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            if (v.getHeight() > gridMaxH) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp.height != gridMaxH) {
                    lp.height = gridMaxH;
                    v.setLayoutParams(lp);
                }
            }
        });
        sheet.addView(scrollView);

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

        root.addView(sheet);
        setContentView(root);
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
        List<WhatsAppContact> allContacts = prefs.getWhatsAppContacts();
        if (allContacts.isEmpty()) {
            if (!isShareMode) return null;
            LinearLayout emptyRow = new LinearLayout(this);
            emptyRow.setOrientation(LinearLayout.HORIZONTAL);
            emptyRow.setGravity(Gravity.CENTER_VERTICAL);
            emptyRow.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 4), UiHelper.dp(this, 4), UiHelper.dp(this, 2));

            TextView hint = new TextView(this);
            hint.setText("WhatsApp / WA Business Direct: Add frequent contacts in Customize");
            hint.setTextColor(UiHelper.TEXT_SECONDARY);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            hint.setOnClickListener(v -> {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                finishClean();
            });
            emptyRow.addView(hint);
            return emptyRow;
        }

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        // Header row with inline filter pills (All / WA / WA Biz)
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(UiHelper.dp(this, 2), 0, UiHelper.dp(this, 2), UiHelper.dp(this, 6));

        TextView label = new TextView(this);
        label.setText("DIRECT SHARE");
        label.setTextColor(UiHelper.TEXT_SECONDARY);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        label.setLetterSpacing(0.1f);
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

        List<WhatsAppContact> contacts = prefs.getWhatsAppContacts();
        if (prefs.isWaSortByFrequency()) {
            Collections.sort(contacts, (a, b) -> Integer.compare(b.shareCount, a.shareCount));
        }

        List<WhatsAppContact> filtered = new ArrayList<>();
        for (WhatsAppContact c : contacts) {
            if (waFilterMode == Prefs.WA_FILTER_PERSONAL && c.useBusiness) continue;
            if (waFilterMode == Prefs.WA_FILTER_BUSINESS && !c.useBusiness) continue;
            filtered.add(c);
        }

        if (filtered.isEmpty()) {
            TextView empty = new TextView(this);
            String label = waFilterMode == Prefs.WA_FILTER_BUSINESS ? "WhatsApp Business" : "WhatsApp";
            empty.setText("No " + label + " contacts saved yet");
            empty.setTextColor(UiHelper.TEXT_SECONDARY);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 10), UiHelper.dp(this, 4), UiHelper.dp(this, 10));
            waContactsRow.addView(empty);
            return;
        }

        int avatarSize = UiHelper.dp(this, Math.max(42, Math.min(56, prefs.getIconSizeDp())));
        int itemPad = UiHelper.dp(this, 6);

        for (WhatsAppContact c : filtered) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(itemPad, UiHelper.dp(this, 2), itemPad, UiHelper.dp(this, 2));

            // Avatar container with bottom-right WA / B badge
            FrameLayout avWrap = new FrameLayout(this);
            int wrapSize = avatarSize + UiHelper.dp(this, 6);
            avWrap.setLayoutParams(new LinearLayout.LayoutParams(wrapSize, wrapSize));

            int ringColor = c.useBusiness ? UiHelper.WA_BIZ_AMBER : UiHelper.WA_GREEN;
            int fillColor = c.useBusiness ? UiHelper.WA_BIZ_BG : UiHelper.WA_GREEN_BG;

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

            // High-contrast corner badge: "B" (amber) for WA Business vs "WA" (green) for WhatsApp
            TextView cornerBadge = new TextView(this);
            cornerBadge.setText(c.useBusiness ? "B" : "WA");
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

            // Long-press allows one-tap sending via the alternate WhatsApp app (WA <-> WA Business)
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

            waContactsRow.addView(item);
        }
    }

    private void loadTargetsAsync() {
        executor.execute(() -> {
            List<TargetApp> targets = IntentForwarder.resolveTargets(this, incomingIntent, isShareMode, false);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                currentTargets = targets;
                renderGrid();
            });
        });
    }

    private void renderGrid() {
        appGrid.removeAllViews();
        int cols = prefs.getGridColumns();
        appGrid.setColumnCount(cols);

        if (currentTargets.isEmpty()) {
            statusLabel.setText("No matching apps found");
            statusLabel.setVisibility(View.VISIBLE);
            return;
        }
        statusLabel.setVisibility(View.GONE);

        int iconPx = UiHelper.dp(this, prefs.getIconSizeDp());
        int spacingPx = UiHelper.dp(this, prefs.getIconSpacingDp());
        boolean showLabels = prefs.isShowLabels();
        int accent = prefs.getAccentColor();

        for (int idx = 0; idx < currentTargets.size(); idx++) {
            final int position = idx;
            final TargetApp app = currentTargets.get(idx);

            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(spacingPx / 2, spacingPx, spacingPx / 2, spacingPx);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            glp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            cell.setLayoutParams(glp);

            FrameLayout iconFrame = new FrameLayout(this);
            LinearLayout.LayoutParams ifLp = new LinearLayout.LayoutParams(
                    iconPx + UiHelper.dp(this, 6), iconPx + UiHelper.dp(this, 6));
            iconFrame.setLayoutParams(ifLp);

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

            appGrid.addView(cell);
        }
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
        renderGrid();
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
