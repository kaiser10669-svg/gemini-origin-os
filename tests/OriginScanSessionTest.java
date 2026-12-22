package com.kaiserdev.geminitrigger.drivers;

import static com.kaiserdev.geminitrigger.drivers.EventClassification.Kind.*;

public final class OriginScanSessionTest {
    private static int checks;
    private static void check(boolean v) {
        if (!v) throw new AssertionError("Scanner case " + (checks + 1));
        checks++;
    }

    public static void main(String[] args) {
        String wallet = "com.vivo.wallet", touch = "com.vivo.vtouch";
        String swipe = "com.vivo.pay.swing.activity.NewSwipeActivity";
        String result = "com.vivo.scanner.view.TransSystemScanResultActivity";
        for (OriginOsBaseDriver drv : new OriginOsBaseDriver[]{new OriginOsVivoDriver(), new OriginOsIqooDriver()}) {
            for (int type : new int[]{32, 4194304, 2048}) {
                check(drv.classifyEvent(wallet, result, type, false, null).kind == CAMERA);
                check(drv.classifyEvent(wallet, "com.vivo.pay.swing.activity.ScannedResultActivity", type, false, null).kind == CAMERA);
                check(drv.classifyEvent(touch, "com.vivo.camerascan.ui.CameraActivity", type, false, null).kind == CAMERA);
                check(drv.classifyEvent(wallet, swipe, type, false, null).kind == WALLET_OVERLAY);
                check(drv.classifyEvent(wallet, "WalletSettingsActivity", type, false, null).kind == WALLET_SETTINGS);
                check(drv.classifyEvent(touch, "android.widget.FrameLayout", type, false, null).kind == SCREEN_TOUCH_OVERLAY);
            }
        }
        OriginScanSession s = new OriginScanSession();
        check(!OriginScanSession.isScanner("org.example",result));
        check(!OriginScanSession.isScanner(wallet,null));
        check(!s.blocksOverlay(100, null, true));
        s.enter(100);
        check(s.blocksOverlay(120, "android.widget.FrameLayout", false));
        check(s.blocksOverlay(150, "active_root", true));
        check(s.blocksOverlay(20000, "", true));
        check(!s.blocksOverlay(20001, swipe, true));
        check(!s.active(20002));
        s.enter(30000);
        s.leave(32000);
        s.leave(33000);
        check(s.blocksOverlay(33199, "android.view.View", true));
        check(!s.blocksOverlay(33200, "", false));
        s.enter(34000);
        check(!s.blocksOverlay(34100, "CircleToSearchOverlay", false));
        s.enter(35000);
        check(!s.active(335000));
        s.enter(400000);
        s.reset();
        check(!s.active(400001));
        System.out.println("PASS " + checks + " OriginOS scanner, result and intentional gesture checks");
    }
}
