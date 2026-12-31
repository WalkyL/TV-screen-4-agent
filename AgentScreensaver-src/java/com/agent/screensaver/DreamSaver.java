package com.agent.screensaver;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.dreams.DreamService;
import android.text.format.DateFormat;
import android.util.Base64;
import android.util.Log;
import android.util.Xml;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;

import org.xmlpull.v1.XmlPullParser;

/** 组合屏保：消息列表（可滚动）+ 右下角小号时间/日期/天气 */
public class DreamSaver extends DreamService {
    private static final String TAG = "AgentDream";
    /** 屏保启动时通知 MainActivity 退出：屏保窗口覆盖其上，若不退出，
     *  finish() 后会露出黑屏的 MainActivity，阻止面板真正熄屏 */
    public static final String ACTION_FINISH_MAIN = "com.agent.screensaver.FINISH_MAIN";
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
    private TextView wakeHint;
    private ImageView wakeIcon;
    private final Runnable hideWakeHint = new Runnable() {
        @Override public void run() {
            if (wakeHint != null) wakeHint.setVisibility(View.GONE);
            if (wakeIcon != null) wakeIcon.setVisibility(View.GONE);
        }
    };
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean dreaming = false;
    /** 面板是否已熄屏（sleepRunnable 已把背光置 0）。用于区分「唤醒键从黑屏唤醒」与
     *  「面板已亮时收到重复唤醒键（IR 卡键/干扰）——后者不得重置熄屏计时，否则永不熄屏」。 */
    private volatile boolean panelDark = false;

    // ---- 多图轮播 + 音频（模式A 背景乐由 PushServerService 播；模式B 每张各自音频由本类播）----
    private static final long SLIDE_INTERVAL = 8000L;   // 默认切换间隔 ms
    private Runnable slideshowTick;
    private int slideIndex = 0;
    private MediaPlayer slideMp;   // 模式B 当前张音频
    private MsgStore.Msg slideMsg; // 当前幻灯片消息（供左右键换图）
    private boolean slideAudioStopped = false;   // 本轮轮播音频已停（时限到 / 遥控器停止）
    /** 轮播音频时限：到点只停音频（模式A 背景乐 + 模式B 当前张），图片轮播继续 */
    private final Runnable slideAudioStopRunnable = new Runnable() {
        @Override public void run() {
            slideAudioStopped = true;
            stopSlideMp();
            PushServerService.requestStopAudio();
            Log.i(TAG, "轮播音频时限到 -> 停音频（图片继续轮播）");
        }
    };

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

    /** 熄屏延迟：屏保显示 N 分钟后 → 面板全黑（黑色视图 + MStar setBacklight(0)）。
     *  不 finish()/goToSleep()：保持系统清醒（网络不断），仅让面板看起来熄灭。
     *  手动启动的屏保没有挂起的系统熄屏超时，goToSleep/finish 会让 PowerManagerService
     *  "Waking up from dream"（不睡屏、面板常亮）——所以改为直接关背光 + 黑屏视图，
     *  这是比"断网"浅一档的睡眠档位：面板熄 + 网络保持。 */
    /** 熄屏倒计时（elapsedRealtime 时间点，0 = 当前没有屏保在计时）：主界面「熄屏延迟」磁贴背面显示还剩多少秒 */
    public static volatile long sleepDeadlineElapsed = 0L;
    /** 本次熄屏计时总时长（毫秒）= max(设置分钟, 系统熄屏超时) */
    public static volatile long sleepDelayMs = 0L;

    private final Runnable sleepRunnable = new Runnable() {
        @Override public void run() {
            Log.i(TAG, "熄屏延迟到 -> 黑色视图 + setBacklight(0)（面板熄、网络保持）");
            sleepDeadlineElapsed = 0L;   // 已到点，倒计时结束
            // 1) 把屏保内容换成纯黑视图（SurfaceFlinger 渲染黑 → 面板显黑）
            try {
                if (bg != null) bg.setVisibility(View.GONE);
                if (scroll != null) scroll.setVisibility(View.INVISIBLE);
                if (clock != null) clock.setVisibility(View.INVISIBLE);
                if (date != null) date.setVisibility(View.INVISIBLE);
                if (weather != null) weather.setVisibility(View.INVISIBLE);
                if (skillUrlTv != null) skillUrlTv.setVisibility(View.INVISIBLE);
                if (qr != null) qr.setVisibility(View.INVISIBLE);
                if (wakeHint != null) wakeHint.setVisibility(View.GONE);
                if (wakeIcon != null) wakeIcon.setVisibility(View.GONE);
                View root = findViewById(R.id.root);
                if (root != null) root.setBackgroundColor(Color.BLACK);
                if (bg != null) bg.setImageBitmap(null);
            } catch (Throwable t) { Log.e(TAG, "黑屏视图", t); }
            // 2) 关背光：MStar 走厂商 tv 服务；其他 SoC 退化为本窗口亮度 0（标准 API）
            try { setPanelBacklight(0); } catch (Throwable t) { Log.e(TAG, "setPanelBacklight(0)", t); }
            panelDark = true;
            // 3) 不 finish()：dream 保持（系统清醒，网络不断）；等用户按 POWER 唤醒恢复
        }
    };

    /** 重置熄屏计时：任何按键交互或屏保启动都重新计 N 分钟。
     *  延迟取 max(N 分钟, 系统熄屏超时)：若 N 短于超时，屏保 finish 后系统空闲
     *  仍未达超时 → 不睡屏并重新触发屏保（死循环），故以超时为下限。 */
    private void resetSleepTimer() {
        main.removeCallbacks(sleepRunnable);
        long delay = Settings.sleepMin(this) * 60000L;
        try {
            int to = android.provider.Settings.System.getInt(getContentResolver(),
                    android.provider.Settings.System.SCREEN_OFF_TIMEOUT, 240000);
            if (to > delay) delay = to;
        } catch (Throwable ignored) {}
        sleepDelayMs = delay;
        sleepDeadlineElapsed = SystemClock.elapsedRealtime() + delay;   // 交互键重新计时 → 磁贴倒计时同步
        main.postDelayed(sleepRunnable, delay);
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setFullscreen(true);
        // 不要 setScreenBright(true)：它设置 FLAG_KEEP_SCREEN_ON，屏保结束后
        // 该标志可能残留，阻止面板真正熄屏（屏保能触发/能 finish，但面板常亮）。
        setScreenBright(false);
        // 关键：让 dream 窗口可交互（去掉 FLAG_NOT_FOCUSABLE），否则按键事件
        // 根本不会派发到本 Service（onKeyDown 是死方法）。
        setInteractive(true);
        UiCompat.applyDensity(getResources());   // 跨 SoC：dp/sp 密度统一为「短边 / 720」
        setContentView(R.layout.dream);
        bg = (ImageView) findViewById(R.id.bg);
        scroll = (ScrollView) findViewById(R.id.scroll);
        list = (LinearLayout) findViewById(R.id.list);
        clock = (TextClock) findViewById(R.id.clock);
        date = (TextView) findViewById(R.id.date);
        weather = (TextView) findViewById(R.id.weather);
        skillUrlTv = (TextView) findViewById(R.id.tv_skill_url);
        qr = (ImageView) findViewById(R.id.qr);
        wakeHint = (TextView) findViewById(R.id.wake_hint);
        wakeIcon = (ImageView) findViewById(R.id.wake_icon);

        // IR 唤醒 + 上下滚动 + HOME/返回退出
        final View.OnKeyListener keyL = new View.OnKeyListener() {
            @Override public boolean onKey(View v, int keyCode, KeyEvent event) {
                // 无条件记录每一个按键（含 UP），诊断遥控器真实键码
                Log.i(TAG, "key=" + keyCode + " act=" + event.getAction()
                        + " selected=" + selectedIndex + " count=" + (list != null ? list.getChildCount() : -1));
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    // 唤醒键 4403 在面板已亮时不再重置熄屏计时：
                    // 4403 是"从黑屏唤醒"的键，若面板本来就亮，重复收到的 4403（IR 卡键/
                    // 干扰）只会不断重置计时，导致熄屏永远不触发。仅当面板已熄（真正从黑屏
                    // 唤醒）时才重置计时。其余交互键（导航/媒体/删除/语言）始终重置计时。
                    int wkHere = WakeKey.get(DreamSaver.this);
                    boolean isWakeKey = (wkHere != 0 && keyCode == wkHere);
                    if (!isWakeKey || panelDark) {
                        resetSleepTimer();   // 交互键 或 从黑屏唤醒 → 重新计 N 分钟熄屏
                    } else {
                        Log.i(TAG, "key=" + keyCode + " 面板已亮，唤醒键不重置熄屏计时");
                    }
                    // HOME/BACK 放行：让系统退出屏保回桌面（否则被下面消费，用户会被困在屏保）
                    if (keyCode == KeyEvent.KEYCODE_HOME || keyCode == KeyEvent.KEYCODE_BACK) {
                        Log.i(TAG, "key " + keyCode + " -> 放行退出屏保");
                        return false;
                    }
                    // 遥控器删除：UP/DOWN 选中消息（高亮），OK/ENTER/删除键删除选中
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP) { moveFocus(-1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) { moveFocus(1); return true; }
                    // 左右键：切换幻灯片（多图轮播上一张/下一张）
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) { switchSlide(-1); return true; }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) { switchSlide(1); return true; }
                    // 停止/暂停键：停止=停音；暂停/播放=切换暂停/恢复
                    if (keyCode == KeyEvent.KEYCODE_MEDIA_STOP) { stopAudioNow(); return true; }
                    if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                            || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                            || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY) {
                        toggleAudioPause(); return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                            || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_DEL
                            || keyCode == KeyEvent.KEYCODE_BUTTON_A
                            || keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
                        deleteSelected(); return true;
                    }
                    // 数字键 1-6：切换显示语言（中文/英语/俄语/塞尔维亚语/西班牙语/德语）
                    int ln = langNum(keyCode);
                    if (ln > 0) { switchLang(ln); return true; }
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
        panelDark = false;   // 屏保启动：面板初始为亮
        // 屏保启动：通知 MainActivity 退出，避免 finish() 后露出黑屏的 MainActivity
        // 阻止面板真正熄屏（MainActivity 在屏保窗口之下，须先撤走）
        try {
            sendBroadcast(new android.content.Intent(ACTION_FINISH_MAIN));
        } catch (Throwable t) { Log.e(TAG, "sendBroadcast FINISH_MAIN", t); }
        refresh();
        main.removeCallbacks(tick);
        main.postDelayed(tick, TICK_MS);
        resetSleepTimer();   // 屏保开始计 N 分钟 → 熄屏
    }

    @Override
    public void onDreamingStopped() {
        dreaming = false;
        sleepDeadlineElapsed = 0L;   // 退出屏保即取消熄屏计时
        main.removeCallbacks(tick);
        main.removeCallbacks(sleepRunnable);   // 退出屏保即取消熄屏计时
        main.removeCallbacks(hideWakeHint);
        stopAutoScroll();
        stopSlideshow();
        // 屏保退出：同时停止背景乐/独立音频（否则音乐会一直播）
        PushServerService.requestStopAudio();
        MsgStore.setListener(null);
        super.onDreamingStopped();
    }

    /** 设置面板背光（0=熄，100=最亮）。跨 SoC：
     *  1) 晨星 MStar 电视：ServiceManager.getService("tv") -> ITvService$Stub.asInterface
     *     -> getTvPicture() -> setBacklight(int)。app 无 DEVICE_POWER 权限，系统
     *     goToSleep/userActivity 会被拒，故用此底层接口：面板熄但网络/系统保持。
     *  2) 其他 SoC（晶晨 / 全志 / 瑞芯微 / 海思 / 联发科 / 联咏 …）：没有统一的厂商背光接口，
     *     退化为标准 WindowManager 窗口亮度：screenBrightness = 0（BRIGHTNESS_OVERRIDE_OFF），
     *     恢复时置回 BRIGHTNESS_OVERRIDE_NONE。纯 Android API，无需 root，任何平台可用。 */
    private void setPanelBacklight(int level) {
        if (setMstarBacklight(level)) return;
        try {
            android.view.Window w = getWindow();
            if (w == null) return;
            android.view.WindowManager.LayoutParams lp = w.getAttributes();
            lp.screenBrightness = level <= 0 ? 0f
                    : android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
            w.setAttributes(lp);
            Log.i(TAG, "window screenBrightness(" + level + ") -> " + lp.screenBrightness);
        } catch (Throwable t) {
            Log.w(TAG, "window screenBrightness(" + level + ")", t);
        }
    }

    /** MStar 厂商背光接口；成功返回 true（非 MStar 机型会抛异常 → 返回 false 走通用回退） */
    private boolean setMstarBacklight(int level) {
        try {
            Class<?> smClass = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) smClass.getMethod("getService", String.class).invoke(null, "tv");
            if (binder == null) { Log.w(TAG, "setMstarBacklight: tv service null"); return false; }
            Object itvService = Class.forName("com.mstar.android.tv.ITvService$Stub")
                    .getMethod("asInterface", IBinder.class).invoke(null, binder);
            Object itvPicture = itvService.getClass().getMethod("getTvPicture").invoke(itvService);
            Object r = itvPicture.getClass().getMethod("setBacklight", int.class).invoke(itvPicture, level);
            Log.i(TAG, "setMstarBacklight(" + level + ") -> " + r);
            return true;
        } catch (Throwable t) {
            Log.i(TAG, "setMstarBacklight(" + level + ") 不可用（非 MStar 或接口不同）-> " + t);
            return false;
        }
    }

    /** IR 唤醒：任意遥控按键 → 取消熄屏（屏幕常亮）+ 恢复背光 + 确保屏保（消息）可见 */
    private void onIrKey(int keyCode) {
        Log.i(TAG, "IR key " + keyCode + " -> 取消熄屏 + 恢复背光 + 显示屏保");
        // 唤醒键按下 → 在 QR 旁显示"已唤醒"提示（3 秒后自动隐藏）
        int wkNow = WakeKey.get(this);
        if (wkNow != 0 && keyCode == wkNow) showWakeHint();
        // 恢复背光（若之前已 setPanelBacklight(0) 熄屏）
        try { setPanelBacklight(100); } catch (Throwable t) { Log.e(TAG, "setPanelBacklight(100)", t); }
        panelDark = false;
        // 恢复屏保内容可见（黑色视图 -> 消息列表）
        try {
            if (scroll != null) scroll.setVisibility(View.VISIBLE);
            if (clock != null) clock.setVisibility(View.VISIBLE);
            if (date != null) date.setVisibility(View.VISIBLE);
            if (weather != null) weather.setVisibility(View.VISIBLE);
            if (skillUrlTv != null) skillUrlTv.setVisibility(View.VISIBLE);
            if (qr != null) qr.setVisibility(View.VISIBLE);
            View root = findViewById(R.id.root);
            if (root != null) root.setBackgroundColor(Color.TRANSPARENT);
        } catch (Throwable t) { Log.e(TAG, "恢复视图", t); }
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

    /** 在 QR 码左边短暂显示"发射图标 + 唤醒"提示（唤醒键按下时），3 秒后自动隐藏。 */
    private void showWakeHint() {
        if (wakeHint == null) return;
        try {
            main.removeCallbacks(hideWakeHint);
            wakeHint.setText(Lang.wakeHint(Settings.lang(this)));
            if (wakeIcon != null) wakeIcon.setVisibility(View.VISIBLE);
            wakeHint.setVisibility(View.VISIBLE);
            main.postDelayed(hideWakeHint, 3000L);
        } catch (Throwable t) { Log.e(TAG, "showWakeHint", t); }
    }

    /** 刷新消息列表（全部消息，每条 = 内容 + 时间） */
    private void refresh() {
        if (list == null) return;
        selectedIndex = -1;   // 刷新后清除选中（列表重建）
        list.removeAllViews();
        stopSlideshow();     // 停止旧幻灯片/音频
        List<MsgStore.Msg> msgs = MsgStore.all(this);
        if (msgs.isEmpty()) {
            String lg = Settings.lang(this);
            addEntry(Lang.emptyMsg(lg) + "\n" + Lang.pushPort(lg) + " " + PushServerService.PORT, "", 0, "");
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
            }
        }
        // 用户建议②：默认不自动开启轮播（仅消息滚动）；上下键选中带图消息时才启动轮播
        if (bg != null) bg.setVisibility(View.GONE);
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

    // ---- 多图轮播：bg 定时切换幻灯片；模式B(每张各自音频)切换时换音 ----
    private void startSlideshow(MsgStore.Msg m) {
        if (m == null || m.slides == null || m.slides.size() == 0) return;
        slideMsg = m;
        slideIndex = 0;
        slideAudioStopped = false;
        // 重新选中/换到另一条轮播消息：先清掉上一条消息留下的轮播定时器，避免多条链并行
        if (slideshowTick != null) { main.removeCallbacks(slideshowTick); slideshowTick = null; }
        // 模式A（images+audio）：选中即从头循环播背景乐，时限到由 armSlideAudioStop 停；
        // 模式B（slides 每张各自音频）：先停掉可能残留的背景乐，再播当前张音频
        if (m.bgm != null && m.bgm.length() > 0) PushServerService.requestPlayAudio(m.bgm, true);
        else { PushServerService.requestStopAudio(); playSlideAudio(m.slides.get(0).audio); }
        if (m.slides.size() > 1) {
            final long interval = m.interval > 0 ? m.interval : SLIDE_INTERVAL;
            final MsgStore.Msg fm = m;
            slideshowTick = new Runnable() {
                @Override public void run() {
                    slideIndex = (slideIndex + 1) % fm.slides.size();
                    Bitmap b = decode(fm.slides.get(slideIndex).image);
                    if (b != null) bg.setImageBitmap(b);
                    Log.i(TAG, "slide auto -> " + slideIndex + "/" + fm.slides.size());
                    if (fm.bgm == null || fm.bgm.length() == 0) playSlideAudio(fm.slides.get(slideIndex).audio);
                    main.postDelayed(this, interval);   // 图片轮播不限时，直到切换消息/退出屏保
                }
            };
            main.postDelayed(slideshowTick, interval);
        }
        armSlideAudioStop();
    }

    /** 轮播音频时限 ms：本条 audioDur 优先，否则全局设置（秒；0=不限时） */
    private long slideAudioLimitMs(MsgStore.Msg m) {
        if (m != null && m.audioDur > 0) return m.audioDur;
        return Settings.audioSec(this) * 1000L;
    }

    /** 启动（重置）音频时限：到点只停音频，图片继续轮播 */
    private void armSlideAudioStop() {
        main.removeCallbacks(slideAudioStopRunnable);
        long ms = slideAudioLimitMs(slideMsg);
        if (ms <= 0) return;   // 0 = 不限时
        main.postDelayed(slideAudioStopRunnable, ms);
    }

    /** 遥控器左右键：手动切换幻灯片（上一张/下一张），并重置图片轮播间隔 */
    private void switchSlide(int delta) {
        if (slideMsg == null || slideMsg.slides == null || slideMsg.slides.size() <= 1) {
            Log.i(TAG, "slide switch: 无多图轮播");
            return;
        }
        int n = slideMsg.slides.size();
        slideIndex = ((slideIndex + delta) % n + n) % n;   // 环绕
        Bitmap b = decode(slideMsg.slides.get(slideIndex).image);
        if (b != null) bg.setImageBitmap(b);
        if (slideMsg.bgm == null || slideMsg.bgm.length() == 0) playSlideAudio(slideMsg.slides.get(slideIndex).audio);
        if (slideshowTick != null) {
            main.removeCallbacks(slideshowTick);
            final long interval = slideMsg.interval > 0 ? slideMsg.interval : SLIDE_INTERVAL;
            main.postDelayed(slideshowTick, interval);
        }
        Log.i(TAG, "slide manual " + (delta > 0 ? "next" : "prev") + " -> " + slideIndex + "/" + n);
    }

    /** 遥控器停止/暂停键：停止背景乐（模式A 由 PushServerService 播）+ 当前张音频（模式B） */
    private void stopAudioNow() {
        slideAudioStopped = true;   // 本轮轮播不再自动出声（后续切图不重启音频）
        main.removeCallbacks(slideAudioStopRunnable);
        PushServerService.requestStopAudio();
        stopSlideMp();
        Log.i(TAG, "stop audio by remote");
    }

    /** 遥控器暂停键：切换 暂停/恢复（背景乐 + 当前张音频） */
    private void toggleAudioPause() {
        PushServerService.togglePauseAudio();
        if (slideMp != null) {
            try {
                if (slideMp.isPlaying()) slideMp.pause();
                else slideMp.start();
            } catch (Throwable ignored) {}
        }
        Log.i(TAG, "toggle audio pause/resume");
    }

    private void playSlideAudio(String src) {
        if (slideAudioStopped) return;   // 音频时限已到 / 遥控器已停：本轮不再出声
        stopSlideMp();
        if (src == null || src.length() == 0) return;
        try {
            MediaPlayer p = new MediaPlayer();
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            PushServerService.setAudioSource(p, this, src);
            p.setLooping(false);
            p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) { try { mp.start(); } catch (Exception ignored) {} }
            });
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) { /* 播完即止，图切换时换下一张 */ }
            });
            p.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Log.w(TAG, "slide mp error what=" + what + " extra=" + extra);
                    return true;
                }
            });
            p.prepareAsync();
            slideMp = p;
            Log.i(TAG, "slide audio: " + (src.startsWith("http") ? src : (src.length() > 32 ? src.substring(0, 32) + "…" : src)));
        } catch (Throwable t) {
            Log.w(TAG, "playSlideAudio", t);
        }
    }

    private void stopSlideMp() {
        try {
            if (slideMp != null) { slideMp.stop(); slideMp.release(); slideMp = null; }
        } catch (Throwable t) { Log.w(TAG, "stopSlideMp", t); }
    }

    private void stopSlideshow() {
        if (slideshowTick != null) { main.removeCallbacks(slideshowTick); slideshowTick = null; }
        main.removeCallbacks(slideAudioStopRunnable);
        stopSlideMp();
        slideMsg = null;
        slideAudioStopped = false;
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
        onSelectionChanged();   // 用户建议②：选中带图消息才启动轮播
    }

    /** 用户建议②：选中带图消息才启动轮播，否则停轮播并隐藏背景 */
    private void onSelectionChanged() {
        List<MsgStore.Msg> msgs = MsgStore.all(this);
        if (selectedIndex >= 0 && selectedIndex < msgs.size()) {
            MsgStore.Msg m = msgs.get(selectedIndex);
            if (m != null && m.slides != null && m.slides.size() > 0) {
                startLimitedSlideshow(m);
                return;
            }
        }
        stopSlideshow();
        PushServerService.requestStopAudio();   // 切到不带图/别的消息：停掉背景乐
        if (bg != null) bg.setVisibility(View.GONE);
    }

    /** 选中带图消息：显示背景并启动轮播；图片一直轮播，音频到时限后停止 */
    private void startLimitedSlideshow(MsgStore.Msg m) {
        if (m == null || m.slides == null || m.slides.size() == 0) return;
        Bitmap b = decode(m.slides.get(0).image);
        if (b != null && bg != null) {
            bg.setImageBitmap(b);
            bg.setVisibility(View.VISIBLE);
        }
        startSlideshow(m);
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

    /** 数字键码 → 语言序号 1..6（KEYCODE_1..6 及小键盘 1..6）；非数字键返回 0 */
    private static int langNum(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_6) {
            return keyCode - KeyEvent.KEYCODE_1 + 1;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_1 && keyCode <= KeyEvent.KEYCODE_NUMPAD_6) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_1 + 1;
        }
        return 0;
    }

    /** 切换显示语言（1=中文..6=德语）：存偏好 + 立即用新语言重渲染日期/天气/占位 */
    private void switchLang(int num) {
        if (num < 1 || num > Lang.CODES.length) return;
        String lang = Lang.CODES[num - 1];
        Settings.setLang(this, lang);
        updateDate();
        invalidateWeather();     // 天气文案随语言变 → 清缓存重新拉取
        fetchWeather();
        refresh();               // 重建列表（刷新"暂无推送消息/（无内容）"占位为当前语言）
        showLangHint(lang);      // 短暂显示语言名作为反馈
        Log.i(TAG, "lang -> " + lang + " (" + Lang.NAMES[num - 1] + ")");
    }

    /** 顶部短暂浮层显示当前语言名（切换反馈；2.5s 后自动移除） */
    private void showLangHint(String lang) {
        final View v = findViewById(R.id.root);
        if (!(v instanceof android.view.ViewGroup)) return;
        final android.view.ViewGroup root = (android.view.ViewGroup) v;
        final TextView hint = new TextView(this);
        hint.setText(Lang.NAMES[Lang.idx(lang)]);
        hint.setTextSize(26);
        hint.setTextColor(0xFFFFFFFF);
        hint.setBackgroundColor(0x88000000);
        hint.setPadding(dp(26), dp(10), dp(26), dp(10));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(80);
        root.addView(hint, lp);
        main.postDelayed(new Runnable() {
            @Override public void run() { root.removeView(hint); }
        }, 2500L);
    }

    private LinearLayout addEntry(String text, String colorHex, long ts, String code) {
        LinearLayout entry = new LinearLayout(this);
        entry.setOrientation(LinearLayout.VERTICAL);
        entry.setPadding(dp(4), dp(16), dp(4), dp(16));

        TextView tv = new TextView(this);
        tv.setText(text != null && text.length() > 0 ? text : Lang.noContent(Settings.lang(this)));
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
            date.setText(Lang.date(Settings.lang(this), System.currentTimeMillis()));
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
    public static Bitmap qrBitmap(String text, int size) {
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

    /** 缓存是否仍新鲜（主界面磁贴判断要不要后台拉取） */
    public static boolean weatherFresh() {
        return cachedWeather != null && System.currentTimeMillis() - weatherTs < WEATHER_TTL;
    }

    /** 天气数据的获取时间（0 = 尚未获取），供磁贴显示“更新 HH:mm” */
    public static long weatherTime() { return weatherTs; }

    /** 缓存天气文本（不联网；未加载过返回 null），供主界面磁贴直接显示 */
    public static String cachedWeatherText() { return cachedWeather; }

    /** 主界面磁贴用：后台线程调用。缓存新鲜直接返回；否则拉取（新浪天气通→open-meteo）并更新缓存 */
    public static String weatherForTile(Context ctx) {
        if (weatherFresh()) return cachedWeather;
        String cityName = Settings.city(ctx);
        String tq = Settings.tqCode(cityName);
        String lang = Settings.lang(ctx);
        String cityShow = PlaceNames.display(cityName, lang);
        String s = null;
        if (tq != null) s = fetchTianqitong(cityShow, tq, lang);
        if (s == null) s = fetchOpenMeteo(cityShow, Settings.lat(ctx), Settings.lon(ctx), lang);
        if (s != null) {
            cachedWeather = s;
            weatherTs = System.currentTimeMillis();
        }
        return s;
    }

    private void fetchWeather() {
        long now = System.currentTimeMillis();
        if (cachedWeather != null && now - weatherTs < WEATHER_TTL) {
            if (weather != null) weather.setText(cachedWeather);
            return;
        }
        final String cityName = Settings.city(this);
        final double lat = Settings.lat(this), lon = Settings.lon(this);
        final String tq = Settings.tqCode(cityName);
        final String lang = Settings.lang(this);
        final String cityShow = PlaceNames.display(cityName, lang);
        new Thread(new Runnable() {
            @Override public void run() {
                String s = null;
                // 优先新浪天气通（乐视自带天气源，实测比 open-meteo 更贴近当地观测）
                if (tq != null) s = fetchTianqitong(cityShow, tq, lang);
                // 回退 open-meteo（HTTP，电视 OpenSSL 过旧无法握手 TLS1.2）
                if (s == null) s = fetchOpenMeteo(cityShow, lat, lon, lang);
                if (s != null) {
                    cachedWeather = s;
                    weatherTs = System.currentTimeMillis();
                }
                final String fs = s;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (weather != null) weather.setText(fs != null ? fs : cityShow + " · --");
                    }
                });
            }
        }).start();
    }

    /** 新浪天气通：http://forecast.sina.cn/app/update.php?city=<码>，返回 XML；失败返回 null */
    private static String fetchTianqitong(String cityName, String code, String lang) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(
                    "http://forecast.sina.cn/app/update.php?city=" + code).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Letv X3-40/4.3");
            int rc = conn.getResponseCode();
            Log.i(TAG, "tianqitong rc=" + rc + " city=" + code);
            if (rc != 200) { conn.disconnect(); return null; }
            String body = new String(readAll(conn.getInputStream()), "UTF-8");
            conn.disconnect();
            if (body.indexOf("valid=\"no\"") >= 0) return null;
            int temp = Integer.MIN_VALUE, feels = Integer.MIN_VALUE, wc = -1;
            XmlPullParser xp = Xml.newPullParser();
            xp.setInput(new StringReader(body));
            int ev;
            while ((ev = xp.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev != XmlPullParser.START_TAG) continue;
                if ("condition".equals(xp.getName())) {
                    String t = xp.getAttributeValue(null, "temp");
                    String f = xp.getAttributeValue(null, "feels");
                    String c = xp.getAttributeValue(null, "code");
                    if (t != null) temp = Integer.parseInt(t);
                    if (f != null) feels = Integer.parseInt(f);
                    if (c != null) wc = Integer.parseInt(c);
                    break;
                }
            }
            if (temp == Integer.MIN_VALUE) return null;
            String s = cityName + " · " + (wc >= 0 ? Lang.cond(lang, tqDesc(wc)) : "—") + " · " + temp + "°C";
            if (feels != Integer.MIN_VALUE) {
                // 中文保持原全角括号样式，其他语言用半角
                if (Lang.idx(lang) == 0) s += "（" + Lang.feels(lang) + feels + "°）";
                else s += " (" + Lang.feels(lang) + " " + feels + "°)";
            }
            return s;
        } catch (Throwable t) {
            Log.w(TAG, "tianqitong", t);
            return null;
        }
    }

    /** 新浪天气通条件码 → 条件键（中国天气网 d1.weather.com.cn 码表；未知保守"cloudy"） */
    private static String tqDesc(int code) {
        if (code == 0) return "clear";
        if (code == 1) return "cloudy";
        if (code == 2) return "overcast";
        if (code == 3) return "showers";
        if (code == 4) return "thunder";
        if (code == 5) return "sleet";
        if (code == 6) return "lightrain";
        if (code == 7) return "modrain";
        if (code == 8) return "heavyrain";
        if (code == 9) return "rainstorm";
        if (code >= 10 && code <= 11) return "heavystorm";
        if (code == 12) return "snowshowers";
        if (code == 13) return "lightsnow";
        if (code == 14) return "modsnow";
        if (code == 15) return "heavysnow";
        if (code == 16) return "blizzard";
        if (code == 17) return "fog";
        if (code == 18) return "overcast";
        if (code == 19) return "haze";
        if (code >= 20 && code <= 24) return "rain";
        if (code >= 25 && code <= 27) return "snow";
        if (code == 28) return "dust";
        if (code == 29) return "sand";
        if (code == 30) return "sandstorm";
        if (code == 31) return "haze";
        if (code == 32 || code == 33 || code == 34 || code == 36) return "clear";
        if (code == 35) return "sleet";
        if (code == 37 || code == 38) return "thunder";
        if (code == 39 || code == 40 || code == 45 || code == 47) return "showers";
        if (code == 41) return "heavysnow";
        if (code == 42) return "modsnow";
        if (code == 43 || code == 46 || code == 48 || code == 49) return "snowshowers";
        if (code == 44) return "cloudy";
        if (code >= 50 && code <= 52) return "fog";
        if (code >= 53) return "overcast";
        return "cloudy";
    }

    /** open-meteo 回退：HTTP + current_weather，返回"城市 · 条件 · 温度°C"；失败返回 null */
    private static String fetchOpenMeteo(String cityName, double lat, double lon, String lang) {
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
                    return cityName + " · " + Lang.cond(lang, desc(wc)) + " · " + Math.round(temp) + "°C";
                }
            }
            conn.disconnect();
        } catch (Throwable t) {
            Log.w(TAG, "weather", t);
        }
        return null;
    }

    private static String desc(int code) {
        if (code == 0) return "clear";
        if (code == 1 || code == 2) return "cloudy";
        if (code == 3) return "overcast";
        if (code == 45 || code == 48) return "fog";
        if (code >= 51 && code <= 57) return "lightrain";
        if (code >= 61 && code <= 67) return "rain";
        if (code >= 71 && code <= 77) return "snow";
        if (code >= 80 && code <= 82) return "showers";
        if (code == 85 || code == 86) return "snowshowers";
        if (code >= 95) return "thunder";
        return "cloudy";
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
