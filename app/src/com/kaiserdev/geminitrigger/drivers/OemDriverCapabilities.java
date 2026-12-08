package com.kaiserdev.geminitrigger.drivers;

/**
 * Declares which triggers, menus, and system integrations are genuinely supported
 * by the active OEM driver (and not disabled by a remote profile kill-switch).
 */
public final class OemDriverCapabilities {

    public final boolean supportsDirectDoublePowerBridge;
    public final boolean supportsDoublePowerWalletIntercept;
    public final boolean supportsNativeAssistantIntercept;
    public final boolean supportsScreenTouchIntercept;
    public final boolean supportsOemDebloat;
    public final boolean supportsOemEngineerMenu;
    public final boolean supportsColorOsFastWalletDismiss;
    public final boolean supportsSideHardwareKeyGuard;

    public OemDriverCapabilities(
            boolean supportsDirectDoublePowerBridge,
            boolean supportsDoublePowerWalletIntercept,
            boolean supportsNativeAssistantIntercept,
            boolean supportsScreenTouchIntercept,
            boolean supportsOemDebloat,
            boolean supportsOemEngineerMenu,
            boolean supportsColorOsFastWalletDismiss,
            boolean supportsSideHardwareKeyGuard
    ) {
        this.supportsDirectDoublePowerBridge = supportsDirectDoublePowerBridge;
        this.supportsDoublePowerWalletIntercept = supportsDoublePowerWalletIntercept;
        this.supportsNativeAssistantIntercept = supportsNativeAssistantIntercept;
        this.supportsScreenTouchIntercept = supportsScreenTouchIntercept;
        this.supportsOemDebloat = supportsOemDebloat;
        this.supportsOemEngineerMenu = supportsOemEngineerMenu;
        this.supportsColorOsFastWalletDismiss = supportsColorOsFastWalletDismiss;
        this.supportsSideHardwareKeyGuard = supportsSideHardwareKeyGuard;
    }
}
