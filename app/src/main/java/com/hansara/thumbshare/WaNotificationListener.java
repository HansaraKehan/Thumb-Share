package com.hansara.thumbshare;

import android.app.Notification;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.io.File;
import java.io.FileOutputStream;

public class WaNotificationListener extends NotificationListenerService {

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        AppIconCache.prewarmShareCache(getApplicationContext());
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    processNotification(sbn);
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        processNotification(sbn);
    }

    private void processNotification(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        boolean isPersonal = IntentForwarder.PKG_WHATSAPP.equals(pkg);
        boolean isBusiness = IntentForwarder.PKG_WHATSAPP_BUSINESS.equals(pkg);
        if (!isPersonal && !isBusiness) return;

        Notification n = sbn.getNotification();
        if (n == null) return;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;

        String jid = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            String sc = n.getShortcutId();
            if (isValidWaJid(sc)) {
                jid = sc.trim();
            }
        }
        if (jid == null && isValidWaJid(sbn.getTag())) {
            jid = sbn.getTag().trim();
        }
        if (jid == null) return;

        Bundle extras = n.extras;
        boolean isGroup = jid.endsWith("@g.us")
                || (extras != null && extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false));

        String displayName = extractChatTitle(extras, isGroup);
        if (displayName == null || displayName.trim().isEmpty()) return;

        String phone = "";
        if (!isGroup && jid.endsWith("@s.whatsapp.net")) {
            phone = jid.substring(0, jid.indexOf('@'));
        }

        // Cache WhatsApp profile/group avatar if present on the notification
        saveAvatarIfPresent(n, jid, isBusiness);

        Prefs prefs = new Prefs(getApplicationContext());
        prefs.upsertAutoWhatsAppTarget(jid, displayName.trim(), phone, isBusiness, isGroup);
    }

    private void saveAvatarIfPresent(Notification n, String jid, boolean isBusiness) {
        try {
            Icon largeIcon = n.getLargeIcon();
            if (largeIcon == null) return;
            Drawable d = largeIcon.loadDrawable(this);
            if (d == null) return;

            int size = 96;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);

            File dir = new File(getCacheDir(), "wa_avatars");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, avatarFileName(jid, isBusiness));
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 85, fos);
            }
            AppIconCache.invalidateWaAvatar(out);
            bmp.recycle();
        } catch (Exception ignored) {
        }
    }

    public static String avatarFileName(String jid, boolean isBusiness) {
        String safe = jid.replaceAll("[^a-zA-Z0-9._-]", "_");
        return (isBusiness ? "b_" : "p_") + safe + ".png";
    }

    private boolean isValidWaJid(String candidate) {
        if (candidate == null) return false;
        String s = candidate.trim();
        return s.endsWith("@g.us") || s.endsWith("@s.whatsapp.net");
    }

    private String extractChatTitle(Bundle extras, boolean isGroup) {
        if (extras == null) return null;
        if (isGroup) {
            CharSequence convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
            if (convTitle != null && convTitle.length() > 0) {
                return cleanTitle(convTitle.toString());
            }
        }
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        if (title != null && title.length() > 0) {
            String raw = cleanTitle(title.toString());
            if (isGroup && raw.contains(":")) {
                raw = raw.substring(0, raw.indexOf(':')).trim();
            }
            return raw;
        }
        return null;
    }

    private String cleanTitle(String s) {
        return s.replaceAll("\\s*\\(\\d+\\s+messages?\\)$", "").trim();
    }
}
