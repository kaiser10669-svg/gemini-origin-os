package com.kaiserdev.geminitrigger.drivers;

/**
 * Immutable ROM-specific specification for autostart, battery anti-sleep killer,
 * hidden engineering menus, and OEM ad-switch keys.
 */
public final class BatteryAntiSleepSpec {

    public final String killerName;
    public final String autostartHint;
    public final String[][] bgPowerComponents;
    public final String[][] engineerMenuComponents;
    public final String engineerDialCode;
    public final String engineerShellCommand;
    public final String[] adSwitchSettingKeys;

    public BatteryAntiSleepSpec(
            String killerName,
            String autostartHint,
            String[][] bgPowerComponents,
            String[][] engineerMenuComponents,
            String engineerDialCode,
            String engineerShellCommand,
            String[] adSwitchSettingKeys
    ) {
        this.killerName = killerName != null ? killerName : "Doze";
        this.autostartHint = autostartHint != null ? autostartHint : "";
        this.bgPowerComponents = bgPowerComponents != null ? bgPowerComponents : new String[0][0];
        this.engineerMenuComponents = engineerMenuComponents != null ? engineerMenuComponents : new String[0][0];
        this.engineerDialCode = engineerDialCode != null ? engineerDialCode : "";
        this.engineerShellCommand = engineerShellCommand != null ? engineerShellCommand : "";
        this.adSwitchSettingKeys = adSwitchSettingKeys != null ? adSwitchSettingKeys : new String[0];
    }
}
