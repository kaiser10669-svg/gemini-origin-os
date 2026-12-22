package com.kaiserdev.geminitrigger.drivers;

import android.content.Context;
import android.os.Looper;
import android.util.Log;
import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import com.kaiserdev.geminitrigger.drivers.profile.RemoteProfileManager;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Automatic OEM detector, singleton driver router, and Hot-Reload coordinator.
 *
 * Adding a future driver (e.g. HyperOsDriver / MagicOsDriver) requires ONLY:
 * 1) Creating one new OemInterceptionDriver file in drivers/
 * 2) Adding one DriverRegistration entry to REGISTRATIONS below — zero edits to Vivo or ColorOS drivers!
 */
public final class OemDriverRegistry {

    private static final String TAG = "OemDriverRegistry";

    public interface ConfigUpdateListener {
        void onProfileConfigUpdated(EffectiveDriverConfig newConfig);
    }

    public static final class ResolutionResult {
        public final OemInterceptionDriver driver;
        public final String matchReason;
        public final DeviceFingerprint fingerprint;

        public ResolutionResult(OemInterceptionDriver driver, String matchReason, DeviceFingerprint fingerprint) {
            this.driver = driver;
            this.matchReason = matchReason;
            this.fingerprint = fingerprint;
        }
    }

    private interface DriverMatcher {
        String matchReason(DeviceFingerprint fp);
        OemInterceptionDriver createDriver();
    }

    // Ordered from most specific OEM driver to universal fallback.
    // To add HyperOsDriver / MagicOsDriver later: insert 1 DriverMatcher entry right before GenericAndroidDriver.
    private static final List<DriverMatcher> REGISTRATIONS = Arrays.<DriverMatcher>asList(
            new DriverMatcher() {
                @Override
                public String matchReason(DeviceFingerprint fp) {
                    boolean isIqooBrand = fp.getBrandLower().contains("iqoo")
                            || fp.getManufacturerLower().contains("iqoo")
                            || fp.getModelLower().contains("iqoo")
                            || fp.getMarketNameLower().contains("iqoo");
                    boolean hasOriginOs = !fp.vivoOsVersion.isEmpty()
                            || !fp.vivoDisplayId.isEmpty()
                            || !fp.vivoProductVersion.isEmpty()
                            || fp.hasPackage("com.vivo.ai.copilot")
                            || fp.hasPackage("com.vivo.pem");
                    if (isIqooBrand && (hasOriginOs || fp.hasPackage("com.iqoo.secure") || fp.hasPackage("com.iqoo.ultragamemode"))) {
                        boolean fromMarket = fp.getMarketNameLower().contains("iqoo")
                                && !fp.getBrandLower().contains("iqoo")
                                && !fp.getManufacturerLower().contains("iqoo")
                                && !fp.getModelLower().contains("iqoo");
                        String prefix = fromMarket ? "market=iqoo+" : "brand=iqoo+";
                        return !fp.vivoOsVersion.isEmpty() ? prefix + "ro.vivo.os.version"
                                : (!fp.vivoDisplayId.isEmpty() ? prefix + "ro.vivo.os.build.display.id" : prefix + "pkg");
                    }
                    return null;
                }

                @Override
                public OemInterceptionDriver createDriver() {
                    return new OriginOsIqooDriver();
                }
            },
            new DriverMatcher() {
                @Override
                public String matchReason(DeviceFingerprint fp) {
                    if (!fp.vivoOsVersion.isEmpty()) return "ro.vivo.os.version";
                    if (!fp.vivoDisplayId.isEmpty()) return "ro.vivo.os.build.display.id";
                    if (!fp.vivoProductVersion.isEmpty()) return "ro.vivo.product.version";
                    String b = fp.getBrandLower() + " " + fp.getManufacturerLower();
                    if (b.contains("vivo") || b.contains("bbk")) return "brand=vivo";
                    if (fp.hasPackage("com.vivo.ai.copilot") || fp.hasPackage("com.vivo.pem")) return "pkg=com.vivo.ai.copilot";
                    return null;
                }

                @Override
                public OemInterceptionDriver createDriver() {
                    return new OriginOsVivoDriver();
                }
            },
            new DriverMatcher() {
                @Override
                public String matchReason(DeviceFingerprint fp) {
                    if (!fp.oplusRomVersion.isEmpty()) return "ro.build.version.oplusrom";
                    if (!fp.oppoRomVersion.isEmpty()) return "ro.build.version.opporom";
                    if (!fp.oplusThemeVersion.isEmpty()) return "ro.oplus.theme.version";
                    String b = fp.getBrandLower() + " " + fp.getManufacturerLower();
                    if (b.contains("oppo")) return "brand=oppo";
                    if (b.contains("oneplus")) return "brand=oneplus";
                    if (b.contains("realme")) return "brand=realme";
                    if (fp.hasPackage("com.heytap.speechassist")
                            || fp.hasPackage("com.coloros.speechassist")
                            || fp.hasPackage("com.oplus.speechassist")
                            || fp.hasPackage("com.oplus.mindspace")
                            || fp.hasPackage("com.oplus.battery")
                            || fp.hasPackage("com.oplus.safecenter")) {
                        return "pkg=coloros_oplus";
                    }
                    return null;
                }

                @Override
                public OemInterceptionDriver createDriver() {
                    return new ColorOsOplusDriver();
                }
            },
            new DriverMatcher() {
                @Override
                public String matchReason(DeviceFingerprint fp) {
                    return "fallback_generic";
                }

                @Override
                public OemInterceptionDriver createDriver() {
                    return new GenericAndroidDriver();
                }
            }
    );

    private static final Object LOCK = new Object();
    private static volatile ResolutionResult cachedResolution;
    private static volatile EffectiveDriverConfig cachedConfig;
    private static volatile boolean localHydrated = false;
    private static volatile boolean hydrationDispatched = false;
    private static volatile boolean loggedStartup = false;
    private static final AtomicInteger HOT_RELOAD_SEQ = new AtomicInteger(0);
    private static final CopyOnWriteArrayList<ConfigUpdateListener> LISTENERS =
            new CopyOnWriteArrayList<ConfigUpdateListener>();

    private OemDriverRegistry() {
    }

    /** Pure-Java deterministic driver resolver for both runtime and JVM unit tests. */
    public static ResolutionResult resolve(DeviceFingerprint fp) {
        DeviceFingerprint safeFp = fp != null
                ? fp
                : new DeviceFingerprint("", "", "", 34, "CN", "", "", "", "", "", "", "", "", null);
        for (int i = 0; i < REGISTRATIONS.size(); i++) {
            DriverMatcher m = REGISTRATIONS.get(i);
            String reason = m.matchReason(safeFp);
            if (reason != null) {
                return new ResolutionResult(m.createDriver(), reason, safeFp);
            }
        }
        return new ResolutionResult(new GenericAndroidDriver(), "fallback_generic", safeFp);
    }

    private static boolean isOnMainThreadSafe() {
        try {
            Looper main = Looper.getMainLooper();
            return main != null && Looper.myLooper() == main;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Zero-jank initialization:
     * - On Main Thread: resolves OEM driver instantly from Build/SystemProperties with ZERO disk I/O,
     *   ZERO JSON parsing, and ZERO PackageManager IPC, then hydrates disk cache / assets in background!
     * - On background thread: hydrates synchronously once and caches in memory.
     */
    public static ResolutionResult ensureInitialized(Context context) {
        ResolutionResult res = cachedResolution;
        if (res != null) {
            if (!localHydrated && !hydrationDispatched && context != null) {
                hydrationDispatched = true;
                RemoteProfileManager.hydrateLocalConfigAsync(context);
            }
            return res;
        }
        boolean onMain = isOnMainThreadSafe();
        if (!onMain) {
            // Compute full fingerprint & local profile OUTSIDE LOCK so UI Main Thread never blocks on background hydration.
            DeviceFingerprint fullFp = DeviceFingerprint.fromAndroidFull(context);
            ResolutionResult resolved = resolve(fullFp);
            EffectiveDriverConfig cfg = RemoteProfileManager.loadBestLocalConfig(context, resolved.driver, fullFp);
            synchronized (LOCK) {
                if (!localHydrated) {
                    cachedResolution = resolved;
                    cachedConfig = cfg;
                    localHydrated = true;
                    hydrationDispatched = true;
                    logActiveDriverOnce(resolved, cfg);
                }
                return cachedResolution;
            }
        }
        synchronized (LOCK) {
            if (cachedResolution == null) {
                DeviceFingerprint fastFp = DeviceFingerprint.fromAndroidFast(context);
                ResolutionResult resolved = resolve(fastFp);
                cachedResolution = resolved;
                cachedConfig = EffectiveDriverConfig.fromDefaultsOnly(
                        resolved.driver.getDriverId(),
                        resolved.driver.getDefaultProfileSection()
                );
                if (context != null && !hydrationDispatched) {
                    hydrationDispatched = true;
                    RemoteProfileManager.hydrateLocalConfigAsync(context);
                }
            }
            return cachedResolution;
        }
    }

    /** Called once from RemoteProfileManager's background executor to finish zero-jank cold-start hydration. */
    public static void applyInitialHydratedState(ResolutionResult fullResolution, EffectiveDriverConfig cfg) {
        if (fullResolution == null || cfg == null) return;
        synchronized (LOCK) {
            cachedResolution = fullResolution;
            cachedConfig = cfg;
            localHydrated = true;
            hydrationDispatched = true;
            logActiveDriverOnce(fullResolution, cfg);
        }
        notifyListeners(cfg);
    }

    public static int getHotReloadSeq() {
        return HOT_RELOAD_SEQ.get();
    }

    public static OemInterceptionDriver getActiveDriver(Context context) {
        return ensureInitialized(context).driver;
    }

    public static DeviceFingerprint getFingerprint(Context context) {
        return ensureInitialized(context).fingerprint;
    }

    public static EffectiveDriverConfig getActiveConfig(Context context) {
        ensureInitialized(context);
        EffectiveDriverConfig cfg = cachedConfig;
        if (cfg != null) {
            return cfg;
        }
        ResolutionResult res = ensureInitialized(context);
        cfg = EffectiveDriverConfig.fromDefaultsOnly(res.driver.getDriverId(), res.driver.getDefaultProfileSection());
        cachedConfig = cfg;
        return cfg;
    }

    /** Hot-reloads the effective config across the entire app without restarting AccessibilityService. */
    public static void applyProfileConfig(EffectiveDriverConfig newConfig) {
        if (newConfig == null) return;
        cachedConfig = newConfig;
        localHydrated = true;
        HOT_RELOAD_SEQ.incrementAndGet();
        notifyListeners(newConfig);
    }

    private static void notifyListeners(EffectiveDriverConfig cfg) {
        for (ConfigUpdateListener l : LISTENERS) {
            try {
                l.onProfileConfigUpdated(cfg);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void addConfigUpdateListener(ConfigUpdateListener listener) {
        if (listener != null && !LISTENERS.contains(listener)) {
            LISTENERS.add(listener);
        }
    }

    public static void removeConfigUpdateListener(ConfigUpdateListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static void logActiveDriverSummary(Context context) {
        ResolutionResult res = ensureInitialized(context);
        EffectiveDriverConfig cfg = getActiveConfig(context);
        Log.i(TAG, formatDiagnosticLine(res, cfg));
    }

    public static String formatDiagnosticLine(ResolutionResult res, EffectiveDriverConfig cfg) {
        return "Active OEM Driver: " + res.driver.getClass().getSimpleName()
                + " (brand=" + res.fingerprint.brand
                + ", region=" + res.fingerprint.region
                + ", rom=" + res.driver.getDisplayRomName(res.fingerprint)
                + ", api=" + res.fingerprint.sdkInt
                + ", match=" + res.matchReason
                + ", profile=v" + (cfg != null ? cfg.profileVersion : "1.0")
                + "/" + (cfg != null ? cfg.source : "builtin") + ")";
    }

    private static void logActiveDriverOnce(ResolutionResult res, EffectiveDriverConfig cfg) {
        if (!loggedStartup) {
            loggedStartup = true;
            try {
                Log.i(TAG, formatDiagnosticLine(res, cfg));
            } catch (Throwable ignored) {
            }
        }
    }
}
