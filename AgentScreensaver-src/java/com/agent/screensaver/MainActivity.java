package com.agent.screensaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/** Windows Phone 8 Metro 风格状态页：2 列彩色磁贴，DPAD 十字导航，提高屏幕利用率 */
public class MainActivity extends Activity {
    private static final long CAPTURE_MS = 30000L;   // 唤醒键捕获窗口 30 秒
    private static final int TID = 0x7F0B0001;       // 磁贴标题 TextView 的固定 id
    private static final int SID = 0x7F0B0002;       // 磁贴副标题 TextView 的固定 id
    private static final int FLAG_ID = 0x7F0B0003;   // 磁贴国旗 FlagView 的固定 id（仅语言磁贴显示）
    private static final int VAL_ID = 0x7F0B0004;    // 磁贴正面：大号实时数据
    private static final int VALB_ID = 0x7F0B0006;   // 磁贴背面：大号实时数据
    private static final int SUBB_ID = 0x7F0B0007;   // 磁贴背面：次要信息
    private static final int FRONT_ID = 0x7F0B0008;  // 磁贴正面容器
    private static final int BACK_ID = 0x7F0B0009;   // 磁贴背面容器
    private static final int BAR_ID = 0x7F0B000A;    // 速度条（仅滚动速度磁贴）
    private static final int EXTRA_ID = 0x7F0B000C;  // 背面附加内容容器（仅「查看状态」：二维码 + HTTP 操作）
    private static final int QR_ID = 0x7F0B000D;     // 背面二维码 ImageView
    private static final int URL_ID = 0x7F0B000E;    // 背面 skill URL TextView
    private static final int TILE_H = 170;           // 磁贴高度 dp（3 列 × 3 行，9 磁贴一屏放下）
    private static final long FLIP_INTERVAL = 5000L; // 实时磁贴翻转间隔（轮流翻 3 个可翻转磁贴）

    /** 磁贴名称（字符串资源 id，随界面语言切换） */
    private static final int[] TITLE_IDS = {
            R.string.tile_lang, R.string.tile_start, R.string.tile_capacity, R.string.tile_speed,
            R.string.tile_location, R.string.tile_wake, R.string.tile_status, R.string.tile_sleep,
            R.string.tile_audio
    };
    // WP8 accent 色板
    private static final int[] COLORS = {
            0xFFD24726, 0xFF68217A, 0xFF1BA1E2, 0xFF00B294,
            0xFF008A00, 0xFFE3008C, 0xFF555555, 0xFF825A2C,
            0xFF0063B1
    };

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean capturing = false;
    private TileAdapter adapter;
    private TileGridView grid;
    private final boolean[] tileBack = new boolean[9];   // 每个磁贴当前是否翻到背面
    private int flipCursor = 0;
    private boolean weatherLoading = false;
    private String lastClock = "";
    private String lastQrUrl = null;
    private Bitmap lastQrBitmap = null;
    private final java.text.SimpleDateFormat HM =
            new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
    private View selectedTile;            // 当前浮出的磁贴
    private int selectedPos = -1;         // 当前浮出磁贴的位置
    private static final float SELECT_SCALE = 1.05f; // 选中浮出放大倍数
    /** 屏保启动时收到通知 → 退出本页：屏保窗口覆盖其上，若不退出，
     *  finish() 后会露出黑屏的本页，阻止面板真正熄屏 */
    private final BroadcastReceiver finishOnDream = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent it) {
            try { finish(); } catch (Throwable t) { Log.e("MainActivity", "finish", t); }
        }
    };
    private final Runnable timeout = new Runnable() {
        @Override public void run() {
            capturing = false;
            refresh();
            Toast(getString(R.string.toast_wake_timeout));
        }
    };
    /** 队列变更（推送/清空）→ 主界面磁贴实时刷新 */
    private final MsgStore.Listener storeListener = new MsgStore.Listener() {
        @Override public void onChanged() {
            main.post(new Runnable() { @Override public void run() { refresh(); } });
        }
    };
    /** 时钟磁贴：每秒检查分钟是否变化 */
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            updateSleepBack();   // 熄屏倒计时（背面）每秒刷新
            String t = HM.format(new java.util.Date());
            if (!t.equals(lastClock)) {
                lastClock = t;
                if (grid != null && !tileBack[1]) {
                    View c = grid.getChildAt(1 - grid.getFirstVisiblePosition());
                    if (c != null) {
                        TextView v = (TextView) c.findViewById(VAL_ID);
                        if (v != null) v.setText(t);
                    }
                }
                refreshWeatherIfNeeded();   // 每分钟检查一次天气缓存（TTL 10 分钟），过期后台更新
            }
            main.postDelayed(this, 1000);
        }
    };
    /** Metro 实时磁贴：每隔 FLIP_INTERVAL 轮流翻转一个可翻转磁贴（地点↔天气、容量↔最新消息、时间↔操作） */
    private final Runnable flipTick = new Runnable() {
        @Override public void run() {
            if (grid != null) {
                for (int k = 0; k < TITLE_IDS.length; k++) {
                    int p = (flipCursor + k) % TITLE_IDS.length;
                    if (!hasBack(p)) continue;
                    flipCursor = p + 1;
                    flipTile(p);
                    break;
                }
            }
            main.postDelayed(this, FLIP_INTERVAL);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);   // 去掉系统标题栏（与页面大标题重复）
        super.onCreate(savedInstanceState);
        Lang.applyLocale(this);                  // 界面文案语言（标题栏之前生效）
        UiCompat.applyDensity(getResources());   // 跨 SoC：dp/sp 密度统一为「短边 / 720」
        setContentView(R.layout.main);
        startService(new Intent(this, PushServerService.class));
        // 屏保启动时自动退出本页（否则屏保 finish() 后露出黑屏本页，阻止面板熄屏）
        try {
            registerReceiver(finishOnDream, new IntentFilter(DreamSaver.ACTION_FINISH_MAIN));
        } catch (Throwable t) { Log.e("MainActivity", "registerReceiver", t); }

        grid = (TileGridView) findViewById(R.id.tileGrid);
        adapter = new TileAdapter();
        grid.setAdapter(adapter);
        grid.setFocusable(true);
        grid.setFocusableInTouchMode(false);
        grid.setClipChildren(false);
        grid.setClipToPadding(false);
        // 点击统一走 onItemClick（ENTER/触摸都触发）
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                click(position).onClick(view);
            }
        });
        // 选中态 = 磁贴浮出（轻微放大 + 灰色投影阴影）：放大当前选中的，恢复前一个
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (selectedTile != null && selectedTile != view && selectedPos >= 0) {
                    applyTileBg(selectedTile, selectedPos, false);
                }
                if (view != null) applyTileBg(view, position, true);
                selectedTile = view;
                selectedPos = position;
                grid.setTopChild(view);   // 选中磁贴绘制在最上层
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {
                if (selectedTile != null && selectedPos >= 0) applyTileBg(selectedTile, selectedPos, false);
                selectedTile = null;
                selectedPos = -1;
                grid.setTopChild(null);
            }
        });
        grid.setSelection(0);
        grid.requestFocus();
        // 布局完成后手动放大 item 0（onItemSelected 不会因选中不变而触发）
        grid.post(new Runnable() {
            @Override public void run() {
                grid.setSelection(0);
                View v = grid.getChildAt(0);
                if (v != null) {
                    applyTileBg(v, 0, true);
                    selectedTile = v;
                    selectedPos = 0;
                    grid.setTopChild(v);
                }
                grid.requestFocus();
            }
        });

        TextView hint = (TextView) findViewById(R.id.hint);
        String localIpWord = getString(R.string.local_ip_word);
        String ipBase = "http://<" + localIpWord + ">:" + PushServerService.PORT;
        hint.setText(getString(R.string.hint_bar, ipBase, getString(R.string.sample_text), PushServerService.PORT));
        hint.setSelected(true);   // 触发 marquee 横向滚动
        hint.setHorizontallyScrolling(true);
    }

    // ────────── 磁贴动作（按索引）──────────
    /** 界面语言：国旗列表选择（中/英/俄/塞/西/德），存偏好 + 更新磁贴 */
    private void onLanguage() {
        final String[] codes = Lang.CODES;
        final String[] names = Lang.NAMES;
        final int cur = Lang.idx(Settings.lang(this));
        ListView lv = new ListView(this);
        lv.setDividerHeight(0);
        lv.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return codes.length; }
            @Override public Object getItem(int i) { return i; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View cv, ViewGroup parent) {
                LinearLayout row = (LinearLayout) cv;
                if (row == null) {
                    row = new LinearLayout(MainActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(18), dp(14), dp(18), dp(14));
                    FlagView f = new FlagView(MainActivity.this);
                    f.setId(0x7F0B0011);
                    row.addView(f, new LinearLayout.LayoutParams(dp(76), dp(48)));
                    TextView t = new TextView(MainActivity.this);
                    t.setId(0x7F0B0012);
                    t.setTextSize(21);
                    t.setTextColor(0xFFFFFFFF);
                    t.setPadding(dp(18), 0, 0, 0);
                    row.addView(t, new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                }
                ((FlagView) row.findViewById(0x7F0B0011)).setLang(codes[i]);
                TextView t = (TextView) row.findViewById(0x7F0B0012);
                t.setText((i == cur ? "✓  " : "    ") + names[i]);
                row.setBackgroundColor(i == cur ? 0x2EFFFFFF : Color.TRANSPARENT);
                return row;
            }
        });
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_lang_title)
                .setView(lv)
                .setNegativeButton(R.string.btn_cancel, null)
                .create();
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) {
                Settings.setLang(MainActivity.this, codes[i]);
                Lang.applyLocale(MainActivity.this);
                DreamSaver.invalidateWeather();   // 天气文案（晴/多云…）按语言生成，需重新拉取
                refresh();
                Toast(getString(R.string.toast_lang, names[i], i + 1));
                dlg.dismiss();
            }
        });
        dlg.show();
    }

    private void onWake() {
        capturing = true;
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, CAPTURE_MS);
        Toast(getString(R.string.toast_wake_prompt));
    }

    private void onWakeClear() {
        capturing = false;
        main.removeCallbacks(timeout);
        WakeKey.clear(this);
        refresh();
        Toast(getString(R.string.toast_wake_clear));
    }

    /** 唤醒键（合并磁贴）：未设置时直接进入捕获；已设置时弹窗选「重新设置 / 清除」 */
    private void onWakeTile() {
        if (WakeKey.get(this) == 0) { onWake(); return; }
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_wake_title)
                .setMessage(getString(R.string.dlg_wake_msg, WakeKey.display(this)))
                .setPositiveButton(R.string.btn_reset, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { onWake(); }
                })
                .setNeutralButton(R.string.btn_clear, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { onWakeClear(); }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void onCapacity() {
        promptNumber(getString(R.string.dlg_capacity_title),
                getString(R.string.dlg_capacity_msg, MsgStore.getMax(this)),
                MsgStore.getMax(this), new NumCb() {
                    @Override public void onNum(int n) {
                        MsgStore.setMax(MainActivity.this, n);
                        refresh();
                        Toast(getString(R.string.toast_capacity, MsgStore.getMax(MainActivity.this)));
                    }
                });
    }

    private void onSpeed() {
        promptNumber(getString(R.string.dlg_speed_title),
                getString(R.string.dlg_speed_msg, Settings.scrollSpeed(this)),
                Settings.scrollSpeed(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setScrollSpeed(MainActivity.this, n);
                        refresh();
                        Toast(getString(R.string.toast_speed, Settings.scrollSpeed(MainActivity.this)));
                    }
                });
    }

    /** 轮播音频时长：选中轮播消息后音频播 N 秒自动停（图片继续轮播；0 = 不限时） */
    private void onAudioSec() {
        promptNumber(getString(R.string.dlg_audio_title),
                getString(R.string.dlg_audio_msg, Settings.audioSec(this)),
                Settings.audioSec(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setAudioSec(MainActivity.this, n);
                        refresh();
                        int sec = Settings.audioSec(MainActivity.this);
                        Toast(sec == 0 ? getString(R.string.toast_audio_unlimited)
                                : getString(R.string.toast_audio, sec));
                    }
                });
    }

    /** 熄屏延迟：屏保显示 N 分钟后自动熄屏（finish → 系统睡屏） */
    private void onSleepDelay() {
        promptNumber(getString(R.string.dlg_sleep_title),
                getString(R.string.dlg_sleep_msg, Settings.sleepMin(this)),
                Settings.sleepMin(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setSleepMin(MainActivity.this, n);
                        refresh();
                        Toast(getString(R.string.toast_sleep, Settings.sleepMin(MainActivity.this)));
                    }
                });
    }

    private void onStartDream() {
        Toast(getString(R.string.toast_starting));
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                // 无 root：反射直连 IDreamManager（Binder 调用，普通应用即可触发）
                try {
                    IBinder b = (IBinder) Class.forName("android.os.ServiceManager")
                            .getMethod("getService", String.class).invoke(null, "dreams");
                    // asInterface 在 IDreamManager.Stub 上（不在接口上）
                    Object dm = Class.forName("android.service.dreams.IDreamManager$Stub")
                            .getMethod("asInterface", IBinder.class).invoke(null, b);
                    if (dm != null) {
                        Class<?> idm = Class.forName("android.service.dreams.IDreamManager");
                        Throwable lastErr = null;
                        // Android 4.3（本机）：testDream(ComponentName) —— 调试强制启动，不检查 WRITE_DREAM_STATE
                        try {
                            idm.getMethod("testDream", ComponentName.class).invoke(dm,
                                    new ComponentName(getPackageName(), "com.agent.screensaver.DreamSaver"));
                            ok = true;
                        } catch (Throwable t) {
                            lastErr = t;
                            Log.w("MainActivity", "testDream failed", t);
                        }
                        // Android 4.3：dream() 无参（需 WRITE_DREAM_STATE，通常被拒）
                        if (!ok) {
                            try {
                                idm.getMethod("dream").invoke(dm);
                                ok = true;
                            } catch (Throwable t) {
                                lastErr = t;
                                Log.w("MainActivity", "dream() failed", t);
                            }
                        }
                        // Android 5.x：startDream(boolean)
                        if (!ok) {
                            try {
                                idm.getMethod("startDream", boolean.class).invoke(dm, false);
                                ok = true;
                            } catch (Throwable t) { lastErr = t; }
                        }
                        // Android 6.0+：dream(boolean)
                        if (!ok) {
                            try {
                                idm.getMethod("dream", boolean.class).invoke(dm, false);
                                ok = true;
                            } catch (Throwable t) { lastErr = t; }
                        }
                        // 兜底 nap(long)
                        if (!ok) {
                            try {
                                idm.getMethod("nap", long.class).invoke(dm, SystemClock.uptimeMillis());
                                ok = true;
                            } catch (Throwable t) { lastErr = t; }
                        }
                        if (!ok && lastErr != null) throw lastErr;
                        if (ok) Log.i("MainActivity", "startDream via reflection OK");
                    }
                } catch (Throwable t) {
                    Log.e("MainActivity", "startDream reflection failed -> su fallback", t);
                }
                if (!ok) {
                    // root 兜底：反射被拒（本机 WRITE_DREAM_STATE signature 权限）时用 su 强制进 dream。
                    // 本机（Android 4.3）实测：`service call dreams 1`（IDreamManager.dream()）直接进入屏保；
                    // 旧写法先调 dreams 3 会 Nap → 立刻醒，随后 dreams 1 不再生效（磁贴实测起不来），已去掉。
                    try {
                        runSu("service call dreams 1");
                        ok = true;
                    } catch (final Exception e) {
                        Log.e("MainActivity", "su fallback failed", e);
                    }
                }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (fok) { Toast(getString(R.string.toast_started)); return; }
                        // Android 5+ 无 root：普通应用没有 WRITE_DREAM_STATE，反射 dream() 被拒（SecurityException），
                        // su 也不可用。此时打开系统「屏保」设置页，让用户把 Agent组合屏保 设为当前屏保
                        // （选中即预览，之后由系统在休眠/空闲时自动启动）。
                        int r = openDreamSettings();
                        if (r == 1) Toast(getString(R.string.toast_open_dream_settings));
                        else if (r >= 2) Toast(getString(R.string.toast_open_tv_dream_settings));
                        else Toast(getString(R.string.toast_start_fail));
                    }
                });
            }
        }).start();
    }

    /**
     * 打开系统「屏保 / 白日梦」设置页。返回值：
     * 1 = 标准 android.settings.DREAM_SETTINGS 页面（手机 / Android 12 TV / 多数厂商 TV）；
     * 2 = Android TV 5.x/6.x（AOSP com.android.tv.settings）的「显示」设置页 —— 实测这两代没有
     *     DREAM_SETTINGS 的 Activity（会 ActivityNotFoundException），屏保在「显示 → Daydream」里；
     * 3 = 最后的通用系统设置入口；0 = 都打不开。
     */
    private int openDreamSettings() {
        // 1) 标准入口
        if (tryStartSettings(new Intent("android.settings.DREAM_SETTINGS"))) return 1;
        // 2) AOSP Android TV 5.x/6.x：屏保（Daydream）在「显示」设置页里
        Intent tv = new Intent();
        tv.setComponent(new android.content.ComponentName("com.android.tv.settings",
                "com.android.tv.settings.device.display.DisplayActivity"));
        if (tryStartSettings(tv)) return 2;
        // 3) 通用系统设置（用户自己找「屏保 / Daydream」）
        if (tryStartSettings(new Intent("android.settings.SETTINGS"))) return 3;
        return 0;
    }

    private boolean tryStartSettings(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            return true;
        } catch (Throwable t) {
            Log.w("MainActivity", "open settings failed: " + i, t);
            return false;
        }
    }

    private void onLocation() { showLocationDialog(); }

    /** 查看状态 + 推送方法（旧状态页内容收进对话框） */
    private void onHelp() {
        String ip = getIp();
        StringBuilder content = new StringBuilder();
        java.util.List<MsgStore.Msg> all = MsgStore.all(this);
        if (all.isEmpty()) {
            String lg = Settings.lang(this);
            content.append(Lang.emptyMsg(lg)).append('\n').append(Lang.pushPort(lg))
                    .append(' ').append(PushServerService.PORT);
        } else {
            for (int i = 0; i < all.size() && i < 8; i++) {
                MsgStore.Msg m = all.get(i);
                content.append((i + 1)).append(". ")
                        .append((m.text != null ? m.text : "").replace('\n', ' ').trim());
                if (i + 1 < all.size() && i + 1 < 8) content.append('\n');
            }
            if (all.size() > 8) content.append('\n').append(getString(R.string.help_more, all.size()));
        }
        String latS = String.format(java.util.Locale.US, "%.2f", Settings.lat(this));
        String lonS = String.format(java.util.Locale.US, "%.2f", Settings.lon(this));
        String pushUrl = "http://" + ip + ":" + PushServerService.PORT;
        String s = getString(R.string.help_pkg, "com.agent.screensaver") + "\n"
                + getString(R.string.help_device, UiCompat.describe(this)) + "\n"
                + getString(R.string.help_ip, ip + ":" + PushServerService.PORT) + "\n"
                + getString(R.string.help_max, MsgStore.getMax(this)) + "\n"
                + getString(R.string.help_speed, Settings.scrollSpeed(this)) + "\n"
                + getString(R.string.help_loc, Settings.cityLabel(this), latS, lonS) + "\n"
                + getString(R.string.help_wake, WakeKey.display(this)) + "\n\n"
                + getString(R.string.help_content_header, all.size()) + "\n"
                + content + "\n\n"
                + getString(R.string.help_push_header) + "\n"
                + "curl -X POST " + pushUrl + "/push -H \"Content-Type: application/json\" "
                + "-d \"{\\\"text\\\":\\\"" + getString(R.string.sample_text) + "\\\"}\"\n\n"
                + getString(R.string.help_status_cmd, ip, PushServerService.PORT) + "\n"
                + getString(R.string.help_clear_cmd, ip, PushServerService.PORT) + "\n"
                + getString(R.string.help_discover, PushServerService.PORT);
        // 内容较长（含设备信息），用可滚动视图，避免底部被截断
        TextView body = new TextView(this);
        body.setText(s);
        body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        int pad = dp(16);
        body.setPadding(pad, pad / 2, pad, pad / 2);
        ScrollView sv = new ScrollView(this);
        sv.addView(body);
        new AlertDialog.Builder(this)
                .setTitle(R.string.help_title)
                .setView(sv)
                .setPositiveButton(R.string.btn_ok, null)
                .show();
    }

    // ────────── 数字输入对话框 ──────────
    private void promptNumber(String title, String msg, int cur, final NumCb cb) {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        // 打开即清空原值：遥控器数字键从空开始输入（不再追加旧值）；当前值在 msg 中提示
        et.setText("");
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setView(et)
                .setPositiveButton(R.string.btn_ok, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            String s = et.getText().toString().trim();
                            int v = (s.length() == 0) ? cur : Integer.parseInt(s);   // 空=保留当前
                            cb.onNum(v);
                        } catch (Exception e) { Toast(getString(R.string.toast_bad_number)); }
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }
    private interface NumCb { void onNum(int n); }

    // ────────── 地点设置：省/直辖市 → 城市/区 两级点选 ──────────
    private void showLocationDialog() {
        final String[] provs = Settings.provinces();
        final String lg = Settings.lang(this);
        String[] provShow = new String[provs.length];
        for (int i = 0; i < provs.length; i++) provShow[i] = PlaceNames.display(provs[i], lg);
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_loc_title)
                .setItems(provShow, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        final String prov = provs[w];
                        final String[] cities = Settings.cities(prov);
                        String[] cityShow = new String[cities.length];
                        for (int i = 0; i < cities.length; i++) cityShow[i] = PlaceNames.display(cities[i], lg);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(getString(R.string.dlg_loc_city, PlaceNames.display(prov, lg)))
                                .setItems(cityShow, new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d2, int w2) {
                                        String city = cities[w2];
                                        double[] pr = Settings.preset(prov, city);
                                        if (pr == null) return;
                                        Settings.setLocation(MainActivity.this, city, pr[0], pr[1]);
                                        DreamSaver.invalidateWeather();
                                        refresh();
                                        Toast(getString(R.string.toast_loc,
                                                PlaceNames.display(prov, lg), PlaceNames.display(city, lg),
                                                String.valueOf(pr[0]), String.valueOf(pr[1])));
                                    }
                                })
                                .setNegativeButton(R.string.btn_cancel, null)
                                .show();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .setNeutralButton(R.string.dlg_loc_manual, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { showManualLocation(); }
                })
                .show();
    }

    /** 手动输入：城市名（预设自动填坐标）或直接填经纬度 */
    private void showManualLocation() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        box.setPadding(pad, pad, pad, 0);

        final EditText city = new EditText(this);
        city.setHint(R.string.manual_city_hint);
        city.setText(Settings.cityLabel(this));
        final EditText lat = new EditText(this);
        lat.setHint(R.string.manual_lat_hint);
        lat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lat.setText("");   // 打开即清空：数字键从空开始输入
        final EditText lon = new EditText(this);
        lon.setHint(R.string.manual_lon_hint);
        lon.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lon.setText("");   // 打开即清空

        box.addView(city);
        box.addView(lat);
        box.addView(lon);

        TextView hint = new TextView(this);
        hint.setText(Settings.presetHint(this));
        hint.setTextSize(14);
        box.addView(hint);

        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_loc_manual)
                .setView(box)
                .setPositiveButton(R.string.btn_ok, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String cname = Settings.resolveCity(city.getText().toString().trim());
                        double[] pr = Settings.preset(cname);
                        try {
                            double la = pr != null ? pr[0] : Double.parseDouble(lat.getText().toString().trim());
                            double lo = pr != null ? pr[1] : Double.parseDouble(lon.getText().toString().trim());
                            Settings.setLocation(MainActivity.this, cname, la, lo);
                            DreamSaver.invalidateWeather();
                            refresh();
                            Toast(getString(R.string.toast_loc, Settings.cityLabel(MainActivity.this),
                                    Settings.cityLabel(MainActivity.this),
                                    String.valueOf(la), String.valueOf(lo)));
                        } catch (Exception e) {
                            Toast(getString(R.string.manual_invalid));
                        }
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    /** 捕获窗口内：记录下一个按键的键码（消费该键，防止触发按钮） */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (capturing && event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            capturing = false;
            main.removeCallbacks(timeout);
            WakeKey.set(this, code);
            refresh();
            Toast(getString(R.string.toast_wake_set, WakeKey.name(Settings.lang(this), code), code));
            return true;   // 消费，避免按键被按钮/焦点处理
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Lang.applyLocale(this);                  // 屏保内数字键切换过语言 → 回到本页也要生效
        UiCompat.applyDensity(getResources());   // 系统密度若被重置（配置变更）则重新统一
        startService(new Intent(this, PushServerService.class));
        MsgStore.addListener(storeListener);
        main.removeCallbacks(clockTick);
        main.removeCallbacks(flipTick);
        lastClock = HM.format(new java.util.Date());
        main.postDelayed(clockTick, 1000);
        main.postDelayed(flipTick, FLIP_INTERVAL);
        refresh();
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(clockTick);
        main.removeCallbacks(flipTick);
        main.removeCallbacks(timeout);
        MsgStore.removeListener(storeListener);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(finishOnDream); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void refresh() {
        TextView st = (TextView) findViewById(R.id.status);
        if (st != null) {
            String ip = getIp();
            st.setText(getString(R.string.status_line, MsgStore.size(this), MsgStore.getMax(this),
                    Settings.cityLabel(this), Settings.scrollSpeed(this), ip, PushServerService.PORT));
        }
        // 标题与底部提示是布局里一次性 inflate 的，切语言后要重新取当前 locale 的文案
        TextView title = (TextView) findViewById(R.id.title);
        if (title != null) title.setText(R.string.app_title);
        TextView hint = (TextView) findViewById(R.id.hint);
        if (hint != null) {
            String localIpWord = getString(R.string.local_ip_word);
            String ipBase = "http://<" + localIpWord + ">:" + PushServerService.PORT;
            hint.setText(getString(R.string.hint_bar, ipBase, getString(R.string.sample_text), PushServerService.PORT));
            hint.setSelected(true);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        refreshWeatherIfNeeded();
    }

    private void Toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show();
    }

    /** 以 root 运行一条系统命令，供「立即开始屏保」使用；非 0 退出码 / 无法执行 都抛异常 */
    private void runSu(String cmd) throws Exception {
        Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
        p.waitFor();
        int rc = p.exitValue();
        if (rc != 0) throw new java.io.IOException("su exit " + rc + " for: " + cmd);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String getIp() {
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

    /** 磁贴背景：选中 = 浮出放大 + 灰色投影阴影；未选中 = 平铺实色 */
    private void applyTileBg(View tile, int pos, boolean selected) {
        if (selected) {
            tile.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            tile.setBackgroundDrawable(new ShadowDrawable(COLORS[pos]));
            tile.setScaleX(SELECT_SCALE);
            tile.setScaleY(SELECT_SCALE);
        } else {
            tile.setLayerType(View.LAYER_TYPE_NONE, null);
            GradientDrawable d = new GradientDrawable();
            d.setColor(COLORS[pos]);
            tile.setBackgroundDrawable(d);
            tile.setScaleX(1f);
            tile.setScaleY(1f);
        }
    }

    /** 带灰色投影的实色矩形：模拟 Android 4.3（无 setElevation）的浮起阴影。
     *  三层投影（近贴边深 + 中层 + 远层淡）向右下偏移 → 投影方向性 + 渐变，立体感强。 */
    private class ShadowDrawable extends Drawable {
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint p1 = new Paint(Paint.ANTI_ALIAS_FLAG); // 近贴边：深色，物体与表面接触
        private final Paint p2 = new Paint(Paint.ANTI_ALIAS_FLAG); // 中层
        private final Paint p3 = new Paint(Paint.ANTI_ALIAS_FLAG); // 远层：淡色，渐隐
        ShadowDrawable(int color) {
            body.setColor(color);
            p1.setShadowLayer(dp(5), dp(3), dp(6), 0xEE000000);
            p2.setShadowLayer(dp(12), dp(6), dp(14), 0xAA000000);
            p3.setShadowLayer(dp(26), dp(10), dp(26), 0x66000000);
        }
        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            c.drawRect(b, p3);
            c.drawRect(b, p2);
            c.drawRect(b, p1);
            c.drawRect(b, body);
        }
        @Override public void setAlpha(int a) { body.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter cf) { body.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // ────────── Metro 实时磁贴 ──────────

    /** 哪些磁贴有背面（翻转后显示另一条有用信息） */
    private boolean hasBack(int pos) { return pos == 1 || pos == 2 || pos == 4 || pos == 5 || pos == 6 || pos == 7; }

    private String clockNow() { return HM.format(new java.util.Date()); }

    private String dateNow() {
        return Lang.dateShort(Settings.lang(this), System.currentTimeMillis());
    }

    /** 「熄屏延迟」磁贴背面：屏保计时中每秒刷新剩余秒数（无计时时显示配置的秒数） */
    private void updateSleepBack() {
        if (grid == null || !tileBack[7]) return;
        View c = grid.getChildAt(7 - grid.getFirstVisiblePosition());
        if (c == null) return;
        TextView val = (TextView) c.findViewById(VALB_ID);
        TextView sub = (TextView) c.findViewById(SUBB_ID);
        if (val != null && sub != null) bindBack(7, val, sub, c);
    }

    /** 构造磁贴的一面：顶部大号实时数据 + 下方两行次要信息 */
    private FrameLayout buildFace(boolean isBack) {
        FrameLayout face = new FrameLayout(this);
        TextView val = new TextView(this);
        val.setId(isBack ? VALB_ID : VAL_ID);
        val.setTextColor(0xFFFFFFFF);
        val.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams lpVal = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT);
        lpVal.setMargins(dp(14), dp(10), dp(14), 0);
        face.addView(val, lpVal);
        TextView sub = new TextView(this);
        sub.setId(isBack ? SUBB_ID : SID);
        sub.setTextColor(0xE6FFFFFF);
        sub.setMaxLines(2);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams lpSub = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT);
        lpSub.setMargins(dp(14), dp(72), dp(14), 0);
        face.addView(sub, lpSub);
        if (isBack) {
            // 「查看状态」磁贴背面：skill 二维码 + HTTP 操作列表 + URL + 提示
            FrameLayout extra = new FrameLayout(this);
            extra.setId(EXTRA_ID);
            ImageView qrIv = new ImageView(this);
            qrIv.setId(QR_ID);
            qrIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams lpq = new FrameLayout.LayoutParams(dp(88), dp(88), Gravity.TOP | Gravity.LEFT);
            lpq.setMargins(dp(10), dp(8), 0, 0);
            extra.addView(qrIv, lpq);
            TextView ops = new TextView(this);
            ops.setId(URL_ID + 1);
            ops.setTextColor(0xFFFFFFFF);
            ops.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
            ops.setLineSpacing(0, 1.05f);
            ops.setText("GET /status\nPOST /push\nPOST /clear\nGET /skill");
            FrameLayout.LayoutParams lpo = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT);
            lpo.setMargins(dp(104), dp(10), 0, 0);
            extra.addView(ops, lpo);
            TextView urlTv = new TextView(this);
            urlTv.setId(URL_ID);
            urlTv.setTextColor(0xE6FFFFFF);
            urlTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            urlTv.setSingleLine(true);
            urlTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            FrameLayout.LayoutParams lpu = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT);
            lpu.setMargins(dp(10), dp(100), dp(10), 0);
            extra.addView(urlTv, lpu);
            TextView hintTv = new TextView(this);
            hintTv.setId(URL_ID + 2);
            hintTv.setText(R.string.back_status_hint);
            hintTv.setTextColor(0xB3FFFFFF);
            hintTv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
            FrameLayout.LayoutParams lph = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.LEFT);
            lph.setMargins(dp(10), dp(119), dp(10), 0);
            extra.addView(hintTv, lph);
            face.addView(extra, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            extra.setVisibility(View.GONE);
        }
        // 3D 翻转的相机距离：拉远避免透视变形
        face.setCameraDistance(getResources().getDisplayMetrics().density * 8000f);
        return face;
    }

    /** 磁贴正面内容（大号实时数据 + 次要信息） */
    private void bindFront(int pos, TextView val, TextView sub) {
        val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 44);
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
        switch (pos) {
            case 0:
                val.setText(Lang.NAMES[Lang.idx(Settings.lang(this))]);
                sub.setText(R.string.lang_sub);
                break;
            case 1:
                val.setText(clockNow());
                sub.setText(getString(R.string.clock_sub, dateNow()));
                break;
            case 2:
                val.setText(MsgStore.size(this) + "/" + MsgStore.getMax(this));
                sub.setText(R.string.queue_sub);
                break;
            case 3: {
                int sp = Settings.scrollSpeed(this);
                val.setText(sp + " px/s");
                val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 40);
                sub.setText(R.string.speed_sub);
                break;
            }
            case 4: {
                if (Lang.idx(Settings.lang(this)) == 0) {
                    val.setText(Settings.fullCityName(this));
                    val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 36);
                    sub.setText(R.string.location_sub);
                } else {
                    // 其他语言：大字显示当地地名，省份放进副标题
                    String t = Settings.cityLabel(this);
                    val.setText(t);
                    val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                            t.length() > 10 ? 28 : (t.length() > 7 ? 32 : 36));
                    String pv = Settings.provinceLabel(this);
                    sub.setText((pv != null ? pv + " · " : "") + getString(R.string.location_sub));
                }
                break;
            }
            case 5: {
                int k = WakeKey.get(this);
                if (k == 0) {
                    val.setText(R.string.any_key);
                    sub.setText(R.string.any_key_sub);
                } else {
                    val.setText(String.valueOf(k));
                    sub.setText(getString(R.string.wake_sub, WakeKey.name(Settings.lang(this), k)));
                }
                break;
            }
            case 6:
                val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 30);
                val.setText(getIp());
                sub.setText(getString(R.string.status_sub, PushServerService.PORT,
                        MsgStore.size(this), MsgStore.getMax(this)));
                break;
            case 7:
                val.setText(getString(R.string.sleep_min, Settings.sleepMin(this)));
                sub.setText(R.string.sleep_sub);
                break;
            case 8: {
                int sec = Settings.audioSec(this);
                val.setText(sec == 0 ? getString(R.string.audio_unlimited)
                        : getString(R.string.audio_sec, sec));
                sub.setText(R.string.audio_sub);
                break;
            }
        }
    }

    /** 磁贴背面内容（翻转后）：时间↔立即进入、容量↔现有消息、地点↔天气、唤醒键↔说明、状态↔HTTP/二维码、熄屏↔倒计时 */
    private void bindBack(int pos, TextView val, TextView sub, View tile) {
        val.setVisibility(View.VISIBLE);
        sub.setVisibility(View.VISIBLE);
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 44);
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
        sub.setMaxLines(2);
        FrameLayout.LayoutParams subLp = (FrameLayout.LayoutParams) sub.getLayoutParams();
        subLp.topMargin = dp(72);
        sub.setLayoutParams(subLp);
        switch (pos) {
            case 1:
                val.setText(R.string.start_big);
                val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 38);
                sub.setText(R.string.start_sub);
                break;
            case 2: {
                java.util.List<MsgStore.Msg> all = MsgStore.all(this);
                int n = all.size();
                if (n == 0) {
                    val.setText(R.string.no_messages);
                    val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 34);
                    sub.setText(R.string.no_messages_sub);
                } else {
                    // 现有消息（最新在前，最多两行）
                    StringBuilder sb = new StringBuilder();
                    int shown = 0;
                    for (int i = n - 1; i >= 0 && shown < 2; i--) {
                        MsgStore.Msg m = all.get(i);
                        String t = m.text != null ? m.text.replace('\n', ' ') : "";
                        if (t.trim().length() == 0) t = m.title != null ? m.title : "";
                        t = t.trim();
                        if (t.length() == 0) t = getString(R.string.image_message);
                        if (t.length() > 26) t = t.substring(0, 26) + "…";
                        if (shown > 0) sb.append('\n');
                        sb.append(t);
                        shown++;
                    }
                    val.setSingleLine(false);
                    val.setMaxLines(2);
                    val.setEllipsize(null);
                    val.setText(sb.toString());
                    val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22);
                    String s = getString(R.string.back_msgs_sub, n, MsgStore.getMax(this));
                    if (n > 2) s = s + " · " + getString(R.string.back_msgs_more, n - 2);
                    sub.setText(s);
                    sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
                }
                break;
            }
            case 4: {
                String w = DreamSaver.cachedWeatherText();
                if (w == null) {
                    val.setText("--");
                    sub.setText(R.string.weather_loading);
                    break;
                }
                String[] parts = w.split(" · ");
                String cond = parts.length >= 3 ? parts[1] : "—";
                String temp = parts.length >= 3 ? parts[2] : w;
                String feels = null;
                int b = temp.indexOf('（');
                int skip = 1;   // 全角括号占 1 个字符
                if (b < 0) {
                    b = temp.indexOf(" (");   // 非中文语言用 ASCII 括号: " (feels -21°)"
                    skip = 2;
                }
                if (b > 0) {
                    feels = temp.substring(b + skip).replace("）", "").replace(")", "").trim();
                    temp = temp.substring(0, b).trim();
                }
                val.setText(temp);
                String upd = DreamSaver.weatherTime() > 0
                        ? getString(R.string.weather_updated,
                                HM.format(new java.util.Date(DreamSaver.weatherTime()))) : "";
                sub.setText(cond + (feels != null ? " · " + feels : "") + upd);
                break;
            }
            case 5: {
                val.setText(R.string.back_wake_big);
                val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 30);
                sub.setText(R.string.back_wake_sub);
                sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13);
                sub.setMaxLines(4);   // 长说明（俄/德等）需要更多行，完整显示
                FrameLayout.LayoutParams lp5 = (FrameLayout.LayoutParams) sub.getLayoutParams();
                lp5.topMargin = dp(52);
                sub.setLayoutParams(lp5);
                break;
            }
            case 6: {
                val.setVisibility(View.GONE);
                sub.setVisibility(View.GONE);
                String url = "http://" + getIp() + ":" + PushServerService.PORT + "/skill";
                TextView urlTv = (TextView) tile.findViewById(URL_ID);
                if (urlTv != null) urlTv.setText(url);
                TextView hintTv = (TextView) tile.findViewById(URL_ID + 2);
                if (hintTv != null) hintTv.setText(R.string.back_status_hint);
                ImageView qrIv = (ImageView) tile.findViewById(QR_ID);
                if (qrIv != null) {
                    if (!url.equals(lastQrUrl) || lastQrBitmap == null) {
                        try {
                            lastQrBitmap = DreamSaver.qrBitmap(url, dp(88));
                            lastQrUrl = url;
                        } catch (Throwable t) { Log.w("MainActivity", "qr", t); }
                    }
                    qrIv.setImageBitmap(lastQrBitmap);
                }
                break;
            }
            case 7: {
                int total = Settings.sleepMin(this) * 60;
                long dl = DreamSaver.sleepDeadlineElapsed;
                long now = SystemClock.elapsedRealtime();
                boolean running = dl > now;
                int sec = running ? (int) ((dl - now + 999) / 1000) : total;
                val.setText(getString(R.string.back_sleep_val, sec));
                val.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 44);
                sub.setText(running ? getString(R.string.back_sleep_running_sub)
                        : getString(R.string.back_sleep_static_sub, total));
                sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
                break;
            }
        }
    }

    // ────────── WP8 磁贴适配器 ──────────
    private class TileAdapter extends BaseAdapter {
        @Override public int getCount() { return TITLE_IDS.length; }
        @Override public Object getItem(int pos) { return pos; }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            FrameLayout tile;
            if (cv == null) {
                tile = new FrameLayout(MainActivity.this);
                tile.setLayoutParams(new GridView.LayoutParams(GridView.LayoutParams.MATCH_PARENT, dp(TILE_H)));
                // 正面 + 背面（3D 翻转）
                FrameLayout front = buildFace(false);
                front.setId(FRONT_ID);
                tile.addView(front, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                FrameLayout back = buildFace(true);
                back.setId(BACK_ID);
                back.setVisibility(View.GONE);
                tile.addView(back, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                // 速度条（仅滚动速度磁贴）
                BarView bar = new BarView(MainActivity.this);
                bar.setId(BAR_ID);
                FrameLayout.LayoutParams lpBar = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, dp(10), Gravity.TOP | Gravity.LEFT);
                lpBar.setMargins(dp(14), dp(124), dp(14), 0);
                tile.addView(bar, lpBar);
                // 语言磁贴国旗
                FlagView flag = new FlagView(MainActivity.this);
                flag.setId(FLAG_ID);
                FrameLayout.LayoutParams lpf = new FrameLayout.LayoutParams(
                        dp(96), dp(58), Gravity.TOP | Gravity.RIGHT);
                lpf.setMargins(0, dp(12), dp(14), 0);
                tile.addView(flag, lpf);
                // 底部：磁贴名称（小字，Metro 样式）
                TextView label = new TextView(MainActivity.this);
                label.setId(TID);
                label.setTextSize(13);
                label.setTextColor(0xB3FFFFFF);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                FrameLayout.LayoutParams lpLab = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.LEFT);
                lpLab.setMargins(dp(14), 0, dp(14), dp(8));
                tile.addView(label, lpLab);
            } else {
                tile = (FrameLayout) cv;
            }

            TextView label = (TextView) tile.findViewById(TID);
            label.setText(TITLE_IDS[pos]);
            TextView valF = (TextView) tile.findViewById(VAL_ID);
            TextView subF = (TextView) tile.findViewById(SID);
            TextView valB = (TextView) tile.findViewById(VALB_ID);
            TextView subB = (TextView) tile.findViewById(SUBB_ID);
            View frontV = tile.findViewById(FRONT_ID);
            View backV = tile.findViewById(BACK_ID);
            bindFront(pos, valF, subF);
            boolean flip = hasBack(pos);
            if (flip) bindBack(pos, valB, subB, tile);
            boolean showBack = flip && tileBack[pos];
            frontV.setRotationY(0f);
            backV.setRotationY(0f);
            frontV.setVisibility(showBack ? View.GONE : View.VISIBLE);
            backV.setVisibility(showBack ? View.VISIBLE : View.GONE);
            View extra = tile.findViewById(EXTRA_ID);
            if (extra != null) extra.setVisibility(pos == 6 ? View.VISIBLE : View.GONE);

            // 仅语言磁贴(0)显示国旗，其余隐藏；回收复用需按 pos 重放
            FlagView flag = (FlagView) tile.findViewById(FLAG_ID);
            if (pos == 0) {
                flag.setVisibility(View.VISIBLE);
                flag.setLang(Settings.lang(MainActivity.this));
            } else {
                flag.setVisibility(View.GONE);
            }
            // 速度条仅滚动速度磁贴显示
            BarView bar = (BarView) tile.findViewById(BAR_ID);
            if (pos == 3) {
                bar.setVisibility(View.VISIBLE);
                bar.setFrac((Settings.scrollSpeed(MainActivity.this) - 10) / 190f);
            } else {
                bar.setVisibility(View.GONE);
            }

            // 选中态 = 浮出放大 + 灰色阴影；回收复用按 isSelected 重放
            applyTileBg(tile, pos, tile.isSelected());
            // 选中/点击交给 GridView 管理（setOnItemSelectedListener 浮出），子磁贴不拦截焦点
            tile.setFocusable(false);
            tile.setClickable(false);
            return tile;
        }
    }

    /** 翻转一个磁贴：当前面绕 Y 轴转到 90°，换成另一面从 -90° 转回 0° */
    private void flipTile(int pos) {
        if (grid == null) return;
        View child = grid.getChildAt(pos - grid.getFirstVisiblePosition());
        if (child == null) return;
        final View front = child.findViewById(FRONT_ID);
        final View back = child.findViewById(BACK_ID);
        if (front == null || back == null) return;
        final boolean toBack = !tileBack[pos];
        tileBack[pos] = toBack;
        final View from = toBack ? front : back;
        final View to = toBack ? back : front;
        from.setVisibility(View.VISIBLE);
        from.setRotationY(0f);
        to.setVisibility(View.GONE);
        ObjectAnimator a = ObjectAnimator.ofFloat(from, "rotationY", 0f, 90f);
        a.setDuration(200);
        a.setInterpolator(new AccelerateInterpolator());
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                from.setVisibility(View.GONE);
                from.setRotationY(0f);
                to.setRotationY(-90f);
                to.setVisibility(View.VISIBLE);
                ObjectAnimator b = ObjectAnimator.ofFloat(to, "rotationY", -90f, 0f);
                b.setDuration(200);
                b.setInterpolator(new DecelerateInterpolator());
                b.start();
            }
        });
        a.start();
    }

    /** 磁贴天气：缓存过期则后台拉取，回来后刷新磁贴 */
    private void refreshWeatherIfNeeded() {
        if (DreamSaver.weatherFresh() || weatherLoading) return;
        weatherLoading = true;
        new Thread(new Runnable() {
            @Override public void run() {
                DreamSaver.weatherForTile(getApplicationContext());
                weatherLoading = false;
                main.post(new Runnable() {
                    @Override public void run() { if (adapter != null) adapter.notifyDataSetChanged(); }
                });
            }
        }).start();
    }

    /** 细条形指示器（滚动速度）：轨道 + 填充，纯 Canvas 绘制 */
    private class BarView extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float frac = 0f;
        BarView(Context c) {
            super(c);
            track.setColor(0x55FFFFFF);
            fill.setColor(0xFFFFFFFF);
        }
        void setFrac(float f) { frac = Math.max(0f, Math.min(1f, f)); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = dp(6);
            float top = (getHeight() - h) / 2f;
            rect.set(0, top, w, top + h);
            c.drawRoundRect(rect, h / 2, h / 2, track);
            rect.set(0, top, Math.max(h, w * frac), top + h);
            c.drawRoundRect(rect, h / 2, h / 2, fill);
        }
    }

    private View.OnClickListener click(final int pos) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                switch (pos) {
                    case 0: onLanguage(); break;
                    case 1: onStartDream(); break;
                    case 2: onCapacity(); break;
                    case 3: onSpeed(); break;
                    case 4: onLocation(); break;
                    case 5: onWakeTile(); break;
                    case 6: onHelp(); break;
                    case 7: onSleepDelay(); break;
                    case 8: onAudioSec(); break;
                }
            }
        };
    }
}
