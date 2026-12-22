package com.kaiserdev.geminitrigger;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

/**
 * Isolated read-only provider for updates, icon packs and individual installer snapshots.
 */
public class UpdateFileProvider extends ContentProvider {

    public static final String AUTHORITY = "com.kaiserdev.geminitrigger.updateprovider";
    private static final String FILE_SEGMENT = "update.apk";
    private static final String STAGED_SEGMENT = "installer";
    private static final String MIME_APK = "application/vnd.android.package-archive";

    public static File getUpdateFile(Context context) {
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, FILE_SEGMENT);
    }

    public static Uri getUpdateUri() {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(FILE_SEGMENT)
                .build();
    }

    static Uri getStagedUri(File dir) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(STAGED_SEGMENT)
                .appendPath(dir.getName())
                .appendPath("base.apk")
                .build();
    }

    private File resolve(Context c, Uri uri) {
        if (uri == null) return null;
        java.util.List<String> path = uri.getPathSegments();
        if (path.size() == 3 && path.get(1).matches("[0-9a-f-]{36}")) {
            File dir = new File(new File(c.getCacheDir(), "kai-installer"), path.get(1));
            if (getStagedUri(dir).equals(uri)) return new File(dir, "base.apk");
        }
        if (!BuildFlavor.IS_LITE) {
            for (IconPack pack : IconPack.values()) if (pack.uri().equals(uri)) return pack.local(c);
            File animePack = AnimeChibiPack.resolveInstallUri(c, uri);
            if (animePack != null) return animePack;
        }
        return getUpdateUri().equals(uri) ? getUpdateFile(c) : null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || resolve(ctx,uri) == null) {
            throw new FileNotFoundException("Invalid update URI");
        }
        if (mode != null && !mode.startsWith("r")) {
            throw new SecurityException("Read-only provider");
        }
        File file = resolve(ctx,uri);
        if (!file.exists() || !file.isFile()) {
            throw new FileNotFoundException("Update APK not found");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return MIME_APK;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        Context ctx = getContext();
        if (ctx == null) {
            return null;
        }
        File file = resolve(ctx,uri);
        if (file == null) return null;
        String[] cols = (projection != null && projection.length > 0)
                ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                row[i] = getUpdateUri().equals(uri) ? "KaiAssist_update.apk" : file.getName();
            } else if (OpenableColumns.SIZE.equals(cols[i])) {
                row[i] = file.exists() ? file.length() : 0L;
            }
        }
        cursor.addRow(row);
        return cursor;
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
