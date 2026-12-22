package com.kaiserdev.geminitrigger.drivers;

/**
 * Gold-standard Vivo OriginOS driver (Vivo X200 / X300 / X500 / X Fold / S / Y series).
 * Inherits verified OriginOS base with Vivo-specific PEM/ABE battery & engineer specs.
 */
public final class OriginOsVivoDriver extends OriginOsBaseDriver {

    private static final BatteryAntiSleepSpec SPEC = new BatteryAntiSleepSpec(
            "PEM",
            "Разрешите автозапуск и высокое энергопотребление в фоне (OriginOS PEM)",
            new String[][]{
                    {"com.vivo.abe", "com.vivo.abe.ui.PowerManagerActivity"},
                    {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                    {"com.iqoo.powersaving", "com.iqoo.powersaving.PowerSavingMainActivity"}
            },
            new String[][]{
                    {"com.vivo.engineermode", "com.vivo.engineermode.EngineerMode"},
                    {"com.iqoo.engineermode", "com.iqoo.engineermode.EngineerMode"},
                    {"com.vivo.factorymode", "com.vivo.factorymode.FactoryMode"}
            },
            "*#558#",
            "am start -n com.vivo.engineermode/.EngineerMode || am start -n com.iqoo.engineermode/.EngineerMode",
            new String[]{"vivo_ad_switch"}
    );

    @Override
    public String getDriverId() {
        return DRIVER_ORIGINOS_VIVO;
    }

    @Override
    public String getDisplayRomName(DeviceFingerprint fp) {
        return resolveOriginOsVersionLabel(fp);
    }

    @Override
    public String getCompactDriverBadge(DeviceFingerprint fp) {
        String reg = fp != null ? fp.region : "CN";
        return "Vivo · " + resolveOriginOsVersionLabel(fp) + " (" + reg + ")";
    }

    @Override
    public BatteryAntiSleepSpec getBatteryAndAntiSleepSpec() {
        return SPEC;
    }
}
