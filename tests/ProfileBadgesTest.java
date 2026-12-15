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
        System.out.println("Profile badges passed");
    }
}
