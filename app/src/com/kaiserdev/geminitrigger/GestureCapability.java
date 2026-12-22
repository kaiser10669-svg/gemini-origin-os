package com.kaiserdev.geminitrigger;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;

/** Some OriginOS versions won't open Mini Screen while an enabled service can inject gestures. */
final class GestureCapability {
    static boolean available(AccessibilityService service) {
        if (service == null) return false;
        try {
            AccessibilityServiceInfo info = service.getServiceInfo();
            return info != null && (info.getCapabilities()
                    & AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0;
        } catch (RuntimeException disconnected) {
            return false;
        }
    }
}
