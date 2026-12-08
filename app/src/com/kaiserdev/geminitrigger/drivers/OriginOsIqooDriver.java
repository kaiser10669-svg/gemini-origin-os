package com.kaiserdev.geminitrigger.drivers;

import com.kaiserdev.geminitrigger.drivers.profile.EffectiveDriverConfig;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Dedicated iQOO OriginOS driver (iQOO 12 / 13 / 15 / 16 / Neo / Z series).
 * Shares the verified OriginOS base while isolating iQOO Ultra Game Mode / Monster
 * overlay awareness, iQOO PowerSaving, and iQOO EngineerMode priorities.
 */
public final class OriginOsIqooDriver extends OriginOsBaseDriver {

    private static final Set<String> IQOO_GAME_OVERLAY_PKGS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "com.iqoo.ultragamemode",
            "com.vivo.gamecube",
            "com.vivo.gamewatch",
            "com.iqoo.monsterui"
    )));

    private static final BatteryAntiSleepSpec SPEC = new BatteryAntiSleepSpec(
            "PEM (iQOO)",
            "Разрешите автозапуск и исключите из режима Monster / iQOO PowerSaving",
            new String[][]{
                    {"com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingMainActivity"},
                    {"com.vivo.abe", "com.vivo.abe.ui.PowerManagerActivity"},
                    {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"}
            },
            new String[][]{
                    {"com.iqoo.engineermode", "com.iqoo.engineermode.EngineerMode"},
                    {"com.vivo.engineermode", "com.vivo.engineermode.EngineerMode"},
                    {"com.vivo.factorymode", "com.vivo.factorymode.FactoryMode"}
            },
            "*#558#",
            "am start -n com.iqoo.engineermode/.EngineerMode || am start -n com.vivo.engineermode/.EngineerMode",
            new String[]{"vivo_ad_switch"}
    );

    @Override
    public String getDriverId() {
        return DRIVER_ORIGINOS_IQOO;
    }

    @Override
    public String getDisplayRomName(DeviceFingerprint fp) {
        return resolveOriginOsVersionLabel(fp) + " (iQOO)";
    }

    @Override
    public String getCompactDriverBadge(DeviceFingerprint fp) {
        String reg = fp != null ? fp.region : "CN";
        return "iQOO · " + resolveOriginOsVersionLabel(fp) + " (" + reg + ")";
    }

    @Override
    public boolean isSystemOrOverlayPackage(String pkg, EffectiveDriverConfig cfg) {
        if (pkg != null && IQOO_GAME_OVERLAY_PKGS.contains(pkg)) {
            return true;
        }
        return super.isSystemOrOverlayPackage(pkg, cfg);
    }

    @Override
    public EventClassification classifyEvent(String pkg, String cls, int eventType,
                                             boolean cameraActive, EffectiveDriverConfig cfg) {
        if (pkg != null && IQOO_GAME_OVERLAY_PKGS.contains(pkg)) {
            // Never hijack iQOO Ultra Game Mode / Monster sidebar overlays
            return new EventClassification(EventClassification.Kind.SYSTEM_NON_RETURNABLE, pkg, pkg,
                    cls != null ? cls : "", "iqoo_game_overlay");
        }
        return super.classifyEvent(pkg, cls, eventType, cameraActive, cfg);
    }

    @Override
    public BatteryAntiSleepSpec getBatteryAndAntiSleepSpec() {
        return SPEC;
    }
}
