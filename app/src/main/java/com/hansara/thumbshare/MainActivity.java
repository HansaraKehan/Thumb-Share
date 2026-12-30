package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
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
    private static final int REQ_ROLE_BROWSER = 1002;
    private Prefs prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        buildUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        buildUi();
    }

    private boolean isDefaultLinkOpener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                return rm.isRoleHeld(RoleManager.ROLE_BROWSER);
            }
        }
        Intent test = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
        ResolveInfo ri = getPackageManager().resolveActivity(test, PackageManager.MATCH_DEFAULT_ONLY);
        return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    }

    private void requestDefaultOpenWithMenu() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager rm = (RoleManager) getSystemService(ROLE_SERVICE);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                if (rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                    Toast.makeText(this, "ThumbShare is already your default Open With menu", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    Intent intent = rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER);
                    startActivityForResult(intent, REQ_ROLE_BROWSER);
                    return;
                } catch (Exception ignored) {
                }
            }
        }
        openDefaultAppsSettings();
    }

    private void openDefaultAppsSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception e) {
            try {
                Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(details);
            } catch (Exception ignored) {
                Toast.makeText(this, "Open Android Settings > Apps > Default apps", Toast.LENGTH_LONG).show();
            }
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

    private void triggerSystemShareSheet() {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, "Pin ThumbShare in your Share menu for 1-tap access");
        startActivity(Intent.createChooser(share, "Select or Long-Press ThumbShare to Pin"));
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();
        boolean isDefault = isDefaultLinkOpener();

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

        // Set as Default Menu Card
        LinearLayout setupCard = UiHelper.makeCard(this);
        setupCard.addView(UiHelper.makeSectionTitle(this, "Activate as Default Menu", accent));

        TextView statusTv = new TextView(this);
        statusTv.setText(isDefault
                ? "Open With Menu: Active (set as default link handler)"
                : "Open With Menu: Not set yet — tap below to prompt Android to set ThumbShare as default.");
        statusTv.setTextColor(isDefault ? UiHelper.WA_GREEN : UiHelper.TEXT_SECONDARY);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusTv.setPadding(0, 0, 0, UiHelper.dp(this, 10));
        setupCard.addView(statusTv);

        TextView setDefaultBtn = UiHelper.makeChipButton(
                this,
                isDefault ? "Default Open With Menu Active ✓" : "Set as Default Open With Menu",
                isDefault ? UiHelper.WA_GREEN_BG : accent,
                isDefault ? UiHelper.WA_GREEN : Color.WHITE
        );
        setDefaultBtn.setOnClickListener(v -> requestDefaultOpenWithMenu());
        setupCard.addView(setDefaultBtn);

        LinearLayout sysRow = new LinearLayout(this);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srLp.topMargin = UiHelper.dp(this, 8);
        sysRow.setLayoutParams(srLp);

        TextView pinShareBtn = UiHelper.makeChipButton(this, "Pin in Share Menu", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);
        TextView sysDefaultBtn = UiHelper.makeChipButton(this, "System Defaults", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);

        LinearLayout.LayoutParams sLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp1.rightMargin = UiHelper.dp(this, 6);
        pinShareBtn.setLayoutParams(sLp1);

        LinearLayout.LayoutParams sLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp2.leftMargin = UiHelper.dp(this, 6);
        sysDefaultBtn.setLayoutParams(sLp2);

        pinShareBtn.setOnClickListener(v -> triggerSystemShareSheet());
        sysDefaultBtn.setOnClickListener(v -> openDefaultAppsSettings());

        sysRow.addView(pinShareBtn);
        sysRow.addView(sysDefaultBtn);
        setupCard.addView(sysRow);
        root.addView(setupCard);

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
            i.setData(Uri.parse("https://github.com"));
            i.putExtra("thumbshare_force_chooser", true);
            startActivity(i);
        });

        testRow.addView(testShare);
        testRow.addView(testOpen);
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
        quickCard.addView(clearDefaultsBtn);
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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_ROLE_BROWSER) {
            buildUi();
            if (isDefaultLinkOpener()) {
                Toast.makeText(this, "ThumbShare set as your default Open With menu!", Toast.LENGTH_SHORT).show();
            }
        }
    }
}
