package com.kaiserdev.geminitrigger;

/** Tracks a trip from ChatGPT to an Android attachment picker. No file data is used. */
public final class AttachmentWindow {
    private static final long RETURN_GRACE_MS = 1800L;
    private static final long TIMEOUT_MS = 5 * 60_000L;
    private long opened = -1;
    private long lastSeen = -1;

    public void clear() {
        opened = lastSeen = -1;
    }

    public boolean awaitingReturn() {
        return opened >= 0;
    }

    public boolean keepSession(String pkg, long now) {
        if (isPicker(pkg)) {
            if (opened < 0) opened = now;
            lastSeen = now;
        }
        return opened >= 0 && now - opened < TIMEOUT_MS && now - lastSeen <= RETURN_GRACE_MS;
    }

    private static boolean isPicker(String pkg) {
        if (pkg == null) return false;
        switch (pkg) {
            case "com.android.photopicker":
            case "com.google.android.photopicker":
            case "com.android.providers.media.module":
            case "com.google.android.providers.media.module":
            case "com.android.documentsui":
            case "com.google.android.documentsui":
            case "com.android.filemanager":
            case "com.vivo.filemanager":
            case "com.coloros.filemanager":
            case "com.oplus.filemanager":
            case "com.mi.android.globalFileexplorer":
            case "com.android.fileexplorer":
            case "com.sec.android.app.myfiles":
            case "com.google.android.apps.nbu.files":
            case "com.google.android.apps.photos":
            case "com.android.gallery3d":
            case "com.vivo.gallery":
            case "com.coloros.gallery3d":
            case "com.oplus.gallery":
            case "com.miui.gallery":
            case "com.android.camera":
            case "com.android.camera2":
            case "com.oplus.camera":
            case "com.vivo.camera":
            case "com.android.intentresolver":
            case "com.android.permissioncontroller":
            case "com.google.android.permissioncontroller":
                return true;
            default:
                return false;
        }
    }
}
