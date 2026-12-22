package com.kaiserdev.geminitrigger;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads resources and appfilter.xml from third-party icon packs already installed by the user
 * (standard ADW / Nova / Apex / Icon Pack Studio format). Never executes code from external APKs.
 */
final class ExternalIconPack {

    private static final String[] THEME_ACTIONS = {
            "org.adw.launcher.THEMES",
            "com.novalauncher.THEME",
            "com.anddoes.launcher.THEME",
            "com.gau.go.launcherex.theme"
    };

    private static final int MAX_BROWSE_ICONS = 480;

    static final class Info {
        final String pkg;
        final String label;

        Info(String pkg, String label) {
            this.pkg = pkg;
            this.label = label;
        }
    }

    static final class Catalog {
        final String pkg;
        final String label;
        final Resources res;
        final ArrayList<Integer> ids = new ArrayList<>();
        final Map<Integer, String> labels = new HashMap<>();
        final Map<Integer, String> terms = new HashMap<>();
        private final Map<String, Integer> byComponent = new HashMap<>();
        private final Map<String, Integer> byPackage = new HashMap<>();

        Catalog(String pkg, String label, Resources res) {
            this.pkg = pkg;
            this.label = label;
            this.res = res;
        }

        int match(ComponentName component) {
            if (component == null) return 0;
            Integer exact = byComponent.get("ComponentInfo{" + component.flattenToString() + "}");
            if (exact != null && exact != 0) return exact;
            Integer fallback = byPackage.get(component.getPackageName());
            return fallback != null ? fallback : 0;
        }

        Drawable loadDrawable(int id) {
            if (id == 0) return null;
            try {
                return res.getDrawable(id, null);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private ExternalIconPack() {}

    /** Lists icon packs currently installed on the user's device, excluding KaiAssist's own packs. */
    static List<Info> discover(Context c) {
        if (c == null) return Collections.emptyList();
        PackageManager pm = c.getPackageManager();
        String self = c.getPackageName();
        Map<String, Info> found = new LinkedHashMap<>();
        for (String action : THEME_ACTIONS) {
            try {
                List<ResolveInfo> list = pm.queryIntentActivities(new Intent(action), 0);
                for (ResolveInfo ri : list) {
                    if (ri == null || ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || pkg.equals(self)
                            || IconPack.AURORA.packageId.equals(pkg)
                            || IconPack.LUMI.packageId.equals(pkg)) {
                        continue;
                    }
                    if (!found.containsKey(pkg)) {
                        CharSequence lbl = ri.loadLabel(pm);
                        String title = (lbl != null && lbl.length() > 0) ? lbl.toString().trim() : pkg;
                        found.put(pkg, new Info(pkg, title));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        List<Info> result = new ArrayList<>(found.values());
        Collections.sort(result, new Comparator<Info>() {
            @Override public int compare(Info a, Info b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return result;
    }

    /** Loads appfilter.xml and drawable mappings from an installed external icon pack. */
    static Catalog load(Context c, String pkg) {
        if (c == null || pkg == null || pkg.isEmpty()) return null;
        PackageManager pm = c.getPackageManager();
        try {
            Resources res = pm.getResourcesForApplication(pkg);
            CharSequence appLbl = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            String label = (appLbl != null && appLbl.length() > 0) ? appLbl.toString().trim() : pkg;
            Catalog cat = new Catalog(pkg, label, res);

            int xmlId = res.getIdentifier("appfilter", "xml", pkg);
            if (xmlId != 0) {
                parseAppFilter(cat, res.getXml(xmlId));
            } else {
                try (InputStream is = res.getAssets().open("appfilter.xml")) {
                    XmlPullParser parser = Xml.newPullParser();
                    parser.setInput(is, "UTF-8");
                    parseAppFilter(cat, parser);
                } catch (Throwable ignored) {
                }
            }
            return cat.ids.isEmpty() && cat.byComponent.isEmpty() ? null : cat;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void parseAppFilter(Catalog cat, XmlPullParser xml) {
        if (xml == null) return;
        LinkedHashSet<Integer> seenIds = new LinkedHashSet<>();
        Map<String, Integer> nameCache = new HashMap<>();
        try {
            int event = xml.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "item".equals(xml.getName())) {
                    String comp = xml.getAttributeValue(null, "component");
                    String drawable = xml.getAttributeValue(null, "drawable");
                    if (drawable != null && !drawable.isEmpty()) {
                        Integer cached = nameCache.get(drawable);
                        int id;
                        if (cached != null) {
                            id = cached;
                        } else {
                            id = cat.res.getIdentifier(drawable, "drawable", cat.pkg);
                            nameCache.put(drawable, id);
                        }
                        if (id != 0) {
                            if (comp != null && !comp.isEmpty()) {
                                cat.byComponent.put(comp, id);
                                String pkgName = extractPackage(comp);
                                if (pkgName != null && !cat.byPackage.containsKey(pkgName)) {
                                    cat.byPackage.put(pkgName, id);
                                }
                            }
                            if (seenIds.size() < MAX_BROWSE_ICONS && seenIds.add(id)) {
                                cat.ids.add(id);
                                String cleanName = formatDrawableLabel(drawable);
                                cat.labels.put(id, cleanName);
                                String search = cleanName.toLowerCase(Locale.ROOT) + " "
                                        + drawable.toLowerCase(Locale.ROOT).replace('_', ' ');
                                if (comp != null) search += " " + comp.toLowerCase(Locale.ROOT);
                                cat.terms.put(id, search);
                            }
                        }
                    }
                }
                event = xml.next();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String extractPackage(String comp) {
        int open = comp.indexOf('{');
        int slash = comp.indexOf('/');
        if (open >= 0 && slash > open + 1) {
            return comp.substring(open + 1, slash);
        }
        return null;
    }

    private static String formatDrawableLabel(String raw) {
        String s = raw.replace('_', ' ').trim();
        if (s.isEmpty()) return raw;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
