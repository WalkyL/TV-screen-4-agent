package com.agent.screensaver;

import android.content.Context;
import android.content.SharedPreferences;

/** 屏保设置：滚动速度 / 地点（SharedPreferences "settings"） */
public class Settings {
    public static final String PREFS = "settings";
    public static final String K_SPEED = "scroll_speed";
    public static final String K_CITY = "city";
    public static final String K_LAT = "lat";
    public static final String K_LON = "lon";
    public static final String K_LANG = "lang";
    public static final String K_SLEEP_MIN = "sleep_min";   // 屏保显示 N 分钟后熄屏
    public static final String K_AUDIO_SEC = "audio_sec";   // 轮播音频时长（秒），到点只停音频、图片继续轮播

    public static final int DEFAULT_SPEED = 40;              // px/s
    public static final int DEFAULT_SLEEP_MIN = 30;          // 屏保 30 分钟后熄屏
    public static final int DEFAULT_AUDIO_SEC = 60;          // 轮播音频默认 60 秒后停止
    public static final int MAX_AUDIO_SEC = 3600;            // 0 = 不限时
    public static final String DEFAULT_CITY = "北京";
    public static final double DEFAULT_LAT = 39.9042, DEFAULT_LON = 116.4074;

    // 省/直辖市 → 市/区 → {纬度,经度}；点选即可，无需手动输入经纬度
    // 每省首元素为省份名，其余为城市行 {名, 纬, 经}
    private static final String[][][] PROVINCES = {
        {
            {"北京"},
            {"北京","39.9042","116.4074"},{"密云区","40.3763","116.8432"},
            {"延庆区","40.4567","115.9750"},{"怀柔区","40.3160","116.6320"},
            {"平谷区","40.1407","117.1214"},{"顺义区","40.1302","116.6545"},
            {"昌平区","40.2209","116.2312"},{"通州区","39.9097","116.6574"},
            {"大兴区","39.7268","116.3416"},{"房山区","39.7486","116.1432"},
            {"门头沟区","39.9388","116.1018"},{"石景山区","39.9066","116.1956"},
            {"海淀区","39.9593","116.2983"},{"朝阳区","39.9219","116.4414"},
            {"丰台区","39.8585","116.2870"},{"东城区","39.9288","116.4161"},
            {"西城区","39.9121","116.3659"},
        },
        {{"上海"},{"上海","31.2304","121.4737"}},
        {{"天津"},{"天津","39.3434","117.3616"}},
        {{"重庆"},{"重庆","29.5630","106.5516"}},
        {{"河北"},{"石家庄","38.0428","114.5149"}},
        {{"山西"},{"太原","37.8706","112.5489"}},
        {{"辽宁"},{"沈阳","41.8057","123.4315"},{"大连","38.9140","121.6147"}},
        {{"黑龙江"},{"哈尔滨","45.8038","126.5350"}},
        {{"江苏"},{"南京","32.0603","118.7969"},{"苏州","31.2989","120.5853"}},
        {{"浙江"},{"杭州","30.2741","120.1551"}},
        {{"安徽"},{"合肥","31.8206","117.2272"}},
        {{"福建"},{"福州","26.0745","119.2965"},{"厦门","24.4798","118.0894"}},
        {{"江西"},{"南昌","28.6820","115.8581"}},
        {{"山东"},{"济南","36.6512","117.1201"},{"青岛","36.0671","120.3826"}},
        {{"河南"},{"郑州","34.7466","113.6254"}},
        {{"湖北"},{"武汉","30.5928","114.3055"}},
        {{"湖南"},{"长沙","28.2282","112.9388"}},
        {{"广东"},{"广州","23.1291","113.2644"},{"深圳","22.5431","114.0579"}},
        {{"广西"},{"南宁","22.8170","108.3665"}},
        {{"海南"},{"海口","20.0444","110.1999"},{"三亚","18.2528","109.5120"}},
        {{"四川"},{"成都","30.5728","104.0668"}},
        {{"贵州"},{"贵阳","26.6470","106.6302"}},
        {{"云南"},{"昆明","25.0389","102.7183"}},
        {{"西藏"},{"拉萨","29.6450","91.1409"}},
        {{"陕西"},{"西安","34.3416","108.9398"}},
        {{"甘肃"},{"兰州","36.0611","103.8343"}},
        {{"青海"},{"西宁","36.6171","101.7782"}},
        {{"宁夏"},{"银川","38.4872","106.2309"}},
        {{"新疆"},{"乌鲁木齐","43.8256","87.6168"}},
        {{"内蒙古"},{"呼和浩特","40.8414","111.7519"}},
    };

    private Settings() {}

    private static SharedPreferences pref(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 滚动速度 px/s（10–200） */
    public static int scrollSpeed(Context c) {
        int s = pref(c).getInt(K_SPEED, DEFAULT_SPEED);
        if (s < 10) s = 10;
        if (s > 200) s = 200;
        return s;
    }
    public static void setScrollSpeed(Context c, int speed) {
        if (speed < 10) speed = 10;
        if (speed > 200) speed = 200;
        pref(c).edit().putInt(K_SPEED, speed).apply();
    }

    /** 屏保显示 N 分钟后熄屏（1–120 分钟） */
    public static int sleepMin(Context c) {
        int s = pref(c).getInt(K_SLEEP_MIN, DEFAULT_SLEEP_MIN);
        if (s < 1) s = 1;
        if (s > 120) s = 120;
        return s;
    }
    public static void setSleepMin(Context c, int min) {
        if (min < 1) min = 1;
        if (min > 120) min = 120;
        pref(c).edit().putInt(K_SLEEP_MIN, min).apply();
    }

    /** 轮播音频时长（秒，0–3600；0 = 不限时）。选中轮播消息后音频播这么久自动停，图片继续轮播 */
    public static int audioSec(Context c) {
        int s = pref(c).getInt(K_AUDIO_SEC, DEFAULT_AUDIO_SEC);
        if (s < 0) s = 0;
        if (s > MAX_AUDIO_SEC) s = MAX_AUDIO_SEC;
        return s;
    }
    public static void setAudioSec(Context c, int sec) {
        if (sec < 0) sec = 0;
        if (sec > MAX_AUDIO_SEC) sec = MAX_AUDIO_SEC;
        pref(c).edit().putInt(K_AUDIO_SEC, sec).apply();
    }

    public static String city(Context c) { return pref(c).getString(K_CITY, DEFAULT_CITY); }

    /** 当前语言下城市名的显示文本（规范名存储，显示时翻译） */
    public static String cityLabel(Context c) {
        return PlaceNames.display(city(c), lang(c));
    }

    /** 当前语言下省/直辖市名 */
    public static String provinceLabel(Context c) {
        String prov = provinceOf(city(c));
        return prov == null ? null : PlaceNames.display(prov, lang(c));
    }

    /** 手动输入的地名 → 规范名（中文预设名，任意语言写法都能识别）；不是预设则原样返回 */
    public static String resolveCity(String input) {
        String canon = PlaceNames.canonical(input);
        return canon != null ? canon : (input == null ? "" : input.trim());
    }

    /** 显示用完整地名：中文「北京市密云区」「广东省深圳市」；其他语言「Miyun · Beijing」；不在预设里则原样返回 */
    public static String fullCityName(Context c) {
        String lang = lang(c);
        String city = city(c);
        String prov = provinceOf(city);
        if (prov == null) return PlaceNames.display(city, lang);
        if (Lang.idx(lang) != 0) {
            String cd = PlaceNames.display(city, lang);
            String pd = PlaceNames.display(prov, lang);
            return city.equals(prov) ? pd : cd + " · " + pd;
        }
        String p;
        if (prov.equals("北京") || prov.equals("上海") || prov.equals("天津") || prov.equals("重庆")) p = prov + "市";
        else p = prov + "省";
        if (city.equals(prov)) return p;
        if (city.endsWith("区") || city.endsWith("县") || city.endsWith("州")) return p + city;
        return p + city + "市";
    }

    private static String provinceOf(String city) {
        for (String[][] p : PROVINCES) {
            for (int i = 1; i < p.length; i++) {
                if (p[i][0].equals(city)) return p[0][0];
            }
        }
        return null;
    }
    public static double lat(Context c) {
        return Double.longBitsToDouble(pref(c).getLong(K_LAT, Double.doubleToLongBits(DEFAULT_LAT)));
    }
    public static double lon(Context c) {
        return Double.longBitsToDouble(pref(c).getLong(K_LON, Double.doubleToLongBits(DEFAULT_LON)));
    }
    public static void setLocation(Context c, String city, double lat, double lon) {
        pref(c).edit()
                .putString(K_CITY, city == null || city.trim().length() == 0 ? DEFAULT_CITY : city.trim())
                .putLong(K_LAT, Double.doubleToLongBits(lat))
                .putLong(K_LON, Double.doubleToLongBits(lon))
                .apply();
    }

    // 新浪天气通（乐视自带"天气通"天气源）城市码：城市名 → 天气通城市码
    // 来源：天气通 assets/City.ser；未知城市返回 null（调用方回退 open-meteo）
    private static final String[][] TQ_CODES = {
            {"北京","CHXX0008"},{"密云区","CHXX0096"},{"延庆区","WMXX1308"},{"怀柔区","WMXX1303"},
            {"平谷区","WMXX1305"},{"顺义区","WMXX1306"},{"昌平区","CHXX0012"},{"通州区","WMXX1307"},
            {"大兴区","CHXX0023"},{"房山区","WMXX1302"},{"门头沟区","WMXX1304"},{"石景山区","WMXX2974"},
            {"海淀区","WMXX2971"},{"朝阳区","WMXX2972"},{"丰台区","CHXX0027"},{"东城区","CHXX0008"},
            {"西城区","CHXX0008"},
            {"上海","CHXX0116"},{"天津","CHXX0133"},{"重庆","CHXX0017"},
            {"石家庄","CHXX0122"},{"太原","CHXX0129"},{"沈阳","CHXX0119"},{"大连","CHXX0019"},
            {"哈尔滨","CHXX0046"},{"南京","CHXX0099"},{"苏州","WMXX1007"},{"杭州","CHXX0044"},
            {"合肥","CHXX0448"},{"福州","CHXX0031"},{"厦门","CHXX0140"},{"南昌","CHXX0097"},
            {"济南","CHXX0064"},{"青岛","CHXX0110"},{"郑州","CHXX0165"},{"武汉","CHXX0138"},
            {"长沙","CHXX0013"},{"广州","CHXX0037"},{"深圳","CHXX0120"},{"南宁","CHXX0100"},
            {"海口","CHXX0502"},{"三亚","CHXX0507"},{"成都","CHXX0016"},{"贵阳","CHXX0039"},
            {"昆明","CHXX0076"},{"拉萨","CHXX0080"},{"西安","CHXX0141"},{"兰州","CHXX0079"},
            {"西宁","CHXX0236"},{"银川","CHXX0259"},{"乌鲁木齐","CHXX0135"},{"呼和浩特","CHXX0249"},
    };

    /** 城市名 → 新浪天气通城市码；未知返回 null（回退 open-meteo） */
    public static String tqCode(String city) {
        if (city == null) return null;
        String c = city.trim();
        for (String[] e : TQ_CODES) if (e[0].equals(c)) return e[1];
        return null;
    }

    /** 屏保显示语言码（zh/en/ru/sr/es/de），默认 zh（中文） */
    public static String lang(Context c) { return pref(c).getString(K_LANG, "zh"); }

    public static void setLang(Context c, String lang) {
        pref(c).edit().putString(K_LANG, lang).apply();
    }

    /** 省/直辖市名列表（两级选择的第 1 级） */
    public static String[] provinces() {
        String[] r = new String[PROVINCES.length];
        for (int i = 0; i < PROVINCES.length; i++) r[i] = PROVINCES[i][0][0];
        return r;
    }

    /** 某省的市/区名列表（两级选择的第 2 级） */
    public static String[] cities(String province) {
        for (String[][] p : PROVINCES) {
            if (p[0][0].equals(province)) {
                String[] r = new String[p.length - 1];
                for (int i = 1; i < p.length; i++) r[i - 1] = p[i][0];
                return r;
            }
        }
        return new String[0];
    }

    /** 省 + 市/区 → {lat, lon}（两级点选用）；找不到返回 null */
    public static double[] preset(String province, String city) {
        if (province == null || city == null) return null;
        for (String[][] p : PROVINCES) {
            if (!p[0][0].equals(province)) continue;
            for (int i = 1; i < p.length; i++) {
                if (p[i][0].equals(city)) return coords(p[i]);
            }
        }
        return null;
    }

    /** 城市名 → {lat, lon}（手动输入用，全局查找，重名取第一个）；找不到返回 null */
    public static double[] preset(String city) {
        if (city == null) return null;
        String c = city.trim();
        for (String[][] p : PROVINCES) {
            for (int i = 1; i < p.length; i++) {
                if (p[i][0].equals(c)) return coords(p[i]);
            }
        }
        return null;
    }

    /** 预设城市提示（城市数，供手动输入对话框）；按当前语言显示 */
    public static String presetHint(Context c) {
        int n = 0;
        for (String[][] p : PROVINCES) n += p.length - 1;
        return c.getString(R.string.preset_hint, n);
    }

    private static double[] coords(String[] row) {
        return new double[]{Double.parseDouble(row[1]), Double.parseDouble(row[2])};
    }
}
