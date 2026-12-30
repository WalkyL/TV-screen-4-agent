package com.agent.screensaver;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.dreams.DreamService;
import android.text.format.DateFormat;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;

/** 组合屏保：消息列表（可滚动）+ 右下角小号时间/日期/天气 */
public class DreamSaver extends DreamService {
    private static final String TAG = "AgentDream";
    private static final long TICK_MS = 60000L;         // 每分钟刷新日期
    private static final long WEATHER_TTL = 10 * 60000L; // 天气缓存 10 分钟

    private static String cachedWeather = null;
    private static long weatherTs = 0;

    private ImageView bg;
    private ScrollView scroll;
    private LinearLayout list;
    private TextClock clock;
    private TextView date, weather, skillUrlTv;
    private ImageView qr;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean dreaming = false;

    // ---- 自动滚动：慢速连续滚动，到底后暂停并回到顶部循环 ----
    private static final int AUTO_STEP = 2;             // 每 tick 滚动像素
    private static final long AUTO_BOTTOM_PAUSE = 5000L;// 滚到底后暂停 ms
    private static final long AUTO_MANUAL_PAUSE = 12000L;// 用户手动滚动后暂停 ms
    private final Handler sh = new Handler(Looper.getMainLooper());
    private volatile boolean autoScrolling = false;
    private int selectedIndex = -1;   // 遥控器当前选中的消息索引（不依赖焦点，OK 删除用）

    /** 滚动 tick 间隔：由 Settings 滚动速度（px/s）换算（step=2 → interval=2000/speed） */
    private long scrollInterval() {
        int speed = Settings.scrollSpeed(this);
        long iv = 2000L / speed;
        if (iv < 10) iv = 10;
        return iv;
    }

    private final Runnable autoScroll = new Runnable() {
        @Override public void run() {
            if (!autoScrolling || scroll == null) return;
            ScrollView sv = scroll;
            View child = sv.getChildAt(0);
            int max = child != null ? child.getHeight() - sv.getHeight() : 0;
            int y = sv.getScrollY();
            if (max > 0 && y < max) {
                sv.scrollBy(0, AUTO_STEP);
                sh.postDelayed(this, scrollInterval());
            } else {
                // 到底（或无可滚动）：暂停后回到顶部循环
                sh.removeCallbacks(this);
                sh.postDelayed(backToTop, AUTO_BOTTOM_PAUSE);
            }
        }
    };
    private final Runnable backToTop = new Runnable() {
        @Override public void run() {
            if (!autoScrolling || scroll == null) return;
            scroll.scrollTo(0, 0);
            sh.post(autoScroll);
        }
    };
    private final Runnable resumeAuto = new Runnable() {
        @Override public void run() {
            if (dreaming && scroll != null) {
                autoScrolling = true;
                sh.post(autoScroll);
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateDate();
            updateSkillUrl();   // IP 变化（DHCP）时刷新 skill URL + QR
            fetchWeather();
            main.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setFullscreen(true);
        setScreenBright(true);
        // 关键：让 dream 窗口可交互（去掉 FLAG_NOT_FOCUSABLE），否则按键事件
        // 根本不会派发到本 Service（onKeyDown 是死方法）。
        setInteractive(true);
        setContentView(R.layout.dream);
        bg = (ImageView) findViewById(R.id.bg);
        scroll = (ScrollView) findViewById(R.id.scroll);
        list = (LinearLayout) findViewById(R.id.list);
        clock = (TextClock) findViewById(R.id.clock);
        date = (TextView) findViewById(R.id.date);
        weather = (TextView) findViewById(R.id.weather);
        skillUrlTv = (TextView) findViewById(R.id.tv_skill_url);
        qr = (ImageView) findViewById(R.id.qr);

        // IR 唤醒 + 上下滚动 + HOME/返回退出
        final View.OnKeyListener keyL = new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                // 无条件记录每一个按键（含 UP），诊断遥控器真实键码
                Log.i(TAG, "key=" + keyCode + " act=" + event.getAction()
                        + " selected=" + selectedIndex + " count=" + (list != null ? list.getChildCount() : -1));
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    // HOME/BACK 放行：让系统退出屏保回桌面（否则被下面消费，用户会被困在屏保）
                    if (keyCode == KeyEvent.KEYCODE_HOME || keyCode == KeyEvent.KEYCODE_BACK) {
                        Log.i(TAG, "key " + keyCode + " -> 放行退出屏保");
                        return false;
                    }
                    // 遥控器删除：UP/DOWN 选中消息（高亮），OK/ENTER/删除键删除选中
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) { moveFocus(-1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { moveFocus(1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                            || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_DEL
                            || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                        deleteSelected(); return true;
                    }
                    // 唤醒：设置了唤醒键则仅该键唤醒（供 IR 发送器使用），否则任意键唤醒
                    int wk = WakeKey.get(DreamSaver.this);
                    if (wk != 0 && keyCode != wk) {
                        Log.i(TAG, "key " + keyCode + " != wakeKey " + wk + " -> 仅导航不唤醒");
                        return true;   // 消费（不唤醒）
                    }
                    onIrKey(keyCode);
                    return true;
                }
                return true;
            }
        };
        KeyRoot root = (KeyRoot) findViewById(R.id.root);
        if (root != null) {
            root.setFocusable(true);
            root.setFocusableInTouchMode(true);
            root.setAgentKeyListener(keyL);   // dispatchKeyEvent 层拦截：不依赖焦点
            root.requestFocus();
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (root != null) root.requestFocus();
                }
            }, 300L);
        }
        try {
            View decor = getWindow().getDecorView();
            if (decor != null) {
                decor.setFocusable(true);
                decor.setFocusableInTouchMode(true);
                decor.setOnKeyListener(keyL);
            }
        } catch (Throwable t) {
            Log.e(TAG, "decor listener", t);
        }

        refresh();
        updateDate();
        updateSkillUrl();
        fetchWeather();

        // 队列变更（推送/清空）→ 刷新列表
        MsgStore.setListener(new MsgStore.Listener() {
            @Override public void onChanged() {
                main.post(new Runnable() { @Override public void run() { refresh(); } });
            }
        });
        Log.i(TAG, "dream attached (list mode)");
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        dreaming = true;
        refresh();
        main.removeCallbacks(tick);
        main.postDelayed(tick, TICK_MS);
    }

    @Override
    public void onDreamingStopped() {
        dreaming = false;
        main.removeCallbacks(tick);
        stopAutoScroll();
        MsgStore.setListener(null);
        super.onDreamingStopped();
    }

    /** IR 唤醒：任意遥控按键 → 取消熄屏（屏幕常亮）+ 确保屏保（消息）可见 */
    private void onIrKey(int keyCode) {
        Log.i(TAG, "IR key " + keyCode + " -> 取消熄屏 + 显示屏保");
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            long now = SystemClock.uptimeMillis();
            // 取消熄屏：屏幕保持常亮（反射调隐藏 API）
            try { pm.getClass().getMethod("userActivity", long.class, boolean.class).invoke(pm, now, true); } catch (Throwable ignored) {}
            try { pm.getClass().getMethod("wakeUp", long.class).invoke(pm, now); } catch (Throwable ignored) {}
        } catch (Throwable t) {
            Log.e(TAG, "userActivity/wakeUp", t);
        }
        if (!dreaming) {
            try {
                // 屏保未在运行：启动 dream（消息可见）
                IBinder b = (IBinder) Class.forName("android.os.ServiceManager")
                        .getMethod("getService", String.class).invoke(null, "dreams");
                Object dm = Class.forName("android.service.dreams.IDreamManager$Stub")
                        .getMethod("asInterface", IBinder.class).invoke(null, b);
                if (dm != null) {
                    Class<?> idm = Class.forName("android.service.dreams.IDreamManager");
                    try {
                        // Android 4.3（本机）：IDreamManager.dream() —— 无参
                        idm.getMethod("dream").invoke(dm);
                    } catch (NoSuchMethodException ignore) {
                        // 其他版本 fallback
                        idm.getMethod("startDream", boolean.class).invoke(dm, false);
                    }
                }
            } catch (Throwable t) {
                Log.e(TAG, "startDream", t);
            }
        }
    }

    /** 刷新消息列表（全部消息，每条 = 内容 + 时间），背景图取最后一条带图的 */
    private void refresh() {
        if (list == null) return;
        selectedIndex = -1;   // 刷新后清除选中（列表重建）
        list.removeAllViews();
        List<MsgStore.Msg> msgs = MsgStore.all(this);
        Bitmap bm = null;
        if (msgs.isEmpty()) {
            addEntry("暂无推送消息\n局域网推送端口 " + PushServerService.PORT, "", 0, "");
        } else {
            for (MsgStore.Msg m : msgs) {
                String text = (m.text != null && m.text.length() > 0) ? m.text : m.title;
                // 4 位代码显示在日期时间标签后面（不干扰正文阅读）
                LinearLayout entry = addEntry(text, m.color, m.ts, m.code);
                // 遥控器选中/删除：条目可获焦 + 高亮，tag 存 4 位代码
                entry.setFocusable(true);
                entry.setFocusableInTouchMode(true);
                entry.setTag(m.code != null ? m.code : "");
                entry.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                    @Override public void onFocusChange(View v, boolean hasFocus) {
                        v.setBackgroundColor(hasFocus ? 0x40FFFFFF : Color.TRANSPARENT);
                    }
                });
                if (bm == null && m.image != null && m.image.length() > 0) bm = decode(m.image);
            }
        }
        if (bm != null) {
            bg.setVisibility(View.VISIBLE);
            bg.setImageBitmap(bm);
        } else {
            bg.setVisibility(View.GONE);
        }
        // 刷新后回到顶部并开始自动滚动（内容超高才滚；循环显示全部消息）
        if (scroll != null) {
            scroll.post(new Runnable() {
                @Override public void run() {
                    scroll.scrollTo(0, 0);
                    startAutoScroll();
                }
            });
        }
        Log.i(TAG, "list size=" + msgs.size());
    }

    /** 启动自动滚动：仅当内容超高时才滚（布局完成后检测） */
    private void startAutoScroll() {
        if (scroll == null) return;
        scroll.post(new Runnable() {
            @Override public void run() {
                View child = scroll.getChildAt(0);
                int max = child != null ? child.getHeight() - scroll.getHeight() : 0;
                if (max > 0) {
                    autoScrolling = true;
                    sh.removeCallbacks(autoScroll);
                    sh.removeCallbacks(backToTop);
                    sh.removeCallbacks(resumeAuto);
                    sh.post(autoScroll);
                } else {
                    autoScrolling = false;
                }
            }
        });
    }

    private void stopAutoScroll() {
        autoScrolling = false;
        sh.removeCallbacks(autoScroll);
        sh.removeCallbacks(backToTop);
        sh.removeCallbacks(resumeAuto);
    }

    /** 用户手动滚动时暂停自动滚动一段时间，之后恢复 */
    private void pauseAutoScrollFor(long ms) {
        autoScrolling = false;
        sh.removeCallbacks(autoScroll);
        sh.removeCallbacks(backToTop);
        sh.removeCallbacks(resumeAuto);
        if (dreaming) sh.postDelayed(resumeAuto, ms);
    }

    /** 遥控器 UP/DOWN：移动选中消息（高亮），并滚动到可见 */
    private void moveFocus(int delta) {
        if (list == null || list.getChildCount() == 0) return;
        int n = list.getChildCount();
        int base = (selectedIndex >= 0 && selectedIndex < n) ? selectedIndex : -1;
        int next = base < 0 ? (delta > 0 ? 0 : n - 1) : Math.max(0, Math.min(n - 1, base + delta));
        selectedIndex = next;
        highlight(next);
        View v = list.getChildAt(next);
        if (v != null) {
            v.requestFocus();
            if (scroll != null) {
                int top = v.getTop() - scroll.getHeight() / 3;
                scroll.smoothScrollTo(0, Math.max(0, top));
            }
        }
        pauseAutoScrollFor(AUTO_MANUAL_PAUSE);
    }

    /** 直接给指定条目上高亮色（不依赖焦点状态），其余清除 */
    private void highlight(int idx) {
        if (list == null) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View c = list.getChildAt(i);
            c.setBackgroundColor(i == idx ? 0x40FFFFFF : Color.TRANSPARENT);
        }
    }

    /** 遥控器 OK/删除键：删除选中消息（按 4 位代码；删除后列表刷新） */
    private void deleteSelected() {
        if (list == null) return;
        int idx = selectedIndex;
        if (idx < 0 || idx >= list.getChildCount()) {
            Log.i(TAG, "delete: 无选中消息（selectedIndex=" + idx + "）");
            return;
        }
        View entry = list.getChildAt(idx);
        Object tag = entry != null ? entry.getTag() : null;
        String code = tag instanceof String ? (String) tag : "";
        if (code.length() == 0) {
            Log.i(TAG, "delete: 该消息无代码（idx=" + idx + "）");
            return;
        }
        Log.i(TAG, "delete by remote: code=" + code);
        MsgStore.removeByCode(this, code);   // 触发 Listener -> refresh
    }

    private LinearLayout addEntry(String text, String colorHex, long ts, String code) {
        LinearLayout entry = new LinearLayout(this);
        entry.setOrientation(LinearLayout.VERTICAL);
        entry.setPadding(dp(4), dp(16), dp(4), dp(16));

        TextView tv = new TextView(this);
        tv.setText(text != null && text.length() > 0 ? text : "（无内容）");
        tv.setTextSize(34);
        tv.setTextColor(parseColor(colorHex));
        tv.setLineSpacing(0, 1.15f);
        entry.addView(tv);

        if (ts > 0) {
            TextView dt = new TextView(this);
            // 4 位代码放在日期时间标签后面（如 "2026-12-29 07:42 [5059]"），不干扰正文
            String dtText = DateFormat.format("yyyy-MM-dd HH:mm", ts).toString();
            if (code != null && code.length() > 0) dtText += "  [" + code + "]";
            dt.setText(dtText);
            dt.setTextSize(19);
            dt.setTextColor(0xFF9AA6B8);
            dt.setPadding(0, dp(10), 0, 0);
            entry.addView(dt);
        }
        list.addView(entry);
        return entry;
    }

    private void updateDate() {
        if (date != null) {
            date.setText(DateFormat.format("yyyy年M月d日 EEEE", System.currentTimeMillis()));
        }
    }

    /** 刷新底部：左=时间/日期/天气；右=skill URL + 其上方小 QR 码（手机 agent 扫码连接） */
    private void updateSkillUrl() {
        String url = "http://" + localIp() + ":" + PushServerService.PORT + "/skill";
        if (skillUrlTv != null) skillUrlTv.setText(url);
        if (qr != null) {
            try {
                qr.setImageBitmap(qrBitmap(url, dp(100)));
            } catch (Throwable t) {
                Log.w(TAG, "qr", t);
            }
        }
    }

    /** 本机（电视）非回环 IPv4 地址，同 PushServerService.getLocalIp */
    private static String localIp() {
        try {
            Enumeration<NetworkInterface> en = NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                NetworkInterface n = en.nextElement();
                if (!n.isUp() || n.isLoopback()) continue;
                Enumeration<InetAddress> as = n.getInetAddresses();
                while (as.hasMoreElements()) {
                    InetAddress a = as.nextElement();
                    if (!a.isLoopbackAddress() && a instanceof Inet4Address) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }

    /** 生成 QR 位图（白底黑码 + 2 模块静区），编码 text。 */
    private static Bitmap qrBitmap(String text, int size) {
        io.nayuki.qrcodegen.QrCode qr = io.nayuki.qrcodegen.QrCode.encodeText(text, io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM);
        int n = qr.size;
        int quiet = 2;
        int total = n + quiet * 2;
        int scale = Math.max(2, size / total);
        int px = total * scale;
        int[] buf = new int[px * px];
        Arrays.fill(buf, 0xFFFFFFFF);   // 白底
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (qr.getModule(x, y)) {
                    int x0 = (x + quiet) * scale, y0 = (y + quiet) * scale;
                    for (int dy = 0; dy < scale; dy++)
                        for (int dx = 0; dx < scale; dx++)
                            buf[(y0 + dy) * px + (x0 + dx)] = 0xFF000000;
                }
            }
        }
        return Bitmap.createBitmap(buf, px, px, Bitmap.Config.ARGB_8888);
    }

    private static int parseColor(String hex) {
        if (hex == null || hex.length() == 0) return 0xFFFFFFFF;
        try {
            if (hex.length() == 6) hex = "#" + hex;
            return Color.parseColor(hex);
        } catch (Throwable t) {
            return 0xFFFFFFFF;
        }
    }

    // ---------------- 天气 ----------------

    /** 地点变更后清空缓存，下次刷新用新坐标 */
    public static void invalidateWeather() { cachedWeather = null; }

    private void fetchWeather() {
        long now = System.currentTimeMillis();
        if (cachedWeather != null && now - weatherTs < WEATHER_TTL) {
            if (weather != null) weather.setText(cachedWeather);
            return;
        }
        final String cityName = Settings.city(this);
        final double lat = Settings.lat(this), lon = Settings.lon(this);
        new Thread(new Runnable() {
            @Override public void run() {
                String s = null;
                try {
                    // 电视 OpenSSL 过旧，无法握手 HTTPS（Cloudflare 要求 TLS1.2）→ 用纯 HTTP
                    HttpURLConnection conn = (HttpURLConnection) new URL(
                            "http://api.open-meteo.com/v1/forecast?latitude=" + lat
                                    + "&longitude=" + lon + "&current_weather=true").openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("User-Agent", "AgentScreensaver/1.0");
                    if (conn.getResponseCode() == 200) {
                        String body = new String(readAll(conn.getInputStream()), "UTF-8");
                        JSONObject o = new JSONObject(body);
                        JSONObject cw = o.optJSONObject("current_weather");
                        if (cw != null) {
                            double temp = cw.optDouble("temperature", 0);
                            int wc = cw.optInt("weathercode", 0);
                            s = cityName + " · " + desc(wc) + " · " + Math.round(temp) + "°C";
                        }
                    }
                    conn.disconnect();
                } catch (Throwable t) {
                    Log.w(TAG, "weather", t);
                }
                if (s != null) {
                    cachedWeather = s;
                    weatherTs = System.currentTimeMillis();
                }
                final String fs = s;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (weather != null) weather.setText(fs != null ? fs : cityName + " · --");
                    }
                });
            }
        }).start();
    }

    private static String desc(int code) {
        if (code == 0) return "晴";
        if (code == 1 || code == 2) return "多云";
        if (code == 3) return "阴";
        if (code == 45 || code == 48) return "雾";
        if (code >= 51 && code <= 57) return "毛毛雨";
        if (code >= 61 && code <= 67) return "雨";
        if (code >= 71 && code <= 77) return "雪";
        if (code >= 80 && code <= 82) return "阵雨";
        if (code == 85 || code == 86) return "阵雪";
        if (code >= 95) return "雷雨";
        return "—";
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] tmp = new byte[4096];
        int n;
        while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
        in.close();
        return buf.toByteArray();
    }

    private static Bitmap decode(String b64) {
        if (b64 == null || b64.length() == 0) return null;
        try {
            byte[] d = Base64.decode(b64, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(d, 0, d.length);
        } catch (Throwable t) {
            return null;
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
