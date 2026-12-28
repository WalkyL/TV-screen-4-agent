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

    /** 键码 → 中文名 */
    public static String name(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_HOME:       return "主页";
            case KeyEvent.KEYCODE_BACK:       return "返回";
            case KeyEvent.KEYCODE_DPAD_UP:    return "上";
            case KeyEvent.KEYCODE_DPAD_DOWN:  return "下";
            case KeyEvent.KEYCODE_DPAD_LEFT:  return "左";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "右";
            case KeyEvent.KEYCODE_DPAD_CENTER:return "确认(OK)";
            case KeyEvent.KEYCODE_ENTER:      return "回车";
            case KeyEvent.KEYCODE_VOLUME_UP:  return "音量+";
            case KeyEvent.KEYCODE_VOLUME_DOWN:return "音量-";
            case KeyEvent.KEYCODE_MENU:       return "菜单";
            case KeyEvent.KEYCODE_POWER:      return "电源";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return "播放/暂停";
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
            default: return "键码 " + code;
        }
    }

    public static String display(Context c) {
        int k = get(c);
        return k != 0 ? name(k) + " (" + k + ")" : "未设置";
    }
}
