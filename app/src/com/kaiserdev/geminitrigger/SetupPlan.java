package com.kaiserdev.geminitrigger;

/** The preview and execution share this exact allow-list. No implicit prerequisites. */
final class SetupPlan {
    enum Step {
        SECURE(1, "Расширенные настройки", "Даёт KaiAssist право WRITE_SECURE_SETTINGS. Оно позволяет менять защищённые параметры Android.",
                "Secure settings", "Grants WRITE_SECURE_SETTINGS to KaiAssist for changing protected Android settings."),
        GESTURES(2, "Служба жестов", "Включит спецвозможности KaiAssist и проверит связь. Нужны расширенные настройки. Можно включить вручную в Android.",
                "Gesture service", "Enables KaiAssist accessibility and checks the connection. Needs secure settings. Manual setup is also available in Android."),
        OVERLAY(4, "Плавающие окна", "Позволит KaiAssist показывать окна поверх приложений. Может понадобиться для вызова на заблокированном экране.",
                "Floating windows", "Lets KaiAssist display over other apps. Some devices require this for lock screen launches."),
        NOTIFY(8, "Уведомления KaiAssist", "Разрешит показывать оповещения. Не даёт доступа к чтению ваших уведомлений.",
                "KaiAssist notifications", "Allows KaiAssist to post notifications. This does not grant access to incoming notifications."),
        WRITE(16, "Изменение настроек", "Разрешит KaiAssist менять системные параметры, например яркость.",
                "Modify system settings", "Lets KaiAssist change system settings such as brightness."),
        BATTERY(32, "Работа KaiAssist в фоне", "Добавит только KaiAssist в исключения энергосбережения Android. Расход батареи может вырасти.",
                "KaiAssist background activity", "Exempts only KaiAssist from Android battery optimisation. Power use may increase."),
        POWER(64, "Кнопка питания", "Настроит удержание и параметры пробуждения на этой прошивке. Может изменить обычное меню питания.",
                "Power button", "Configures long press and wake settings for this device. May change the power menu."),
        GOOGLE(128, "Назначить Google", "Установит Google как помощника и службу распознавания речи. Активную службу ChatGPT сохранит.",
                "Set Google as assistant", "Sets Google as assistant and speech recogniser. Leaves an active ChatGPT service unchanged.");

        final int bit;
        final String ru, details, en, description;
        Step(int bit, String ru, String details, String en, String description) {
            this.bit = bit; this.ru = ru; this.details = details; this.en = en; this.description = description;
        }
    }

    final int mask;
    SetupPlan(int mask) {
        int known = 0;
        for (Step step : Step.values()) if ((mask & step.bit) != 0) {
            known |= step.bit;
        }
        if (known != mask) throw new IllegalArgumentException("Invalid selection");
        this.mask = known;
    }

    boolean has(Step step) { return (mask & step.bit) != 0; }
    int size() { return Integer.bitCount(mask); }
    boolean needsSecure(boolean granted) { return has(Step.GESTURES) && !granted && !has(Step.SECURE); }

    // Only reconfigure system repair when the user explicitly sets up the related functions.
    // Granting secure access must never silently opt in to restoring either role or button.
    int restoreMask(int previous) {
        int choices = mask & (Step.POWER.bit | Step.GOOGLE.bit);
        return (has(Step.SECURE) || choices != 0) ? choices : previous;
    }

    interface Runner { void accept(Step step); }
    void run(Runner runner) {
        if (mask == 0) throw new IllegalStateException("Select at least one action");
        for (Step step : Step.values()) if (has(step)) runner.accept(step);
    }
}
