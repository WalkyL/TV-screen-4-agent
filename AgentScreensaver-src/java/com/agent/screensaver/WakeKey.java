package com.agent.screensaver;

import android.content.Context;
import android.view.KeyEvent;

/** 唤醒键设置：记录用户选定的遥控器唤醒键（供 IR 发送器发送） */
public class WakeKey {
    public static final String PREFS = "msg";   // 复用 msg 偏好
    public static final String K_KEY = "wake_key";

    public static int get(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(K_KEY, 0);
    }

    public static void set(Context c, int code) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(K_KEY, code).apply();
    }

    public static void clear(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(K_KEY).apply();
    }

    /** 键码 → 名称（中文，兼容旧调用） */
    public static String name(int code) { return name("zh", code); }

    /** 键码 → 名称（按界面语言：zh, en, ru, sr, es, de） */
    public static String name(String lang, int code) {
        int li = Lang.idx(lang);
        switch (code) {
            case KeyEvent.KEYCODE_HOME:       return pick(li, "主页", "Home", "Домой", "Почетна", "Inicio", "Start");
            case KeyEvent.KEYCODE_BACK:       return pick(li, "返回", "Back", "Назад", "Назад", "Atrás", "Zurück");
            case KeyEvent.KEYCODE_DPAD_UP:    return pick(li, "上", "Up", "Вверх", "Горе", "Arriba", "Hoch");
            case KeyEvent.KEYCODE_DPAD_DOWN:  return pick(li, "下", "Down", "Вниз", "Доле", "Abajo", "Runter");
            case KeyEvent.KEYCODE_DPAD_LEFT:  return pick(li, "左", "Left", "Влево", "Лево", "Izquierda", "Links");
            case KeyEvent.KEYCODE_DPAD_RIGHT: return pick(li, "右", "Right", "Вправо", "Десно", "Derecha", "Rechts");
            case KeyEvent.KEYCODE_DPAD_CENTER:return pick(li, "确认(OK)", "OK", "OK", "OK", "OK", "OK");
            case KeyEvent.KEYCODE_ENTER:      return pick(li, "回车", "Enter", "Ввод", "Enter", "Intro", "Eingabe");
            case KeyEvent.KEYCODE_VOLUME_UP:  return pick(li, "音量+", "Vol+", "Громкость+", "Звук+", "Volumen+", "Lauter");
            case KeyEvent.KEYCODE_VOLUME_DOWN:return pick(li, "音量-", "Vol-", "Громкость-", "Звук-", "Volumen-", "Leiser");
            case KeyEvent.KEYCODE_MENU:       return pick(li, "菜单", "Menu", "Меню", "Мени", "Menú", "Menü");
            case KeyEvent.KEYCODE_POWER:      return pick(li, "电源", "Power", "Питание", "Напајање", "Encendido", "Ein/Aus");
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return pick(li, "播放/暂停", "Play/Pause", "Воспр./Пауза", "Пусти/Пауза", "Reproducir/Pausa", "Wiedergabe/Pause");
            case KeyEvent.KEYCODE_0: return "0";
            case KeyEvent.KEYCODE_1: return "1";
            case KeyEvent.KEYCODE_2: return "2";
            case KeyEvent.KEYCODE_3: return "3";
            case KeyEvent.KEYCODE_4: return "4";
            case KeyEvent.KEYCODE_5: return "5";
            case KeyEvent.KEYCODE_6: return "6";
            case KeyEvent.KEYCODE_7: return "7";
            case KeyEvent.KEYCODE_8: return "8";
            case KeyEvent.KEYCODE_9: return "9";
            default: return pick(li, "键码 " + code, "Key code " + code, "Код клавиши " + code,
                    "Код тастера " + code, "Código de tecla " + code, "Tastencode " + code);
        }
    }

    private static String pick(int li, String zh, String en, String ru, String sr, String es, String de) {
        switch (li) {
            case 1: return en;
            case 2: return ru;
            case 3: return sr;
            case 4: return es;
            case 5: return de;
            default: return zh;
        }
    }

    public static String display(Context c) {
        int k = get(c);
        String lang = Settings.lang(c);
        return k != 0 ? name(lang, k) + " (" + k + ")" : Lang.keyUnset(lang);
    }
}
