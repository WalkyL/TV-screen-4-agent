package com.agent.screensaver;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 屏保显示语言：中文(1)/英语(2)/俄语(3)/塞尔维亚语(4)/西班牙语(5)/德语(6)，数字键 1-6 切换 */
public final class Lang {
    public static final String[] CODES = {"zh", "en", "ru", "sr", "es", "de"};
    public static final String[] NAMES = {"中文", "English", "Русский", "Српски", "Español", "Deutsch"};

    // 天气条件键 → 各语言（列: 键, zh, en, ru, sr, es, de）
    private static final String[][] COND = {
        {"clear",      "晴",   "Clear",      "Ясно",             "Ведро",          "Despejado",           "Klar"},
        {"cloudy",     "多云", "Cloudy",     "Облачно",          "Облачно",        "Nublado",             "Bewölkt"},
        {"overcast",   "阴",   "Overcast",   "Пасмурно",         "Облачно",        "Cubierto",            "Bedeckt"},
        {"showers",    "阵雨", "Showers",    "Ливень",           "Пљускови",       "Chubascos",           "Schauer"},
        {"thunder",    "雷阵雨","Thunderstorms","Гроза",         "Грмљавина",      "Tormentas",           "Gewitter"},
        {"sleet",      "雨夹雪","Sleet",     "Мокрый снег",      "Суснежица",      "Aguanieve",           "Schneeregen"},
        {"lightrain",  "小雨", "Light rain", "Небольшой дождь",  "Слаба киша",     "Lluvia débil",        "Leichter Regen"},
        {"rain",       "雨",   "Rain",       "Дождь",            "Киша",           "Lluvia",              "Regen"},
        {"modrain",    "中雨", "Moderate rain","Умеренный дождь","Умерена киша",   "Lluvia moderada",     "Mäßiger Regen"},
        {"heavyrain",  "大雨", "Heavy rain", "Сильный дождь",    "Јака киша",      "Lluvia fuerte",       "Starker Regen"},
        {"rainstorm",  "暴雨", "Rainstorm",  "Ливень",           "Пљусак",         "Tormenta",            "Regensturm"},
        {"heavystorm", "大暴雨","Heavy storm","Сильный ливень",  "Јак пљусак",     "Tormenta fuerte",     "Starker Regensturm"},
        {"snowshowers","阵雪", "Snow showers","Снегопад",        "Снежне падавине","Chubascos de nieve",  "Schneeschauer"},
        {"lightsnow",  "小雪", "Light snow", "Небольшой снег",   "Слаб снег",      "Nieve débil",         "Leichter Schnee"},
        {"snow",       "雪",   "Snow",       "Снег",             "Снег",           "Nieve",               "Schnee"},
        {"modsnow",    "中雪", "Moderate snow","Умеренный снег", "Умерен снег",    "Nieve moderada",      "Mäßiger Schnee"},
        {"heavysnow",  "大雪", "Heavy snow", "Сильный снег",     "Јак снег",       "Nieve fuerte",        "Starker Schnee"},
        {"blizzard",   "暴雪", "Blizzard",   "Метель",           "Мећава",         "Ventisca",            "Schneesturm"},
        {"fog",        "雾",   "Fog",        "Туман",            "Магла",          "Niebla",              "Nebel"},
        {"haze",       "霾",   "Haze",       "Мгла",             "Измаглица",      "Calima",              "Dunst"},
        {"dust",       "浮尘", "Dust",       "Пыль",             "Прашина",        "Polvo",               "Staub"},
        {"sand",       "扬沙", "Sand",       "Песок",            "Песак",          "Arena",               "Sand"},
        {"sandstorm",  "沙尘暴","Sandstorm", "Песчаная буря",    "Пешчана олуја",  "Tormenta de arena",   "Sandsturm"},
    };

    private Lang() {}

    /** 语言码 → 索引（0..5）；未知/空 → 0（中文） */
    public static int idx(String code) {
        if (code == null) return 0;
        for (int i = 0; i < CODES.length; i++) if (CODES[i].equals(code)) return i;
        return 0;
    }

    /** 条件键 → 该语言文字；未知键默认"多云/Cloudy" */
    public static String cond(String lang, String key) {
        int li = idx(lang);
        if (key != null) {
            for (String[] row : COND) if (row[0].equals(key)) return row[li + 1];
        }
        return COND[1][li + 1];
    }

    /** "体感" 标签 */
    public static String feels(String lang) {
        switch (idx(lang)) {
            case 1: return "feels";
            case 2: return "ощущается";
            case 3: return "осећа се";
            case 4: return "sensación";
            case 5: return "gefühlt";
            default: return "体感";
        }
    }

    /** 空内容占位 */
    public static String noContent(String lang) {
        switch (idx(lang)) {
            case 1: return "(no content)";
            case 2: return "(нет содержимого)";
            case 3: return "(нема садржаја)";
            case 4: return "(sin contenido)";
            case 5: return "(kein Inhalt)";
            default: return "（无内容）";
        }
    }

    /** 无消息第一行 */
    public static String emptyMsg(String lang) {
        switch (idx(lang)) {
            case 1: return "No messages yet";
            case 2: return "Сообщений пока нет";
            case 3: return "Још нема порука";
            case 4: return "Aún no hay mensajes";
            case 5: return "Noch keine Nachrichten";
            default: return "暂无推送消息";
        }
    }

    /** "局域网推送端口" 标签 */
    public static String pushPort(String lang) {
        switch (idx(lang)) {
            case 1: return "LAN push port";
            case 2: return "Порт LAN-рассылки";
            case 3: return "LAN порт за слање";
            case 4: return "Puerto LAN de envío";
            case 5: return "LAN-Push-Port";
            default: return "局域网推送端口";
        }
    }

    /** 语言对应 Locale */
    public static Locale locale(String lang) {
        switch (idx(lang)) {
            case 1: return Locale.ENGLISH;
            case 2: return new Locale("ru");
            case 3: return new Locale("sr");
            case 4: return new Locale("es");
            case 5: return new Locale("de");
            default: return Locale.CHINESE;
        }
    }

    /** 切换界面语言后调用：把本进程 Resources 的 Locale 设为当前语言，之后 getString() 返回新语言文案 */
    public static void applyLocale(Context c) {
        try {
            Resources res = c.getResources();
            Configuration cfg = new Configuration(res.getConfiguration());
            Locale want = locale(Settings.lang(c));
            if (cfg.locale == null || !cfg.locale.equals(want)) {
                cfg.locale = want;
                res.updateConfiguration(cfg, res.getDisplayMetrics());
            }
        } catch (Throwable ignored) {}
    }

    /** 磁贴用的短日期（星期 + 月日，不含年份） */
    public static String dateShort(String lang, long ts) {
        String pattern;
        switch (idx(lang)) {
            case 1: pattern = "EEE, MMM d"; break;
            case 2: pattern = "EEE, d MMM"; break;
            case 3: pattern = "EEE, d. MMM"; break;
            case 4: pattern = "EEE, d MMM"; break;
            case 5: pattern = "EEE, d. MMM"; break;
            default: pattern = "M月d日 EEE"; break;
        }
        try {
            return new SimpleDateFormat(pattern, locale(lang)).format(new Date(ts));
        } catch (Throwable t) {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ts));
        }
    }

    /** 唤醒键「未设置」 */
    public static String keyUnset(String lang) {
        switch (idx(lang)) {
            case 1: return "Not set";
            case 2: return "Не задано";
            case 3: return "Није подешено";
            case 4: return "Sin configurar";
            case 5: return "Nicht festgelegt";
            default: return "未设置";
        }
    }

    /** 屏保内按下唤醒键时的短暂提示 */
    public static String wakeHint(String lang) {
        switch (idx(lang)) {
            case 1: return "Wake";
            case 2: return "Пробуждение";
            case 3: return "Буђење";
            case 4: return "Activar";
            case 5: return "Aufwecken";
            default: return "唤醒";
        }
    }

    /** 按语言格式化日期（含星期） */
    public static String date(String lang, long ts) {
        String pattern;
        switch (idx(lang)) {
            case 1: pattern = "MMMM d, yyyy EEEE"; break;              // December 30, 2026 Wednesday
            case 2: pattern = "d MMMM yyyy, EEEE"; break;              // 30 декабря 2026, среда
            case 3: pattern = "d. MMMM yyyy, EEEE"; break;             // 30. децембар 2026, среда
            case 4: pattern = "d 'de' MMMM 'de' yyyy, EEEE"; break;    // 30 de diciembre de 2026, miércoles
            case 5: pattern = "d. MMMM yyyy, EEEE"; break;             // 30. Dezember 2026, Mittwoch
            default: pattern = "yyyy年M月d日 EEEE"; break;
        }
        try {
            return new SimpleDateFormat(pattern, locale(lang)).format(new Date(ts));
        } catch (Throwable t) {
            return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(ts));
        }
    }
}
