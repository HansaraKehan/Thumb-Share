package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {
    private Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        AppIconCache.prewarmShareCache(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildUi();
    }

    private boolean isDefaultShareChooser() {
        Intent test = new Intent(Intent.ACTION_CHOOSER);
        Intent inner = new Intent(Intent.ACTION_SEND);
        inner.setType("text/plain");
        test.putExtra(Intent.EXTRA_INTENT, inner);
        ResolveInfo ri = getPackageManager().resolveActivity(test, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private void requestDefaultShareMenu() {
        Intent inner = new Intent(Intent.ACTION_SEND);
        inner.setType("text/plain");
        inner.putExtra(Intent.EXTRA_TEXT, "ThumbShare default share menu check");
        Intent chooser = Intent.createChooser(inner, "Select ThumbShare → Always");
        startActivity(chooser);
    }

    private void openAppDefaultsSettings() {
        try {
            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(details);
        } catch (Exception e) {
            Toast.makeText(this, "Open Android Settings > Apps > ThumbShare > Set as default", Toast.LENGTH_LONG).show();
        }
    }

    private static class FileTypeSpec {
        final String label;
        final String mime;
        final String fileName;
        FileTypeSpec(String label, String mime, String fileName) {
            this.label = label;
            this.mime = mime;
            this.fileName = fileName;
        }
    }

    private static final FileTypeSpec[] OPEN_FILE_TYPES = new FileTypeSpec[]{
            new FileTypeSpec("PDF", "application/pdf", "sample.pdf"),
            new FileTypeSpec("Images", "image/jpeg", "sample.jpg"),
            new FileTypeSpec("Videos", "video/mp4", "sample.mp4"),
            new FileTypeSpec("Audio", "audio/mpeg", "sample.mp3"),
            new FileTypeSpec("Text", "text/plain", "sample.txt"),
            new FileTypeSpec("Docs", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "sample.docx"),
            new FileTypeSpec("ZIP", "application/zip", "sample.zip")
    };

    private Intent buildContentViewProbeIntent(FileTypeSpec spec) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(DummyFileProvider.uriFor(spec.fileName), spec.mime);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }

    private boolean isOpenWithComponentEnabled() {
        try {
            ComponentName cn = new ComponentName(this, getPackageName() + ".OpenWithActivity");
            int state = getPackageManager().getComponentEnabledSetting(cn);
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) return false;
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return true;
        } catch (Exception ignored) {}
        return prefs.isOpenWithEnabled();
    }

    private void setOpenWithComponentEnabled(boolean enabled) {
        prefs.setOpenWithEnabled(enabled);
        try {
            ComponentName cn = new ComponentName(this, getPackageName() + ".OpenWithActivity");
            getPackageManager().setComponentEnabledSetting(
                    cn,
                    enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
            );
            Toast.makeText(this,
                    enabled ? "Open With menu enabled" : "Open With menu disabled (Share menu stays active)",
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not update Open With state: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private ResolveInfo resolveDefaultViewer(FileTypeSpec spec) {
        return getPackageManager().resolveActivity(
                buildContentViewProbeIntent(spec), PackageManager.MATCH_DEFAULT_ONLY);
    }

    private void triggerOpenWithForType(FileTypeSpec spec) {
        ResolveInfo current = resolveDefaultViewer(spec);
        if (current != null && current.activityInfo != null) {
            String pkg = current.activityInfo.packageName;
            if (getPackageName().equals(pkg)) {
                Toast.makeText(this, "ThumbShare is already default for " + spec.label + " ✓", Toast.LENGTH_SHORT).show();
                return;
            }
            // If another app (not Android ResolverActivity) holds the content:// default, open its info page to clear defaults
            boolean isSystemResolver = "android".equals(pkg)
                    || pkg.contains("resolver")
                    || pkg.contains("intentresolver")
                    || "com.android.internal.app".equals(pkg);
            if (!isSystemResolver) {
                CharSequence appLbl = current.loadLabel(getPackageManager());
                Toast.makeText(this,
                        spec.label + " is currently set to " + appLbl + ". Tap 'Set as default' → 'Clear defaults', then come back and tap " + spec.label + " again.",
                        Toast.LENGTH_LONG).show();
                try {
                    Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + pkg));
                    startActivity(details);
                    return;
                } catch (Exception ignored) {}
            }
        }
        // Fire real content:// ACTION_VIEW so Android shows "Open with → ThumbShare → Always"
        try {
            startActivity(buildContentViewProbeIntent(spec));
        } catch (Exception e) {
            Toast.makeText(this, "Open any " + spec.label + " file in My Files and pick ThumbShare → Always", Toast.LENGTH_LONG).show();
        }
    }

    private boolean isNotificationListenerEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void openNotificationListenerSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings > Notifications > Notification access > ThumbShare", Toast.LENGTH_LONG).show();
        }
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();
        boolean isDefault = isDefaultShareChooser();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(UiHelper.BG_PRIMARY);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = UiHelper.dp(this, 16);
        root.setPadding(pad, pad, pad, UiHelper.dp(this, 32));

        // Header
        TextView appTitle = new TextView(this);
        appTitle.setText("ThumbShare");
        appTitle.setTextColor(UiHelper.TEXT_PRIMARY);
        appTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        root.addView(appTitle);

        TextView subtitle = new TextView(this);
        subtitle.setText("Lightweight dark Share & Open With menu");
        subtitle.setTextColor(UiHelper.TEXT_SECONDARY);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setPadding(0, UiHelper.dp(this, 2), 0, UiHelper.dp(this, 16));
        root.addView(subtitle);

        // Set as Default Share / Chooser Menu Card (uses ACTION_CHOOSER like Sharedr)
        LinearLayout setupCard = UiHelper.makeCard(this);
        setupCard.addView(UiHelper.makeSectionTitle(this, "Set as Default Share Menu", accent));

        TextView statusTv = new TextView(this);
        statusTv.setText(isDefault
                ? "Share Menu: Active (ThumbShare is set as your default Android chooser ✓)"
                : "Tap below, then choose ThumbShare → Always to replace the system Share & Open With menu.");
        statusTv.setTextColor(isDefault ? UiHelper.WA_GREEN : UiHelper.TEXT_SECONDARY);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusTv.setPadding(0, 0, 0, UiHelper.dp(this, 10));
        setupCard.addView(statusTv);

        TextView setDefaultBtn = UiHelper.makeChipButton(
                this,
                isDefault ? "Default Share Menu Active ✓" : "Set as Default Share Menu",
                isDefault ? UiHelper.WA_GREEN_BG : accent,
                isDefault ? UiHelper.WA_GREEN : Color.WHITE
        );
        setDefaultBtn.setOnClickListener(v -> requestDefaultShareMenu());
        setupCard.addView(setDefaultBtn);

        TextView appDefaultsBtn = UiHelper.makeChipButton(this, "Manage App Defaults (Clear / Reset)", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams adBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adBtnLp.topMargin = UiHelper.dp(this, 8);
        appDefaultsBtn.setLayoutParams(adBtnLp);
        appDefaultsBtn.setOnClickListener(v -> openAppDefaultsSettings());
        setupCard.addView(appDefaultsBtn);
        root.addView(setupCard);

        // Open With Menu card (with master Enable/Disable toggle + per-file-type chips)
        boolean openWithEnabled = isOpenWithComponentEnabled();
        LinearLayout openSetupCard = UiHelper.makeCard(this);

        LinearLayout openHeader = new LinearLayout(this);
        openHeader.setOrientation(LinearLayout.HORIZONTAL);
        openHeader.setGravity(Gravity.CENTER_VERTICAL);
        openHeader.setPadding(0, 0, 0, UiHelper.dp(this, 6));

        TextView openTitle = new TextView(this);
        openTitle.setText("OPEN WITH MENU");
        openTitle.setTextColor(accent);
        openTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        openTitle.setLetterSpacing(0.08f);
        openTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        openHeader.addView(openTitle);

        Switch openToggle = new Switch(this);
        openToggle.setChecked(openWithEnabled);
        openToggle.setOnCheckedChangeListener((btn, checked) -> {
            setOpenWithComponentEnabled(checked);
            buildUi();
        });
        openHeader.addView(openToggle);
        openSetupCard.addView(openHeader);

        TextView openHint = new TextView(this);
        openHint.setText(openWithEnabled
                ? "Android assigns 'Open With' per file type. Tap a type below to prompt 'ThumbShare → Always' (or clear the current default app first)."
                : "Open With is disabled. ThumbShare is hidden from Android 'Open with' dialogs while your Share menu remains active.");
        openHint.setTextColor(UiHelper.TEXT_SECONDARY);
        openHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        openHint.setPadding(0, 0, 0, openWithEnabled ? UiHelper.dp(this, 10) : 0);
        openSetupCard.addView(openHint);

        if (openWithEnabled) {
            LinearLayout currentRow = null;
            for (int i = 0; i < OPEN_FILE_TYPES.length; i++) {
                if (i % 3 == 0) {
                    currentRow = new LinearLayout(this);
                    currentRow.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) rLp.topMargin = UiHelper.dp(this, 6);
                    currentRow.setLayoutParams(rLp);
                    openSetupCard.addView(currentRow);
                }
                final FileTypeSpec spec = OPEN_FILE_TYPES[i];
                ResolveInfo ri = resolveDefaultViewer(spec);
                boolean active = ri != null && ri.activityInfo != null
                        && getPackageName().equals(ri.activityInfo.packageName);

                TextView chip = UiHelper.makeChipButton(
                        this,
                        active ? spec.label + " ✓" : spec.label,
                        active ? UiHelper.WA_GREEN_BG : UiHelper.BG_ELEVATED,
                        active ? UiHelper.WA_GREEN : UiHelper.TEXT_PRIMARY
                );
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i % 3 != 0) cLp.leftMargin = UiHelper.dp(this, 6);
                chip.setLayoutParams(cLp);
                chip.setOnClickListener(v -> triggerOpenWithForType(spec));
                currentRow.addView(chip);
            }
        }
        root.addView(openSetupCard);

        // Quick Test & Arrange Actions
        LinearLayout quickCard = UiHelper.makeCard(this);
        quickCard.addView(UiHelper.makeSectionTitle(this, "Quick Actions", accent));

        LinearLayout testRow = new LinearLayout(this);
        testRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView testShare = UiHelper.makeChipButton(this, "Test Share", accent, Color.WHITE);
        TextView testOpen = UiHelper.makeChipButton(this, "Test Open With", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);

        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpL.rightMargin = UiHelper.dp(this, 6);
        testShare.setLayoutParams(lpL);

        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpR.leftMargin = UiHelper.dp(this, 6);
        testOpen.setLayoutParams(lpR);

        testShare.setOnClickListener(v -> {
            Intent i = new Intent(this, ChooserActivity.class);
            i.setAction(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_TEXT, "Testing ThumbShare menu!");
            startActivity(i);
        });

        testOpen.setOnClickListener(v -> {
            Intent i = new Intent(this, ChooserActivity.class);
            i.setAction(Intent.ACTION_VIEW);
            i.setDataAndType(DummyFileProvider.uriFor("sample.pdf"), "application/pdf");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.putExtra("thumbshare_force_chooser", true);
            startActivity(i);
        });

        testRow.addView(testShare);
        if (openWithEnabled) {
            testRow.addView(testOpen);
        }
        quickCard.addView(testRow);

        TextView arrangeBtn = UiHelper.makeChipButton(this, "Arrange, Pin & Hide App Icons", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.topMargin = UiHelper.dp(this, 10);
        arrangeBtn.setLayoutParams(aLp);
        arrangeBtn.setOnClickListener(v -> startActivity(new Intent(this, ArrangeAppsActivity.class)));
        quickCard.addView(arrangeBtn);

        TextView clearDefaultsBtn = UiHelper.makeChipButton(this, "Clear Remembered 'Always' Open With Defaults", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.topMargin = UiHelper.dp(this, 8);
        clearDefaultsBtn.setLayoutParams(cLp);
        clearDefaultsBtn.setOnClickListener(v -> {
            prefs.clearAllOpenDefaults();
            Toast.makeText(this, "Cleared all remembered Open With defaults", Toast.LENGTH_SHORT).show();
        });
        if (openWithEnabled) {
            quickCard.addView(clearDefaultsBtn);
        }
        root.addView(quickCard);

        // WhatsApp & WhatsApp Business Auto-Sync Card (Zero manual contact selection)
        LinearLayout waCard = UiHelper.makeCard(this);
        waCard.addView(UiHelper.makeSectionTitle(this, "WhatsApp & WA Business Auto-Sync", UiHelper.WA_GREEN));

        boolean notifActive = isNotificationListenerEnabled();
        TextView autoDetectBtn = UiHelper.makeChipButton(
                this,
                notifActive ? "WhatsApp & WA Business Sync: Active ✓" : "Enable WhatsApp & WA Business Sync",
                notifActive ? UiHelper.WA_GREEN_BG : accent,
                notifActive ? UiHelper.WA_GREEN : Color.WHITE
        );
        LinearLayout.LayoutParams adLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adLp.bottomMargin = UiHelper.dp(this, 6);
        autoDetectBtn.setLayoutParams(adLp);
        autoDetectBtn.setOnClickListener(v -> openNotificationListenerSettings());
        waCard.addView(autoDetectBtn);

        TextView autoHint = new TextView(this);
        autoHint.setText(notifActive
                ? "Automatically syncs your frequent WhatsApp & WA Business chats, groups, and avatars directly from WhatsApp (no contact picking needed, no message text stored)."
                : "Grant Notification Access so ThumbShare can automatically detect your frequent WhatsApp & WA Business chats and groups directly from WhatsApp.");
        autoHint.setTextColor(UiHelper.TEXT_SECONDARY);
        autoHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        autoHint.setPadding(0, 0, 0, UiHelper.dp(this, 10));
        waCard.addView(autoHint);

        List<WhatsAppContact> waContacts = prefs.getWhatsAppContacts();
        if (prefs.isWaSortByFrequency()) {
            Collections.sort(waContacts, (a, b) -> Integer.compare(b.shareCount, a.shareCount));
        }
        if (waContacts.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No chats synced yet. Once Notification Access is enabled, active and incoming WhatsApp & WA Business chats and groups appear here automatically.");
            empty.setTextColor(UiHelper.TEXT_SECONDARY);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(0, UiHelper.dp(this, 4), 0, UiHelper.dp(this, 4));
            waCard.addView(empty);
        } else {
            for (int i = 0; i < waContacts.size(); i++) {
                final int idx = i;
                final WhatsAppContact c = waContacts.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, UiHelper.dp(this, 6), 0, UiHelper.dp(this, 4));

                LinearLayout info = new LinearLayout(this);
                info.setOrientation(LinearLayout.VERTICAL);
                info.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout nameLine = new LinearLayout(this);
                nameLine.setOrientation(LinearLayout.HORIZONTAL);
                nameLine.setGravity(Gravity.CENTER_VERTICAL);

                TextView badge = UiHelper.makeWaAppBadge(this, c.useBusiness);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                bLp.rightMargin = UiHelper.dp(this, 6);
                badge.setLayoutParams(bLp);
                nameLine.addView(badge);

                TextView nm = new TextView(this);
                nm.setText(c.name + (c.isGroup ? " [Group]" : ""));
                nm.setTextColor(UiHelper.TEXT_PRIMARY);
                nm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                nameLine.addView(nm);
                info.addView(nameLine);

                TextView ph = new TextView(this);
                ph.setText((c.isGroup ? "Group" : "Direct chat") + " · activity " + c.shareCount);
                ph.setTextColor(UiHelper.TEXT_SECONDARY);
                ph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                ph.setPadding(0, UiHelper.dp(this, 2), 0, 0);
                info.addView(ph);
                row.addView(info);

                TextView del = makeSmallAction("✕", UiHelper.DANGER_RED);
                del.setOnClickListener(v -> {
                    waContacts.remove(idx);
                    prefs.saveWhatsAppContacts(waContacts);
                    buildUi();
                });
                row.addView(del);

                waCard.addView(row);
            }

            TextView clearWaBtn = UiHelper.makeChipButton(this, "Clear Synced Chats & Groups", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.topMargin = UiHelper.dp(this, 8);
            clearWaBtn.setLayoutParams(clp);
            clearWaBtn.setOnClickListener(v -> {
                prefs.saveWhatsAppContacts(new ArrayList<>());
                buildUi();
            });
            waCard.addView(clearWaBtn);
        }

        waCard.addView(UiHelper.makeDivider(this));
        waCard.addView(makeSwitchRow("Auto-sort by most frequent", prefs.isWaSortByFrequency(),
                checked -> prefs.setWaSortByFrequency(checked)));
        waCard.addView(makeSwitchRow("WhatsApp / WA Biz bar above 3-row menu", prefs.getWaBarPosition() == Prefs.WA_POS_TOP,
                checked -> prefs.setWaBarPosition(checked ? Prefs.WA_POS_TOP : Prefs.WA_POS_BOTTOM)));
        root.addView(waCard);

        // Layout & Thumb Ergonomics Card
        LinearLayout layoutCard = UiHelper.makeCard(this);
        layoutCard.addView(UiHelper.makeSectionTitle(this, "Icon Size & Thumb Ergonomics", accent));

        layoutCard.addView(makeSliderRow("Icon Size", prefs.getIconSizeDp(), 36, 72, "dp",
                val -> prefs.setIconSizeDp(val)));
        layoutCard.addView(makeSliderRow("Grid Columns", prefs.getGridColumns(), 3, 7, " cols",
                val -> prefs.setGridColumns(val)));
        layoutCard.addView(makeSliderRow("Icon Spacing", prefs.getIconSpacingDp(), 4, 20, "dp",
                val -> prefs.setIconSpacingDp(val)));
        layoutCard.addView(makeSliderRow("Initial Rows (Pull Up for Full)", prefs.getCollapsedRows(), 2, 6, " rows",
                val -> prefs.setCollapsedRows(val)));
        layoutCard.addView(makeSliderRow("Bottom Thumb Lift", prefs.getBottomOffsetDp(), 0, 64, "dp",
                val -> prefs.setBottomOffsetDp(val)));

        layoutCard.addView(UiHelper.makeDivider(this));
        layoutCard.addView(makeSwitchRow("Show app labels under icons", prefs.isShowLabels(),
                checked -> prefs.setShowLabels(checked)));

        TextView alignLbl = new TextView(this);
        alignLbl.setText("Thumb Alignment");
        alignLbl.setTextColor(UiHelper.TEXT_PRIMARY);
        alignLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        alignLbl.setPadding(0, UiHelper.dp(this, 8), 0, UiHelper.dp(this, 8));
        layoutCard.addView(alignLbl);

        LinearLayout alignRow = new LinearLayout(this);
        alignRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] alignNames = {"Full Width", "Right Thumb", "Left Thumb"};
        int curAlign = prefs.getThumbAlignment();
        for (int i = 0; i < alignNames.length; i++) {
            final int mode = i;
            boolean sel = (curAlign == mode);
            TextView b = UiHelper.makeChipButton(this, alignNames[i],
                    sel ? accent : UiHelper.BG_ELEVATED,
                    sel ? Color.WHITE : UiHelper.TEXT_SECONDARY);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) blp.leftMargin = UiHelper.dp(this, 6);
            b.setLayoutParams(blp);
            b.setOnClickListener(v -> {
                prefs.setThumbAlignment(mode);
                buildUi();
            });
            alignRow.addView(b);
        }
        layoutCard.addView(alignRow);
        root.addView(layoutCard);

        // Accent Color Card (Permanent Charcoal Dark Mode)
        LinearLayout themeCard = UiHelper.makeCard(this);
        themeCard.addView(UiHelper.makeSectionTitle(this, "Permanent Dark Theme Accent", accent));

        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
        swatchRow.setPadding(0, UiHelper.dp(this, 4), 0, UiHelper.dp(this, 8));

        for (int color : UiHelper.ACCENT_PRESETS) {
            View dot = new View(this);
            boolean selected = (color == accent);
            dot.setBackground(UiHelper.circle(color, selected ? Color.WHITE : UiHelper.BORDER_SUBTLE, selected ? 3 : 1, this));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(UiHelper.dp(this, 34), UiHelper.dp(this, 34));
            dLp.rightMargin = UiHelper.dp(this, 10);
            dot.setLayoutParams(dLp);
            dot.setOnClickListener(v -> {
                prefs.setAccentColor(color);
                buildUi();
            });
            swatchRow.addView(dot);
        }

        TextView hexBtn = UiHelper.makeChipButton(this, "Custom Hex", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
        hexBtn.setOnClickListener(v -> showHexColorDialog());
        swatchRow.addView(hexBtn);

        themeCard.addView(swatchRow);
        root.addView(themeCard);

        scroll.addView(root);
        setContentView(scroll);
    }

    private TextView makeSmallAction(String text, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setPadding(UiHelper.dp(this, 10), UiHelper.dp(this, 6), UiHelper.dp(this, 10), UiHelper.dp(this, 6));
        tv.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 8, UiHelper.BORDER_SUBTLE, 1, this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = UiHelper.dp(this, 6);
        tv.setLayoutParams(lp);
        return tv;
    }

    private interface IntConsumer { void accept(int value); }
    private interface BoolConsumer { void accept(boolean value); }

    private LinearLayout makeSliderRow(String label, int currentVal, int min, int max, String unit, IntConsumer onChange) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, UiHelper.dp(this, 4), 0, UiHelper.dp(this, 8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextColor(UiHelper.TEXT_PRIMARY);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        lbl.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView valTv = new TextView(this);
        valTv.setText(currentVal + unit);
        valTv.setTextColor(prefs.getAccentColor());
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);

        top.addView(lbl);
        top.addView(valTv);
        wrap.addView(top);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        sb.setProgress(currentVal - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int v = min + progress;
                valTv.setText(v + unit);
                if (fromUser) onChange.accept(v);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        wrap.addView(sb);
        return wrap;
    }

    private LinearLayout makeSwitchRow(String label, boolean checked, BoolConsumer onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, UiHelper.dp(this, 6), 0, UiHelper.dp(this, 6));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(UiHelper.TEXT_PRIMARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> onToggle.accept(isChecked));

        row.addView(tv);
        row.addView(sw);
        return row;
    }

    private void showHexColorDialog() {
        EditText et = new EditText(this);
        et.setHint("#0D9488");
        et.setText(String.format("#%06X", (0xFFFFFF & prefs.getAccentColor())));
        et.setTextColor(UiHelper.TEXT_PRIMARY);
        et.setHintTextColor(UiHelper.TEXT_SECONDARY);
        int p = UiHelper.dp(this, 18);
        et.setPadding(p, p, p, p);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Custom Accent Hex")
                .setView(et)
                .setPositiveButton("Apply", (d, w) -> {
                    try {
                        int c = Color.parseColor(et.getText().toString().trim());
                        prefs.setAccentColor(c);
                        buildUi();
                    } catch (Exception e) {
                        Toast.makeText(this, "Invalid hex color (use #RRGGBB)", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

}
