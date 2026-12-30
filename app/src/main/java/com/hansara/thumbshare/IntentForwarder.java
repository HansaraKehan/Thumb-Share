package com.hansara.thumbshare;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class IntentForwarder {

    public static final String PKG_WHATSAPP = "com.whatsapp";
    public static final String PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b";

    public static boolean isShareIntent(Intent intent) {
        if (intent == null || intent.getAction() == null) return false;
        String action = intent.getAction();
        return Intent.ACTION_SEND.equals(action) || Intent.ACTION_SEND_MULTIPLE.equals(action) || Intent.ACTION_SENDTO.equals(action);
    }

    public static String resolveMimeType(Context ctx, Intent intent) {
        if (intent == null) return null;
        String type = intent.getType();
        if (type != null && !type.isEmpty() && !"*/*".equals(type)) {
            return type.toLowerCase();
        }
        Uri data = intent.getData();
        if (data != null) {
            try {
                String crType = ctx.getContentResolver().getType(data);
                if (crType != null && !crType.isEmpty() && !"*/*".equals(crType)) {
                    return crType.toLowerCase();
                }
            } catch (Exception ignored) {}
            String ext = MimeTypeMap.getFileExtensionFromUrl(data.toString());
            if ((ext == null || ext.isEmpty()) && data.getLastPathSegment() != null) {
                String seg = data.getLastPathSegment();
                int dot = seg.lastIndexOf('.');
                if (dot >= 0 && dot < seg.length() - 1) {
                    ext = seg.substring(dot + 1);
                }
            }
            if (ext != null && !ext.isEmpty()) {
                String fromExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
                if (fromExt != null && !fromExt.isEmpty()) {
                    return fromExt.toLowerCase();
                }
            }
        }
        return type;
    }

    public static String getOpenTypeKey(Context ctx, Intent intent) {
        if (intent == null) return "view:*/*";
        String mime = resolveMimeType(ctx, intent);
        if (mime != null && !mime.isEmpty()) {
            return "mime:" + mime.toLowerCase();
        }
        Uri data = intent.getData();
        if (data != null && data.getScheme() != null) {
            return "scheme:" + data.getScheme().toLowerCase();
        }
        return "view:*/*";
    }

    public static String describeIntent(Intent intent) {
        if (intent == null) return "ThumbShare";
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null && !text.trim().isEmpty()) {
                String clean = text.trim().replace('\n', ' ');
                return clean.length() > 48 ? clean.substring(0, 48) + "…" : clean;
            }
            String mime = intent.getType();
            return "Share " + (mime != null ? mime : "item");
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> uris = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            int count = uris != null ? uris.size() : 0;
            return "Share " + (count > 0 ? count + " items" : "multiple items");
        } else if (Intent.ACTION_VIEW.equals(action)) {
            Uri data = intent.getData();
            if (data != null) {
                String host = data.getHost();
                if (host != null && !host.isEmpty()) return "Open " + host;
                String seg = data.getLastPathSegment();
                if (seg != null && !seg.isEmpty()) return "Open " + seg;
            }
            String mime = intent.getType();
            return "Open " + (mime != null ? mime : "file");
        }
        return "ThumbShare";
    }

    /**
     * Fast non-blocking target resolution for Frame-1 rendering in ChooserActivity.
     * Uses cached labels and in-memory cached icons without calling ri.loadIcon(pm)
     * on the UI thread; uncached icons/labels are filled asynchronously in parallel.
     */
    public static List<TargetApp> resolveTargetsFast(Context ctx, Intent sourceIntent, boolean isShareMode, boolean includeHidden) {
        return resolveTargetsInternal(ctx, sourceIntent, isShareMode, includeHidden, false);
    }

    /**
     * Full blocking target resolution (used by ArrangeAppsActivity on a background thread),
     * backed by AppIconCache for instant hits.
     */
    public static List<TargetApp> resolveTargets(Context ctx, Intent sourceIntent, boolean isShareMode, boolean includeHidden) {
        return resolveTargetsInternal(ctx, sourceIntent, isShareMode, includeHidden, true);
    }

    private static List<TargetApp> resolveTargetsInternal(Context ctx, Intent sourceIntent, boolean isShareMode, boolean includeHidden, boolean blockingIcons) {
        AppIconCache.ensureLabelsLoaded(ctx);
        PackageManager pm = ctx.getPackageManager();
        Intent queryIntent = buildQueryIntent(ctx, sourceIntent, isShareMode);
        List<ResolveInfo> resolved = pm.queryIntentActivities(queryIntent, PackageManager.MATCH_DEFAULT_ONLY);
        if (resolved == null || resolved.isEmpty()) {
            resolved = pm.queryIntentActivities(queryIntent, 0);
        }

        String selfPkg = ctx.getPackageName();
        Prefs prefs = new Prefs(ctx);
        List<String> customOrder = prefs.getAppOrder(isShareMode);
        Set<String> pinned = prefs.getPinnedApps(isShareMode);
        Set<String> hidden = prefs.getHiddenApps(isShareMode);

        Map<String, Integer> orderMap = new HashMap<>();
        for (int i = 0; i < customOrder.size(); i++) {
            orderMap.put(customOrder.get(i), i);
        }

        Map<String, TargetApp> dedup = new HashMap<>();
        for (ResolveInfo ri : resolved) {
            if (ri.activityInfo == null) continue;
            if (selfPkg.equals(ri.activityInfo.packageName)) continue;
            if (!ri.activityInfo.exported) continue;

            String key = ri.activityInfo.packageName + "/" + ri.activityInfo.name;
            if (dedup.containsKey(key)) continue;

            boolean isHidden = hidden.contains(key);
            if (isHidden && !includeHidden) continue;

            String cachedLabel = AppIconCache.getCachedLabel(ctx, key);
            boolean labelNeedsResolve = false;
            String label;
            if (cachedLabel != null && !cachedLabel.isEmpty()) {
                label = cachedLabel;
            } else if (blockingIcons) {
                CharSequence lbl = ri.loadLabel(pm);
                label = lbl != null ? lbl.toString() : fallbackLabelFromPackage(ri.activityInfo.packageName);
                AppIconCache.putLabel(ctx, key, label);
            } else {
                CharSequence nonLoc = ri.activityInfo.nonLocalizedLabel;
                if (nonLoc != null && nonLoc.length() > 0) {
                    label = nonLoc.toString();
                } else {
                    label = fallbackLabelFromPackage(ri.activityInfo.packageName);
                }
                labelNeedsResolve = true;
            }

            android.graphics.drawable.Drawable icon = blockingIcons
                    ? AppIconCache.loadIconBlocking(ctx, key, ri, pm)
                    : AppIconCache.getMemoryIconDrawable(ctx, key);

            TargetApp app = new TargetApp(
                    ri.activityInfo.packageName,
                    ri.activityInfo.name,
                    label,
                    icon
            );
            app.pinned = pinned.contains(key);
            app.hidden = isHidden;
            app.labelNeedsResolve = labelNeedsResolve;
            app.resolveInfo = ri;
            dedup.put(key, app);
        }

        List<TargetApp> list = new ArrayList<>(dedup.values());
        Collections.sort(list, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            Integer ia = orderMap.get(a.getKey());
            Integer ib = orderMap.get(b.getKey());
            if (ia != null && ib != null) return Integer.compare(ia, ib);
            if (ia != null) return -1;
            if (ib != null) return 1;
            return a.label.compareToIgnoreCase(b.label);
        });
        return list;
    }

    private static String fallbackLabelFromPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "App";
        int lastDot = pkg.lastIndexOf('.');
        String seg = (lastDot >= 0 && lastDot < pkg.length() - 1) ? pkg.substring(lastDot + 1) : pkg;
        if (seg.isEmpty()) return pkg;
        return Character.toUpperCase(seg.charAt(0)) + seg.substring(1);
    }

    private static Intent buildQueryIntent(Context ctx, Intent sourceIntent, boolean isShareMode) {
        if (sourceIntent != null && sourceIntent.getAction() != null) {
            Intent q = new Intent(sourceIntent);
            q.setComponent(null);
            q.setPackage(null);
            if (!isShareMode && Intent.ACTION_VIEW.equals(q.getAction())) {
                Uri data = q.getData();
                String mime = resolveMimeType(ctx, sourceIntent);
                if (data != null && mime != null && !mime.isEmpty()) {
                    q.setDataAndType(data, mime);
                } else if (mime != null && !mime.isEmpty()) {
                    q.setType(mime);
                }
            }
            return q;
        }
        if (isShareMode) {
            Intent q = new Intent(Intent.ACTION_SEND);
            q.setType("*/*");
            return q;
        } else {
            Intent q = new Intent(Intent.ACTION_VIEW);
            q.setType("*/*");
            return q;
        }
    }

    public static boolean launchTarget(Context ctx, Intent sourceIntent, String packageName, String activityName) {
        try {
            Intent forward = new Intent(sourceIntent);
            forward.setComponent(new ComponentName(packageName, activityName));
            int grantFlags = Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if ((sourceIntent.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0) {
                grantFlags |= Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
            }
            forward.addFlags(grantFlags);

            if (Intent.ACTION_VIEW.equals(forward.getAction())) {
                Uri data = forward.getData();
                String mime = resolveMimeType(ctx, sourceIntent);
                if (data != null && mime != null && !mime.isEmpty() && (forward.getType() == null || "*/*".equals(forward.getType()))) {
                    forward.setDataAndType(data, mime);
                }
                if (forward.getClipData() == null && data != null && "content".equalsIgnoreCase(data.getScheme())) {
                    forward.setClipData(ClipData.newRawUri(null, data));
                }
            }
            ClipData clip = sourceIntent.getClipData();
            if (clip != null) {
                forward.setClipData(clip);
            }
            ctx.startActivity(forward);
            return true;
        } catch (Exception e) {
            Toast.makeText(ctx, "Could not launch app: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public static boolean shareToWhatsAppContact(Context ctx, Intent sourceIntent, WhatsAppContact contact, Prefs prefs) {
        return shareToWhatsAppContact(ctx, sourceIntent, contact, prefs, contact.useBusiness);
    }

    public static boolean shareToWhatsAppContact(Context ctx, Intent sourceIntent, WhatsAppContact contact, Prefs prefs, boolean useBusinessOverride) {
        String effectiveJid = contact.getJid();
        String digits = contact.getCleanDigits();
        if (effectiveJid.isEmpty()) {
            Toast.makeText(ctx, "Missing WhatsApp JID or phone number for " + contact.name, Toast.LENGTH_SHORT).show();
            return false;
        }

        String waPkg = useBusinessOverride ? PKG_WHATSAPP_BUSINESS : PKG_WHATSAPP;
        String appName = useBusinessOverride ? "WhatsApp Business" : "WhatsApp";
        String action = sourceIntent.getAction();
        boolean hasStream = sourceIntent.hasExtra(Intent.EXTRA_STREAM) || sourceIntent.getClipData() != null;
        String text = sourceIntent.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null && Intent.ACTION_VIEW.equals(action) && sourceIntent.getData() != null) {
            text = sourceIntent.getData().toString();
        }

        // For 1:1 pure text/URL shares (not groups), wa.me direct intent pinned to waPkg is super reliable
        boolean isGroupTarget = contact.isGroup || effectiveJid.endsWith("@g.us");
        if (!isGroupTarget && !hasStream && text != null && !digits.isEmpty() && prefs.isWaTextUseLink()) {
            try {
                Uri uri = Uri.parse("https://api.whatsapp.com/send?phone=" + digits + "&text=" + Uri.encode(text));
                Intent waLink = new Intent(Intent.ACTION_VIEW, uri);
                waLink.setPackage(waPkg);
                waLink.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(waLink);
                prefs.incrementWhatsAppContactCount(contact.id);
                return true;
            } catch (ActivityNotFoundException ignored) {
                // Fall through to JID method on the same waPkg
            }
        }

        // Direct JID share — works for WhatsApp Groups (@g.us), 1:1 contacts (@s.whatsapp.net), text, images, videos & files
        try {
            Intent waIntent = new Intent(Intent.ACTION_SEND_MULTIPLE.equals(action)
                    ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
            waIntent.setPackage(waPkg);
            if (sourceIntent.getType() != null) {
                waIntent.setType(sourceIntent.getType());
            } else {
                waIntent.setType("text/plain");
            }
            if (sourceIntent.getExtras() != null) {
                waIntent.putExtras(sourceIntent.getExtras());
            }
            if (text != null && !waIntent.hasExtra(Intent.EXTRA_TEXT)) {
                waIntent.putExtra(Intent.EXTRA_TEXT, text);
            }
            waIntent.putExtra("jid", effectiveJid);
            if (sourceIntent.getClipData() != null) {
                waIntent.setClipData(sourceIntent.getClipData());
            }
            waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(waIntent);
            prefs.incrementWhatsAppContactCount(contact.id);
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, appName + " is not installed", Toast.LENGTH_SHORT).show();
            return false;
        } catch (Exception e) {
            Toast.makeText(ctx, "Direct share failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public static boolean shareToWhatsAppApp(Context ctx, Intent sourceIntent, boolean useBusiness) {
        String waPkg = useBusiness ? PKG_WHATSAPP_BUSINESS : PKG_WHATSAPP;
        String appName = useBusiness ? "WhatsApp Business" : "WhatsApp";
        try {
            String action = sourceIntent != null && Intent.ACTION_SEND_MULTIPLE.equals(sourceIntent.getAction())
                    ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND;
            Intent waIntent = new Intent(action);
            waIntent.setPackage(waPkg);
            if (sourceIntent != null && sourceIntent.getType() != null) {
                waIntent.setType(sourceIntent.getType());
            } else {
                waIntent.setType("text/plain");
            }
            if (sourceIntent != null && sourceIntent.getExtras() != null) {
                waIntent.putExtras(sourceIntent.getExtras());
            }
            if (sourceIntent != null && sourceIntent.getClipData() != null) {
                waIntent.setClipData(sourceIntent.getClipData());
            }
            waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(waIntent);
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, appName + " is not installed", Toast.LENGTH_SHORT).show();
            return false;
        } catch (Exception e) {
            Toast.makeText(ctx, "Could not open " + appName + ": " + e.getMessage(), Toast.LENGTH_SHORT).show();
            return false;
        }
    }
}
