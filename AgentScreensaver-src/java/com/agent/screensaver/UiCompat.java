package com.agent.screensaver;

import android.content.Context;
import android.content.res.Resources;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;

/**
 * 跨 SoC / 跨分辨率适配。
 *
 * <p>各家电视与盒子的固件对 {@code ro.sf.lcd_density} 的设定五花八门：同样是 1080p，
 * 有的报 240dpi（density 1.5），有的报 160dpi（density 1.0），4K 也有报 160dpi 的。
 * 本应用全部用 dp/sp 布局，若直接沿用系统密度，在 160dpi 的 1080p 盒子上字会小到看不清。
 *
 * <p>这里把 UI 密度统一为「屏幕短边像素 / 720」：
 * 1080p → 1.5（与已验证的乐视 X3-40 完全一致）、720p → 1.0、4K → 3.0、480p → 0.667。
 * 即界面尺寸永远与屏幕高度成比例，和固件上报的密度无关，也不挑 CPU 架构（纯 Java）。
 */
public final class UiCompat {
    private static final String TAG = "UiCompat";
    /** 参考短边：720 个单位（720p 屏 1dp = 1px） */
    private static final float REF_SHORT_SIDE = 720f;
    /** 首次 applyDensity 前系统上报的原始密度（供状态页显示） */
    private static int origDensityDpi = -1;
    private static float origDensity = -1f;

    private UiCompat() {}

    /**
     * 把本进程 Resources 的 dp/sp 密度改成「短边 / 720」。幂等；系统密度变化后被再次调用会重新应用。
     * 在 setContentView / inflate 之前调用；本机（1080p@240dpi）算出 1.5 = 原值，不做任何修改。
     */
    public static void applyDensity(Resources res) {
        try {
            DisplayMetrics dm = res.getDisplayMetrics();
            int w = dm.widthPixels, h = dm.heightPixels;
            if (w <= 0 || h <= 0) return;
            if (origDensityDpi < 0) {
                origDensityDpi = dm.densityDpi;
                origDensity = dm.density;
            }
            float target = Math.min(w, h) / REF_SHORT_SIDE;
            if (target < 0.5f) target = 0.5f;
            if (Math.abs(target - dm.density) < 0.01f) return;
            Log.i(TAG, "UI density " + dm.density + " -> " + target
                    + " (screen " + w + "x" + h + ", orig " + dm.densityDpi + "dpi)");
            dm.density = target;
            dm.scaledDensity = target;
            dm.densityDpi = Math.round(target * 160f);
        } catch (Throwable t) {
            Log.w(TAG, "applyDensity", t);
        }
    }

    /** 首选 ABI（API 21+ 用 SUPPORTED_ABIS，老系统回退 CPU_ABI） */
    public static String abi() {
        try {
            if (Build.VERSION.SDK_INT >= 21 && Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
                return Build.SUPPORTED_ABIS[0];
            }
        } catch (Throwable ignored) {}
        return Build.CPU_ABI != null ? Build.CPU_ABI : "?";
    }

    /** 状态页用的设备摘要（语言中立）：机型 / Android 版本 / ABI / 屏幕 / 固件原始密度 */
    public static String describe(Context ctx) {
        String s;
        try {
            DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            s = Build.MANUFACTURER + " " + Build.MODEL
                    + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                    + "CPU: " + abi()
                    + " · " + dm.widthPixels + "×" + dm.heightPixels
                    + " · " + (origDensityDpi > 0 ? origDensityDpi + "dpi" : dm.densityDpi + "dpi")
                    + " → UI ×" + String.format(java.util.Locale.US, "%.2f", dm.density);
        } catch (Throwable t) {
            s = "?";
        }
        return s;
    }
}
