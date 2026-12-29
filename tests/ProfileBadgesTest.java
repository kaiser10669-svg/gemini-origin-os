package com.kaiserdev.geminitrigger;

import java.util.*;

public final class ProfileBadgesTest {
    private static float sample(BadgeSlide.Motion m, int x, long now, int width) {
        m.observe(x, now);
        return m.frame(now, width);
    }

    private static void expect(Object actual,Object expected) {
        if (!Objects.equals(actual,expected)) throw new AssertionError(actual+" != "+expected);
    }

    private static IconBadgeEngine.Snapshot legacy(Map<String, Integer> counts) {
        return new IconBadgeEngine.Snapshot(counts, Set.of(999));
    }

    private static void testCloneProfiles() {
        String clone = "android.os.usertype.profile.CLONE";
        expect(BadgeProfiles.isClone(10, clone), true);
        expect(BadgeProfiles.isClone(999, null), true);
        expect(BadgeProfiles.isClone(10, null), false);
        expect(BadgeProfiles.isClone(0, clone), false);
        for (String type : List.of("MANAGED", "PRIVATE", "RESTRICTED")) {
            expect(BadgeProfiles.isClone(999, "android.os.usertype.profile." + type), false);
            expect(BadgeProfiles.isClone(10, "android.os.usertype.profile." + type), false);
        }
        for (String app : List.of("com.whatsapp","com.whatsapp.w4b","ru.oneme.app","com.maxmessenger",
                "org.telegram.messenger","org.telegram.messenger.web")) {
            Map<String, Integer> raw = Map.of(app,5,app+"@10",3,app+"@11",8);
            IconBadgeEngine.Snapshot snapshot = new IconBadgeEngine.Snapshot(raw,Set.of(10));
            expect(IconBadgeEngine.selectCounts(snapshot,Set.of(app),Set.of(),false,false),
                    Map.of(app,5,app+"@10",3));
            expect(snapshot.cloneCount(app),3);
            expect(IconBadgeEngine.selectCounts(snapshot,Set.of(app),Set.of(app),true,true).isEmpty(),true);
            expect(IconBadgeEngine.selectCounts(snapshot,Set.of(),Set.of(),false,false).isEmpty(),true);
            expect(new IconBadgeEngine.Snapshot(raw,Set.of()).cloneCount(app),0);
            expect(new IconBadgeEngine.Snapshot(raw,Set.of(10,11)).cloneCount(app),0);
            IconBadgeEngine.Snapshot only = new IconBadgeEngine.Snapshot(Map.of(app+"@10",3),Set.of(10));
            expect(IconBadgeEngine.selectCounts(only,Set.of(app),Set.of(),false,false),Map.of(app+"@10",3));
        }
        for (String label : List.of("WhatsApp","MAX","Макс","Telegram","VK")) {
            String lower=label.toLowerCase(Locale.ROOT);
            Map<String,Integer> map=Map.of(lower,5, HomeBadgeOverlayController.CLONE_PREFIX+lower,3);
            for (String variant : List.of("||"+label, "Ⅱ"+label, "‖"+label, "∥"+label, "｜｜."+label, label+"(клон)",
                    label+"【分身】", "Клон приложения: "+label, label+" (Clone), 1 unread",
                    label+"，应用分身", "II. "+label, "Ⅱ·"+label, "ⅱ•"+label, "\u200fII•\u202f"+label,
                    "｜\u200b｜."+label, "Ⅱ\u2060"+label)) {
                expect(HomeBadgeOverlayController.isCloneLabel(variant),true);
                if (!Objects.equals(HomeBadgeOverlayController.matchLabel(variant,map,true),3))
                    throw new AssertionError("clone label mismatch: " + variant);
                expect(HomeBadgeOverlayController.matchLabel(variant,Map.of(lower,5),true),null);
            }
            expect(HomeBadgeOverlayController.matchLabel(label,map,false),5);
            expect(HomeBadgeOverlayController.isCloneLabel(label),false);
        }
        Map<String,Integer> renamed = new HashMap<>();
        renamed.put("whatsapp",8);
        renamed.put(HomeBadgeOverlayController.CUSTOM_PREFIX + "wa 2",1);
        boolean cloneIcon = HomeBadgeOverlayController.isCustomClone("WA 2", "WhatsApp", renamed);
        expect(cloneIcon,true);
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp",renamed,cloneIcon),null);
        renamed.put(HomeBadgeOverlayController.CLONE_PREFIX + "wa 2",4);
        expect(HomeBadgeOverlayController.matchLabel("WA 2",renamed,cloneIcon),4);
        expect(HomeBadgeOverlayController.isCustomClone("WhatsApp",null,renamed),false);
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp",renamed,false),8);
    }

    private static void testChangingSelection() {
        String tg = "org.telegram.messenger.web";
        String vk = "com.vkontakte.android";
        String wa = "com.whatsapp";
        String ig = "com.instagram.android";
        Set<String> selected = new LinkedHashSet<>(Arrays.asList(tg, vk, wa, ig, "mail", "max", "viber"));
        Set<String> muted = new HashSet<>();
        Map<String, Integer> live = new HashMap<>(Map.of(tg, 90, vk, 15));

        // The screen recording starts with two live counts and five demo badges.
        Map<String, Integer> preview = IconBadgeEngine.selectCounts(legacy(live), selected, muted, true, false);
        expect(preview.size(), 7);
        expect(preview.get(wa), 3);
        expect(preview.get(tg), 90);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false), Map.of(tg, 90, vk, 15));
        expect(live.size(), 2);

        selected.remove(tg);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false), Map.of(vk, 15));
        selected.remove(vk);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false), Collections.emptyMap());
        Map<String, Integer> zeros = IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, true);
        expect(zeros.size(), 5);
        expect(zeros.get(ig), 0);
        expect(zeros.containsKey(vk), false);
        live.put(tg, 91);
        selected.add(tg);
        selected.add(vk);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false), Map.of(tg, 91, vk, 15));

        // Selection changes during preview must not resurrect disabled packages at expiry.
        live.put(wa, 7);
        live.put(wa + "@999", 2);
        selected.remove(vk);
        muted.add(ig);
        Map<String, Integer> during = IconBadgeEngine.selectCounts(legacy(live), selected, muted, true, true);
        expect(during.get("mail"), 3);
        expect(during.get(wa), 7);
        expect(during.containsKey(vk), false);
        expect(during.containsKey(ig), false);
        Map<String, Integer> after = IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, true);
        expect(after.get("mail"), 0);
        expect(after.containsKey(vk), false);
        expect(after.containsKey(ig), false);
        expect(after.get(wa + "@999"), 2);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false),
                Map.of(tg, 91, wa, 7, wa + "@999", 2));
        selected.remove(wa);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false), Map.of(tg, 91));
        selected.add(wa);
        live.remove(wa);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, true).get(wa), 0);
        expect(IconBadgeEngine.selectCounts(legacy(live), selected, muted, false, false),
                Map.of(tg, 91, wa + "@999", 2));
    }

    private static void testCloneUpdates() {
        Map<String,String> titles=Map.of("com.whatsapp","WhatsApp","ru.oneme.app","MAX",
                "org.telegram.messenger.web","Telegram","com.vkontakte.android","VK");
        for (String pkg : titles.keySet()) {
            String title=titles.get(pkg);
            String normalized=IconBadgeEngine.normalizeIconLabel(title);
            String marked="Ⅱ·"+title;
            List<IconBadgeEngine.NotifRecord> active=new ArrayList<>();
            active.add(new IconBadgeEngine.NotifRecord(pkg,"inbox",false,false,8,0,0));
            active.add(new IconBadgeEngine.NotifRecord(pkg,"inbox",true,false,2,0,0,999));
            active.add(new IconBadgeEngine.NotifRecord(pkg,"inbox",false,false,0,2,0,999));
            active.add(new IconBadgeEngine.NotifRecord(pkg,"inbox",false,false,40,0,0,10));
            for (int step=0;step<3;step++) {
                Map<String,Integer> visible=IconBadgeEngine.selectCounts(
                    legacy(IconBadgeEngine.computeUnreadCounts(active)),Set.of(pkg),Set.of(),false,false);
                Map<String,Integer> labels=new HashMap<>();
                if (visible.containsKey(pkg)) labels.put(normalized,visible.get(pkg));
                if (visible.containsKey(pkg+"@999")) labels.put(HomeBadgeOverlayController.CLONE_PREFIX+normalized,visible.get(pkg+"@999"));
                expect(HomeBadgeOverlayController.matchLabel(marked,labels,HomeBadgeOverlayController.isCloneLabel(marked)),step==0?2:null);
                expect(HomeBadgeOverlayController.matchLabel(title,labels,false),step<2?8:null);
                if(step==0) active.removeIf(n -> n.key.endsWith("@999"));
                if(step==1) active.removeIf(n -> n.key.equals(pkg));
            }
        }
    }

    private static void testBadgePlacement() {
        int numbers = IconBadgeEngine.STYLE_NUMBER;
        // Actual OriginOS 7 five-column grid, 1260 x 2772 at 490 dpi.
        HomeBadgeOverlayController.BadgeItem themed =
                HomeBadgeOverlayController.placeBadge(394, 1576, 235, 1260, 490f/160f, true, 0, numbers);
        expect(Math.round(themed.cx), 450);
        expect(Math.round(themed.cy), 1616);
        expect(Math.round(HomeBadgeOverlayController.placeBadge(394, 1576, 235, 1260,
                490f/160f, true, 24, numbers).cx), 450);
        HomeBadgeOverlayController.BadgeItem vivo =
                HomeBadgeOverlayController.placeBadge(170, 436, 320, 1440, 4f, true, 2, numbers);
        expect(vivo.cx, 252f);
        expect(vivo.cy, 484f);
        HomeBadgeOverlayController.BadgeItem single =
                HomeBadgeOverlayController.placeBadge(159, 2045, 235, 1260, 490f/160f, true, 1, numbers);
        expect(Math.round(single.cx), 222);
        expect(Math.round(single.cy), 2082);
        expect(HomeBadgeOverlayController.hasNativeBadge("WhatsApp, 1 новое сообщение",null), true);
        expect(HomeBadgeOverlayController.hasNativeBadge("Telegram, 3 unread",null), true);
        expect(HomeBadgeOverlayController.hasNativeBadge("Telegram", "通知"), false);
        expect(HomeBadgeOverlayController.hasNativeBadge("Telegram", "2条未读消息"), true);
        expect(HomeBadgeOverlayController.hasNativeBadge("MAX","Уведомления: 12"), true);
        expect(HomeBadgeOverlayController.hasNativeBadge("WhatsApp",null), false);
        expect(HomeBadgeOverlayController.hasNativeBadge("Mail, 0 notifications",null), false);
        expect(HomeBadgeOverlayController.hasNativeBadge("Calendar, 17",null), false);
        expect(vivo.text, "2");
        HomeBadgeOverlayController.BadgeItem edge =
                HomeBadgeOverlayController.placeBadge(1330, 436, 220, 1440, 4f, true, 105, numbers);
        expect(edge.cx, 1384f);
        expect(edge.text, "99+");
        HomeBadgeOverlayController.BadgeItem other =
                HomeBadgeOverlayController.placeBadge(170, 1023, 320, 1440, 4f, false, 15, numbers);
        expect(other.cx, 282f);
        expect(other.cy, 1059f);
        expect(HomeBadgeOverlayController.placeBadge(170, 1023, 320, 1440, 4f, true, 0, numbers).text, "0");
    }

    public static void main(String[] args) {
        testChangingSelection();
        testCloneUpdates();
        testCloneProfiles();
        testBadgePlacement();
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
        labels.put(HomeBadgeOverlayController.CLONE_PREFIX + "whatsapp",3);
        for (String text : Arrays.asList("WhatsApp (клон)", "Клон приложения: WhatsApp", "WhatsApp (Clone)",
                "WhatsApp, клон приложения", "||.WhatsApp", "WhatsApp（分身）")) {
            expect(HomeBadgeOverlayController.isCloneLabel(text),true);
            expect(HomeBadgeOverlayController.matchLabel(text,labels,true),3);
        }
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp",labels,true),3);
        expect(HomeBadgeOverlayController.matchLabel("WhatsApp, 5 unread",labels,false),5);
        labels.remove(HomeBadgeOverlayController.CLONE_PREFIX + "whatsapp");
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
        expect(BadgeSlide.displacement(0, 1016, 44, 1216), -200);
        expect(BadgeSlide.displacement(244, 1260, 44, 1216), 200);
        expect(BadgeSlide.displacement(44, 1216, 44, 1216), 0);
        expect(BadgeSlide.displacement(0, -43, 44, 1216), -1259);
        expect(BadgeSlide.safeGeometry(166, 2772, 166, 2772, 0, -43, 44, 1216, 1260), true);
        expect(BadgeSlide.safeGeometry(166, 2772, 166, 2772, 0, -1302, 44, 1216, 1260),true);
        expect(BadgeSlide.safeGeometry(166, 2772, 166, 2772, 2562, 1260, 44, 1216, 1260),true);
        expect(HomeBadgeOverlayController.neighborShift(0,-1302,1260),-2520);
        expect(HomeBadgeOverlayController.neighborShift(2562,1260,1260),2520);
        expect(HomeBadgeOverlayController.neighborShift(0,-43,1260),-1260);
        expect(HomeBadgeOverlayController.neighborShift(1303,1260,1260),1260);
        expect(HomeBadgeOverlayController.neighborShift(0,840,1260),Integer.MIN_VALUE);
        expect(HomeBadgeOverlayController.canTrackGrid(false,true,true),true);
        expect(HomeBadgeOverlayController.canTrackGrid(false,false,true),false);
        expect(HomeBadgeOverlayController.canTrackGrid(false,true,false),false);
        expect(HomeBadgeOverlayController.areBadgePositionsStable(List.of(),List.of(),3f),true);
        // A new swipe during layout collection invalidates the entire snapshot.
        expect(HomeBadgeOverlayController.samePageFrame(44, 1216, 43, 1215, 1260), true);
        expect(HomeBadgeOverlayController.samePageFrame(44, 1216, 0, 1024, 1260), false);
        expect(HomeBadgeOverlayController.samePageFrame(44, 1216, 236, 1260, 1260), false);
        expect(HomeBadgeOverlayController.samePageFrame(44, 1216, 244, 1016, 1260), false);
        // Flattened grids must not turn a moving badge into a fixed dock item.
        expect(HomeBadgeOverlayController.scrollingIcon(false, false, false, 781, 582, 1280), true);
        expect(HomeBadgeOverlayController.scrollingIcon(false, false, false, 1196, 582, 1280), false);
        expect(HomeBadgeOverlayController.scrollingIcon(false, true, false, 1080, 582, 1280), true);
        expect(HomeBadgeOverlayController.scrollingIcon(false, false, false, 480, 1280, 582), false);
        expect(HomeBadgeOverlayController.dockContainer("com.bbk.launcher2:id/hotseat"), true);
        expect(HomeBadgeOverlayController.dockContainer("com.example:id/dock_container"), true);
        expect(HomeBadgeOverlayController.dockContainer("com.example:id/workspace"), false);
        expect(HomeBadgeOverlayController.scrollingIcon(true, true, true, 780, 582, 1280), false);
        expect(BadgeSlide.iconOffset(0, 35, 738, 824, 182, 268, 738, 824, 582), -233);
        expect(BadgeSlide.iconOffset(540, 582, 738, 824, 182, 268, 738, 824, 582), 358);
        expect(BadgeSlide.iconOffset(0, 0, 738, 824, 182, 268, 738, 824, 582), BadgeSlide.UNKNOWN);
        expect(BadgeSlide.iconOffset(183, 269, 724, 810, 182, 268, 738, 824, 582), BadgeSlide.UNKNOWN);
        // MAX on a 582 px recording: pause, slow pull, hold midway, then cancel.
        BadgeSlide.Motion slow = new BadgeSlide.Motion(0);
        expect(slow.settled(320, 582), false);
        int[] shifts = {-3,-17,-34,-46,-55,-65,-76,-87,-100,-106,-134,-136,-136};
        int stamp = 320;
        for (int shift : shifts) {
            int dx = BadgeSlide.iconOffset(182 + shift, 268 + shift, 738, 824, 182, 268, 738, 824, 582);
            float offset = sample(slow, dx, stamp, 582);
            expect(Math.abs(offset - shift) <= 8f, true);
            stamp += 33;
        }
        expect(slow.settled(1100, 582), false);
        expect(sample(slow, -136, 1100, 582) == -136f, true);
        expect(sample(slow, -33, 1210, 582) > -36f, true);
        expect(sample(slow, 0, 1310, 582) == 0f, true);
        expect(slow.settled(1400, 582), true);
        expect(new BadgeSlide.Motion(0).settled(500, 582), true);
        expect(BadgeSlide.sampleInterval(60f), 10);
        expect(BadgeSlide.sampleInterval(90f), 9);
        expect(BadgeSlide.sampleInterval(120f), 7);
        expect(BadgeSlide.sampleInterval(Float.NaN), 10);
        for (int sign : new int[]{1, -1}) {
            BadgeSlide.Motion follow = new BadgeSlide.Motion(0);
            follow.observe(10 * sign, 10);
            follow.observe(20 * sign, 20);
            float start = sign * follow.frame(20, 1080);
            float next = sign * follow.frame(28, 1080);
            expect(next > start && next <= 40f, true);
            expect(sign * follow.frame(60, 1080), 20f);
            follow.observe(10 * sign, 70);
            expect(sign * follow.frame(72, 1080) <= 10f, true);
            follow.observe(0, 79);
            expect(follow.frame(83, 1080), 0f);
            follow.observe(1070 * sign, 162);
            expect(sign * follow.frame(165, 1080) <= 1080, true);
            follow.observe(1080 * sign, 177);
            expect(sign * follow.frame(178, 1080), 1080f);
        }
        // The launcher sometimes updates only on alternate 120 Hz frames.
        // Do not race ahead even if one sample is delayed.
        BadgeSlide.Motion mixed = new BadgeSlide.Motion(0);
        float previous = 0;
        for (int i = 1; i < 50; i++) {
            if (i % 2 == 0) mixed.observe(i * 4, i * 8L);
            float pxMixed = mixed.frame(i * 8L, 1080);
            if (i >= 12) {
                expect(Math.abs(pxMixed - i * 4) <= 4f, true);
                expect(pxMixed > previous && pxMixed - previous <= 7f, true);
            }
            previous = pxMixed;
        }
        mixed.observe(180, 400);
        expect(mixed.frame(400, 1080) <= 180, true);
        BadgeSlide.Motion rapid = new BadgeSlide.Motion(0);
        sample(rapid, -1259,200,1260);
        sample(rapid, -1499,245,1260);
        expect(rapid.settled(360,1260), false);
        sample(rapid, -2518,420,1260);
        expect(rapid.settled(515,1260), true);
        sample(rapid, -1259,700,1260);
        sample(rapid, 0,915,1260);
        expect(rapid.settled(1110,1260),true);
        expect(BadgeSlide.safeGeometry(230, 2672, 166, 2772, 0, 950, 44, 1216, 1260), false);
        expect(BadgeSlide.safeGeometry(166, 2772, 166, 2772, 60, 1200, 44, 1216, 1260), false);
        BadgeSlide.Motion motion = new BadgeSlide.Motion(0);
        float px = sample(motion, -24, 20, 1260);
        expect(sample(motion, -24, 31, 1260) == px, true);
        expect(sample(motion, -30, 42, 1260) <= px, true);
        expect(motion.settled(800, 1260), false);
        sample(motion, -1259, 820, 1260);
        expect(motion.settled(925, 1260), true);
        expect(sample(motion, -1259, 925, 1260) == -1259f, true);
        sample(motion, 0, 1020, 1260);
        expect(motion.settled(1090, 1260), false);
        expect(motion.settled(1120, 1260), true);
        expect(motion.settled(1220, 1260), true);
        expect(HomeBadgeOverlayController.areBadgePositionsStable(stableA, stableB, 9f), true);
        List<HomeBadgeOverlayController.BadgeItem> newPush = new ArrayList<>(stableA);
        newPush.set(0, new HomeBadgeOverlayController.BadgeItem(stableA.get(0).cx, stableA.get(0).cy, "31", false));
        expect(HomeBadgeOverlayController.areBadgePositionsStable(stableA, newPush, 2f), true);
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

        // A stale active root is insufficient during an app switch or in launcher-hosted Recents.
        expect(GeminiPowerService.canShowHomeBadges(true, false, true, true, false), true);
        expect(GeminiPowerService.canShowHomeBadges(false, false, true, true, false), false);
        expect(GeminiPowerService.canShowHomeBadges(true, false, true, false, true), false);
        expect(GeminiPowerService.canShowHomeBadges(true, false, false, true, false), false);
        expect(GeminiPowerService.canShowHomeBadges(true, false, true, true, true), false);
        expect(GeminiPowerService.canShowHomeBadges(true, true, true, true, false), false);
        expect(HomeBadgeOverlayController.isOverviewContainer("com.android.quickstep.views.RecentsView", null), true);
        expect(HomeBadgeOverlayController.isOverviewContainer("android.view.View", "com.bbk.launcher2:id/overview_panel"), true);
        expect(HomeBadgeOverlayController.isOverviewContainer("android.widget.ImageButton", "com.android.systemui:id/recent_apps"), false);
        expect(HomeBadgeOverlayController.isOverviewContainer("com.bbk.launcher2.ExploreCellLayout", null), false);
        expect(HomeBadgeOverlayController.isOverviewContainer("com.vivo.launcher.RecentTaskLayout", null), true);
        expect(HomeBadgeOverlayController.isOverviewContainer("android.view.View", "com.bbk.launcher2:id/task_view"), true);
        expect(HomeBadgeOverlayController.isOverviewTitle("Недавние приложения"), true);
        expect(HomeBadgeOverlayController.isOverviewTitle("Рабочий стол"), false);
        // The small X on the user's 1164 x 2560 screenshot sits below the cards,
        // with ordinary home icon nodes still available behind the carousel.
        expect(HomeBadgeOverlayController.isOverviewControl("com.bbk.launcher2:id/clear_all_button",
                "", null, 581, 2350, 1164, 2560), true);
        for (String label : new String[]{"Очистить всё", "Закрыть все приложения", "Clear all", "一键清理"}) {
            expect(HomeBadgeOverlayController.isOverviewControl(null, null, label, 582, 2350, 1164, 2560), true);
            expect(HomeBadgeOverlayController.isOverviewControl(null, label, null, 500, 300, 1164, 2560), false);
        }
        expect(HomeBadgeOverlayController.isOverviewControl("com.bbk.launcher2:id/shortcut", "Telegram",
                "Telegram", 582, 2350, 1164, 2560), false);
        expect(HomeBadgeOverlayController.isOverviewControl(null, null, "Очистить всё", 15, 2350, 1164, 2560), false);
        System.out.println("Profile badges passed");
    }
}
