package com.hansara.thumbshare;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;

/**
 * Lightweight zero-dependency ContentProvider that exposes dummy content:// URIs
 * (e.g. content://com.hansara.thumbshare.provider/sample.pdf) so MainActivity can
 * check and trigger Android's real per-file-type "Open with -> ThumbShare -> Always"
 * prompt for content:// files.
 */
public class DummyFileProvider extends ContentProvider {
    public static final String AUTHORITY = "com.hansara.thumbshare.provider";

    public static Uri uriFor(String fileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(fileName)
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        if (uri == null) return "*/*";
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
        String name = uri != null && uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "sample";
        MatrixCursor cursor = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        cursor.addRow(new Object[]{name, 0L});
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (getContext() == null) throw new FileNotFoundException("No context");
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
