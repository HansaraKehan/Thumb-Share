package com.hansara.thumbshare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.text.InputType;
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

import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PICK_CONTACT = 1001;
    private Prefs prefs;
    private boolean pendingPickIsBusiness = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        buildUi();
    }

    private void buildUi() {
        int accent = prefs.getAccentColor();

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

        // WhatsApp & WhatsApp Business Frequent Contacts Card
        LinearLayout waCard = UiHelper.makeCard(this);
        waCard.addView(UiHelper.makeSectionTitle(this, "WhatsApp & WA Business Frequent Contacts", UiHelper.WA_GREEN));

        // Direct pick buttons differentiated for WA vs WA Business
        LinearLayout waPickRow = new LinearLayout(this);
        waPickRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView pickWaBtn = UiHelper.makeChipButton(this, "+ Pick WA", UiHelper.WA_GREEN_BG, UiHelper.WA_GREEN);
        TextView pickBizBtn = UiHelper.makeChipButton(this, "+ Pick WA Biz", UiHelper.WA_BIZ_BG, UiHelper.WA_BIZ_AMBER);
        TextView addManualBtn = UiHelper.makeChipButton(this, "+ Manual", UiHelper.BG_ELEVATED, UiHelper.TEXT_PRIMARY);

        LinearLayout.LayoutParams wLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wLp1.rightMargin = UiHelper.dp(this, 5);
        pickWaBtn.setLayoutParams(wLp1);

        LinearLayout.LayoutParams wLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wLp2.rightMargin = UiHelper.dp(this, 5);
        pickBizBtn.setLayoutParams(wLp2);

        LinearLayout.LayoutParams wLp3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        addManualBtn.setLayoutParams(wLp3);

        pickWaBtn.setOnClickListener(v -> launchContactPicker(false));
        pickBizBtn.setOnClickListener(v -> launchContactPicker(true));
        addManualBtn.setOnClickListener(v -> showContactEditorDialog(null, "", "", false));

        waPickRow.addView(pickWaBtn);
        waPickRow.addView(pickBizBtn);
        waPickRow.addView(addManualBtn);
        waCard.addView(waPickRow);

        // List existing WhatsApp & WA Business contacts with clear visual badges
        List<WhatsAppContact> waContacts = prefs.getWhatsAppContacts();
        if (waContacts.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No contacts added yet. WhatsApp contacts show a green [WA] badge; WhatsApp Business contacts show an amber [B] badge.");
            empty.setTextColor(UiHelper.TEXT_SECONDARY);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(0, UiHelper.dp(this, 10), 0, UiHelper.dp(this, 4));
            waCard.addView(empty);
        } else {
            for (int i = 0; i < waContacts.size(); i++) {
                final int idx = i;
                final WhatsAppContact c = waContacts.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, UiHelper.dp(this, 8), 0, UiHelper.dp(this, 4));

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
                nm.setText(c.name);
                nm.setTextColor(UiHelper.TEXT_PRIMARY);
                nm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                nameLine.addView(nm);
                info.addView(nameLine);

                TextView ph = new TextView(this);
                ph.setText("+" + c.getCleanDigits() + " · " + c.shareCount + " shares");
                ph.setTextColor(UiHelper.TEXT_SECONDARY);
                ph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                ph.setPadding(0, UiHelper.dp(this, 2), 0, 0);
                info.addView(ph);
                info.setOnClickListener(v -> showContactEditorDialog(c, c.name, c.phone, c.useBusiness));
                row.addView(info);

                if (idx > 0) {
                    TextView up = makeSmallAction("▲", UiHelper.TEXT_PRIMARY);
                    up.setOnClickListener(v -> {
                        Collections.swap(waContacts, idx, idx - 1);
                        prefs.saveWhatsAppContacts(waContacts);
                        buildUi();
                    });
                    row.addView(up);
                }

                TextView del = makeSmallAction("✕", UiHelper.DANGER_RED);
                del.setOnClickListener(v -> {
                    waContacts.remove(idx);
                    prefs.saveWhatsAppContacts(waContacts);
                    buildUi();
                });
                row.addView(del);

                waCard.addView(row);
            }
        }

        waCard.addView(UiHelper.makeDivider(this));
        waCard.addView(makeSwitchRow("Auto-sort contacts by most frequent", prefs.isWaSortByFrequency(),
                checked -> prefs.setWaSortByFrequency(checked)));
        waCard.addView(makeSwitchRow("WhatsApp bar at bottom (thumb zone)", prefs.getWaBarPosition() == Prefs.WA_POS_BOTTOM,
                checked -> prefs.setWaBarPosition(checked ? Prefs.WA_POS_BOTTOM : Prefs.WA_POS_TOP)));
        waCard.addView(makeSwitchRow("Use direct wa.me link for text shares", prefs.isWaTextUseLink(),
                checked -> prefs.setWaTextUseLink(checked)));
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
        layoutCard.addView(makeSliderRow("Max Sheet Height", prefs.getSheetHeightPercent(), 35, 80, "%",
                val -> prefs.setSheetHeightPercent(val)));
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

    private void launchContactPicker(boolean isBusiness) {
        pendingPickIsBusiness = isBusiness;
        try {
            Intent pick = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
            startActivityForResult(pick, REQ_PICK_CONTACT);
        } catch (Exception e) {
            Toast.makeText(this, "Contacts picker unavailable; use Manual", Toast.LENGTH_SHORT).show();
        }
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

    private void showContactEditorDialog(WhatsAppContact existing, String initName, String initPhone, boolean initBusiness) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = UiHelper.dp(this, 18);
        box.setPadding(p, p, p, p);

        // App selector pills: WhatsApp vs WhatsApp Business
        final boolean[] isBiz = new boolean[]{initBusiness};
        LinearLayout appToggleRow = new LinearLayout(this);
        appToggleRow.setOrientation(LinearLayout.HORIZONTAL);
        appToggleRow.setPadding(0, 0, 0, UiHelper.dp(this, 12));

        TextView waOpt = UiHelper.makeChipButton(this, "WhatsApp", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        TextView bizOpt = UiHelper.makeChipButton(this, "WA Business", UiHelper.BG_ELEVATED, UiHelper.TEXT_SECONDARY);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = UiHelper.dp(this, 6);
        waOpt.setLayoutParams(lp1);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = UiHelper.dp(this, 6);
        bizOpt.setLayoutParams(lp2);

        Runnable refreshToggle = () -> {
            if (isBiz[0]) {
                bizOpt.setBackground(UiHelper.roundRect(UiHelper.WA_BIZ_AMBER, 16, UiHelper.WA_BIZ_AMBER, 1, this));
                bizOpt.setTextColor(Color.parseColor("#121212"));
                waOpt.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 16, UiHelper.BORDER_SUBTLE, 1, this));
                waOpt.setTextColor(UiHelper.TEXT_SECONDARY);
            } else {
                waOpt.setBackground(UiHelper.roundRect(UiHelper.WA_GREEN, 16, UiHelper.WA_GREEN, 1, this));
                waOpt.setTextColor(Color.parseColor("#121212"));
                bizOpt.setBackground(UiHelper.roundRect(UiHelper.BG_ELEVATED, 16, UiHelper.BORDER_SUBTLE, 1, this));
                bizOpt.setTextColor(UiHelper.TEXT_SECONDARY);
            }
        };
        waOpt.setOnClickListener(v -> { isBiz[0] = false; refreshToggle.run(); });
        bizOpt.setOnClickListener(v -> { isBiz[0] = true; refreshToggle.run(); });
        refreshToggle.run();

        appToggleRow.addView(waOpt);
        appToggleRow.addView(bizOpt);
        box.addView(appToggleRow);

        EditText nameEt = new EditText(this);
        nameEt.setHint("Contact name");
        nameEt.setText(initName);
        nameEt.setTextColor(UiHelper.TEXT_PRIMARY);
        nameEt.setHintTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(nameEt);

        EditText phoneEt = new EditText(this);
        phoneEt.setHint("Phone with country code (e.g. 94771234567)");
        phoneEt.setInputType(InputType.TYPE_CLASS_PHONE);
        phoneEt.setText(initPhone);
        phoneEt.setTextColor(UiHelper.TEXT_PRIMARY);
        phoneEt.setHintTextColor(UiHelper.TEXT_SECONDARY);
        box.addView(phoneEt);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(existing == null ? "Add Direct Contact" : "Edit Direct Contact")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String n = nameEt.getText().toString().trim();
                    String ph = phoneEt.getText().toString().trim();
                    if (n.isEmpty() || ph.isEmpty()) {
                        Toast.makeText(this, "Name and phone number are required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    List<WhatsAppContact> list = prefs.getWhatsAppContacts();
                    if (existing != null) {
                        for (WhatsAppContact item : list) {
                            if (item.id.equals(existing.id)) {
                                item.name = n;
                                item.phone = ph;
                                item.useBusiness = isBiz[0];
                                break;
                            }
                        }
                    } else {
                        list.add(new WhatsAppContact(
                                String.valueOf(System.currentTimeMillis()), n, ph, isBiz[0], 0));
                    }
                    prefs.saveWhatsAppContacts(list);
                    buildUi();
                })
                .setNegativeButton("Cancel", null)
                .show();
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
        if (requestCode == REQ_PICK_CONTACT && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            String[] proj = new String[]{
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
            };
            try (Cursor c = getContentResolver().query(uri, proj, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String name = c.getString(0);
                    String number = c.getString(1);
                    showContactEditorDialog(null, name != null ? name : "", number != null ? number : "", pendingPickIsBusiness);
                }
            } catch (Exception e) {
                Toast.makeText(this, "Could not read contact: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }
}
