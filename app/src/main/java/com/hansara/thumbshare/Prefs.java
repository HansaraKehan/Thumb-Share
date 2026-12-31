package com.hansara.thumbshare;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class Prefs {
    private static final String PREF_NAME = "thumbshare_prefs";

    public static final int ALIGN_FULL = 0;
    public static final int ALIGN_RIGHT_THUMB = 1;
    public static final int ALIGN_LEFT_THUMB = 2;

    public static final int WA_POS_BOTTOM = 0;
    public static final int WA_POS_TOP = 1;

    public static final int WA_FILTER_ALL = 0;
    public static final int WA_FILTER_PERSONAL = 1;
    public static final int WA_FILTER_BUSINESS = 2;

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        this.sp = ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // Accent color (default Teal #0D9488 — neutral charcoal theme)
    public int getAccentColor() {
        return sp.getInt("accent_color", Color.parseColor("#0D9488"));
    }

    public void setAccentColor(int color) {
        sp.edit().putInt("accent_color", color).apply();
    }

    // Icon size in dp (36..72, default 48)
    public int getIconSizeDp() {
        return sp.getInt("icon_size_dp", 48);
    }

    public void setIconSizeDp(int dp) {
        sp.edit().putInt("icon_size_dp", Math.max(36, Math.min(72, dp))).apply();
    }

    // Grid columns (3..7, default 4)
    public int getGridColumns() {
        return sp.getInt("grid_columns", 4);
    }

    public void setGridColumns(int cols) {
        sp.edit().putInt("grid_columns", Math.max(3, Math.min(7, cols))).apply();
    }

    // Vertical/horizontal cell padding in dp (4..20, default 10)
    public int getIconSpacingDp() {
        return sp.getInt("icon_spacing_dp", 10);
    }

    public void setIconSpacingDp(int dp) {
        sp.edit().putInt("icon_spacing_dp", Math.max(4, Math.min(20, dp))).apply();
    }

    // Initial collapsed rows shown in thumb zone (2..6, default 3)
    public int getCollapsedRows() {
        return sp.getInt("collapsed_rows", 3);
    }

    public void setCollapsedRows(int rows) {
        sp.edit().putInt("collapsed_rows", Math.max(2, Math.min(6, rows))).apply();
    }

    // Max sheet height percentage of screen (35..80, default 58)
    public int getSheetHeightPercent() {
        return sp.getInt("sheet_height_pct", 58);
    }

    public void setSheetHeightPercent(int pct) {
        sp.edit().putInt("sheet_height_pct", Math.max(35, Math.min(80, pct))).apply();
    }

    // Bottom thumb lift margin in dp (0..64, default 8)
    public int getBottomOffsetDp() {
        return sp.getInt("bottom_offset_dp", 8);
    }

    public void setBottomOffsetDp(int dp) {
        sp.edit().putInt("bottom_offset_dp", Math.max(0, Math.min(64, dp))).apply();
    }

    // Thumb alignment: 0=Full, 1=Right Thumb, 2=Left Thumb
    public int getThumbAlignment() {
        return sp.getInt("thumb_alignment", ALIGN_FULL);
    }

    public void setThumbAlignment(int align) {
        sp.edit().putInt("thumb_alignment", align).apply();
    }

    // Show app text labels
    public boolean isShowLabels() {
        return sp.getBoolean("show_labels", true);
    }

    public void setShowLabels(boolean show) {
        sp.edit().putBoolean("show_labels", show).apply();
    }

    // Enable/disable Open With (ACTION_VIEW) component independently from Share
    public boolean isOpenWithEnabled() {
        return sp.getBoolean("open_with_enabled", true);
    }

    public void setOpenWithEnabled(boolean enabled) {
        sp.edit().putBoolean("open_with_enabled", enabled).apply();
    }

    // WhatsApp & WA Business bar position: 1=Top (above 3-row menu, default), 0=Bottom
    public int getWaBarPosition() {
        return sp.getInt("wa_bar_pos_v2", WA_POS_TOP);
    }

    public void setWaBarPosition(int pos) {
        sp.edit().putInt("wa_bar_pos_v2", pos).apply();
    }

    // Remembered inline WhatsApp filter tab: 0=All, 1=WA, 2=WA Biz
    public int getWaFilterMode() {
        return sp.getInt("wa_filter_mode", WA_FILTER_ALL);
    }

    public void setWaFilterMode(int mode) {
        sp.edit().putInt("wa_filter_mode", mode).apply();
    }

    // Sort WhatsApp contacts by usage frequency vs manual order
    public boolean isWaSortByFrequency() {
        return sp.getBoolean("wa_sort_freq", true);
    }

    public void setWaSortByFrequency(boolean byFreq) {
        sp.edit().putBoolean("wa_sort_freq", byFreq).apply();
    }

    // Prefer wa.me link for text-only WhatsApp shares
    public boolean isWaTextUseLink() {
        return sp.getBoolean("wa_text_use_link", true);
    }

    public void setWaTextUseLink(boolean useLink) {
        sp.edit().putBoolean("wa_text_use_link", useLink).apply();
    }

    // Custom app ordering (separate lists for Share vs Open With)
    public List<String> getAppOrder(boolean isShareMode) {
        String key = isShareMode ? "share_order" : "open_order";
        return readStringList(key);
    }

    public void setAppOrder(boolean isShareMode, List<String> order) {
        String key = isShareMode ? "share_order" : "open_order";
        writeStringList(key, order);
    }

    // Pinned apps
    public Set<String> getPinnedApps(boolean isShareMode) {
        String key = isShareMode ? "share_pinned" : "open_pinned";
        return new HashSet<>(readStringList(key));
    }

    public void setPinnedApps(boolean isShareMode, Set<String> pinned) {
        String key = isShareMode ? "share_pinned" : "open_pinned";
        writeStringList(key, new ArrayList<>(pinned));
    }

    // Hidden apps
    public Set<String> getHiddenApps(boolean isShareMode) {
        String key = isShareMode ? "share_hidden" : "open_hidden";
        return new HashSet<>(readStringList(key));
    }

    public void setHiddenApps(boolean isShareMode, Set<String> hidden) {
        String key = isShareMode ? "share_hidden" : "open_hidden";
        writeStringList(key, new ArrayList<>(hidden));
    }

    // Remembered "Always" defaults for Open With (key: mime/scheme -> component key)
    public Map<String, String> getOpenDefaults() {
        Map<String, String> map = new HashMap<>();
        String raw = sp.getString("open_defaults", "{}");
        try {
            JSONObject obj = new JSONObject(raw);
            Iterator<String> it = obj.keys();
            while (it.hasNext()) {
                String k = it.next();
                map.put(k, obj.optString(k, ""));
            }
        } catch (Exception ignored) {}
        return map;
    }

    public void setOpenDefault(String typeKey, String componentKey) {
        Map<String, String> map = getOpenDefaults();
        map.put(typeKey, componentKey);
        saveOpenDefaults(map);
    }

    public void clearAllOpenDefaults() {
        sp.edit().remove("open_defaults").apply();
    }

    private void saveOpenDefaults(Map<String, String> map) {
        JSONObject obj = new JSONObject();
        try {
            for (Map.Entry<String, String> e : map.entrySet()) {
                obj.put(e.getKey(), e.getValue());
            }
        } catch (Exception ignored) {}
        sp.edit().putString("open_defaults", obj.toString()).apply();
    }

    // WhatsApp & WhatsApp Business frequent contacts
    public List<WhatsAppContact> getWhatsAppContacts() {
        List<WhatsAppContact> list = new ArrayList<>();
        String raw = sp.getString("wa_contacts", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) list.add(WhatsAppContact.fromJson(o));
            }
        } catch (Exception ignored) {}
        return list;
    }

    public void saveWhatsAppContacts(List<WhatsAppContact> contacts) {
        JSONArray arr = new JSONArray();
        for (WhatsAppContact c : contacts) {
            try {
                arr.put(c.toJson());
            } catch (Exception ignored) {}
        }
        sp.edit().putString("wa_contacts", arr.toString()).apply();
    }

    public void incrementWhatsAppContactCount(String contactId) {
        List<WhatsAppContact> list = getWhatsAppContacts();
        for (WhatsAppContact c : list) {
            if (c.id.equals(contactId)) {
                c.shareCount++;
                break;
            }
        }
        saveWhatsAppContacts(list);
    }


    public synchronized void upsertAutoWhatsAppTarget(String jid, String name, String phone,
                                                      boolean useBusiness, boolean isGroup) {
        List<WhatsAppContact> list = getWhatsAppContacts();
        for (WhatsAppContact c : list) {
            if (c.useBusiness == useBusiness && jid.equalsIgnoreCase(c.getJid())) {
                if (name != null && !name.isEmpty()) {
                    c.name = name;
                }
                c.jid = jid;
                c.isGroup = isGroup;
                c.shareCount++;
                saveWhatsAppContacts(list);
                return;
            }
        }

        // Cap auto-detected entries to keep storage ultra-lightweight
        int autoCount = 0;
        for (WhatsAppContact c : list) {
            if (c.autoDetected) autoCount++;
        }
        if (autoCount >= 24) {
            int lowestIdx = -1;
            int lowestScore = Integer.MAX_VALUE;
            for (int i = 0; i < list.size(); i++) {
                WhatsAppContact c = list.get(i);
                if (c.autoDetected && c.shareCount < lowestScore) {
                    lowestScore = c.shareCount;
                    lowestIdx = i;
                }
            }
            if (lowestIdx >= 0) {
                list.remove(lowestIdx);
            }
        }

        list.add(new WhatsAppContact(
                "auto_" + (useBusiness ? "b_" : "p_") + jid,
                name,
                phone,
                jid,
                useBusiness,
                isGroup,
                true,
                1
        ));
        saveWhatsAppContacts(list);
    }

    private List<String> readStringList(String key) {
        List<String> list = new ArrayList<>();
        String raw = sp.getString(key, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i, null);
                if (v != null && !v.isEmpty()) list.add(v);
            }
        } catch (Exception ignored) {}
        return list;
    }

    private void writeStringList(String key, List<String> list) {
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        sp.edit().putString(key, arr.toString()).apply();
    }
}
