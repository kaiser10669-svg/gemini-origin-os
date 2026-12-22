package com.kaiserdev.geminitrigger;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.io.FileNotFoundException;

public class ScreenshotProvider extends ContentProvider {

    public static final String AUTHORITY = "com.kaiserdev.geminitrigger.provider";

    public static File getScreenshotFile(android.content.Context context) {
        return new File(context.getCacheDir(), "circle_to_search_screen.jpg");
    }

    public static Uri getScreenshotUri() {
        return Uri.parse("content://" + AUTHORITY + "/circle_to_search_screen.jpg");
    }

    public static File getStudioShareFile(android.content.Context context) {
        return new File(context.getCacheDir(), "kai_studio_share.jpg");
    }

    public static Uri getStudioShareUri() {
        return Uri.parse("content://" + AUTHORITY + "/kai_studio_share.jpg");
    }

    private File resolveFileForUri(Uri uri) {
        String path = uri != null ? uri.getPath() : null;
        if (path != null && path.contains("kai_studio_share")) {
            return getStudioShareFile(getContext());
        }
        return getScreenshotFile(getContext());
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File file = resolveFileForUri(uri);
        String name = (uri != null && uri.getPath() != null && uri.getPath().contains("kai_studio_share"))
                ? "KaiStudio_Result.jpg"
                : "screen.jpg";
        String[] cols = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        cursor.addRow(new Object[]{name, file.exists() ? file.length() : 0L});
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "image/jpeg";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = resolveFileForUri(uri);
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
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
