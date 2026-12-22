package com.kaiserdev.geminitrigger;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.text.Normalizer;

/** Offline search. Aliases cover alternate menu names across ROM generations. */
public final class FirmwareTerms {
    public final String ru;
    public final String zh;
    private final String index;

    private FirmwareTerms(String ru, String zh, String aliases) {
        this.ru = ru;
        this.zh = zh;
        this.index = key(ru + " " + zh + " " + aliases);
    }

    private static String key(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('ё', 'е').replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    public static List<FirmwareTerms> search(String query) {
        String q = key(query == null ? "" : query);
        ArrayList<FirmwareTerms> matches = new ArrayList<>();
        if (q.isEmpty() && query != null && !query.trim().isEmpty()) return matches;
        if (q.isEmpty()) return java.util.Arrays.asList(ALL.clone());
        for (FirmwareTerms term : ALL) {
            String en = L10n.isEnglish() ? key(L10n.tr(term.ru)) : "";
            if (q.equals(key(term.zh)) || q.equals(key(term.ru)) || (!en.isEmpty() && q.equals(en))) {
                return java.util.Collections.singletonList(term);
            }
            if (term.index.contains(q) || (!en.isEmpty() && en.contains(q))) matches.add(term);
        }
        return matches;
    }

    private static final FirmwareTerms[] ALL = {
        new FirmwareTerms("Автозапуск", "自启动", "自启动管理 开机启动 启动管理 запуск при включении autostart"),
        new FirmwareTerms("Работа в фоне", "允许后台活动", "фоновая активность разрешить работу в фоне 后台运行 允许后台运行"),
        new FirmwareTerms("Расход батареи в фоне", "后台耗电管理", "фоновый расход батарея энергопотребление 后台高耗电 允许后台耗电"),
        new FirmwareTerms("Уведомления", "通知管理", "разрешить уведомления пуш push notifications 允许通知 应用通知"),
        new FirmwareTerms("Базовые сервисы Google", "谷歌基础服务", "Google基础服务 gms гугл Google Play"),
        new FirmwareTerms("Язык приложения", "应用语言", "языки language"),
        new FirmwareTerms("Приложения по умолчанию", "默认应用", "默认应用管理 браузер default"),
        new FirmwareTerms("Открывать ссылки", "打开链接", "открытие ссылок по умолчанию 默认打开 打开支持的链接"),
        new FirmwareTerms("Запуск другими приложениями", "关联启动", "взаимный запуск связанный запуск"),
        new FirmwareTerms("Запуск окон из фона", "后台弹出界面", "всплывающие окна 后台弹窗"),
        new FirmwareTerms("Поверх других приложений", "悬浮窗", "плавающие окна наложение 显示在其他应用的上层"),
        new FirmwareTerms("Уведомления на экране блокировки", "锁屏通知", "локскрин экран блокировки"),
        new FirmwareTerms("Баннеры уведомлений", "悬浮通知", "横幅通知 плавающие уведомления"),
        new FirmwareTerms("Значки уведомлений", "桌面角标", "счетчики на значках 应用角标"),
        new FirmwareTerms("Не беспокоить", "勿扰模式", "режим тишины фокусирование 专注模式"),
        new FirmwareTerms("Фоновый интернет", "后台联网", "фоновая передача данных 后台数据 расход трафика"),
        new FirmwareTerms("Экономия трафика", "省流量模式", "экономия данных 流量节省"),
        new FirmwareTerms("Энергосбережение", "省电模式", "режим экономии энергии аккумулятор"),
        new FirmwareTerms("Без ограничений", "无限制", "не ограничивать 不限制"),
        new FirmwareTerms("Батарея", "电池", "аккумулятор питание"),
        new FirmwareTerms("Разрешения", "权限管理", "доступ права приложения 应用权限"),
        new FirmwareTerms("Управление приложениями", "应用管理", "настройки приложений приложения и разрешения 应用与权限"),
        new FirmwareTerms("Специальные возможности", "无障碍", "доступность 无障碍服务 accessibility"),
        new FirmwareTerms("Цифровой помощник", "数字助理应用", "голосовой ассистент 智能助手 语音助手 Jovi 小布助手"),
        new FirmwareTerms("Кнопка питания", "电源键", "удержание кнопки 长按电源键"),
        new FirmwareTerms("Язык и регион", "语言与地区", "язык системы 语言和地区 系统语言"),
        new FirmwareTerms("Русский язык", "俄语", "русский russian"),
        new FirmwareTerms("Синхронизация", "自动同步", "аккаунты контакты 账号与同步 帐号与同步"),
        new FirmwareTerms("Разделение экрана", "分屏", "многооконный режим"),
        new FirmwareTerms("Клонирование приложений", "应用分身", "двойник копия клон"),
        new FirmwareTerms("Управление жестами", "手势导航", "навигация 系统导航"),
        new FirmwareTerms("Частота обновления экрана", "屏幕刷新率", "герцы 120 гц"),
        new FirmwareTerms("Режим разработчика", "开发者选项", "для разработчиков параметры разработчика"),
        new FirmwareTerms("Беспроводная отладка", "无线调试", "shizuku отладка по wifi"),
        new FirmwareTerms("Отладка по USB", "USB调试", "adb usb отладка"),
        new FirmwareTerms("Обновление системы", "系统更新", "прошивка ota 软件更新"),
        new FirmwareTerms("О телефоне", "关于手机", "об устройстве версия 版本信息"),
        new FirmwareTerms("Разрешить", "允许", "разрешение"),
        new FirmwareTerms("Запретить", "禁止", "отклонить 拒绝 不允许"),
        new FirmwareTerms("Подтвердить", "确定", "ок готово 确认 完成"),
        new FirmwareTerms("Отмена", "取消", "отменить")
    };
}
