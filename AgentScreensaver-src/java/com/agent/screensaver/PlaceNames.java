package com.agent.screensaver;

/** 预设地点名的多语言显示：每行 {中文(规范名), English, Русский, Српски, Español, Deutsch}。
 *  规范名（中文）始终用于存储、天气通城市码查找；仅在显示时按当前语言取列。 */
public class PlaceNames {
    private static final String[][] ROWS = {
            // 省级
            {"北京", "Beijing", "Пекин", "Пекинг", "Pekín", "Peking"},
            {"上海", "Shanghai", "Шанхай", "Шангај", "Shanghái", "Shanghai"},
            {"天津", "Tianjin", "Тяньцзинь", "Тјенђин", "Tianjín", "Tianjin"},
            {"重庆", "Chongqing", "Чунцин", "Чонгчинг", "Chongqing", "Chongqing"},
            {"河北", "Hebei", "Хэбэй", "Хебеј", "Hebei", "Hebei"},
            {"山西", "Shanxi", "Шаньси", "Шанси", "Shanxi", "Shanxi"},
            {"辽宁", "Liaoning", "Ляонин", "Љаонинг", "Liaoning", "Liaoning"},
            {"黑龙江", "Heilongjiang", "Хэйлунцзян", "Хеилонгђанг", "Heilongjiang", "Heilongjiang"},
            {"江苏", "Jiangsu", "Цзянсу", "Ђангсу", "Jiangsu", "Jiangsu"},
            {"浙江", "Zhejiang", "Чжэцзян", "Џеђанг", "Zhejiang", "Zhejiang"},
            {"安徽", "Anhui", "Аньхой", "Анхуи", "Anhui", "Anhui"},
            {"福建", "Fujian", "Фуцзянь", "Фуђиан", "Fujian", "Fujian"},
            {"江西", "Jiangxi", "Цзянси", "Ђангси", "Jiangxi", "Jiangxi"},
            {"山东", "Shandong", "Шаньдун", "Шандунг", "Shandong", "Shandong"},
            {"河南", "Henan", "Хэнань", "Хенан", "Henan", "Henan"},
            {"湖北", "Hubei", "Хубэй", "Хубеи", "Hubei", "Hubei"},
            {"湖南", "Hunan", "Хунань", "Хунан", "Hunan", "Hunan"},
            {"广东", "Guangdong", "Гуандун", "Гуангдунг", "Guangdong", "Guangdong"},
            {"广西", "Guangxi", "Гуанси", "Гуангси", "Guangxi", "Guangxi"},
            {"海南", "Hainan", "Хайнань", "Хаинан", "Hainan", "Hainan"},
            {"四川", "Sichuan", "Сычуань", "Сичуан", "Sichuan", "Sichuan"},
            {"贵州", "Guizhou", "Гуйчжоу", "Гуејџоу", "Guizhou", "Guizhou"},
            {"云南", "Yunnan", "Юньнань", "Јунан", "Yunnan", "Yunnan"},
            {"西藏", "Tibet", "Тибет", "Тибет", "Tíbet", "Tibet"},
            {"陕西", "Shaanxi", "Шэньси", "Шенси", "Shaanxi", "Shaanxi"},
            {"甘肃", "Gansu", "Ганьсу", "Гансу", "Gansu", "Gansu"},
            {"青海", "Qinghai", "Цинхай", "Ћингхаи", "Qinghai", "Qinghai"},
            {"宁夏", "Ningxia", "Нинся", "Нингсја", "Ningxia", "Ningxia"},
            {"新疆", "Xinjiang", "Синьцзян", "Синђанг", "Xinjiang", "Xinjiang"},
            {"内蒙古", "Inner Mongolia", "Внутренняя Монголия", "Унутрашња Монголија", "Mongolia Interior", "Innere Mongolei"},
            // 北京市辖区
            {"密云区", "Miyun", "Миюнь", "Мијун", "Miyun", "Miyun"},
            {"延庆区", "Yanqing", "Яньцин", "Јенћинг", "Yanqing", "Yanqing"},
            {"怀柔区", "Huairou", "Хуайжоу", "Хуајроу", "Huairou", "Huairou"},
            {"平谷区", "Pinggu", "Пингу", "Пинггу", "Pinggu", "Pinggu"},
            {"顺义区", "Shunyi", "Шуньи", "Шуњи", "Shunyi", "Shunyi"},
            {"昌平区", "Changping", "Чанпин", "Чангпинг", "Changping", "Changping"},
            {"通州区", "Tongzhou", "Тунчжоу", "Тунгџоу", "Tongzhou", "Tongzhou"},
            {"大兴区", "Daxing", "Дасин", "Дасинг", "Daxing", "Daxing"},
            {"房山区", "Fangshan", "Фаншань", "Фангшан", "Fangshan", "Fangshan"},
            {"门头沟区", "Mentougou", "Мэньтоугоу", "Ментоугоу", "Mentougou", "Mentougou"},
            {"石景山区", "Shijingshan", "Шицзиншань", "Шиђингшан", "Shijingshan", "Shijingshan"},
            {"海淀区", "Haidian", "Хайдянь", "Хајдиан", "Haidian", "Haidian"},
            {"朝阳区", "Chaoyang", "Чаоян", "Чаојанг", "Chaoyang", "Chaoyang"},
            {"丰台区", "Fengtai", "Фэнтай", "Фенгтај", "Fengtai", "Fengtai"},
            {"东城区", "Dongcheng", "Дунчэн", "Дунгченг", "Dongcheng", "Dongcheng"},
            {"西城区", "Xicheng", "Сичэн", "Сиченг", "Xicheng", "Xicheng"},
            // 其他城市
            {"石家庄", "Shijiazhuang", "Шицзячжуан", "Шиђаџуанг", "Shijiazhuang", "Shijiazhuang"},
            {"太原", "Taiyuan", "Тайюань", "Тајјуан", "Taiyuan", "Taiyuan"},
            {"沈阳", "Shenyang", "Шэньян", "Шенјанг", "Shenyang", "Shenyang"},
            {"大连", "Dalian", "Далянь", "Далиан", "Dalian", "Dalian"},
            {"哈尔滨", "Harbin", "Харбин", "Харбин", "Harbin", "Harbin"},
            {"南京", "Nanjing", "Нанкин", "Нанкинг", "Nankín", "Nanjing"},
            {"苏州", "Suzhou", "Сучжоу", "Суџоу", "Suzhou", "Suzhou"},
            {"杭州", "Hangzhou", "Ханчжоу", "Хангџоу", "Hangzhou", "Hangzhou"},
            {"合肥", "Hefei", "Хэфэй", "Хефеј", "Hefei", "Hefei"},
            {"福州", "Fuzhou", "Фучжоу", "Фуџоу", "Fuzhou", "Fuzhou"},
            {"厦门", "Xiamen", "Сямынь", "Сјамен", "Xiamen", "Xiamen"},
            {"南昌", "Nanchang", "Наньчан", "Нанчанг", "Nanchang", "Nanchang"},
            {"济南", "Jinan", "Цзинань", "Ђинан", "Jinan", "Jinan"},
            {"青岛", "Qingdao", "Циндао", "Ћингдао", "Qingdao", "Qingdao"},
            {"郑州", "Zhengzhou", "Чжэнчжоу", "Џенгџоу", "Zhengzhou", "Zhengzhou"},
            {"武汉", "Wuhan", "Ухань", "Вухан", "Wuhan", "Wuhan"},
            {"长沙", "Changsha", "Чанша", "Чангша", "Changsha", "Changsha"},
            {"广州", "Guangzhou", "Гуанчжоу", "Гуангџоу", "Cantón", "Guangzhou"},
            {"深圳", "Shenzhen", "Шэньчжэнь", "Шенџен", "Shenzhen", "Shenzhen"},
            {"南宁", "Nanning", "Наньнин", "Нанинг", "Nanning", "Nanning"},
            {"海口", "Haikou", "Хайкоу", "Хаикоу", "Haikou", "Haikou"},
            {"三亚", "Sanya", "Санья", "Санја", "Sanya", "Sanya"},
            {"成都", "Chengdu", "Чэнду", "Ченгду", "Chengdu", "Chengdu"},
            {"贵阳", "Guiyang", "Гуйян", "Гуејанг", "Guiyang", "Guiyang"},
            {"昆明", "Kunming", "Куньмин", "Кунминг", "Kunming", "Kunming"},
            {"拉萨", "Lhasa", "Лхаса", "Лхаса", "Lhasa", "Lhasa"},
            {"西安", "Xi'an", "Сиань", "Сиан", "Xi'an", "Xi'an"},
            {"兰州", "Lanzhou", "Ланьчжоу", "Ланџоу", "Lanzhou", "Lanzhou"},
            {"西宁", "Xining", "Синин", "Сининг", "Xining", "Xining"},
            {"银川", "Yinchuan", "Иньчуань", "Јинчуан", "Yinchuan", "Yinchuan"},
            {"乌鲁木齐", "Urumqi", "Урумчи", "Урумћи", "Urumqi", "Ürümqi"},
            {"呼和浩特", "Hohhot", "Хух-Хото", "Хух Хото", "Hohhot", "Hohhot"},
    };

    /** 规范名 → 该语言的显示名；找不到（手动输入的自定义地名）原样返回 */
    public static String display(String name, String lang) {
        if (name == null) return "";
        int li = Lang.idx(lang);
        if (li <= 0) return name;
        for (String[] r : ROWS) {
            if (r[0].equals(name)) return r[li];
        }
        return name;
    }

    /** 任意语言的地名（或中文名）→ 规范名；找不到返回 null */
    public static String canonical(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.length() == 0) return null;
        String low = s.toLowerCase(java.util.Locale.ROOT);
        for (String[] r : ROWS) {
            for (int i = 0; i < r.length; i++) {
                if (i == 0 ? r[0].equals(s) : r[i].equalsIgnoreCase(s)) return r[0];
            }
        }
        return null;
    }
}
