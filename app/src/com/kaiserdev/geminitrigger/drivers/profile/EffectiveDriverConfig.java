package com.kaiserdev.geminitrigger.drivers.profile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable, validated, and strictly clamped configuration merged from:
 * DriverDefaults -> global.gemini -> drivers[driverId] -> matching overrides[].
 *
 * Strictly declarative: zero executable code, scripts, or reflection.
 */
public final class EffectiveDriverConfig {

    public static final int SUPPORTED_SCHEMA_MAJOR = 1;

    // Hard-coded security allowlists of Settings keys permitted for OEM restoration
    public static final Set<String> ALLOWED_SECURE_KEYS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "assistant",
            "voice_interaction_service",
            "voice_recognition_service",
            "assist_structure_enabled",
            "assist_screenshot_enabled",
            "long_press_power_key",
            "vivo.assistant.jovi.switch",
            "vivo_jovi_power_wakeup_switch",
            "copilot_voicewakeup_feedback",
            "setting_voice_mode",
            "key_long_press_power_enable",
            "quick_launch_voice_assistant",
            "oplus_customize_power_key_long_press"
    )));

    public static final Set<String> ALLOWED_SYSTEM_KEYS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "vivo_jovi_power_wakeup_switch",
            "voicewakeup_switch",
            "wakeup_enhancement_switch",
            "wakeup_enhance_enabled",
            "key_long_press_power_enable",
            "quick_launch_voice_assistant"
    )));

    public static final Set<String> ALLOWED_GLOBAL_KEYS = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "power_button_long_press",
            "system_navigation_wake_up_switch"
    )));

    /** Built-in baseline values supplied by each OemInterceptionDriver before JSON merge. */
    public static final class DriverDefaults {
        public final Set<String> nativeAssistantPackages;
        public final List<String> nativeAssistantClassHints;
        public final Set<String> walletPackages;
        public final List<String> walletClassHints;
        public final Set<String> screenTouchPackages;
        public final List<String> hardwareKeyGuardHints;
        public final long assistantSettleMs;
        public final long walletPollMs;
        public final long walletFirstBackDelayMs;
        public final long walletBackRetryGapMs;
        public final int walletMaxBacks;
        public final long walletColdStartWaitMs;
        public final long walletSettleReliableMs;
        public final long walletSettleFastMs;
        public final long walletSettleMaxMs;
        public final boolean frame0WalletBack;
        public final boolean skipBlindCtsVerifyRetry;

        public DriverDefaults(
                Set<String> nativeAssistantPackages,
                List<String> nativeAssistantClassHints,
                Set<String> walletPackages,
                List<String> walletClassHints,
                Set<String> screenTouchPackages,
                List<String> hardwareKeyGuardHints,
                long assistantSettleMs,
                long walletPollMs,
                long walletFirstBackDelayMs,
                long walletBackRetryGapMs,
                int walletMaxBacks,
                long walletColdStartWaitMs,
                long walletSettleReliableMs,
                long walletSettleFastMs,
                long walletSettleMaxMs,
                boolean frame0WalletBack,
                boolean skipBlindCtsVerifyRetry
        ) {
            this.nativeAssistantPackages = unmodifiableSet(nativeAssistantPackages);
            this.nativeAssistantClassHints = unmodifiableList(nativeAssistantClassHints);
            this.walletPackages = unmodifiableSet(walletPackages);
            this.walletClassHints = unmodifiableList(walletClassHints);
            this.screenTouchPackages = unmodifiableSet(screenTouchPackages);
            this.hardwareKeyGuardHints = unmodifiableList(hardwareKeyGuardHints);
            this.assistantSettleMs = assistantSettleMs;
            this.walletPollMs = walletPollMs;
            this.walletFirstBackDelayMs = walletFirstBackDelayMs;
            this.walletBackRetryGapMs = walletBackRetryGapMs;
            this.walletMaxBacks = walletMaxBacks;
            this.walletColdStartWaitMs = walletColdStartWaitMs;
            this.walletSettleReliableMs = walletSettleReliableMs;
            this.walletSettleFastMs = walletSettleFastMs;
            this.walletSettleMaxMs = walletSettleMaxMs;
            this.frame0WalletBack = frame0WalletBack;
            this.skipBlindCtsVerifyRetry = skipBlindCtsVerifyRetry;
        }
    }

    // Metadata
    public final int schemaVersion;
    public final String profileVersion;
    public final String updatedAt;
    public final String source; // "bundled", "cloud", or "builtin"
    public final String driverId;
    public final List<String> appliedOverrides;

    // Global Gemini config (clamped)
    public final List<String> micViewIds;
    public final List<String> listeningKeywords;
    public final long micWaitMs;               // clamped 300..2500
    public final long lockscreenTimeoutMs;     // clamped 400..2500
    public final int maxMicClickAttempts;      // clamped 0..3
    public final Set<Integer> allowedVoiceAudioSources;
    public final Set<Integer> ignoredAudioSources;

    // Driver-scoped merged packages & hints
    public final Set<String> watchedPackagesAdd;
    public final Set<String> watchedPackagesExclude;
    public final Set<String> nativeAssistantPackages;
    public final List<String> nativeAssistantClassHints;
    public final Set<String> walletPackages;
    public final List<String> walletClassHints;
    public final Set<String> screenTouchPackages;
    public final List<String> hardwareKeyGuardHints;

    // Timings (strictly clamped)
    public final long assistantSettleMs;       // 15..400
    public final long assistantDebounceMs;     // 300..2500
    public final long ctsDebounceMs;           // 50..1500
    public final long ctsExitCooldownMs;       // 300..3000
    public final long walletPollMs;            // 8..60
    public final long walletFirstBackDelayMs;  // 0..250
    public final long walletBackRetryGapMs;    // 40..500
    public final int walletMaxBacks;           // 1..5
    public final long walletColdStartWaitMs;   // 100..1000
    public final long walletSettleReliableMs;  // 50..600
    public final long walletSettleFastMs;      // 30..400
    public final long walletSettleMaxMs;       // 100..800

    // Feature flags & emergency kill-switches
    public final boolean killSwitchDoublePower;
    public final boolean killSwitchAssistantIntercept;
    public final boolean killSwitchSideKeyGuard;
    public final boolean frame0WalletBack;
    public final boolean skipBlindCtsVerifyRetry;

    public EffectiveDriverConfig(
            int schemaVersion,
            String profileVersion,
            String updatedAt,
            String source,
            String driverId,
            List<String> appliedOverrides,
            List<String> micViewIds,
            List<String> listeningKeywords,
            long micWaitMs,
            long lockscreenTimeoutMs,
            int maxMicClickAttempts,
            Set<Integer> allowedVoiceAudioSources,
            Set<Integer> ignoredAudioSources,
            Set<String> watchedPackagesAdd,
            Set<String> watchedPackagesExclude,
            Set<String> nativeAssistantPackages,
            List<String> nativeAssistantClassHints,
            Set<String> walletPackages,
            List<String> walletClassHints,
            Set<String> screenTouchPackages,
            List<String> hardwareKeyGuardHints,
            long assistantSettleMs,
            long assistantDebounceMs,
            long ctsDebounceMs,
            long ctsExitCooldownMs,
            long walletPollMs,
            long walletFirstBackDelayMs,
            long walletBackRetryGapMs,
            int walletMaxBacks,
            long walletColdStartWaitMs,
            long walletSettleReliableMs,
            long walletSettleFastMs,
            long walletSettleMaxMs,
            boolean killSwitchDoublePower,
            boolean killSwitchAssistantIntercept,
            boolean killSwitchSideKeyGuard,
            boolean frame0WalletBack,
            boolean skipBlindCtsVerifyRetry
    ) {
        this.schemaVersion = schemaVersion;
        this.profileVersion = profileVersion != null && !profileVersion.isEmpty() ? profileVersion : "1.0";
        this.updatedAt = updatedAt != null ? updatedAt : "";
        this.source = source != null && !source.isEmpty() ? source : "builtin";
        this.driverId = driverId != null ? driverId : "generic";
        this.appliedOverrides = unmodifiableList(appliedOverrides);

        this.micViewIds = unmodifiableList(micViewIds);
        this.listeningKeywords = unmodifiableList(listeningKeywords);
        this.micWaitMs = clampLong(micWaitMs, 300L, 2500L);
        this.lockscreenTimeoutMs = clampLong(lockscreenTimeoutMs, 400L, 2500L);
        this.maxMicClickAttempts = clampInt(maxMicClickAttempts, 0, 3);
        this.allowedVoiceAudioSources = unmodifiableIntSet(allowedVoiceAudioSources);
        this.ignoredAudioSources = unmodifiableIntSet(ignoredAudioSources);

        this.watchedPackagesAdd = unmodifiableSet(watchedPackagesAdd);
        this.watchedPackagesExclude = unmodifiableSet(watchedPackagesExclude);
        this.nativeAssistantPackages = unmodifiableSet(nativeAssistantPackages);
        this.nativeAssistantClassHints = unmodifiableList(nativeAssistantClassHints);
        this.walletPackages = unmodifiableSet(walletPackages);
        this.walletClassHints = unmodifiableList(walletClassHints);
        this.screenTouchPackages = unmodifiableSet(screenTouchPackages);
        this.hardwareKeyGuardHints = unmodifiableList(hardwareKeyGuardHints);

        this.assistantSettleMs = clampLong(assistantSettleMs, 15L, 400L);
        this.assistantDebounceMs = clampLong(assistantDebounceMs, 300L, 2500L);
        this.ctsDebounceMs = clampLong(ctsDebounceMs, 50L, 1500L);
        this.ctsExitCooldownMs = clampLong(ctsExitCooldownMs, 300L, 3000L);
        this.walletPollMs = clampLong(walletPollMs, 8L, 60L);
        this.walletFirstBackDelayMs = clampLong(walletFirstBackDelayMs, 0L, 250L);
        this.walletBackRetryGapMs = clampLong(walletBackRetryGapMs, 40L, 500L);
        this.walletMaxBacks = clampInt(walletMaxBacks, 1, 5);
        this.walletColdStartWaitMs = clampLong(walletColdStartWaitMs, 100L, 1000L);
        this.walletSettleReliableMs = clampLong(walletSettleReliableMs, 50L, 600L);
        this.walletSettleFastMs = clampLong(walletSettleFastMs, 30L, 400L);
        this.walletSettleMaxMs = clampLong(walletSettleMaxMs, 100L, 800L);

        this.killSwitchDoublePower = killSwitchDoublePower;
        this.killSwitchAssistantIntercept = killSwitchAssistantIntercept;
        this.killSwitchSideKeyGuard = killSwitchSideKeyGuard;
        this.frame0WalletBack = frame0WalletBack;
        this.skipBlindCtsVerifyRetry = skipBlindCtsVerifyRetry;
    }

    public static EffectiveDriverConfig fromDefaultsOnly(String driverId, DriverDefaults d) {
        return new EffectiveDriverConfig(
                SUPPORTED_SCHEMA_MAJOR,
                "1.0",
                "",
                "builtin",
                driverId,
                Collections.<String>emptyList(),
                Arrays.asList(
                        "com.google.android.googlequicksearchbox:id/assistant_robin_mic_button",
                        "com.google.android.googlequicksearchbox:id/assistant_robin_input_mic_button",
                        "com.google.android.googlequicksearchbox:id/assistant_mic_button"
                ),
                Arrays.asList("stop", "listening", "cancel", "останов", "слуша", "отмен"),
                950L,
                950L,
                1,
                new HashSet<Integer>(Arrays.asList(6, 7, 9, 1999)),
                new HashSet<Integer>(Arrays.asList(1, 4, 5)),
                Collections.<String>emptySet(),
                Collections.<String>emptySet(),
                d.nativeAssistantPackages,
                d.nativeAssistantClassHints,
                d.walletPackages,
                d.walletClassHints,
                d.screenTouchPackages,
                d.hardwareKeyGuardHints,
                d.assistantSettleMs,
                1150L,
                900L,
                1500L,
                d.walletPollMs,
                d.walletFirstBackDelayMs,
                d.walletBackRetryGapMs,
                d.walletMaxBacks,
                d.walletColdStartWaitMs,
                d.walletSettleReliableMs,
                d.walletSettleFastMs,
                d.walletSettleMaxMs,
                false,
                false,
                false,
                d.frame0WalletBack,
                d.skipBlindCtsVerifyRetry
        );
    }

    public String formatOverridesSummary() {
        if (appliedOverrides.isEmpty()) {
            return "none";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < appliedOverrides.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(appliedOverrides.get(i));
        }
        return sb.toString();
    }

    public static long clampLong(long v, long min, long max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    public static int clampInt(int v, int min, int max) {
        if (v < min) return min;
        if (v > max) return max;
        return v;
    }

    private static Set<String> unmodifiableSet(Set<String> in) {
        if (in == null || in.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(new LinkedHashSet<String>(in));
    }

    private static Set<Integer> unmodifiableIntSet(Set<Integer> in) {
        if (in == null || in.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(new LinkedHashSet<Integer>(in));
    }

    private static List<String> unmodifiableList(List<String> in) {
        if (in == null || in.isEmpty()) return Collections.emptyList();
        return Collections.unmodifiableList(new ArrayList<String>(in));
    }
}
