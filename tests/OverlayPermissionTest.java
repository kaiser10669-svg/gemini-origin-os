package com.kaiserdev.geminitrigger;

/** Regression checks for losing the floating window grant after initial setup. */
public final class OverlayPermissionTest {
    public static void main(String[] args) {
        SetupGuideDialog.DiagnosticSummary setup = new SetupGuideDialog.DiagnosticSummary();
        setup.googleInstalled = setup.hasWriteSecure = setup.a11yRunning = setup.a11yListed = setup.voiceServiceConfigured = true;
        OriginOsTweaksEngine.ReadinessAudit audit = new OriginOsTweaksEngine.ReadinessAudit();
        audit.scorePercent = 86;
        for (boolean granted : new boolean[] {false, true, false}) {
            setup.overlayGranted = audit.overlayGranted = granted;
            int ready = setup.getReadyCount();
            if (ready != (granted ? 5 : 4) || (ready == SetupGuideDialog.TOTAL_AUTO_CHECKS) != granted)
                throw new AssertionError("Unexpected setup count " + ready + ", grant=" + granted);
            if (audit.showGreen() != granted)
                throw new AssertionError("Readiness must track the current grant");
        }
        audit.overlayGranted = true;
        audit.scorePercent = 79;
        if (audit.showGreen()) throw new AssertionError("Low score must still block green status");
        if (!OverlayPermission.guidance(true).contains("Hi Jovi") || OverlayPermission.guidance(false).contains("Hi Jovi"))
            throw new AssertionError("Only OriginOS should get Hi Jovi instructions");
        System.out.println("Overlay permission checks passed");
    }
}
