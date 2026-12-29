package com.kaiserdev.geminitrigger;

import static com.kaiserdev.geminitrigger.HomeLoopGesture.*;

public final class HomeLoopGestureTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    public static void main(String[] args) {
        // Stable insets accepted in 6.11.1 must work even on an offset workspace.
        for (int w : new int[]{720,1080,1260,1440}) {
            for (int side : new int[]{FIRST,LAST}) {
                int dx = side * (w / 45);
                int base = 62;
                int left = base + w / 20 + dx, right = base + w - w / 20 + dx;
                int offset = centerOffset(left, right, 1800, base, w, 2100, true);
                check(offset == dx && Math.abs(offset) > w / 200, "legacy resting offset");
                check(centerOffset(left, right, 1800, base, w, 2100, false) == NO_CENTER, "invisible");
                check(centerOffset(left, right, 900, base, w, 2100, true) == NO_CENTER, "miniature");
                check(centerOffset(left + side * w / 20, right + side * w / 20, 1800,
                        base, w, 2100, true) == NO_CENTER, "off edge");
                StableEdge stable = new StableEdge();
                check(stable.sample(side, dx, w, 0) == MIDDLE, "first wide frame");
                check(stable.sample(side, dx + 6, w, 42) == MIDDLE, "still rebounding");
                check(stable.sample(side, dx, w, 84) == MIDDLE, "new position");
                check(stable.sample(side, dx, w, 126) == side, "steady offset");
                check(stable.sample(-side, -dx, w, 150) == MIDDLE, "other edge resets");
                check(stable.sample(side, 0, w, 180) == side, "exact center fast path");
                for (boolean feed : new boolean[]{true,false}) {
                    EdgeReturn ret = new EdgeReturn();
                    ret.start(side,feed,520);
                    for (int now : new int[]{24,66,108}) {
                        int actual = stable.sample(side,dx,w,now);
                        int result = ret.check(now,true,true,actual);
                        check(now == 108 ? result == EdgeReturn.READY : result > 0, "stable return after pull");
                    }
                    stable.reset();
                }
            }
        }
        HomeLoopGesture g = new HomeLoopGesture();
        Landing l = new Landing();
        for (int target : new int[]{FIRST,LAST}) {
            l.start(target, 1000);
            check(l.check(-target, true, 1090) > 0, "source not destination");
            check(l.check(MIDDLE, true, 1175) > 0, "transition");
            check(l.check(target, true, 1260) == 48, "confirm twice");
            check(l.check(target, true, 1307) == 1, "briefly visible");
            check(l.check(MIDDLE, true, 1308) > 0, "movement resets confirmation");
            check(l.check(target, true, 1393) == 48, "new sample");
            check(l.check(target, true, 1441) == Landing.CONFIRMED && !l.pending(), "ready");
            check(l.check(target, true, 1500) == Landing.CANCELLED, "no double completion");
            l.start(target, 2000);
            check(l.check(target, false, 2090) == Landing.CANCELLED && !l.pending(), "grid changed");
            l.start(target, 3000);
            check(l.check(target, true, 3851) == Landing.CANCELLED && !l.pending(), "deadline");
            l.start(target, 4000);
            l.reset();
            check(l.check(target,true,4200) == Landing.CANCELLED, "away");
        }
        check(scanDelay(13,1260,15108)==70 && scanDelay(13,1260,0)==70, "quick settle at end");
        check(scanDelay(13,1260,1259)==210 && scanDelay(13,1260,15198)==210, "no early wrap");
        EdgeReturn f = new EdgeReturn();
        check(f.check(1,true,true,FIRST)==EdgeReturn.CANCEL, "no feed request");
        f.start(FIRST,true,850);
        check(f.check(90,true,false,MIDDLE)>0, "missing workspace");
        check(f.check(287,true,true,MIDDLE)>0, "first page still arriving");
        check(f.check(320,true,true,FIRST)==42, "first centered sample");
        check(f.check(352,true,true,FIRST)==10, "do not accept early focus event");
        check(f.check(362,true,false,FIRST)>0, "transient grid resize resets sample");
        check(f.check(406,true,true,FIRST)==42, "original width restored");
        check(f.check(448,true,true,FIRST)==EdgeReturn.READY && !f.pending(), "ready once");
        check(f.check(500,true,true,FIRST)==EdgeReturn.CANCEL, "no replay");
        f.start(FIRST,true,1200);
        check(f.check(605,true,true,FIRST)>0 && f.check(647,false,true,FIRST)==EdgeReturn.CANCEL, "different window");
        f.start(FIRST,true,1300);
        check(f.check(1180,true,true,LAST)==EdgeReturn.CANCEL, "wrong page");
        f.start(FIRST,true,1500);
        check(f.check(1470,true,true,FIRST)>0 && f.check(1512,true,true,FIRST)==EdgeReturn.CANCEL, "deadline during settling");
        f.start(FIRST,true,1750);
        check(f.check(1750,true,false,MIDDLE)==EdgeReturn.CANCEL, "deadline on missing workspace");
        f.start(FIRST,true,2000);
        f.reset();
        check(!f.pending() && f.check(1840,true,true,FIRST)==EdgeReturn.CANCEL, "away or locked");
        for (int edge : new int[]{LAST, FIRST}) {
            int base = edge == LAST ? 15108 : 0;
            check(!g.pull(edge,13,1260,base+edge*350,1000), "outward drag on vivo");
            check(g.holdDelay(edge,MIDDLE,true,1210) == 1191, "preserve clipped page during pause");
            check(g.holdDelay(edge,edge,true,1340) > 0, "still holding even when centered");
            check(g.pull(edge,13,1260,base+edge*36,1550), "release after a pause");
            check(g.holdDelay(edge,edge,true,1600) == 0, "consume only once");
            f.start(edge,false,2070);
            check(f.check(1574,true,true,MIDDLE)>0, "spring still moving");
            check(f.check(1616,true,true,edge)>0 && f.check(1640,true,true,MIDDLE)>0, "bounce");
            check(f.check(1682,true,true,edge)==42 && f.check(1724,true,true,edge)==EdgeReturn.READY, "steady on original edge");
            check(!f.pending(), "consume once");
            f.start(edge,false,2200);
            check(f.check(1850,true,false,MIDDLE)==EdgeReturn.CANCEL, "rotation or new grid");
            f.start(edge,false,2300);
            check(f.check(1930,true,true,-edge)==EdgeReturn.CANCEL, "already on opposite edge");
            f.start(edge,false,2400);
            check(f.check(2010,false,true,edge)==EdgeReturn.CANCEL, "window changed");
            f.start(edge,false,2500);
            check(f.check(2490,true,true,edge)>0 && f.check(2532,true,true,edge)==EdgeReturn.CANCEL, "timeout");
            for (int cause = 0; cause < 3; ++cause) {
                g.pull(edge,13,1260,base+edge*350,3000);
                check(g.holdDelay(edge,cause==1 ? -edge : MIDDLE,cause!=0,cause==2 ? 4401 : 3210)==0, "discard stale hold");
                check(!g.pull(edge,13,1260,base,4450), "no late wrap");
            }
        }
        for (int n : new int[]{0, 1, 31, 1000000}) {
            check(steps(FIRST,n) == 0 && steps(LAST,n) == 0, "unsupported count");
        }
        for (int w : new int[]{720,1080,1260,1440}) {
            for (int n = 2; n <= MAX_PAGES; n++) {
                check(steps(FIRST,n)==n-1 && steps(LAST,n)==1-n && steps(MIDDLE,n)==0, "steps");
                int last=(w-1)*(n-1);
                for (int edge : new int[]{FIRST,LAST}) {
                    int base = edge == FIRST ? 0 : last;
                    check(!g.pull(edge,n,w,base,10), "rest");
                    check(!g.pull(edge,n,w,base+edge*w/25,20), "jitter");
                    check(!g.pull(edge,n,w,base,30), "small recoil");
                    check(!g.pull(edge,n,w,base+edge*w/5,40), "no jump during drag");
                    check(g.pull(edge,n,w,base,160), "rebound");
                    check(!g.pull(edge,n,w,base,200), "no second jump");
                    g.pull(edge,n,w,base+edge*w/7,400);
                    check(!g.pull(edge,n,w,base,2500), "abandon old pull");
                    g.pull(edge,n,w,base+edge*w/7,3000);
                    g.reset();
                    check(!g.pull(edge,n,w,base,3100), "away or locked");
                    check(!g.pull(edge,n,w,base-edge*w/2,3200), "ordinary swipe");
                }
            }
        }
        check(!g.pull(LAST,13,1260,15245,1000), "vivo starts");
        check(!g.pull(LAST,13,1260,15364,1100), "vivo drag");
        check(g.pull(LAST,13,1260,15155,1320), "vivo release");
        check(!g.pull(LAST,13,1260,15108,1540), "vivo settled");
        check(enteringFeed(1260,701,-559,-1), "vivo feed opens");
        check(!committedFeedSwipe(1260,1036,0), "short cancelled swipe");
        check(!committedFeedSwipe(1260,200,600), "vertical motion in cards");
        check(committedFeedSwipe(1260,701,0), "deliberate pull");
        check(committedFeedSwipe(1260,-24,-1), "fast rebound");
        check(!enteringFeed(1260,0,-1,-1), "idle feed");
        check(!enteringFeed(1260,701,-559,580), "card scroll");
        check(!enteringFeed(1260,50,-60,0), "motion in open feed");
        check(!enteringFeed(1260,1072,188,0), "closing feed");
        System.out.println("PASS "+checks+" launcher loop checks");
    }
}
