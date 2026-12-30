package com.hansara.thumbshare;

import org.json.JSONException;
import org.json.JSONObject;

public class WhatsAppContact {
    public String id;
    public String name;
    public String phone;
    public boolean useBusiness;
    public int shareCount;

    public WhatsAppContact(String id, String name, String phone, boolean useBusiness, int shareCount) {
        this.id = id;
        this.name = name;
        this.phone = phone;
        this.useBusiness = useBusiness;
        this.shareCount = shareCount;
    }

    public String getCleanDigits() {
        if (phone == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < phone.length(); i++) {
            char c = phone.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public String getJid() {
        return getCleanDigits() + "@s.whatsapp.net";
    }

    public String getInitials() {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("name", name);
        obj.put("phone", phone);
        obj.put("useBusiness", useBusiness);
        obj.put("shareCount", shareCount);
        return obj;
    }

    public static WhatsAppContact fromJson(JSONObject obj) {
        return new WhatsAppContact(
                obj.optString("id", String.valueOf(System.nanoTime())),
                obj.optString("name", "Contact"),
                obj.optString("phone", ""),
                obj.optBoolean("useBusiness", false),
                obj.optInt("shareCount", 0)
        );
    }
}
