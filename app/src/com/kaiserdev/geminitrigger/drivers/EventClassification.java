package com.kaiserdev.geminitrigger.drivers;

/**
 * Structured result of OemInterceptionDriver.classifyEvent(...).
 */
public final class EventClassification {

    public enum Kind {
        NONE,
        NATIVE_ASSISTANT_OVERLAY,
        NATIVE_ASSISTANT_SETTINGS,
        WALLET_OVERLAY,
        WALLET_SETTINGS,
        SCREEN_TOUCH_OVERLAY,
        SCREEN_TOUCH_IGNORED,
        HARDWARE_KEY_GUARD,
        CAMERA,
        LAUNCHER_OR_RECENTS,
        SYSTEM_NON_RETURNABLE
    }

    public static final EventClassification NONE = new EventClassification(Kind.NONE, "", "", "", "");

    public final Kind kind;
    public final String matcher;
    public final String pkg;
    public final String cls;
    public final String reason;

    public EventClassification(Kind kind, String matcher, String pkg, String cls, String reason) {
        this.kind = kind != null ? kind : Kind.NONE;
        this.matcher = matcher != null ? matcher : "";
        this.pkg = pkg != null ? pkg : "";
        this.cls = cls != null ? cls : "";
        this.reason = reason != null ? reason : "";
    }
}
