package com.agent.screensaver;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 推送消息队列（SharedPreferences 存 JSON 数组），支持轮播 */
public class MsgStore {
    public static final String PREFS = "msg";
    public static final String K_QUEUE = "queue";      // JSON array of messages
    public static final String K_INDEX = "index";      // current index
    public static final String K_TITLE = "title";      // legacy single (backward compat)
    public static final String K_TEXT = "text";
    public static final String K_IMAGE = "image_b64";
    public static final String K_AUDIO = "audio";      // MP3：http URL 或 base64（base64 由屏保解码到缓存文件播放）
    public static final String K_TS = "ts";
    public static final String K_MAX = "max_queue";    // 可设置的消息上限
    public static final int DEFAULT_MAX_QUEUE = 30;    // 默认上限 30 条
    public static final int MAX_QUEUE = DEFAULT_MAX_QUEUE; // 兼容旧引用

    public static final String DEFAULT_TEXT = "Agent 组合屏保\n局域网推送端口 8899";

    private MsgStore() {}

    /** 队列变更监听（推送/清空时回调，用于刷新屏保列表与主界面实时磁贴） */
    public interface Listener { void onChanged(); }
    /** 多个监听者共存：主界面磁贴（实时）与屏保列表（DreamSaver）可能同时注册 */
    private static final java.util.List<Listener> listeners =
            new java.util.concurrent.CopyOnWriteArrayList<Listener>();
    /** 兼容旧调用：替换全部监听者（屏保进入时调用） */
    public static void setListener(Listener l) {
        listeners.clear();
        if (l != null) listeners.add(l);
    }
    public static void addListener(Listener l) { if (l != null && !listeners.contains(l)) listeners.add(l); }
    public static void removeListener(Listener l) { listeners.remove(l); }
    private static void notifyChanged() {
        for (Listener l : listeners) {
            try { l.onChanged(); } catch (Throwable ignored) {}
        }
    }

    public static synchronized SharedPreferences pref(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 一张幻灯片：图片 + 可选音频（模式B：每张图各自的音频） */
    public static class Slide {
        public final String image, audio;
        public Slide(String image, String audio) { this.image = image; this.audio = audio; }
    }

    /** 一条队列消息 */
    public static class Msg {
        public final String title, text, image, audio, color, code;
        /** 多图轮播（每图可选音频）；单图时 size=1 */
        public final List<Slide> slides;
        /** 模式A：整套幻灯片的背景音乐（循环） */
        public final String bgm;
        public final long ts, dur, interval;
        /** 本条轮播音频时长 ms（<=0 用全局设置 Settings.audioSec）；到点只停音频，图片继续轮播 */
        public final long audioDur;
        public Msg(String title, String text, String image, String audio, List<Slide> slides, String bgm,
                   String color, long ts, long dur, long interval, String code, long audioDur) {
            this.title = title; this.text = text; this.image = image; this.audio = audio;
            this.slides = slides; this.bgm = bgm; this.color = color; this.ts = ts; this.dur = dur;
            this.interval = interval; this.code = code; this.audioDur = audioDur;
        }
    }

    private static JSONArray queue(Context c) {
        String s = pref(c).getString(K_QUEUE, "");
        if (s == null || s.length() == 0) return new JSONArray();
        try { return new JSONArray(s); } catch (Exception e) { return new JSONArray(); }
    }

    private static Msg fromJSON(JSONObject o) {
        if (o == null) return null;
        String title = o.optString("title", "通知");
        String text = o.optString("text", "");
        String image = o.optString("image", "");
        String audio = o.optString("audio", "");
        String bgm = o.optString("bgm", "");
        String color = o.optString("color", "");
        String code = o.optString("code", "");
        long ts = o.optLong("ts", 0);
        long dur = o.optLong("dur", 0);
        long interval = o.optLong("interval", 0);
        long audioDur = o.optLong("audioDur", 0);
        List<Slide> slides = new ArrayList<Slide>();
        JSONArray sa = o.optJSONArray("slides");
        if (sa != null) {
            for (int i = 0; i < sa.length(); i++) {
                JSONObject so = sa.optJSONObject(i);
                if (so == null) continue;
                String im = so.optString("image", "");
                String au = so.optString("audio", "");
                if (im.length() > 0) slides.add(new Slide(im, au.length() > 0 ? au : null));
            }
        } else if (image.length() > 0) {
            slides.add(new Slide(image, audio.length() > 0 ? audio : null));
        }
        if (bgm.length() == 0) bgm = audio;   // 兼容：旧 audio 当背景乐
        return new Msg(title, text, image, audio, slides, bgm, color, ts, dur, interval, code, audioDur);
    }

    /** 兼容单图单音：追加一条（imageB64 + audio→bgm 循环）；返回本条 4 位代码 */
    public static synchronized String push(Context c, String title, String text, String imageB64, String audio, String color, long durMs) {
        List<Slide> slides = new ArrayList<Slide>();
        if (imageB64 != null && imageB64.length() > 0) slides.add(new Slide(imageB64, null));
        return pushSlides(c, title, text, slides, audio == null ? "" : audio, color, durMs, 0, 0);
    }

    /** 追加一条消息（slides=多图轮播，每图可选音频；bgm=模式A背景乐循环；interval=幻灯片切换ms，<=0 用默认；audioDurMs=音频时长ms，<=0 用全局）；返回本条 4 位代码 */
    public static synchronized String pushSlides(Context c, String title, String text, List<Slide> slides,
                                                 String bgm, String color, long durMs, long interval, long audioDurMs) {
        JSONArray q = queue(c);
        JSONObject m = new JSONObject();
        try {
            String code = nextCode(c, q);
            m.put("title", title == null ? "通知" : title);
            m.put("text", text == null ? "" : text);
            JSONArray sa = new JSONArray();
            String firstImage = null;
            if (slides != null) {
                for (Slide s : slides) {
                    if (s == null || s.image == null) continue;
                    JSONObject so = new JSONObject();
                    so.put("image", s.image);
                    if (s.audio != null && s.audio.length() > 0) so.put("audio", s.audio);
                    sa.put(so);
                    if (firstImage == null) firstImage = s.image;
                }
            }
            if (sa.length() > 0) {
                m.put("slides", sa);
                m.put("image", firstImage);   // 兼容单图字段
            }
            if (bgm != null && bgm.length() > 0) {
                m.put("bgm", bgm);
                m.put("audio", bgm);                    // 兼容
            }
            m.put("color", color == null ? "" : color);
            m.put("code", code);
            m.put("ts", System.currentTimeMillis());
            if (durMs > 0) m.put("dur", durMs);
            if (interval > 0) m.put("interval", interval);
            if (audioDurMs > 0) m.put("audioDur", audioDurMs);
            q.put(m);
            // FIFO：超出上限时丢最旧（API 18 无 JSONArray.remove(int)，超限时重建数组）
            q = trimTo(c, getMax(c), q);
            pref(c).edit().putString(K_QUEUE, q.toString()).apply();
            notifyChanged();
            return code;
        } catch (Exception ignored) {
            return "";
        }
    }

    /** 生成 4 位代码（1000–9999，取当前队列中未占用的最小编号，循环回绕） */
    private static String nextCode(Context c, JSONArray q) {
        for (int n = 0; n < 9000; n++) {
            String code = Integer.toString(1000 + ((int)(System.currentTimeMillis() / 1000L) + n) % 9000);
            boolean used = false;
            for (int i = 0; i < q.length(); i++) {
                JSONObject o = q.optJSONObject(i);
                if (o != null && code.equals(o.optString("code", ""))) { used = true; break; }
            }
            if (!used) return code;
        }
        return Integer.toString(1000 + (int)(System.currentTimeMillis() / 1000L) % 9000);
    }

    /** 当前消息上限（默认 30，可经 /limit 设置） */
    public static int getMax(Context c) {
        return pref(c).getInt(K_MAX, DEFAULT_MAX_QUEUE);
    }

    /** 设置消息上限（1–200），并立即按 FIFO 裁剪现有队列 */
    public static synchronized void setMax(Context c, int max) {
        if (max < 1) max = 1;
        if (max > 200) max = 200;
        pref(c).edit().putInt(K_MAX, max).apply();
        JSONArray q = trimTo(c, max, queue(c));
        pref(c).edit().putString(K_QUEUE, q.toString()).apply();
        notifyChanged();
    }

    /** 若超出 max，丢最旧直到符合；返回裁剪后的数组（返回新引用，勿用参数） */
    private static JSONArray trimTo(Context c, int max, JSONArray q) {
        while (q.length() > max) {
            JSONArray n = new JSONArray();
            for (int i = 1; i < q.length(); i++) n.put(q.opt(i));
            q = n;
        }
        return q;
    }

    /** 清空队列 */
    public static synchronized void clear(Context c) {
        pref(c).edit()
                .remove(K_QUEUE).remove(K_INDEX)
                .remove(K_TITLE).remove(K_TEXT).remove(K_IMAGE).remove(K_TS)
                .apply();
        notifyChanged();
    }

    /** 按 4 位代码删除单条消息；返回是否删除成功 */
    public static synchronized boolean removeByCode(Context c, String code) {
        if (code == null || code.length() == 0) return false;
        JSONArray q = queue(c);
        JSONArray n = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < q.length(); i++) {
            JSONObject o = q.optJSONObject(i);
            if (o != null && code.equals(o.optString("code", ""))) { removed = true; continue; }
            n.put(o);
        }
        if (removed) {
            pref(c).edit().putString(K_QUEUE, n.toString()).apply();
            notifyChanged();
        }
        return removed;
    }

    /** 全部消息的 4 位代码（按入队顺序；旧消息无代码则为空串） */
    public static synchronized String[] codes(Context c) {
        JSONArray q = queue(c);
        String[] out = new String[q.length()];
        for (int i = 0; i < q.length(); i++) {
            JSONObject o = q.optJSONObject(i);
            out[i] = o != null ? o.optString("code", "") : "";
        }
        return out;
    }

    /** 给无 code 的旧消息补 4 位代码（升级迁移）；返回是否有改动 */
    public static synchronized boolean migrate(Context c) {
        JSONArray q = queue(c);
        boolean changed = false;
        for (int i = 0; i < q.length(); i++) {
            JSONObject o = q.optJSONObject(i);
            if (o != null && o.optString("code", "").length() == 0) {
                String code = nextCode(c, q);
                try { o.put("code", code); changed = true; } catch (Exception ignored) {}
            }
        }
        if (changed) {
            pref(c).edit().putString(K_QUEUE, q.toString()).apply();
            notifyChanged();
        }
        return changed;
    }

    /** 全部消息（按入队顺序） */
    public static synchronized List<Msg> all(Context c) {
        JSONArray q = queue(c);
        List<Msg> out = new ArrayList<>();
        for (int i = 0; i < q.length(); i++) out.add(fromJSON(q.optJSONObject(i)));
        return out;
    }

    /** 最新一条（最后入队） */
    public static synchronized Msg latest(Context c) {
        JSONArray q = queue(c);
        if (q.length() == 0) return null;
        return fromJSON(q.optJSONObject(q.length() - 1));
    }

    /** 当前消息（index % size） */
    public static synchronized Msg current(Context c) {
        JSONArray q = queue(c);
        if (q.length() == 0) return null;
        int idx = pref(c).getInt(K_INDEX, 0) % q.length();
        return fromJSON(q.optJSONObject(idx));
    }

    /** 轮转到下一条并返回 */
    public static synchronized Msg rotate(Context c) {
        JSONArray q = queue(c);
        if (q.length() == 0) return null;
        int idx = (pref(c).getInt(K_INDEX, 0) + 1) % q.length();
        pref(c).edit().putInt(K_INDEX, idx).apply();
        return fromJSON(q.optJSONObject(idx));
    }

    public static synchronized int size(Context c) { return queue(c).length(); }
    public static synchronized int index(Context c) { return pref(c).getInt(K_INDEX, 0); }
}
