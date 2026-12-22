package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.EdgeVolumeGesture.*;

public final class EdgeVolumeGestureTest {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) {
        for (int density = 1; density <= 4; density++) {
            EdgeVolumeGesture g = new EdgeVolumeGesture(8 * density, density);
            float x = 349 * density, y = 410 * density;
            for (int mode = BOTH; mode <= HOLD; mode++) {
                g.begin(legacyMask(mode), x, y, 1000);
                check(g.sample(x + 2, y + 3, 1130, true) == (mode == BOTH || mode == TAP), "tap");
                check(!g.onTimeout(1600), "up cancelled timer");
                g.begin(legacyMask(mode), x, y, 1000);
                check(!g.sample(x - 2, y + 15 * density, 1050, false), "small vertical drift");
                check(g.sample(x - 3, y + 35 * density, 1070, false) == (mode == BOTH || mode == DOWN), "swipe");
                check(!g.sample(x, y + 80 * density, 1100, true), "only once");
                g.begin(legacyMask(mode), x, y, 1000);
                check(g.sample(x, y + 40 * density, 1110, true) == (mode == BOTH || mode == DOWN), "fast swipe at up");
                g.begin(legacyMask(mode), x, y, 1000);
                check(!g.sample(x - 20 * density, y + 1, 1060, false), "back");
                check(!g.sample(x, y + 56 * density, 1350, true), "no rebound");
                g.begin(legacyMask(mode), x, y, 1000);
                check(!g.sample(x + 25 * density, y - 2, 1020, false), "back from left");
                check(!g.sample(x, y, 1100, true), "no tap after back");
                g.begin(legacyMask(mode), x, y, 1000);
                check(!g.sample(x, y - 10 * density, 1110, false), "upward");
                check(!g.sample(x, y, 1200, true), "no tap after upward");
                g.begin(legacyMask(mode), x, y, 1000);
                check(!g.onTimeout(1000 + HOLD_MS - 1), "premature hold");
                check(g.onTimeout(1000 + HOLD_MS) == (mode == HOLD), "long press");
                check(!g.sample(x, y, 1630, true), "expired tap or repeated hold");
                g.begin(legacyMask(mode), x, y, 1000);
                check(g.sample(x, y, 1700, true) == (mode == HOLD), "late up without timer");
                g.begin(legacyMask(mode), x, y, 1000);
                g.cancel();
                check(!g.onTimeout(1900) && !g.sample(x, y + 160, 2000, true), "cancel, multi-touch and screen off");
            }
        }
        check(top(1600, 208, 52) == 728, "default screen");
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (int id : EdgeActions.OPTIONS) check(ids.add(id), "unique action");
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int kind : EdgeActions.GESTURES) {
            check(keys.add(EdgeActions.key(kind)) && keys.add(EdgeActions.target(kind)), "independent keys");
            for (int mode=BOTH;mode<=HOLD;mode++) {
                boolean volume = mode == BOTH ? kind == DOWN || kind == TAP : kind == mode;
                check(EdgeActions.defaultAction(mode,kind) == (volume ? GeminiPowerService.ACTION_VOLUME_PANEL
                        : EdgeActions.OFF), "legacy preferences preserved");
            }
        }
        for (int mask=0;mask<=30;mask+=2) {
            EdgeVolumeGesture g = new EdgeVolumeGesture(8f,1f);
            for (int kind : EdgeActions.GESTURES) {
                boolean enabled = (mask & 1 << kind) != 0;
                g.begin(mask,5,120,100);
                boolean action = kind==HOLD ? g.onTimeout(480) :
                        g.sample(5,kind==UP?72:kind==DOWN?168:120,185,true);
                check(action==enabled,"per-gesture mask");
                check(g.result()==(enabled?kind:0),"correct action kind");
                if (action) check(!g.sample(5,180,510,true),"one trigger");
            }
            g.begin(mask,5,120,100);
            g.sample(5,105,154,false);
            check(!g.sample(5,170,210,true), "reverse swipe does not trigger");
        }
        EdgeVolumeGesture simultaneous = new EdgeVolumeGesture(8,1);
        simultaneous.begin(30,0,20,0);
        check(simultaneous.sample(0,20,380,true) && simultaneous.result()==HOLD,"hold wins over tap");
        simultaneous.begin(30,0,20,0);
        check(simultaneous.sample(0,20,379,true) && simultaneous.result()==TAP,"tap before hold");
        check(top(1600, 256, 34) == 416, "changed size");
        check(top(600, 240, -1) == 0 && top(600, 240, 150) == 360, "visible bounds");
        System.out.println("PASS " + checks + " edge gesture checks");
    }
}
