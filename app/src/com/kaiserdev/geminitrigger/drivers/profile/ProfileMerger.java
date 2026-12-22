package com.kaiserdev.geminitrigger.drivers.profile;

import com.kaiserdev.geminitrigger.drivers.DeviceFingerprint;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure-Java strict declarative JSON parser, validator, and cascading merger:
 * DriverDefaults -> global.gemini -> drivers[driverId] -> matching overrides[].
 *
 * Zero Android runtime dependencies so full test suites execute natively on JVM.
 */
public final class ProfileMerger {

    private ProfileMerger() {
    }

    /** Validates JSON syntax, schemaVersion major compatibility, and required root fields. */
    public static JSONObject parseAndValidateRoot(String rawJson) throws IllegalArgumentException {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty profile JSON");
        }
        try {
            JSONObject root = new JSONObject(rawJson);
            int schema = root.optInt("schemaVersion", -1);
            if (schema != EffectiveDriverConfig.SUPPORTED_SCHEMA_MAJOR) {
                throw new IllegalArgumentException("Unsupported schemaVersion: " + schema);
            }
            String profileVer = root.optString("profileVersion", "").trim();
            if (profileVer.isEmpty()) {
                throw new IllegalArgumentException("Missing profileVersion");
            }
            JSONObject drivers = root.optJSONObject("drivers");
            if (drivers == null || drivers.length() == 0) {
                throw new IllegalArgumentException("Missing drivers section");
            }
            return root;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalArgumentException("Malformed JSON: " + t.getMessage(), t);
        }
    }

    public static EffectiveDriverConfig merge(
            String rawJson,
            String source,
            String driverId,
            EffectiveDriverConfig.DriverDefaults defaults,
            DeviceFingerprint fp
    ) {
        EffectiveDriverConfig base = EffectiveDriverConfig.fromDefaultsOnly(driverId, defaults);
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return base;
        }
        final JSONObject root;
        try {
            root = parseAndValidateRoot(rawJson);
        } catch (Throwable ignored) {
            return base;
        }

        MutableState st = new MutableState(base);
        st.schemaVersion = root.optInt("schemaVersion", EffectiveDriverConfig.SUPPORTED_SCHEMA_MAJOR);
        st.profileVersion = root.optString("profileVersion", "1.0").trim();
        st.updatedAt = root.optString("updatedAt", "").trim();
        st.source = source != null && !source.isEmpty() ? source : "bundled";

        // Stage 1: global.gemini
        JSONObject global = root.optJSONObject("global");
        if (global != null) {
            JSONObject gemini = global.optJSONObject("gemini");
            if (gemini != null) {
                applyGeminiPatch(st, gemini);
            }
        }

        // Stage 2: drivers[driverId]
        JSONObject drivers = root.optJSONObject("drivers");
        if (drivers != null && driverId != null) {
            JSONObject drvObj = drivers.optJSONObject(driverId);
            if (drvObj != null) {
                applyDriverPatch(st, drvObj);
            }
        }

        // Stage 3: overrides[] matching this device fingerprint & driverId
        JSONArray overrides = root.optJSONArray("overrides");
        if (overrides != null && fp != null) {
            for (int i = 0; i < overrides.length(); i++) {
                JSONObject ov = overrides.optJSONObject(i);
                if (ov == null) continue;
                if (!matchesOverride(ov, driverId, fp)) {
                    continue;
                }
                String ovId = ov.optString("id", "override_" + i).trim();
                if (!ovId.isEmpty()) {
                    st.appliedOverrides.add(ovId);
                }
                JSONObject geminiOv = ov.optJSONObject("gemini");
                if (geminiOv != null) {
                    applyGeminiPatch(st, geminiOv);
                }
                JSONObject patch = ov.optJSONObject("patch");
                if (patch != null) {
                    applyDriverPatch(st, patch);
                } else {
                    applyDriverPatch(st, ov);
                }
            }
        }

        return st.build(driverId);
    }

    private static boolean matchesOverride(JSONObject ov, String driverId, DeviceFingerprint fp) {
        JSONObject match = ov.optJSONObject("match");
        if (match == null) {
            match = ov;
        }

        String targetDriver = match.optString("driverId", "").trim();
        if (!targetDriver.isEmpty() && !targetDriver.equalsIgnoreCase(driverId)) {
            return false;
        }

        String brand = match.optString("brand", "").trim();
        if (!brand.isEmpty()) {
            String bLow = brand.toLowerCase(Locale.US);
            boolean hit = fp.getBrandLower().contains(bLow) || fp.getManufacturerLower().contains(bLow);
            if (!hit) return false;
        }

        String region = match.optString("region", "").trim();
        if (!region.isEmpty() && !region.equalsIgnoreCase(fp.region)) {
            return false;
        }

        int apiMin = match.optInt("apiMin", -1);
        if (apiMin > 0 && fp.sdkInt < apiMin) {
            return false;
        }
        int apiMax = match.optInt("apiMax", -1);
        if (apiMax > 0 && fp.sdkInt > apiMax) {
            return false;
        }

        String modelRegex = match.optString("modelRegex", "").trim();
        if (!modelRegex.isEmpty()) {
            try {
                if (!Pattern.compile(modelRegex, Pattern.CASE_INSENSITIVE).matcher(fp.model).find()) {
                    return false;
                }
            } catch (Throwable badRegex) {
                return false;
            }
        }

        String gsaMin = match.optString("googleAppMinVersion", "").trim();
        if (!gsaMin.isEmpty()) {
            if (fp.googleAppVersion.isEmpty() || compareVersionStrings(fp.googleAppVersion, gsaMin) < 0) {
                return false;
            }
        }

        String romMin = match.optString("romContains", "").trim();
        if (!romMin.isEmpty()) {
            String romAll = (fp.vivoDisplayId + " " + fp.vivoOsVersion + " "
                    + fp.oplusRomVersion + " " + fp.oppoRomVersion).toLowerCase(Locale.US);
            if (!romAll.contains(romMin.toLowerCase(Locale.US))) {
                return false;
            }
        }

        return true;
    }

    public static int compareVersionStrings(String actual, String required) {
        int[] a = parseVersionParts(actual);
        int[] b = parseVersionParts(required);
        int len = Math.max(a.length, b.length);
        for (int i = 0; i < len; i++) {
            int va = i < a.length ? a[i] : 0;
            int vb = i < b.length ? b[i] : 0;
            if (va != vb) {
                return va < vb ? -1 : 1;
            }
        }
        return 0;
    }

    private static int[] parseVersionParts(String ver) {
        if (ver == null || ver.isEmpty()) return new int[0];
        String[] raw = ver.split("[^0-9]+");
        List<Integer> nums = new ArrayList<Integer>();
        for (int i = 0; i < raw.length && nums.size() < 4; i++) {
            if (!raw[i].isEmpty()) {
                try {
                    nums.add(Integer.parseInt(raw[i]));
                } catch (Throwable ignored) {
                }
            }
        }
        int[] out = new int[nums.size()];
        for (int i = 0; i < nums.size(); i++) out[i] = nums.get(i);
        return out;
    }

    private static void applyGeminiPatch(MutableState st, JSONObject g) {
        replaceOrAppendStrings(st.micViewIds, g.optJSONArray("micViewIds"), true);
        replaceOrAppendStrings(st.micViewIds, g.optJSONArray("micViewIdsAdd"), false);
        replaceOrAppendStrings(st.listeningKeywords, g.optJSONArray("listeningKeywords"), true);
        replaceOrAppendStrings(st.listeningKeywords, g.optJSONArray("listeningKeywordsAdd"), false);

        if (g.has("micWaitMs")) st.micWaitMs = g.optLong("micWaitMs", st.micWaitMs);
        if (g.has("lockscreenTimeoutMs")) st.lockscreenTimeoutMs = g.optLong("lockscreenTimeoutMs", st.lockscreenTimeoutMs);
        if (g.has("maxMicClickAttempts")) st.maxMicClickAttempts = g.optInt("maxMicClickAttempts", st.maxMicClickAttempts);

        JSONArray allowedSrc = g.optJSONArray("allowedVoiceAudioSources");
        if (allowedSrc != null && allowedSrc.length() > 0) {
            st.allowedVoiceAudioSources.clear();
            for (int i = 0; i < allowedSrc.length(); i++) {
                st.allowedVoiceAudioSources.add(allowedSrc.optInt(i, -1));
            }
            st.allowedVoiceAudioSources.remove(-1);
        }
        JSONArray ignoredSrc = g.optJSONArray("ignoredAudioSources");
        if (ignoredSrc != null && ignoredSrc.length() > 0) {
            st.ignoredAudioSources.clear();
            for (int i = 0; i < ignoredSrc.length(); i++) {
                st.ignoredAudioSources.add(ignoredSrc.optInt(i, -1));
            }
            st.ignoredAudioSources.remove(-1);
        }
    }

    private static void applyDriverPatch(MutableState st, JSONObject d) {
        JSONObject wp = d.optJSONObject("watchedPackages");
        if (wp != null) {
            addStringSet(st.watchedPackagesAdd, wp.optJSONArray("add"));
            addStringSet(st.watchedPackagesExclude, wp.optJSONArray("exclude"));
        } else {
            addStringSet(st.watchedPackagesAdd, d.optJSONArray("watchedPackagesAdd"));
            addStringSet(st.watchedPackagesExclude, d.optJSONArray("watchedPackagesExclude"));
        }

        addStringSet(st.nativeAssistantPackages, d.optJSONArray("nativeAssistantPackages"));
        removeStringSet(st.nativeAssistantPackages, d.optJSONArray("nativeAssistantPackagesRemove"));
        replaceOrAppendStrings(st.nativeAssistantClassHints, d.optJSONArray("nativeAssistantClassHints"), false);

        addStringSet(st.walletPackages, d.optJSONArray("walletPackages"));
        removeStringSet(st.walletPackages, d.optJSONArray("walletPackagesRemove"));
        replaceOrAppendStrings(st.walletClassHints, d.optJSONArray("walletClassHints"), false);

        addStringSet(st.screenTouchPackages, d.optJSONArray("screenTouchPackages"));
        replaceOrAppendStrings(st.hardwareKeyGuardHints, d.optJSONArray("hardwareKeyGuardHints"), false);

        JSONObject t = d.optJSONObject("timings");
        if (t != null) {
            if (t.has("assistantSettleMs")) st.assistantSettleMs = t.optLong("assistantSettleMs", st.assistantSettleMs);
            if (t.has("assistantDebounceMs")) st.assistantDebounceMs = t.optLong("assistantDebounceMs", st.assistantDebounceMs);
            if (t.has("debounceMs")) st.ctsDebounceMs = t.optLong("debounceMs", st.ctsDebounceMs);
            if (t.has("ctsDebounceMs")) st.ctsDebounceMs = t.optLong("ctsDebounceMs", st.ctsDebounceMs);
            if (t.has("ctsExitCooldownMs")) st.ctsExitCooldownMs = t.optLong("ctsExitCooldownMs", st.ctsExitCooldownMs);
            if (t.has("walletPollMs")) st.walletPollMs = t.optLong("walletPollMs", st.walletPollMs);
            if (t.has("walletFirstBackDelayMs")) st.walletFirstBackDelayMs = t.optLong("walletFirstBackDelayMs", st.walletFirstBackDelayMs);
            if (t.has("walletBackRetryGapMs")) st.walletBackRetryGapMs = t.optLong("walletBackRetryGapMs", st.walletBackRetryGapMs);
            if (t.has("walletMaxBacks")) st.walletMaxBacks = t.optInt("walletMaxBacks", st.walletMaxBacks);
            if (t.has("walletColdStartWaitMs")) st.walletColdStartWaitMs = t.optLong("walletColdStartWaitMs", st.walletColdStartWaitMs);
            if (t.has("walletSettleReliableMs")) st.walletSettleReliableMs = t.optLong("walletSettleReliableMs", st.walletSettleReliableMs);
            if (t.has("walletSettleFastMs")) st.walletSettleFastMs = t.optLong("walletSettleFastMs", st.walletSettleFastMs);
            if (t.has("walletSettleMaxMs")) st.walletSettleMaxMs = t.optLong("walletSettleMaxMs", st.walletSettleMaxMs);
            if (t.has("micWaitMs")) st.micWaitMs = t.optLong("micWaitMs", st.micWaitMs);
            if (t.has("lockscreenTimeoutMs")) st.lockscreenTimeoutMs = t.optLong("lockscreenTimeoutMs", st.lockscreenTimeoutMs);
        }

        JSONObject ff = d.optJSONObject("featureFlags");
        if (ff != null) {
            if (ff.has("killSwitchDoublePower")) st.killSwitchDoublePower = ff.optBoolean("killSwitchDoublePower", st.killSwitchDoublePower);
            if (ff.has("killSwitchAssistantIntercept")) st.killSwitchAssistantIntercept = ff.optBoolean("killSwitchAssistantIntercept", st.killSwitchAssistantIntercept);
            if (ff.has("killSwitchSideKeyGuard")) st.killSwitchSideKeyGuard = ff.optBoolean("killSwitchSideKeyGuard", st.killSwitchSideKeyGuard);
            if (ff.has("frame0WalletBack")) st.frame0WalletBack = ff.optBoolean("frame0WalletBack", st.frame0WalletBack);
            if (ff.has("skipBlindCtsVerifyRetry")) st.skipBlindCtsVerifyRetry = ff.optBoolean("skipBlindCtsVerifyRetry", st.skipBlindCtsVerifyRetry);
        }
    }

    private static void addStringSet(Set<String> target, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty()) target.add(s);
        }
    }

    private static void removeStringSet(Set<String> target, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty()) target.remove(s);
        }
    }

    private static void replaceOrAppendStrings(List<String> target, JSONArray arr, boolean replace) {
        if (arr == null || arr.length() == 0) return;
        if (replace) {
            target.clear();
        }
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, "").trim();
            if (!s.isEmpty() && !target.contains(s)) {
                target.add(s);
            }
        }
    }

    private static final class MutableState {
        int schemaVersion;
        String profileVersion;
        String updatedAt;
        String source;
        final List<String> appliedOverrides = new ArrayList<String>();

        final List<String> micViewIds;
        final List<String> listeningKeywords;
        long micWaitMs;
        long lockscreenTimeoutMs;
        int maxMicClickAttempts;
        final Set<Integer> allowedVoiceAudioSources;
        final Set<Integer> ignoredAudioSources;

        final Set<String> watchedPackagesAdd;
        final Set<String> watchedPackagesExclude;
        final Set<String> nativeAssistantPackages;
        final List<String> nativeAssistantClassHints;
        final Set<String> walletPackages;
        final List<String> walletClassHints;
        final Set<String> screenTouchPackages;
        final List<String> hardwareKeyGuardHints;

        long assistantSettleMs;
        long assistantDebounceMs;
        long ctsDebounceMs;
        long ctsExitCooldownMs;
        long walletPollMs;
        long walletFirstBackDelayMs;
        long walletBackRetryGapMs;
        int walletMaxBacks;
        long walletColdStartWaitMs;
        long walletSettleReliableMs;
        long walletSettleFastMs;
        long walletSettleMaxMs;

        boolean killSwitchDoublePower;
        boolean killSwitchAssistantIntercept;
        boolean killSwitchSideKeyGuard;
        boolean frame0WalletBack;
        boolean skipBlindCtsVerifyRetry;

        MutableState(EffectiveDriverConfig base) {
            this.schemaVersion = base.schemaVersion;
            this.profileVersion = base.profileVersion;
            this.updatedAt = base.updatedAt;
            this.source = base.source;

            this.micViewIds = new ArrayList<String>(base.micViewIds);
            this.listeningKeywords = new ArrayList<String>(base.listeningKeywords);
            this.micWaitMs = base.micWaitMs;
            this.lockscreenTimeoutMs = base.lockscreenTimeoutMs;
            this.maxMicClickAttempts = base.maxMicClickAttempts;
            this.allowedVoiceAudioSources = new LinkedHashSet<Integer>(base.allowedVoiceAudioSources);
            this.ignoredAudioSources = new LinkedHashSet<Integer>(base.ignoredAudioSources);

            this.watchedPackagesAdd = new LinkedHashSet<String>(base.watchedPackagesAdd);
            this.watchedPackagesExclude = new LinkedHashSet<String>(base.watchedPackagesExclude);
            this.nativeAssistantPackages = new LinkedHashSet<String>(base.nativeAssistantPackages);
            this.nativeAssistantClassHints = new ArrayList<String>(base.nativeAssistantClassHints);
            this.walletPackages = new LinkedHashSet<String>(base.walletPackages);
            this.walletClassHints = new ArrayList<String>(base.walletClassHints);
            this.screenTouchPackages = new LinkedHashSet<String>(base.screenTouchPackages);
            this.hardwareKeyGuardHints = new ArrayList<String>(base.hardwareKeyGuardHints);

            this.assistantSettleMs = base.assistantSettleMs;
            this.assistantDebounceMs = base.assistantDebounceMs;
            this.ctsDebounceMs = base.ctsDebounceMs;
            this.ctsExitCooldownMs = base.ctsExitCooldownMs;
            this.walletPollMs = base.walletPollMs;
            this.walletFirstBackDelayMs = base.walletFirstBackDelayMs;
            this.walletBackRetryGapMs = base.walletBackRetryGapMs;
            this.walletMaxBacks = base.walletMaxBacks;
            this.walletColdStartWaitMs = base.walletColdStartWaitMs;
            this.walletSettleReliableMs = base.walletSettleReliableMs;
            this.walletSettleFastMs = base.walletSettleFastMs;
            this.walletSettleMaxMs = base.walletSettleMaxMs;

            this.killSwitchDoublePower = base.killSwitchDoublePower;
            this.killSwitchAssistantIntercept = base.killSwitchAssistantIntercept;
            this.killSwitchSideKeyGuard = base.killSwitchSideKeyGuard;
            this.frame0WalletBack = base.frame0WalletBack;
            this.skipBlindCtsVerifyRetry = base.skipBlindCtsVerifyRetry;
        }

        EffectiveDriverConfig build(String driverId) {
            return new EffectiveDriverConfig(
                    schemaVersion, profileVersion, updatedAt, source, driverId, appliedOverrides,
                    micViewIds, listeningKeywords, micWaitMs, lockscreenTimeoutMs, maxMicClickAttempts,
                    allowedVoiceAudioSources, ignoredAudioSources,
                    watchedPackagesAdd, watchedPackagesExclude,
                    nativeAssistantPackages, nativeAssistantClassHints,
                    walletPackages, walletClassHints,
                    screenTouchPackages, hardwareKeyGuardHints,
                    assistantSettleMs, assistantDebounceMs, ctsDebounceMs, ctsExitCooldownMs,
                    walletPollMs, walletFirstBackDelayMs, walletBackRetryGapMs, walletMaxBacks,
                    walletColdStartWaitMs, walletSettleReliableMs, walletSettleFastMs, walletSettleMaxMs,
                    killSwitchDoublePower, killSwitchAssistantIntercept, killSwitchSideKeyGuard,
                    frame0WalletBack, skipBlindCtsVerifyRetry
            );
        }
    }
}
