# R8 / ProGuard release optimization rules for Gemini by kaiser (v3.5.0)
-allowaccessmodification
-repackageclasses 'k'
-keepattributes Signature,InnerClasses,EnclosingMethod,Exceptions,SourceFile,LineNumberTable

# Keep all Android application components & entry points
-keep public class * extends android.app.Application
-keep class com.kaiserdev.geminitrigger.KaiAssistApp { *; }
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider
-keep public class * extends android.accessibilityservice.AccessibilityService {
    public *;
    protected void onServiceConnected();
    protected void dump(java.io.FileDescriptor, java.io.PrintWriter, java.lang.String[]);
}
-keep public class * extends android.service.quicksettings.TileService {
    public *;
}
-keep public class * extends android.service.notification.NotificationListenerService {
    public *;
}
-keep class com.kaiserdev.geminitrigger.IconBadgeEngine { *; }
-keep class com.kaiserdev.geminitrigger.IconBadgeEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.HomeBadgeOverlayController { *; }
-keep class com.kaiserdev.geminitrigger.HomeBadgeOverlayController$* { *; }
-keep public class * extends android.service.voice.VoiceInteractionService {
    public *;
}
-keep public class * extends android.service.voice.VoiceInteractionSessionService {
    public *;
}
-keep public class * extends android.service.voice.VoiceInteractionSession {
    public *;
}

# Keep custom Views & media/sensor listeners invoked by Android runtime
-keep public class * extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class com.kaiserdev.geminitrigger.CinematicVideoBgView { *; }
-keep class com.kaiserdev.geminitrigger.AppTypography { *; }
-keep class com.kaiserdev.geminitrigger.SetupGuideDialog { *; }
-keep class com.kaiserdev.geminitrigger.SetupGuideDialog$* { *; }
-keep class com.kaiserdev.geminitrigger.OriginOsTweaksEngine { *; }
-keep class com.kaiserdev.geminitrigger.OriginOsTweaksEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.OriginOsLabDialogs { *; }
-keep class com.kaiserdev.geminitrigger.OriginOsLabDialogs$* { *; }
-keep class com.kaiserdev.geminitrigger.ChargingMonitorEngine { *; }
-keep class com.kaiserdev.geminitrigger.ChargingMonitorEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.AgpsManager { *; }
-keep class com.kaiserdev.geminitrigger.AgpsManager$* { *; }
-keep class com.kaiserdev.geminitrigger.AiCloudDiagnosticsEngine { *; }
-keep class com.kaiserdev.geminitrigger.AiCloudDiagnosticsEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.MasterToggleTileService { *; }
-keep class com.kaiserdev.geminitrigger.DnsToggleTileService { *; }
-keep class com.kaiserdev.geminitrigger.SettingsBackupHelper { *; }
-keep class com.kaiserdev.geminitrigger.EliteUiComponents$ChargingCurveView { *; }
-keep class com.kaiserdev.geminitrigger.UpdateNotificationHelper { *; }
-keep class com.kaiserdev.geminitrigger.UpdateAlarmReceiver { *; }
-keep class com.kaiserdev.geminitrigger.UpdateCheckJobService { *; }
-keep class com.kaiserdev.geminitrigger.KaiAssistWidgetProvider { *; }
-keep class com.kaiserdev.geminitrigger.GeminiDoctorDialog { *; }
-keep class com.kaiserdev.geminitrigger.GeminiDoctorDialog$* { *; }
-keep public class * extends android.app.job.JobService {
    public *;
}
-keep class * extends android.location.GnssStatus$Callback {
    public *;
}
-keepclassmembers class * implements android.location.LocationListener {
    public *;
}
-keep class com.kaiserdev.geminitrigger.BackTapDetector { *; }
-keep class com.kaiserdev.geminitrigger.BottomPillOverlayController { *; }
-keep class com.kaiserdev.geminitrigger.BottomPillOverlayController$* { *; }
-keep class com.kaiserdev.geminitrigger.BottomPillContextHelper { *; }
-keep class com.kaiserdev.geminitrigger.PowerButtonCycleHelper { *; }
-keep class com.kaiserdev.geminitrigger.PowerButtonCycleHelper$* { *; }
-keep class com.kaiserdev.geminitrigger.OnlineLogManager { *; }
-keep class com.kaiserdev.geminitrigger.VoiceAssistInvoker { *; }
-keep class com.kaiserdev.geminitrigger.GeminiPowerService {
    public static *;
}
-keep class com.kaiserdev.geminitrigger.TriggerActivity {
    public static *;
}

# Keep SensorEventListener, TextureView & MediaPlayer callbacks
-keepclassmembers class * implements android.hardware.SensorEventListener {
    public void onSensorChanged(android.hardware.SensorEvent);
    public void onAccuracyChanged(android.hardware.Sensor, int);
}
-keepclassmembers class * implements android.view.TextureView$SurfaceTextureListener {
    public *;
}
-keepclassmembers class * implements android.media.MediaPlayer$OnPreparedListener {
    public *;
}
-keepclassmembers class * implements android.media.MediaPlayer$OnErrorListener {
    public *;
}
-keepclassmembers class * implements android.media.MediaPlayer$OnInfoListener {
    public *;
}
-keepclassmembers class * implements android.media.MediaPlayer$OnVideoSizeChangedListener {
    public *;
}

# Keep Shizuku Binder AIDL interfaces, providers, UserService, and parcelables
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,Exceptions
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class * implements android.os.IInterface { *; }
-keep class com.kaiserdev.geminitrigger.IShizukuShellBridge { *; }
-keep class com.kaiserdev.geminitrigger.IShizukuShellBridge$* { *; }
-keep class com.kaiserdev.geminitrigger.ShizukuUserService {
    public <init>(...);
    *;
}
-keep class com.kaiserdev.geminitrigger.ShizukuHelper { *; }
-keep class com.kaiserdev.geminitrigger.ShizukuHelper$* { *; }
-keep class com.kaiserdev.geminitrigger.HapticEngine { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Keep LSPosed HiddenApiBypass (uses Unsafe / JNI reflection internally)
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn org.lsposed.hiddenapibypass.**
-dontwarn sun.misc.Unsafe
-dontwarn dalvik.system.**

# Keep ONNX Runtime Java/JNI bindings intact (called natively by libonnxruntime4j_jni.so)
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# Keep Offline AI Eraser Studio & ECDSA P-256 Pro License classes
-keep class com.kaiserdev.geminitrigger.ProLicenseManager { *; }
-keep class com.kaiserdev.geminitrigger.ProLicenseManager$* { *; }
-keep class com.kaiserdev.geminitrigger.AiModelManager { *; }
-keep class com.kaiserdev.geminitrigger.AiModelManager$* { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserEngine { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.AiSmartSegmenter { *; }
-keep class com.kaiserdev.geminitrigger.AiSmartSegmenter$* { *; }
-keep class com.kaiserdev.geminitrigger.AiDiffusionUltraEngine { *; }
-keep class com.kaiserdev.geminitrigger.AiDiffusionUltraEngine$* { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserCanvasView { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserCanvasView$* { *; }
-keep class com.kaiserdev.geminitrigger.ProLicenseDialogs { *; }
-keep class com.kaiserdev.geminitrigger.ProLicenseDialogs$* { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserActivity { *; }
-keep class com.kaiserdev.geminitrigger.AiEraserActivity$* { *; }
-keep class com.kaiserdev.geminitrigger.ModelDownloadService { *; }
-keep class com.kaiserdev.geminitrigger.ModelDownloadService$* { *; }
-keep class com.kaiserdev.geminitrigger.BottomPillUiSection { *; }
-keep class com.kaiserdev.geminitrigger.BottomPillUiSection$* { *; }
-keep class com.kaiserdev.geminitrigger.InfoModalsHelper { *; }
-keep class com.kaiserdev.geminitrigger.InfoModalsHelper$* { *; }
-keep class com.kaiserdev.geminitrigger.PocketShortcuts { *; }
-keep class com.kaiserdev.geminitrigger.AutoStartAutomationEngine { *; }
-keep class com.kaiserdev.geminitrigger.DeviceToolsActivity { *; }
-keep class com.kaiserdev.geminitrigger.ApkInstallActivity { *; }
-keep class com.kaiserdev.geminitrigger.ApkInstallActivity$* { *; }
-keep class com.kaiserdev.geminitrigger.WakeWordService { *; }

# Hidden Android APIs referenced via reflection in VoiceAssistInvoker / ShizukuHelper
-dontwarn android.os.ServiceManager
-dontwarn com.android.internal.app.IVoiceInteractionManagerService
-dontwarn com.android.internal.app.IVoiceInteractionManagerService$Stub
-dontwarn android.os.SystemProperties
-dontwarn android.app.ActivityThread
-dontwarn android.content.pm.IPackageManager
-dontwarn android.os.IInterface
-dontwarn android.view.IWindowManager

# Keep isolated OEM interception drivers & Remote Declarative Profiles (class names used in diagnostics/logs)
-keep class com.kaiserdev.geminitrigger.drivers.** { *; }

# Keep R resource identifiers referenced dynamically
-keepclassmembers class **.R$* {
    public static <fields>;
}
