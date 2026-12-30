package com.hansara.thumbshare;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.util.List;

/**
 * Lightweight zero-dependency ContentProvider that:
 * 1) Exposes dummy content:// URIs for MainActivity's per-file-type "Open with -> Always" probes.
 * 2) Re-shares readable installed APKs (publicSourceDir) when launchers like MIUI Home share
 *    base.apk via ACTION_CHOOSER without attaching ClipData URI permissions (AOSP #176280829).
 */
public class DummyFileProvider extends ContentProvider {
    public static final String AUTHORITY = "com.hansara.thumbshare.provider";
    public static final String SEG_SHARED_APK = "shared_apk";

    public static Uri uriFor(String fileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(fileName)
                .build();
    }

    public static Uri apkUriFor(String packageName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(SEG_SHARED_APK)
                .appendPath(packageName + ".apk")
                .build();
    }

    private String extractApkPackage(Uri uri) {
        if (uri == null) return null;
        List<String> segs = uri.getPathSegments();
        if (segs != null && segs.size() >= 2 && SEG_SHARED_APK.equals(segs.get(0))) {
            String last = segs.get(1);
            if (last.endsWith(".apk")) {
                return last.substring(0, last.length() - 4);
            }
            return last;
        }
        return null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        if (uri == null) return "*/*";
        if (extractApkPackage(uri) != null) {
            return "application/vnd.android.package-archive";
        }
        String seg = uri.getLastPathSegment();
        if (seg != null) {
            int dot = seg.lastIndexOf('.');
            if (dot >= 0 && dot < seg.length() - 1) {
                String ext = seg.substring(dot + 1).toLowerCase();
                String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                if (mime != null && !mime.isEmpty()) return mime;
            }
        }
        return "*/*";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String apkPkg = extractApkPackage(uri);
        if (apkPkg != null && getContext() != null) {
            try {
                PackageManager pm = getContext().getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(apkPkg, 0);
                File apkFile = new File(ai.publicSourceDir);
                CharSequence lbl = pm.getApplicationLabel(ai);
                String cleanName = (lbl != null ? lbl.toString() : apkPkg)
                        .replaceAll("[^a-zA-Z0-9._ -]", "_").trim();
                if (cleanName.isEmpty()) cleanName = apkPkg;
                String displayName = cleanName + ".apk";
                long size = apkFile.exists() ? apkFile.length() : 0L;
                MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
                cursor.addRow(new Object[]{displayName, size});
                return cursor;
            } catch (Exception ignored) {}
        }

        String name = uri != null && uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "sample";
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        cursor.addRow(new Object[]{name, 0L});
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (getContext() == null) throw new FileNotFoundException("No context");

        String apkPkg = extractApkPackage(uri);
        if (apkPkg != null) {
            try {
                ApplicationInfo ai = getContext().getPackageManager().getApplicationInfo(apkPkg, 0);
                File apkFile = new File(ai.publicSourceDir);
                if (apkFile.exists() && apkFile.canRead()) {
                    return ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY);
                }
            } catch (Exception e) {
                throw new FileNotFoundException("Cannot open APK for " + apkPkg + ": " + e.getMessage());
            }
        }

        String name = uri != null && uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "sample.bin";
        name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        File dir = new File(getContext().getCacheDir(), "openwith_probe");
        if (!dir.exists()) dir.mkdirs();
        File f = new File(dir, name);
        if (!f.exists()) {
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(new byte[0]);
            } catch (Exception e) {
                throw new FileNotFoundException(e.getMessage());
            }
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
