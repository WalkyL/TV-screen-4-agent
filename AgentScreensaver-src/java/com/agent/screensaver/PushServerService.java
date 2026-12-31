package com.agent.screensaver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.Enumeration;

/** 局域网推送端口：接收 agent 推送的消息，写入 MsgStore 并通知屏保刷新 */
public class PushServerService extends Service {
    public static final int PORT = 8899;
    private static final String TAG = "PushSrv";

    private volatile boolean running = true;
    private ServerSocket server;
    private Thread acceptThread;
    private Thread discoveryThread;
    private WindowManager wm;
    private TextView overlayView;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** 图+MP3 播放：MP3 为 http URL 或 base64（base64 解码到缓存文件播放），一次推送播一次 */
    private MediaPlayer mp;
    private volatile boolean playing = false;
    /** 运行中的服务实例（供屏保遥控器停止键调 stopAudio） */
    private static PushServerService sInstance;

    /** 停止键（遥控器）调用的静态停止：停背景乐/独立音频 */
    public static void requestStopAudio() {
        PushServerService s = sInstance;
        if (s != null) s.stopAudio();
    }

    /** 屏保选中「模式A 背景乐」轮播消息时调用：从头循环播背景乐（到时由屏保 armSlideAudioStop 停） */
    public static void requestPlayAudio(String src, boolean loop) {
        PushServerService s = sInstance;
        if (s != null) s.playAudio(src, loop);
    }

    /** skill 文本：优先电视上可更新的外部副本（/data/data/.../files/skill.md），回退 APK assets 内置副本 */
    private String skillText() {
        String t = null;
        try {
            java.io.File f = new java.io.File(getFilesDir(), "skill.md");
            if (f.exists() && f.length() > 0) {
                java.io.FileInputStream fis = new java.io.FileInputStream(f);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = fis.read(b)) > 0) bos.write(b, 0, n);
                fis.close();
                t = new String(bos.toByteArray(), "UTF-8");
            }
        } catch (Exception ignored) {}
        if (t == null) {
            try {
                InputStream is = getAssets().open("skill.md");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] b = new byte[8192]; int n;
                while ((n = is.read(b)) > 0) bos.write(b, 0, n);
                is.close();
                t = new String(bos.toByteArray(), "UTF-8");
            } catch (Exception e) {
                t = "（skill 未找到：assets/skill.md 缺失）";
            }
        }
        return t;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        ensureOverlay();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (acceptThread == null || !acceptThread.isAlive()) startServer();
        return START_STICKY;
    }

    /** 桌面悬浮窗：任何界面都能看到推送消息（不熄屏时也可见） */
    private void ensureOverlay() {
        if (overlayView != null) return;
        try {
            // 授权悬浮窗 appop（隐藏 API，反射；老系统无 appops/cmd 命令）
            try {
                Object aom = getSystemService("appops");
                if (aom != null) {
                    aom.getClass().getMethod("setMode", int.class, int.class, String.class, int.class)
                            .invoke(aom, 24, android.os.Process.myUid(), getPackageName(), 0); // 24 = OP_SYSTEM_ALERT_WINDOW, 0 = MODE_ALLOWED
                }
            } catch (Throwable t) {
                // Android 5+ 普通应用无权改 appop（反射 setMode 抛 SecurityException）；横幅早已停用，此处失败无害
                Log.i(TAG, "setMode not allowed (harmless, overlay disabled): " + t);
            }
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            overlayView = new TextView(this);
            overlayView.setTextSize(16);
            overlayView.setTextColor(0xFFFFFFFF);
            overlayView.setBackgroundColor(0xCC000000);
            overlayView.setPadding(dp(18), dp(8), dp(18), dp(8));
            overlayView.setSingleLine(false);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM;
            lp.y = dp(40);
            // 通知横幅已取消（用户：底部灰条上面的横幅没用）；不 addView，推送消息只进磁贴列表
            Log.i(TAG, "overlay disabled");
        } catch (Throwable t) {
            Log.e(TAG, "overlay", t);
        }
    }

    private void updateOverlay() {
        // setText 必须在主线程；本方法可从 socket 线程调用
        main.post(new Runnable() {
            @Override public void run() {
                if (overlayView == null) return;
                MsgStore.Msg m = MsgStore.latest(PushServerService.this);
                String title = m != null ? m.title : "通知";
                String text = m != null ? m.text : "";
                overlayView.setText("📢 " + title + (text.length() > 0 ? " · " + text : "") + "  ·  端口 " + PORT);
            }
        });
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void startServer() {
        acceptThread = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    server = new ServerSocket(PORT);
                    Log.i(TAG, "HTTP listening 0.0.0.0:" + PORT);
                    while (running) {
                        Socket s = server.accept();
                        handle(s);
                    }
                } catch (Exception e) {
                    if (running) Log.e(TAG, "server error", e);
                }
            }
        });
        acceptThread.setDaemon(true);
        acceptThread.start();
        startDiscovery();
    }

    /** 局域网自动发现：每 5s 向 255.255.255.255:8899 广播一条 JSON（UDP），并对「discover」请求单播应答 */
    private void startDiscovery() {
        if (discoveryThread != null && discoveryThread.isAlive()) return;
        discoveryThread = new Thread(new Runnable() {
            @Override public void run() {
                DatagramSocket sock = null;
                try {
                    sock = new DatagramSocket(PORT);
                    sock.setBroadcast(true);
                    sock.setSoTimeout(800);
                    Log.i(TAG, "discover UDP " + PORT + " (broadcast every 5s)");
                    long last = 0;
                    byte[] rbuf = new byte[512];
                    while (running) {
                        try {
                            DatagramPacket req = new DatagramPacket(rbuf, rbuf.length);
                            sock.receive(req);
                            String s = new String(req.getData(), 0, req.getLength(), "UTF-8");
                            if (s.contains("discover") || s.contains("agentdream")) {
                                byte[] resp = announce().getBytes("UTF-8");
                                sock.send(new DatagramPacket(resp, resp.length, req.getAddress(), req.getPort()));
                                Log.i(TAG, "discover reply -> " + req.getAddress());
                            }
                        } catch (SocketTimeoutException ignored) {}
                        if (System.currentTimeMillis() - last >= 5000) {
                            last = System.currentTimeMillis();
                            byte[] b = announce().getBytes("UTF-8");
                            try {
                                sock.send(new DatagramPacket(b, b.length, InetAddress.getByName("255.255.255.255"), PORT));
                            } catch (Exception e) { Log.w(TAG, "bcast", e); }
                            // 也发到子网定向广播（/24），覆盖部分阻断 limited broadcast 的网络
                            String ip = getLocalIp();
                            int dot = ip.lastIndexOf('.');
                            if (dot > 0) {
                                try {
                                    sock.send(new DatagramPacket(b, b.length, InetAddress.getByName(ip.substring(0, dot + 1) + "255"), PORT));
                                } catch (Exception e) { Log.w(TAG, "bcast2", e); }
                            }
                        }
                    }
                } catch (Exception e) {
                    if (running) Log.e(TAG, "discover", e);
                } finally {
                    try { if (sock != null) sock.close(); } catch (Exception ignored) {}
                }
            }
        });
        discoveryThread.setDaemon(true);
        discoveryThread.start();
    }

    private String announce() {
        String ip = getLocalIp();
        JSONObject o = new JSONObject();
        try {
            o.put("type", "agentdream");
            o.put("v", 1);
            o.put("name", "Agent屏保");
            o.put("host", ip);
            o.put("port", PORT);
            o.put("push", "http://" + ip + ":" + PORT + "/push");
            o.put("status", "http://" + ip + ":" + PORT + "/status");
            o.put("skillUrl", "http://" + ip + ":" + PORT + "/skill");
            o.put("city", Settings.city(this));
            o.put("queue", MsgStore.size(this));
            o.put("scrollSpeed", Settings.scrollSpeed(this));
            o.put("ts", System.currentTimeMillis());
        } catch (Exception ignored) {}
        return o.toString();
    }

    private String getLocalIp() {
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

    private void handle(final Socket s) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    s.setSoTimeout(15000);
                    InputStream in = s.getInputStream();
                    OutputStream os = s.getOutputStream();
                    String line = readLine(in);
                    if (line == null || line.length() == 0) { close(s); return; }
                    String[] p = line.split(" ");
                    String method = p.length > 0 ? p[0] : "";
                    String path = p.length > 1 ? p[1] : "/";
                    int len = 0;
                    String h;
                    while ((h = readLine(in)) != null && h.length() > 0) {
                        if (h.toLowerCase().startsWith("content-length:")) {
                            try { len = Integer.parseInt(h.substring(15).trim()); } catch (Exception ignored) {}
                        }
                    }
                    // 按原始字节读 body：Content-Length 是字节，不能走字符流
                    byte[] body = new byte[Math.max(len, 0)];
                    int rd = 0;
                    while (rd < len) {
                        int n = in.read(body, rd, len - rd);
                        if (n < 0) break;
                        rd += n;
                    }
                    String bodyStr = new String(body, 0, rd, "UTF-8");
                    String resp = route(method, path, bodyStr);
                    byte[] out = resp.getBytes("UTF-8");
                    String ct = path.startsWith("/skill") ? "text/plain; charset=utf-8" : "application/json; charset=utf-8";
                    os.write(("HTTP/1.1 200 OK\r\n"
                            + "Content-Type: " + ct + "\r\n"
                            + "Content-Length: " + out.length + "\r\n"
                            + "Access-Control-Allow-Origin: *\r\n"
                            + "Connection: close\r\n\r\n").getBytes("US-ASCII"));
                    os.write(out);
                    os.flush();
                    os.close();
                    s.close();
                } catch (Exception e) {
                    Log.w(TAG, "handle", e);
                    close(s);
                }
            }
        }).start();
    }

    /** 逐字节读一行（处理 \r\n），避免 BufferedReader 字符/字节长度不一致 */
    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (c != '\r') buf.write(c);
        }
        if (buf.size() == 0 && c == -1) return null;
        return new String(buf.toByteArray(), "UTF-8");
    }

    private void close(Socket s) {
        try { s.close(); } catch (Exception ignored) {}
    }

    private String route(String method, String path, String body) {
        try {
            if (path.startsWith("/push") && "POST".equals(method)) {
                JSONObject o = new JSONObject(body.length() == 0 ? "{}" : body);
                String title = o.optString("title", "通知");
                String text = o.optString("text", "");
                String image = o.optString("image", "");
                String audio = o.optString("audio", "");   // 图+MP3：MP3 URL 或 base64（可选）
                String mode = o.optString("mode", "append");   // append(默认) | replace(清空后推送)
                String color = o.optString("color", "");       // 消息文字颜色，如 "#FF5722"（可选）
                long dur = o.optLong("duration", 0);           // 本条轮播时长 ms，<=0 用默认
                long interval = o.optLong("interval", 0);      // 多图轮播切换间隔 ms，<=0 用默认 8000
                long audioDur = o.optLong("audioDuration", 0); // 本条轮播音频时长 ms，<=0 用全局设置（Settings.audioSec）
                boolean loop = o.optBoolean("loop", true);     // 音频循环（默认 true，模式A 背景乐）
                // 解析幻灯片：优先 slides=[{image,audio}]（模式B 每图各自音频）；否则 images=[b64...] + audio(背景乐)（模式A）；否则 image + audio
                List<MsgStore.Slide> slides = new ArrayList<MsgStore.Slide>();
                String bgm = "";
                JSONArray sa = o.optJSONArray("slides");
                if (sa != null && sa.length() > 0) {
                    for (int i = 0; i < sa.length(); i++) {
                        JSONObject so = sa.optJSONObject(i);
                        if (so == null) continue;
                        String im = so.optString("image", "");
                        String au = so.optString("audio", "");
                        if (im.length() > 0) slides.add(new MsgStore.Slide(im, au.length() > 0 ? au : null));
                    }
                } else {
                    JSONArray ia = o.optJSONArray("images");
                    if (ia != null && ia.length() > 0) {
                        for (int i = 0; i < ia.length(); i++) {
                            String im = ia.optString(i, "");
                            if (im.length() > 0) slides.add(new MsgStore.Slide(im, null));
                        }
                        bgm = audio;   // 模式A：audio 当整套幻灯片的背景乐
                    } else if (image.length() > 0) {
                        slides.add(new MsgStore.Slide(image, null));
                        bgm = audio;
                    }
                }
                if ("replace".equals(mode)) MsgStore.clear(this);
                String code = MsgStore.pushSlides(this, title, text, slides, bgm, color, dur, interval, audioDur);
                // 音频只在屏保里「高亮（选中）这条消息」时由 DreamSaver 播放：
                // 模式A(bgm) 选中即从头循环播并开始计时；模式B(slides 各自音频) 切图时播当前张音频。
                // 推送本身不播音（避免没进屏保/没选中就出声）。
                updateOverlay();
                notifyPush(title, text);
                Log.i(TAG, "push[" + mode + "]: " + title + " / " + text + " q=" + MsgStore.size(this)
                        + " code=" + code + " slides=" + slides.size() + " bgm=" + (bgm.length() > 0) + " loop=" + loop);
                return "{\"ok\":true,\"ts\":" + System.currentTimeMillis()
                        + ",\"queue\":" + MsgStore.size(this)
                        + ",\"code\":" + JSONObject.quote(code) + "}";
            }
            if (path.startsWith("/del")) {
                // 按 4 位代码删除单条：/del?code=XXXX 或 body {"code":"XXXX"}
                String code = null;
                int q = path.indexOf('?');
                String query = q >= 0 ? path.substring(q + 1) : "";
                if (query.length() > 0) {
                    for (String kv : query.split("&")) {
                        String[] p = kv.split("=");
                        if (p.length == 2 && "code".equals(p[0])) code = p[1];
                    }
                }
                if (code == null && body != null && body.length() > 0) {
                    try { code = new JSONObject(body).optString("code", null); } catch (Exception ignored) {}
                }
                if (code == null || code.length() == 0)
                    return "{\"ok\":false,\"err\":\"need code=XXXX\"}";
                boolean removed = MsgStore.removeByCode(this, code);
                updateOverlay();
                Log.i(TAG, "del code=" + code + " removed=" + removed + " q=" + MsgStore.size(this));
                return "{\"ok\":" + removed
                        + ",\"removed\":" + removed
                        + ",\"queue\":" + MsgStore.size(this) + "}";
            }
            if (path.startsWith("/clear") && "POST".equals(method)) {
                MsgStore.clear(this);
                updateOverlay();
                return "{\"ok\":true,\"queue\":0}";
            }
            if (path.startsWith("/status")) {
                MsgStore.migrate(this);   // 旧消息补 4 位代码
                MsgStore.Msg m = MsgStore.current(this);
                int wk = WakeKey.get(this);
                String[] codes = MsgStore.codes(this);
                StringBuilder cs = new StringBuilder("[");
                for (int i = 0; i < codes.length; i++) {
                    if (i > 0) cs.append(",");
                    cs.append(JSONObject.quote(codes[i]));
                }
                cs.append("]");
                return "{\"ok\":true,\"port\":" + PORT
                        + ",\"queue\":" + MsgStore.size(this)
                        + ",\"max\":" + MsgStore.getMax(this)
                        + ",\"index\":" + MsgStore.index(this)
                        + ",\"title\":" + JSONObject.quote(m != null ? m.title : "")
                        + ",\"text\":" + JSONObject.quote(m != null ? m.text : "")
                        + ",\"code\":" + JSONObject.quote(m != null ? m.code : "")
                        + ",\"codes\":" + cs
                        + ",\"ts\":" + (m != null ? m.ts : 0)
                        + ",\"wakeKey\":" + wk
                        + ",\"wakeKeyName\":" + JSONObject.quote(wk != 0 ? WakeKey.name(Settings.lang(this), wk) : "")
                        + ",\"scrollSpeed\":" + Settings.scrollSpeed(this)
                        + ",\"city\":" + JSONObject.quote(Settings.city(this))
                        + ",\"audioSec\":" + Settings.audioSec(this)
                        + ",\"playing\":" + playing
                        + ",\"time\":" + System.currentTimeMillis() + "}";
            }
            if (path.startsWith("/audio") && !path.startsWith("/audio_limit")) {
                if ("POST".equals(method)) {
                    JSONObject o = new JSONObject(body.length() == 0 ? "{}" : body);
                    String action = o.optString("action", "play");
                    if ("stop".equals(action)) {
                        stopAudio();
                        return "{\"ok\":true,\"playing\":false}";
                    }
                    String src = o.optString("url", "");
                    if (src.length() == 0) src = o.optString("b64", "");
                    if (src.length() == 0) {
                        int q2 = path.indexOf('?');
                        if (q2 >= 0) {
                            for (String kv : path.substring(q2 + 1).split("&")) {
                                String[] p = kv.split("=");
                                if (p.length == 2 && "url".equals(p[0])) src = p[1];
                            }
                        }
                    }
                    if (src.length() == 0) return "{\"ok\":false,\"err\":\"need url|b64\"}";
                    boolean loop = o.optBoolean("loop", false);
                    playAudio(src, loop);
                    return "{\"ok\":true,\"playing\":true,\"loop\":" + loop + "}";
                }
                return "{\"ok\":true,\"playing\":" + playing + "}";
            }
            if (path.startsWith("/skill")) {
                return skillText();
            }
            if (path.startsWith("/audio_limit")) {
                // 轮播音频时长（秒，0–3600，0=不限时）：GET 查询；POST ?sec=N 或 {"sec":N} 设置
                if ("POST".equals(method)) {
                    int sec = -1;
                    int q = path.indexOf('?');
                    String query = q >= 0 ? path.substring(q + 1) : "";
                    if (query.length() > 0) {
                        for (String kv : query.split("&")) {
                            String[] p = kv.split("=");
                            if (p.length == 2 && "sec".equals(p[0])) {
                                try { sec = Integer.parseInt(p[1]); } catch (Exception ignored) {}
                            }
                        }
                    }
                    if (sec < 0 && body != null && body.length() > 0) {
                        try { sec = new JSONObject(body).optInt("sec", -1); } catch (Exception ignored) {}
                    }
                    if (sec < 0) return "{\"ok\":false,\"err\":\"need sec=0..3600\"}";
                    Settings.setAudioSec(this, sec);
                    return "{\"ok\":true,\"audioSec\":" + Settings.audioSec(this) + "}";
                }
                return "{\"ok\":true,\"audioSec\":" + Settings.audioSec(this) + "}";
            }
            if (path.startsWith("/limit")) {
                if ("POST".equals(method)) {
                    int max = -1;
                    int q = path.indexOf('?');
                    String query = q >= 0 ? path.substring(q + 1) : "";
                    if (query.length() > 0) {
                        for (String kv : query.split("&")) {
                            String[] p = kv.split("=");
                            if (p.length == 2 && "max".equals(p[0])) {
                                try { max = Integer.parseInt(p[1]); } catch (Exception ignored) {}
                            }
                        }
                    }
                    if (max < 0 && body != null && body.length() > 0) {
                        try { max = new JSONObject(body).optInt("max", -1); } catch (Exception ignored) {}
                    }
                    if (max < 0) return "{\"ok\":false,\"err\":\"need max=1..200\"}";
                    MsgStore.setMax(this, max);
                    return "{\"ok\":true,\"max\":" + MsgStore.getMax(this)
                            + ",\"queue\":" + MsgStore.size(this) + "}";
                }
                return "{\"ok\":true,\"max\":" + MsgStore.getMax(this) + "}";
            }
            return "{\"ok\":false,\"err\":\"unknown path\"}";
        } catch (Exception e) {
            return "{\"ok\":false,\"err\":" + JSONObject.quote(e.toString()) + "}";
        }
    }

    /** 设置 MediaPlayer 数据源：src 为 http(s) URL、本地文件路径、或 base64（解码到缓存文件播放）。抛异常即失败。 */
    static void setAudioSource(MediaPlayer p, android.content.Context ctx, String src) throws Exception {
        if (src.startsWith("http")) {
            p.setDataSource(src);
        } else if (new File(src).exists()) {
            p.setDataSource(src);
        } else {
            byte[] d = Base64.decode(src, Base64.DEFAULT);
            File f = new File(ctx.getCacheDir(), "push_audio.mp3");
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(d);
            fo.close();
            p.setDataSource(f.getAbsolutePath());
        }
    }

    /** 播放 MP3：src 为 http(s) URL、本地文件路径、或 base64（解码到缓存文件播放）。一次推送播放一次，新播放替换旧的。 */
    private void playAudio(String src) { playAudio(src, false); }

    /** loop=true 循环播放；新播放替换旧的。 */
    private void playAudio(String src, boolean loop) {
        try {
            stopAudio();
            if (src == null || src.length() == 0) return;
            MediaPlayer p = new MediaPlayer();
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            setAudioSource(p, this, src);
            p.setLooping(loop);
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) { try { mp.start(); } catch (Exception ignored) {} }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) { playing = false; }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "mp error what=" + what + " extra=" + extra);
                    playing = false;
                    return true;
                }
            });
            p.prepareAsync();
            mp = p;
            playing = true;
            Log.i(TAG, "audio play(loop=" + loop + "): " + (src.startsWith("http") ? src : (src.length() > 32 ? src.substring(0, 32) + "…" : src)));
        } catch (Throwable t) {
            Log.w(TAG, "playAudio", t);
            playing = false;
        }
    }

    private void stopAudio() {
        try {
            if (mp != null) { mp.stop(); mp.release(); mp = null; }
        } catch (Throwable t) { Log.w(TAG, "stopAudio", t); }
        playing = false;
    }

    /** 暂停/恢复切换（遥控器暂停键）：正在播→暂停；已暂停→继续 */
    private void togglePause() {
        if (mp == null) { playing = false; return; }
        try {
            if (mp.isPlaying()) { mp.pause(); playing = false; }
            else { mp.start(); playing = true; }
            Log.i(TAG, "audio togglePause -> " + (playing ? "playing" : "paused"));
        } catch (Throwable t) { Log.w(TAG, "togglePause", t); }
    }

    /** 遥控器暂停键调用的静态切换 */
    public static void togglePauseAudio() {
        PushServerService s = sInstance;
        if (s != null) s.togglePause();
    }

    private void notifyPush(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            // Android 8+：通知必须挂在渠道上（老系统忽略渠道参数）
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel("push", "推送消息", NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // Android 12+（targetSdk 31 起）要求 PendingIntent 显式可变性；当前 target 25 不强制，提前兼容
            int piFlags = PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(this, 0, i, piFlags);
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) nb = new Notification.Builder(this, "push");
            else nb = new Notification.Builder(this);
            Notification n = nb
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(text.length() > 0 ? text : "（无正文）")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build();
            nm.notify(1, n);
        } catch (Throwable t) {
            Log.w(TAG, "notify", t);
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        stopAudio();
        if (sInstance == this) sInstance = null;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        try { if (overlayView != null && wm != null) wm.removeView(overlayView); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
