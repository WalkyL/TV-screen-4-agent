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

    /** 队列变更监听（推送/清空时回调，用于刷新屏保列表） */
    public interface Listener { void onChanged(); }
    private static Listener listener;
    public static void setListener(Listener l) { listener = l; }
    private static void notifyChanged() { if (listener != null) listener.onChanged(); }

    public static synchronized SharedPreferences pref(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 一条队列消息 */
    public static class Msg {
        public final String title, text, image, color, code;
        public final String audio;
        public final long ts, dur;
        public Msg(String title, String text, String image, String audio, String color, long ts, long dur, String code) {
            this.title = title; this.text = text; this.image = image; this.audio = audio;
            this.color = color; this.ts = ts; this.dur = dur; this.code = code;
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
        String color = o.optString("color", "");
        String code = o.optString("code", "");
        long ts = o.optLong("ts", 0);
        long dur = o.optLong("dur", 0);
        return new Msg(title, text, image, audio, color, ts, dur, code);
    }

    /** 追加一条消息到队列（durMs<=0 用屏保默认轮播时长；color 为空则用默认白色）；audio 为 MP3 URL 或 base64；返回本条 4 位代码 */
    public static synchronized String push(Context c, String title, String text, String imageB64, String audio, String color, long durMs) {
        JSONArray q = queue(c);
        JSONObject m = new JSONObject();
        try {
            String code = nextCode(c, q);
            m.put("title", title == null ? "通知" : title);
            m.put("text", text == null ? "" : text);
            m.put("image", imageB64 == null ? "" : imageB64);
            m.put("audio", audio == null ? "" : audio);
            m.put("color", color == null ? "" : color);
            m.put("code", code);
            m.put("ts", System.currentTimeMillis());
            if (durMs > 0) m.put("dur", durMs);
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
