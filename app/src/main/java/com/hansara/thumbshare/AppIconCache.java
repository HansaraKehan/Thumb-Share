package com.hansara.thumbshare;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Process-wide in-memory + disk cache for Share / Open With app icons, labels,
 * and WhatsApp avatars so ChooserActivity renders on Frame 1 with zero lag.
 */
public final class AppIconCache {
    private static final String PREFS_LABELS = "thumbshare_label_cache";
    private static final int ICON_PX = 112;

    // ~160 cached icons at 112x112 ARGB_8888 (~8 MB max)
    private static final LruCache<String, Bitmap> ICON_MEM = new LruCache<String, Bitmap>(160);
    private static final ConcurrentHashMap<String, String> LABEL_MEM = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Bitmap> WA_AVATAR_MEM = new ConcurrentHashMap<>();
    private static final AtomicBoolean LABELS_LOADED = new AtomicBoolean(false);
    private static final AtomicBoolean PREWARMING = new AtomicBoolean(false);

    // 4-thread pool for fast parallel icon loading & pre-warming
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);

    private AppIconCache() {}

    public static ExecutorService getPool() {
        return POOL;
    }

    public static void ensureLabelsLoaded(Context ctx) {
        if (LABELS_LOADED.compareAndSet(false, true)) {
            try {
                SharedPreferences sp = ctx.getApplicationContext()
                        .getSharedPreferences(PREFS_LABELS, Context.MODE_PRIVATE);
                Map<String, ?> all = sp.getAll();
                if (all != null) {
                    for (Map.Entry<String, ?> e : all.entrySet()) {
                        if (e.getValue() instanceof String) {
                            LABEL_MEM.put(e.getKey(), (String) e.getValue());
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    public static String getCachedLabel(Context ctx, String key) {
        ensureLabelsLoaded(ctx);
        return LABEL_MEM.get(key);
    }

    public static void putLabel(Context ctx, String key, String label) {
        if (key == null || label == null || label.isEmpty()) return;
        String prev = LABEL_MEM.put(key, label);
        if (!label.equals(prev)) {
            try {
                ctx.getApplicationContext()
                        .getSharedPreferences(PREFS_LABELS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(key, label)
                        .apply();
            } catch (Exception ignored) {}
        }
    }

    public static Drawable getMemoryIconDrawable(Context ctx, String key) {
        Bitmap bmp = ICON_MEM.get(key);
        if (bmp != null && !bmp.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), bmp);
        }
        return null;
    }

    public static Drawable loadIconBlocking(Context ctx, String key, ResolveInfo ri, PackageManager pm) {
        // 1. In-memory cache (0ms)
        Bitmap mem = ICON_MEM.get(key);
        if (mem != null && !mem.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), mem);
        }

        // 2. Disk PNG cache (<1ms)
        File cacheFile = getIconFile(ctx, key);
        if (cacheFile.exists()) {
            try {
                Bitmap diskBmp = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
                if (diskBmp != null) {
                    ICON_MEM.put(key, diskBmp);
                    return new BitmapDrawable(ctx.getResources(), diskBmp);
                }
            } catch (Throwable ignored) {}
        }

        // 3. PackageManager fallback (first time only) -> rasterize & persist
        if (ri != null && pm != null) {
            try {
                Drawable raw = ri.loadIcon(pm);
                if (raw != null) {
                    Bitmap bmp = drawableToBitmap(raw, ICON_PX);
                    if (bmp != null) {
                        ICON_MEM.put(key, bmp);
                        writeBitmapToFile(bmp, cacheFile);
                        return new BitmapDrawable(ctx.getResources(), bmp);
                    }
                    return raw;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public static Drawable getAppIconCached(Context ctx, String packageName) {
        String key = "pkg:" + packageName;
        Bitmap mem = ICON_MEM.get(key);
        if (mem != null && !mem.isRecycled()) {
            return new BitmapDrawable(ctx.getResources(), mem);
        }
        try {
            Drawable raw = ctx.getPackageManager().getApplicationIcon(packageName);
            if (raw != null) {
                Bitmap bmp = drawableToBitmap(raw, ICON_PX);
                if (bmp != null) {
                    ICON_MEM.put(key, bmp);
                    return new BitmapDrawable(ctx.getResources(), bmp);
                }
                return raw;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Bitmap getWaAvatarCached(File avatarFile) {
        if (avatarFile == null) return null;
        String path = avatarFile.getAbsolutePath();
        Bitmap mem = WA_AVATAR_MEM.get(path);
        if (mem != null && !mem.isRecycled()) {
            return mem;
        }
        if (avatarFile.exists()) {
            try {
                Bitmap bmp = BitmapFactory.decodeFile(path);
                if (bmp != null) {
                    WA_AVATAR_MEM.put(path, bmp);
                    return bmp;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public static void invalidateWaAvatar(File avatarFile) {
        if (avatarFile != null) {
            WA_AVATAR_MEM.remove(avatarFile.getAbsolutePath());
        }
    }

    /**
     * Silently warms the in-memory and disk cache for common Share targets
     * so the very first Share sheet open is instantaneous.
     */
    public static void prewarmShareCache(Context ctx) {
        final Context appCtx = ctx.getApplicationContext();
        if (!PREWARMING.compareAndSet(false, true)) return;
        POOL.execute(() -> {
            try {
                ensureLabelsLoaded(appCtx);
                PackageManager pm = appCtx.getPackageManager();
                String selfPkg = appCtx.getPackageName();

                // Warm WhatsApp app icons
                getAppIconCached(appCtx, IntentForwarder.PKG_WHATSAPP);
                getAppIconCached(appCtx, IntentForwarder.PKG_WHATSAPP_BUSINESS);

                Intent q = new Intent(Intent.ACTION_SEND);
                q.setType("*/*");
                List<ResolveInfo> resolved = pm.queryIntentActivities(q, PackageManager.MATCH_DEFAULT_ONLY);
                if (resolved == null) return;

                SharedPreferences.Editor labelEd = appCtx
                        .getSharedPreferences(PREFS_LABELS, Context.MODE_PRIVATE)
                        .edit();
                boolean labelDirty = false;

                for (ResolveInfo ri : resolved) {
                    if (ri.activityInfo == null) continue;
                    if (selfPkg.equals(ri.activityInfo.packageName)) continue;
                    if (!ri.activityInfo.exported) continue;

                    String key = ri.activityInfo.packageName + "/" + ri.activityInfo.name;
                    if (!LABEL_MEM.containsKey(key)) {
                        CharSequence lbl = ri.loadLabel(pm);
                        String label = lbl != null ? lbl.toString() : ri.activityInfo.packageName;
                        LABEL_MEM.put(key, label);
                        labelEd.putString(key, label);
                        labelDirty = true;
                    }
                    loadIconBlocking(appCtx, key, ri, pm);
                }
                if (labelDirty) {
                    labelEd.apply();
                }
            } catch (Throwable ignored) {
            } finally {
                PREWARMING.set(false);
            }
        });
    }

    private static File getIconFile(Context ctx, String key) {
        File dir = new File(ctx.getApplicationContext().getCacheDir(), "app_icons");
        if (!dir.exists()) dir.mkdirs();
        String safe = Integer.toHexString(key.hashCode()) + "_" + key.length() + ".png";
        return new File(dir, safe);
    }

    private static Bitmap drawableToBitmap(Drawable d, int sizePx) {
        if (d instanceof BitmapDrawable) {
            Bitmap src = ((BitmapDrawable) d).getBitmap();
            if (src != null && !src.isRecycled()) {
                if (src.getWidth() <= sizePx && src.getHeight() <= sizePx) {
                    return src;
                }
                return Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
            }
        }
        Bitmap bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        d.setBounds(0, 0, sizePx, sizePx);
        d.draw(canvas);
        return bmp;
    }

    private static void writeBitmapToFile(Bitmap bmp, File out) {
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 85, fos);
        } catch (Throwable ignored) {}
    }
}
