package com.kaiserdev.geminitrigger;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Precision haptic choreography helper (Apple Taptic / Vivo X-Axis discipline).
 * Uses VibrationEffect.Composition on Android 11+ (API 30+) with hardware capability checks
 * and clean fallbacks.
 */
public final class HapticEngine {

    private static volatile int cachedTickSupport = -1;
    private static volatile int cachedClickSupport = -1;

    private HapticEngine() {
    }

    private static boolean supportsTick(Vibrator v) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        int c = cachedTickSupport;
        if (c < 0) {
            c = v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK) ? 1 : 0;
            cachedTickSupport = c;
        }
        return c == 1;
    }

    private static boolean supportsClick(Vibrator v) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        int c = cachedClickSupport;
        if (c < 0) {
            c = v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK) ? 1 : 0;
            cachedClickSupport = c;
        }
        return c == 1;
    }

    public static void playDockTick(Context context) {
        playDockTick(context, null);
    }

    public static void playDockTick(Context context, View view) {
        if (!isEnabled(context)) {
            return;
        }
        try {
            Vibrator v = getVibrator(context);
            if (v == null) {
                fallbackViewHaptic(view, false);
                return;
            }
            if (supportsTick(v)) {
                VibrationEffect effect = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.52f)
                        .compose();
                v.vibrate(effect);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
            } else {
                v.vibrate(12);
            }
        } catch (Throwable ignored) {
            fallbackViewHaptic(view, false);
        }
    }

    public static void playClick(Context context) {
        playClick(context, null);
    }

    public static void playClick(Context context, View view) {
        if (!isEnabled(context)) {
            return;
        }
        try {
            Vibrator v = getVibrator(context);
            if (v == null) {
                fallbackViewHaptic(view, true);
                return;
            }
            if (supportsClick(v)) {
                VibrationEffect effect = VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.78f)
                        .compose();
                v.vibrate(effect);
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK));
            } else {
                v.vibrate(22);
            }
        } catch (Throwable ignored) {
            fallbackViewHaptic(view, true);
        }
    }

    public static void playReactorIgnite(Context context, boolean activate) {
        if (!isEnabled(context)) {
            return;
        }
        try {
            Vibrator v = getVibrator(context);
            if (v == null) {
                return;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (activate && v.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                        VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                    VibrationEffect effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.68f)
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.96f, 22)
                            .compose();
                    v.vibrate(effect);
                    return;
                }
                if (!activate && v.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                        VibrationEffect.Composition.PRIMITIVE_TICK)) {
                    VibrationEffect effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, 0.58f)
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.42f, 18)
                            .compose();
                    v.vibrate(effect);
                    return;
                }
                if (v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                    VibrationEffect effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, activate ? 0.92f : 0.55f)
                            .compose();
                    v.vibrate(effect);
                    return;
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(
                        activate ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_TICK));
            } else {
                v.vibrate(activate ? 35 : 18);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isEnabled(Context context) {
        if (context == null) {
            return false;
        }
        return GeminiPowerService.isPrefEnabled(context, GeminiPowerService.PREF_HAPTIC, true);
    }

    private static Vibrator getVibrator(Context context) {
        Vibrator v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null && v.hasVibrator()) {
            return v;
        }
        return null;
    }

    private static void fallbackViewHaptic(View view, boolean strong) {
        if (view != null) {
            try {
                view.performHapticFeedback(
                        strong ? HapticFeedbackConstants.CONTEXT_CLICK : HapticFeedbackConstants.CLOCK_TICK,
                        HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                );
            } catch (Throwable ignored) {
            }
        }
    }
}
