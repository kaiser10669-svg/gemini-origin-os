package com.kaiserdev.geminitrigger;

import android.media.AudioManager;
import static com.kaiserdev.geminitrigger.GeminiPowerService.*;

public final class VolumeGesturesTest {
    private static int checks;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        int[] actions = {ACTION_VOLUME_PANEL, ACTION_VOLUME_UP, ACTION_VOLUME_DOWN};
        int[] directions = {AudioManager.ADJUST_SAME, AudioManager.ADJUST_RAISE, AudioManager.ADJUST_LOWER};
        String[] labels = {"Панель громкости", "Увеличить громкость", "Уменьшить громкость"};
        for (int id = 0; id <= 19; id++) check(!isVolumeAction(id), "existing action " + id);
        for (int i = 0; i < actions.length; i++) {
            int id = actions[i];
            check(id == 20 + i && isVolumeAction(id), "stable volume ID " + i);
            check(volumeDirection(id) == directions[i], "direction " + i);
            check(labels[i].equals(getTriggerActionLabel(id)), "label " + i);
            check(voiceShortcutAction(id) == ACTION_GEMINI, "regular voice key");
            check(wakeWordAction(id, 0) == ACTION_GEMINI, "power volume does not hijack wake word");
            check(wakeWordAction(id, ACTION_GEMINI_LIVE) == ACTION_GEMINI_LIVE, "independent Live");
        }
        for (String key : new String[]{PREF_BOTTOM_PILL_ACTION, PREF_BACK_TAP_ACTION, PREF_WALLET_ACTION, PREF_POWER_HOLD_ACTION}) {
            boolean hold = key.equals(PREF_POWER_HOLD_ACTION), twice = key.equals(PREF_WALLET_ACTION);
            int[] counts = new int[TRIGGER_ACTION_LABELS.length];
            for (int pos = 0; pos < counts.length + (hold ? 1 : 0); pos++) {
                int id = InfoModalsHelper.pickerAction(pos, hold, twice);
                if (id >= 0) counts[id]++;
                if (twice && pos == 1) check(id == ACTION_OPEN_APP, "double press app position");
            }
            for (int id = 0; id < counts.length; id++) {
                int expected = id == ACTION_CHATGPT && hold ? 2 : id == ACTION_OPEN_APP && !hold && !twice ? 0
                        : id >= 16 && id <= 19 && !hold ? 0 : 1;
                check(counts[id] == expected, key + " action " + id);
            }
        }
        System.out.println("PASS " + checks + " volume, gesture picker and independent voice checks");
    }
}
