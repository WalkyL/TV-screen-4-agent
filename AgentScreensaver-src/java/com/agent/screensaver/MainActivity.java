package com.agent.screensaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ListView;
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
    private static final int TILE_H = 170;           // 磁贴高度 dp（3 列 × 3 行，9 磁贴一屏放下）

    private static final String[] TITLES = {
            "界面语言", "立即开始屏保", "消息容量", "滚动速度",
            "地点设置", "唤醒键", "查看状态", "熄屏延迟", "轮播音频"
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
            Toast("⏱ 超时，未设置唤醒键（30 秒内未按键）");
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(Window.FEATURE_NO_TITLE);   // 去掉系统标题栏（与页面"AGENT 屏保"大标题重复）
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        startService(new Intent(this, PushServerService.class));
        // 屏保启动时自动退出本页（否则屏保 finish() 后露出黑屏本页，阻止面板熄屏）
        try {
            registerReceiver(finishOnDream, new IntentFilter(DreamSaver.ACTION_FINISH_MAIN));
        } catch (Throwable t) { Log.e("MainActivity", "registerReceiver", t); }

        final TileGridView grid = (TileGridView) findViewById(R.id.tileGrid);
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
        String ip = "http://<本机IP>:" + PushServerService.PORT;
        hint.setText("推送: curl -X POST " + ip
                + "/push -H \"Content-Type: application/json\" -d \"{\\\"text\\\":\\\"你好\\\"}\""
                + "   ·   查看: curl " + ip + "/status"
                + "   ·   清空: curl -X POST " + ip + "/clear"
                + "   ·   局域网自动发现: 监听 UDP " + PushServerService.PORT + "（每 5s 广播一条 JSON）");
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
                .setTitle("界面语言（国旗）— 屏保显示语言")
                .setView(lv)
                .setNegativeButton("取消", null)
                .create();
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) {
                Settings.setLang(MainActivity.this, codes[i]);
                refresh();
                Toast("🌐 界面语言: " + names[i] + "（屏保内数字键 " + (i + 1) + " 同效）");
                dlg.dismiss();
            }
        });
        dlg.show();
    }

    private void onWake() {
        capturing = true;
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, CAPTURE_MS);
        Toast("⏳ 请按遥控器上想用作唤醒的键（30 秒内）…");
    }

    private void onWakeClear() {
        capturing = false;
        main.removeCallbacks(timeout);
        WakeKey.clear(this);
        refresh();
        Toast("唤醒键已清除");
    }

    /** 唤醒键（合并磁贴）：未设置时直接进入捕获；已设置时弹窗选「重新设置 / 清除」 */
    private void onWakeTile() {
        if (WakeKey.get(this) == 0) { onWake(); return; }
        new AlertDialog.Builder(this)
                .setTitle("唤醒键")
                .setMessage("当前: " + WakeKey.display(this)
                        + "\n\n「重新设置」：按一下遥控器上想用作唤醒的键（30 秒内）\n"
                        + "「清除」：恢复任意键唤醒")
                .setPositiveButton("重新设置", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { onWake(); }
                })
                .setNeutralButton("清除", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { onWakeClear(); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void onCapacity() {
        promptNumber("设置消息容量（1–200，超出丢最旧 FIFO）",
                "当前: " + MsgStore.getMax(this) + " 条",
                MsgStore.getMax(this), new NumCb() {
                    @Override public void onNum(int n) {
                        MsgStore.setMax(MainActivity.this, n);
                        refresh();
                        Toast("✅ 消息容量设为 " + MsgStore.getMax(MainActivity.this) + " 条（已按 FIFO 裁剪）");
                    }
                });
    }

    private void onSpeed() {
        promptNumber("设置自动滚动速度（像素/秒，10–200）",
                "当前: " + Settings.scrollSpeed(this) + " px/s（越大越快）",
                Settings.scrollSpeed(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setScrollSpeed(MainActivity.this, n);
                        refresh();
                        Toast("✅ 滚动速度设为 " + Settings.scrollSpeed(MainActivity.this) + " px/s");
                    }
                });
    }

    /** 轮播音频时长：选中轮播消息后音频播 N 秒自动停（图片继续轮播；0 = 不限时） */
    private void onAudioSec() {
        promptNumber("设置轮播音频时长（秒，0–3600）",
                "当前: " + Settings.audioSec(this) + " 秒（0 = 不限时）\n"
                        + "到点只停音频，图片继续轮播",
                Settings.audioSec(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setAudioSec(MainActivity.this, n);
                        refresh();
                        Toast("✅ 轮播音频 " + Settings.audioSec(MainActivity.this) + " 秒后停止");
                    }
                });
    }

    /** 熄屏延迟：屏保显示 N 分钟后自动熄屏（finish → 系统睡屏） */
    private void onSleepDelay() {
        promptNumber("设置熄屏延迟（分钟，1–120）",
                "屏保显示 N 分钟后自动熄屏（当前: " + Settings.sleepMin(this) + " 分钟）",
                Settings.sleepMin(this), new NumCb() {
                    @Override public void onNum(int n) {
                        Settings.setSleepMin(MainActivity.this, n);
                        refresh();
                        Toast("✅ 屏保 " + Settings.sleepMin(MainActivity.this) + " 分钟后熄屏");
                    }
                });
    }

    private void onStartDream() {
        Toast("⏳ 正在启动屏保…");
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
                    // root 兜底：反射被拒（本机 WRITE_DREAM_STATE signature 权限）时用 su 强制进 dream
                    try {
                        runSu("svc power stayon true");  Thread.sleep(1000);
                        runSu("svc power stayon false"); Thread.sleep(500);
                        runSu("service call dreams 3");  Thread.sleep(600);
                        runSu("service call dreams 1");
                        ok = true;
                    } catch (final Exception e) {
                        Log.e("MainActivity", "su fallback failed", e);
                    }
                }
                final boolean fok = ok;
                main.post(new Runnable() {
                    @Override public void run() {
                        if (fok) Toast("✅ 已触发屏保（稍候应进入）");
                        else Toast("⚠️ 无法强制启动屏保\n请等待熄屏自动进入，或按遥控器唤醒键");
                    }
                });
            }
        }).start();
    }

    private void onLocation() { showLocationDialog(); }

    /** 查看状态 + 推送方法（旧状态页内容收进对话框） */
    private void onHelp() {
        String ip = getIp();
        StringBuilder content = new StringBuilder();
        java.util.List<MsgStore.Msg> all = MsgStore.all(this);
        if (all.isEmpty()) {
            content.append(MsgStore.DEFAULT_TEXT);
        } else {
            for (int i = 0; i < all.size() && i < 8; i++) {
                MsgStore.Msg m = all.get(i);
                content.append((i + 1)).append(". ")
                        .append((m.text != null ? m.text : "").replace('\n', ' ').trim());
                if (i + 1 < all.size() && i + 1 < 8) content.append('\n');
            }
            if (all.size() > 8) content.append("\n… 共 ").append(all.size()).append(" 条");
        }
        String s = "包名: com.agent.screensaver\n"
                + "本机IP: " + ip + ":" + PushServerService.PORT + "\n"
                + "消息上限: " + MsgStore.getMax(this) + " 条 (FIFO)\n"
                + "滚动速度: " + Settings.scrollSpeed(this) + " px/s\n"
                + "地点: " + Settings.city(this) + " (" + String.format(java.util.Locale.US, "%.2f", Settings.lat(this))
                + ", " + String.format(java.util.Locale.US, "%.2f", Settings.lon(this)) + ")\n"
                + "唤醒键: " + WakeKey.display(this) + "\n\n"
                + "──── 当前屏保内容（" + all.size() + " 条）────\n"
                + content + "\n\n"
                + "──── 推送方法 ────\n"
                + "curl -X POST http://" + ip + ":" + PushServerService.PORT
                + "/push -H \"Content-Type: application/json\" "
                + "-d \"{\\\"text\\\":\\\"你好\\\"}\"\n\n"
                + "查看状态:  curl http://" + ip + ":" + PushServerService.PORT + "/status\n"
                + "清除消息:  curl -X POST http://" + ip + ":" + PushServerService.PORT + "/clear\n"
                + "自动发现:  监听 UDP " + PushServerService.PORT + "（每 5s 广播 {type:agentdream,...}）";
        new AlertDialog.Builder(this)
                .setTitle("状态 / 使用说明")
                .setMessage(s)
                .setPositiveButton("确定", null)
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
                .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        try {
                            String s = et.getText().toString().trim();
                            int v = (s.length() == 0) ? cur : Integer.parseInt(s);   // 空=保留当前
                            cb.onNum(v);
                        } catch (Exception e) { Toast("请输入数字"); }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
    private interface NumCb { void onNum(int n); }

    // ────────── 地点设置：省/直辖市 → 城市/区 两级点选 ──────────
    private void showLocationDialog() {
        final String[] provs = Settings.provinces();
        new AlertDialog.Builder(this)
                .setTitle("地点设置（屏保天气）— 选择省份/直辖市")
                .setItems(provs, new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        final String prov = provs[w];
                        final String[] cities = Settings.cities(prov);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(prov + " · 选择城市/区")
                                .setItems(cities, new android.content.DialogInterface.OnClickListener() {
                                    @Override public void onClick(android.content.DialogInterface d2, int w2) {
                                        String city = cities[w2];
                                        double[] pr = Settings.preset(prov, city);
                                        if (pr == null) return;
                                        Settings.setLocation(MainActivity.this, city, pr[0], pr[1]);
                                        DreamSaver.invalidateWeather();
                                        refresh();
                                        Toast("✅ 地点: " + prov + "/" + city
                                                + " (" + pr[0] + ", " + pr[1] + ")");
                                    }
                                })
                                .setNegativeButton("取消", null)
                                .show();
                    }
                })
                .setNegativeButton("取消", null)
                .setNeutralButton("手动输入经纬度", new android.content.DialogInterface.OnClickListener() {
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
        city.setHint("城市名（预设城市自动填坐标）");
        city.setText(Settings.city(this));
        final EditText lat = new EditText(this);
        lat.setHint("纬度（预设城市可留空）");
        lat.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lat.setText("");   // 打开即清空：数字键从空开始输入
        final EditText lon = new EditText(this);
        lon.setHint("经度（预设城市可留空）");
        lon.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        lon.setText("");   // 打开即清空

        box.addView(city);
        box.addView(lat);
        box.addView(lon);

        TextView hint = new TextView(this);
        hint.setText("常用城市: " + Settings.presetHint());
        hint.setTextSize(14);
        box.addView(hint);

        new AlertDialog.Builder(this)
                .setTitle("手动输入经纬度")
                .setView(box)
                .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String cname = city.getText().toString().trim();
                        double[] pr = Settings.preset(cname);
                        try {
                            double la = pr != null ? pr[0] : Double.parseDouble(lat.getText().toString().trim());
                            double lo = pr != null ? pr[1] : Double.parseDouble(lon.getText().toString().trim());
                            Settings.setLocation(MainActivity.this, cname, la, lo);
                            DreamSaver.invalidateWeather();
                            refresh();
                            Toast("✅ 地点: " + Settings.city(MainActivity.this)
                                    + " (" + la + ", " + lo + ")");
                        } catch (Exception e) {
                            Toast("请输入有效的城市名或纬度/经度");
                        }
                    }
                })
                .setNegativeButton("取消", null)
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
            Toast("✅ 已记录唤醒键: " + WakeKey.name(code) + " (键码 " + code + ")\n"
                    + "IR 发送器发送此键即可唤醒屏保");
            return true;   // 消费，避免按键被按钮/焦点处理
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        startService(new Intent(this, PushServerService.class));
        refresh();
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
            st.setText("队列 " + MsgStore.size(this) + "/" + MsgStore.getMax(this) + " 条"
                    + "  ·  地点 " + Settings.city(this)
                    + "  ·  滚动 " + Settings.scrollSpeed(this) + " px/s"
                    + "  ·  " + ip + ":" + PushServerService.PORT);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void Toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show();
    }

    /** 以 root 运行一条系统命令，供「立即开始屏保」使用；异常向上抛 */
    private void runSu(String cmd) throws Exception {
        Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", cmd});
        p.waitFor();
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

    // ────────── WP8 磁贴适配器 ──────────
    private class TileAdapter extends BaseAdapter {
        @Override public int getCount() { return TITLES.length; }
        @Override public Object getItem(int pos) { return pos; }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View cv, ViewGroup parent) {
            FrameLayout tile;
            TextView title, sub;
            if (cv == null) {
                tile = new FrameLayout(MainActivity.this);
                tile.setLayoutParams(new GridView.LayoutParams(GridView.LayoutParams.MATCH_PARENT, dp(TILE_H)));
                title = new TextView(MainActivity.this);
                title.setId(TID);
                title.setTextSize(21);
                title.setTextColor(0xFFFFFFFF);
                title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.LEFT);
                lp.setMargins(dp(14), 0, dp(14), dp(36));
                tile.addView(title, lp);
                sub = new TextView(MainActivity.this);
                sub.setId(SID);
                sub.setTextSize(13);
                sub.setTextColor(0xB3FFFFFF);
                FrameLayout.LayoutParams lp2 = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.LEFT);
                lp2.setMargins(dp(14), 0, dp(14), dp(10));
                tile.addView(sub, lp2);
                FlagView flag = new FlagView(MainActivity.this);
                flag.setId(FLAG_ID);
                FrameLayout.LayoutParams lpf = new FrameLayout.LayoutParams(
                        dp(96), dp(58), Gravity.TOP | Gravity.RIGHT);
                lpf.setMargins(0, dp(12), dp(14), 0);
                tile.addView(flag, lpf);
            } else {
                tile = (FrameLayout) cv;
                title = (TextView) tile.findViewById(TID);
                sub = (TextView) tile.findViewById(SID);
            }

            // 仅语言磁贴(0)显示国旗，其余隐藏；回收复用需按 pos 重放
            FlagView flag = (FlagView) tile.findViewById(FLAG_ID);
            if (pos == 0) {
                flag.setVisibility(View.VISIBLE);
                flag.setLang(Settings.lang(MainActivity.this));
            } else {
                flag.setVisibility(View.GONE);
            }

            // 选中态 = 浮出放大 + 灰色阴影；回收复用按 isSelected 重放
            applyTileBg(tile, pos, tile.isSelected());

            title.setText(TITLES[pos]);
            sub.setText(subText(pos));
            // 选中/点击交给 GridView 管理（setOnItemSelectedListener 浮出），子磁贴不拦截焦点
            tile.setFocusable(false);
            tile.setClickable(false);
            return tile;
        }
    }

    private String subText(int pos) {
        switch (pos) {
            case 0: return Lang.NAMES[Lang.idx(Settings.lang(this))];
            case 1: return "手动进入屏保";
            case 2: return "当前 " + MsgStore.getMax(this) + " 条 · FIFO";
            case 3: return Settings.scrollSpeed(this) + " px/s";
            case 4: return Settings.city(this);
            case 5: return "当前: " + WakeKey.display(this);
            case 6: return "状态 + 推送方法";
            case 7: return Settings.sleepMin(this) + " 分钟（屏保后）";
            case 8: return Settings.audioSec(this) == 0 ? "不限时" : (Settings.audioSec(this) + " 秒后停音");
        }
        return "";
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
