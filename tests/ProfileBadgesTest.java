package com.kaiserdev.geminitrigger;

import java.util.*;

public final class ProfileBadgesTest {
    private static void expect(Object actual,Object expected) {
        if (!Objects.equals(actual,expected)) throw new AssertionError(actual+" != "+expected);
    }

    public static void main(String[] args) {
        String pkg = "com.whatsapp";
        List<IconBadgeEngine.NotifRecord> records = Arrays.asList(
            new IconBadgeEngine.NotifRecord(pkg,"group",true,false,5,0,0),
            new IconBadgeEngine.NotifRecord(pkg,"group",true,false,22,0,0,999),
            new IconBadgeEngine.NotifRecord(pkg,"group",false,false,0,3,0,999),
            new IconBadgeEngine.NotifRecord(pkg,"group",false,false,0,0,2,10),
            new IconBadgeEngine.NotifRecord(pkg,"group",false,true,10,0,0,999));
        Map<String,Integer> counts = IconBadgeEngine.computeUnreadCounts(records);
        expect(counts.size(),3);
        expect(counts.get(pkg),5);
        expect(counts.get(pkg+"@999"),3);
        expect(counts.get(pkg+"@10"),2);
        Map<String,Integer> labels = new HashMap<>();
        labels.put("whatsapp",5);
        labels.put("@999:whatsapp",3);
        for (String text : Arrays.asList("WhatsApp (клон)", "Клон приложения: WhatsApp", "WhatsApp (Clone)",
                "WhatsApp, клон приложения", "||.WhatsApp", "WhatsApp（分身）")) {
            expect(HomeBadgeOverlayController.isCloneLabel(text),true);
            expect(HomeBadgeOverlayController.matchLabel(text,labels,true),3);
        }
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp",labels,true),3);
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp, 5 unread",labels,false),5);
        labels.remove("@999:whatsapp");
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp (клон)",labels,true),null);

        List<HomeBadgeOverlayController.BadgeItem> stableA = Arrays.asList(
                new HomeBadgeOverlayController.BadgeItem(320f, 540f, "1", false),
                new HomeBadgeOverlayController.BadgeItem(640f, 540f, "3", false)
        );
        List<HomeBadgeOverlayController.BadgeItem> stableB = Arrays.asList(
                new HomeBadgeOverlayController.BadgeItem(322f, 539f, "1", false),
                new HomeBadgeOverlayController.BadgeItem(639f, 542f, "3", false)
        );
        List<HomeBadgeOverlayController.BadgeItem> shifted = Arrays.asList(
                new HomeBadgeOverlayController.BadgeItem(280f, 540f, "1", false),
                new HomeBadgeOverlayController.BadgeItem(640f, 540f, "3", false)
        );
        expect(HomeBadgeOverlayController.areBadgePositionsStable(stableA, stableB, 9f), true);
        expect(HomeBadgeOverlayController.areBadgePositionsStable(stableA, shifted, 9f), false);
        expect(HomeBadgeOverlayController.areBadgePositionsStable(stableA, stableA.subList(0, 1), 9f), false);

        expect(GeminiPowerService.shouldIncludeLauncherScrollEvents(
                GeminiPowerService.A11Y_MODE_ECO_IDLE, true, true, true, false), true);
        expect(GeminiPowerService.shouldIncludeLauncherScrollEvents(
                GeminiPowerService.A11Y_MODE_BOOST_ACTIVE, true, true, true, false), true);
        expect(GeminiPowerService.shouldIncludeLauncherScrollEvents(
                GeminiPowerService.A11Y_MODE_ECO_IDLE, true, false, true, false), false);
        expect(GeminiPowerService.resolveNotificationTimeoutMs(
                GeminiPowerService.A11Y_MODE_ECO_IDLE, true, false), 0L);
        expect(GeminiPowerService.resolveNotificationTimeoutMs(
                GeminiPowerService.A11Y_MODE_ECO_IDLE, false, false), 100L);
        expect(GeminiPowerService.resolveNotificationTimeoutMs(
                GeminiPowerService.A11Y_MODE_ECO_IDLE, true, true), 35L);
        expect(GeminiPowerService.resolveNotificationTimeoutMs(
                GeminiPowerService.A11Y_MODE_OFF, true, false), 1000L);
        expect(GeminiPowerService.shouldIgnoreWidgetOverlayDrop(
                "com.google.android.googlequicksearchbox", "android.widget.FrameLayout", true), true);
        expect(GeminiPowerService.shouldIgnoreWidgetOverlayDrop(
                "com.google.android.googlequicksearchbox", "android.widget.FrameLayout", false), false);
        expect(GeminiPowerService.shouldIgnoreWidgetOverlayDrop(
                "org.telegram.messenger.web", "org.telegram.messenger.PremiumIcon", true), false);

        System.out.println("Profile badges passed");
    }
}
