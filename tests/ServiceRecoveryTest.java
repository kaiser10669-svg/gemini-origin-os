package com.kaiserdev.geminitrigger;

public final class ServiceRecoveryTest {
    private static void check(boolean value, String test) {
        if (!value) throw new AssertionError(test);
    }

    public static void main(String[] args) {
        String pkg = "org.test.kai", cls = pkg + ".Service";
        String full = pkg + "/" + cls, shortName = pkg + "/.Service";
        check(ShizukuHelper.containsService("other/.A:" + full + ":other/.B", pkg, cls), "full");
        check(ShizukuHelper.containsService("other/.A: " + shortName + " ", pkg, cls), "short");
        for (String bad : new String[]{null, "", "null", full + "2", shortName + "Extra", "x" + full}) {
            check(!ShizukuHelper.containsService(bad, pkg, cls), "exact component matching");
        }
        String others = "other/.A:second/second.B";
        check((others + ":" + full).equals(ShizukuHelper.serviceListForSetup(others, others, true, pkg, cls)),
                "preserve all other services");
        for (String existing : new String[]{full, shortName, others + ":" + shortName}) {
            check(ShizukuHelper.serviceListForSetup(existing, existing, true, pkg, cls) == null,
                    "never rewrite a listed service");
        }
        for (String empty : new String[]{null, "", " ", "null"}) {
            check(ShizukuHelper.serviceListForSetup(empty, empty, true, pkg, cls) == null,
                    "never replace an unreadable active list");
            check(full.equals(ShizukuHelper.serviceListForSetup(empty, empty, false, pkg, cls)),
                    "setup from empty");
        }
        check(ShizukuHelper.serviceListForSetup(others, "other/.A", true, pkg, cls) == null, "concurrent edit");
        check(ShizukuHelper.serviceListForSetup(full, null, false, pkg, cls) == null, "concurrent disable");
        check("Система освободила память".equals(LocalExitHistory.label(3)), "low memory");
        check("Обновление приложения".equals(LocalExitHistory.label(16)), "update");
        check("Изменились разрешения".equals(LocalExitHistory.label(8)), "permissions");
        check("Другая причина".equals(LocalExitHistory.label(99)), "unknown exit");
        SetupGuideDialog.DiagnosticSummary d = new SetupGuideDialog.DiagnosticSummary();
        d.a11yListed = d.hasWriteSecure = d.autoConfigPrefDone = true;
        check(!d.isAccessibilityConfigured() && !d.isShizukuStepDone(), "listed but unbound");
        d.a11yRunning = true;
        d.a11yListed = false;
        check(!d.isAccessibilityConfigured() && !d.isShizukuStepDone(), "stale service instance");
        d.a11yListed = true;
        d.a11yChecking = true;
        check(!d.isAccessibilityConfigured() && !d.isShizukuStepDone(), "setup in progress");
        d.a11yChecking = false;
        GestureSetupCheck.State ready = GestureSetupCheck.parse(others + ":" + shortName, pkg, cls, 1, true);
        GestureSetupCheck.State removed = GestureSetupCheck.parse(others, pkg, cls, 1, true);
        GestureSetupCheck.State cleared = GestureSetupCheck.parse("", pkg, cls, 0, false);
        GestureSetupCheck.State hidden = GestureSetupCheck.parse(null, pkg, cls, 1, true);
        GestureSetupCheck.State waiting = GestureSetupCheck.parse(full, pkg, cls, 1, false);
        GestureSetupCheck.State globalOff = GestureSetupCheck.parse(full, pkg, cls, 0, true);
        check(ready.ready() && ready.other, "bound and listed");
        check(!removed.ready() && !hidden.ready() && !waiting.ready() && !globalOff.ready(), "all signals required");
        check("global_off".equals(globalOff.status()), "global disabled");
        check("disconnected".equals(waiting.status()), "pending service");
        GestureSetupCheck.Trial checkup = new GestureSetupCheck.Trial(0);
        checkup.observe(ready, 1000);
        check(!checkup.stable(8999), "do not trust first connection");
        checkup.observe(removed, 6000);
        check(!checkup.stable(10000) && "removed".equals(checkup.result(removed)), "video transient activation");
        checkup.observe(hidden, 6500);
        check("unknown".equals(checkup.result(hidden)), "filtered list is inconclusive");
        checkup.observe(cleared, 7500);
        check("list_cleared".equals(checkup.result(cleared)), "loss of several services");
        checkup.observe(waiting, 8000);
        check("lost_binding".equals(checkup.result(waiting)), "enabled but lost connection");
        checkup.observe(ready, 9000);
        check(!checkup.stable(16999) && checkup.stable(17000), "reconnected stable");
        check("connected".equals(checkup.result(ready)), "restoration");
        GestureSetupCheck.Trial solo = new GestureSetupCheck.Trial(0);
        solo.observe(GestureSetupCheck.parse(full, pkg, cls, 1, true), 1);
        solo.observe(cleared, 2);
        check("removed".equals(solo.result(cleared)), "never assume a second app");
        check(d.isAccessibilityConfigured() && d.isShizukuStepDone(), "connected");
        check(KaiNotificationListenerService.canRequestRebind(true,true,false,100,-1), "first");
        check(!KaiNotificationListenerService.canRequestRebind(true,false,false,100,-1), "revoked");
        check(!KaiNotificationListenerService.canRequestRebind(true,true,true,100,-1), "connected");
        check(!KaiNotificationListenerService.canRequestRebind(false,true,false,100,-1), "disabled");
        check(!KaiNotificationListenerService.canRequestRebind(true,true,false,30099,100), "cooldown");
        check(KaiNotificationListenerService.canRequestRebind(true,true,false,30100,100), "later unlock");
        check(GestureProtection.supportsAuto("originos_vivo"), "vivo");
        check(GestureProtection.supportsAuto("originos_iqoo"), "iQOO");
        check(!GestureProtection.supportsAuto("generic") && !GestureProtection.supportsAuto("coloros_oplus"), "scope");
        long now = 123456789L;
        LocalExitHistory.Entry recent = new LocalExitHistory.Entry(now-5000,3);
        LocalExitHistory.Entry older = new LocalExitHistory.Entry(now-10000,3);
        check(!LocalExitHistory.repeatedEvictions(null, now), "history unavailable");
        check(!LocalExitHistory.repeatedEvictions(java.util.Collections.emptyList(), now), "empty");
        check(!LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent), now), "one incident");
        check(!LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent,recent), now), "duplicate");
        check(LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent,older), now), "two incidents");
        for (long stamp : new long[]{now+1L,now-86_400_000L,now-86_400_001L}) {
            check(!LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent,
                    new LocalExitHistory.Entry(stamp,3)), now), "outside time window");
        }
        for (int reason : new int[]{0, 2, 4, 5, 6, 8, 10, 11, 16}) {
            LocalExitHistory.Entry other = new LocalExitHistory.Entry(now-7000,reason);
            check(!LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent, other), now), "not an eviction " + reason);
            check(LocalExitHistory.repeatedEvictions(java.util.Arrays.asList(recent,other,older), now)
                    == (reason != 10 && reason != 11), "respect user stop " + reason);
        }
        check(!BackTapDetector.stale(1650, 500, 0), "registration grace");
        check(!BackTapDetector.stale(6000, 500, 5900), "acceleration current");
        check(BackTapDetector.stale(1800, 500, 0), "silent registration");
        check(BackTapDetector.stale(6000, 500, 2100), "stream stopped");
        check(GestureProtection.shouldProtect(false,false,false,true,true,true), "adaptive");
        check(!GestureProtection.shouldProtect(true,false,true,true,true,true), "explicit off wins");
        check(GestureProtection.shouldProtect(true,true,false,false,false,true), "explicit on");
        check(GestureProtection.shouldProtect(false,false,true,false,false,true), "OEM default");
        check(!GestureProtection.shouldProtect(false,false,false,true,true,false), "not connected");
        check(!GestureProtection.shouldProtect(false,false,false,true,false,true), "no eviction");
        check(!GestureProtection.shouldProtect(false,false,false,false,true,true), "unsupported");
        check(!GeminiPowerService.needsProfileRestore(3, 12, 3, 12, 7, 100L, 100L), "extra system flags");
        check(GeminiPowerService.needsProfileRestore(3, 12, 3, 4, 7, 100L, 100L), "lost events");
        check(GeminiPowerService.needsProfileRestore(3, 12, 3, 12, 1, 100L, 100L), "lost flags");
        check(GeminiPowerService.needsProfileRestore(-1, 0, 0, 0, 0, 100L, 100L), "needs initial configuration");
        check(GeminiPowerService.needsProfileRestore(3, 12, 3, 12, 7, 100L, 1000L), "stuck pause timeout");
        check(GeminiPowerService.needsProfileRestore(-1, 32, 1, 32, 1, 120L, 120L), "stale sleep profile after null read");
        check(!GeminiPowerService.needsProfileRestore(3, 12, 3, 12, 7, 0L, 0L), "immediate delivery remains valid");
        System.out.println("PASS component checks, recovery, timeout and event masks");
    }
}
