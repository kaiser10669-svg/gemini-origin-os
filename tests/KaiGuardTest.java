package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.KaiGuard.Watch.*;

public final class KaiGuardTest {
    private static void check(boolean ok, String msg) { if (!ok) throw new AssertionError(msg); }

    public static void main(String[] args) {
        GestureSetupCheck.State ready = new GestureSetupCheck.State(true, true, true, false, 1);
        GestureSetupCheck.State both = new GestureSetupCheck.State(true, true, true, true, 1);
        GestureSetupCheck.State off = new GestureSetupCheck.State(true, false, false, false, 0);
        GestureSetupCheck.State other = new GestureSetupCheck.State(true, false, false, true, 1);
        GestureSetupCheck.State unreadable = new GestureSetupCheck.State(false, false, false, false, -1);
        GestureSetupCheck.State disconnected = new GestureSetupCheck.State(true, true, false, false, 1);
        GestureSetupCheck.State transitioning = new GestureSetupCheck.State(true, true, true, false, 0);
        long today = 1797638400000L;
        check(!KaiGuard.plausibleCenterDate(2079030000L, today), "ignore 1970 factory stamp");
        check(!KaiGuard.plausibleCenterDate(0, today), "missing date");
        check(!KaiGuard.plausibleCenterDate(today + 1, today), "ignore future");
        check(KaiGuard.plausibleCenterDate(today - 60000, today), "valid package date");
        check(KaiGuard.canCheck(ready, true) && KaiGuard.canCheck(both, true), "live connection");
        check(!KaiGuard.canCheck(ready, false), "master disabled");
        for (GestureSetupCheck.State s : new GestureSetupCheck.State[]{off, other, unreadable,
                disconnected, transitioning, new GestureSetupCheck.State(true, true, true, false, -1)}) {
            check(!KaiGuard.canCheck(s, true), "no attempt without confirmed enabled and bound service");
        }
        KaiGuard.Stability stability = new KaiGuard.Stability();
        check(!stability.update(false, 0) && stability.dueIn(0) == -1, "no timer until bound");
        check(stability.update(true, 400) && stability.dueIn(400) == 10_000, "start on confirmed bind");
        check(!stability.update(true, 2000) && stability.dueIn(2000) == 8400, "observer bursts keep the deadline");
        check(!stability.update(true, 10399) && stability.dueIn(10399) == 1, "not confirmed early");
        check(stability.update(true, 10400) && "stable".equals(stability.status()), "ten full seconds");
        check(!stability.update(true, 12000) && stability.dueIn(12000) < 0, "no polling or repeat checks");
        check(!stability.update(false, 13000) && stability.dueIn(13000) < 0, "binding lost, permission unchanged");
        check(stability.update(true, 14000), "reconnected");
        stability.reset();
        check(stability.update(true, 21000) && !stability.update(true, 24000), "new bind resets the clock");
        check(!stability.update(false, 31000) && !"stable".equals(stability.status()), "loss at the deadline");
        for (GestureSetupCheck.State invalid : new GestureSetupCheck.State[]{unreadable, transitioning, disconnected, off}) {
            check(stability.update(true, 32000), "fresh measurement");
            check(!stability.update(KaiGuard.canCheck(invalid, true), 32900)
                    && stability.dueIn(33000) < 0, "cancel after " + invalid.status());
        }
        KaiGuard.Watch w = new KaiGuard.Watch();
        check(w.update(off, 0, true) == NONE && w.dueIn(10) == -1, "no alarm on first launch");
        check(w.update(ready, 7460, true) == NONE, "enabled from settings");
        check(w.update(transitioning, 7730, true) == NONE && w.dueIn(7730) < 0, "avoid transient flags");
        check(w.update(off, 7860, true) == NONE && w.dueIn(7860) == 2000, "verify delayed loss");
        check(w.update(off, 9859, true) == NONE && w.dueIn(9859) == 1, "not yet");
        check(w.update(off, 9860, true) == OFF, "one actual loss");
        check(w.earlyLoss(), "OriginOS trace: removed 400ms after enable");
        check(w.update(off, 14000, true) == NONE && w.dueIn(14000) < 0, "no duplicate");
        check(w.update(both, 16970, true) == RESTORED, "user re-enabled");
        check(w.update(off, 20480, true) == NONE && w.update(off, 22480, true) == EMPTY,
                "two services disappear");
        check(w.earlyLoss(), "early loss of multiple services");
        check(w.update(ready, 24700, true) == RESTORED, "second recovery");
        check(w.update(off, 25120, true) == NONE && w.update(off, 27120, true) == OFF, "third loss");
        check(w.update(disconnected, 29000, true) == RESTORED, "switch is on even while disconnected");
        check(w.update(disconnected, 32000, true) == NONE && w.dueIn(32000) < 0, "no removal on reconnect");
        w.update(off, 34000, true);
        check(w.update(ready, 34400, true) == NONE && w.dueIn(34400) < 0, "flap");
        w.update(off, 35500, true);
        check(w.update(unreadable, 38000, true) == NONE && w.dueIn(38000) < 0, "filtered read");
        w.update(both, 40000, true);
        check(w.update(other, 40100, true) == NONE && w.update(other, 42100, true) == OFF, "other survives");
        w.update(ready, 44000, true);
        w.update(off, 45000, true);
        check(w.update(off, 47000, false) == NONE && w.dueIn(47000) < 0, "master off");
        check(w.update(off, 50000, true) == NONE && w.dueIn(50000) < 0, "do not re-arm when already off");
        w.update(both, 51000, true);
        w.update(off, 51200, true);
        KaiGuard.Watch restarted = new KaiGuard.Watch();
        restarted.restore(w.checkpoint());
        check(restarted.update(off, 10, true) == NONE && restarted.dueIn(10) == 2000, "fresh grace after restart");
        check(restarted.update(off, 2010, true) == EMPTY, "loss during shutdown");
        check(!restarted.earlyLoss(), "no timing inference across restarts");
        restarted.restore(restarted.checkpoint());
        check(restarted.update(off, 6500, true) == NONE && restarted.dueIn(6500) < 0, "no repeat after restart");
        check(restarted.update(ready, 6800, true) == RESTORED, "restored while stopped");
        restarted.update(ready, 6900, false);
        check(restarted.checkpoint() == 0, "pause clears previous state");
        restarted.restore(98);
        check(restarted.checkpoint() == 0, "unknown state is not armed");
        for (long span : new long[]{9_999, 10_000, 30_000}) {
            KaiGuard.Watch boundary = new KaiGuard.Watch();
            boundary.update(off, 0, true);
            boundary.update(disconnected, 500, true);
            boundary.update(ready, 1300, true);
            boundary.update(off, 500 + span, true);
            check(boundary.update(off, 2500 + span, true) == OFF
                    && boundary.earlyLoss() == (span < 10_000), "use first loss before grace " + span);
        }
        KaiGuard.Watch existing = new KaiGuard.Watch();
        existing.update(ready, 0, true);
        existing.update(off, 70, true);
        check(existing.update(off, 2070, true) == OFF && !existing.earlyLoss(), "already enabled at startup");
        KaiGuard.Watch delayedFlag = new KaiGuard.Watch();
        GestureSetupCheck.State partial = GestureSetupCheck.parse("", "pkg", "pkg.Service", 1, false);
        delayedFlag.update(off, 0, true);
        delayedFlag.update(partial, 400, true);
        delayedFlag.update(ready, 440, true);
        delayedFlag.update(partial, 2550, true);
        check(delayedFlag.dueIn(2590) == -1, "partial list never starts loss timer");
        delayedFlag.update(off, 2600, true);
        check(delayedFlag.update(off, 4600, true) == OFF && delayedFlag.earlyLoss(),
                "separate updates to global and enabled list retain known switch timing");
        System.out.println("PASS KaiGuard: trace replay, 10s stability, early loss, empty list, rebind, restart, single notice");
    }
}
