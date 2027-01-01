# 常见电视速查：品牌 · 型号 · SoC · Android 版本

> **这是公开资料 / 社区报告的汇编，不是本仓库的实测结果。**
> 全表只有 **乐视 X3-40** 一行是本仓库真实装过、跑过的（见 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md)）；其余行都**没有**在本仓库的 4 个实测环境里验证过，只能当作「这台电视大概是哪一类」的线索。
> 实测结果、每个 Android 版本能做什么，永远以 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) 为准。
>
> **本表只是辅助查找表**：本项目的坐标是 **SoC 族 × Android 版本**（见 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md)），这张表只负责把背贴型号翻译成这两个值。普通用户查完坐标后下载通用 APK 走 U 盘安装即可，见 [USB_INSTALL.md](USB_INSTALL.md)。

## 为什么需要这张表

旧电视（2013–2018）的 SoC 高度集中在 MStar / Amlogic / MediaTek / 海思这几家，**同一个 SoC 经常被多个品牌、多个价位段同时采用**（比如 MStar 6A918 同时出现在乐视、小米、松下、TCL 上）。但同一颗 SoC 不代表同一套固件：Android 小版本、系统「屏保 / Daydream」入口、`service call dreams` 权限、有没有 root，都是厂商 ROM 决定的。

所以用法是：**查表得到「SoC 族 + Android 版本」→ 对照实测表判断像哪一类 → 用 U 盘装通用 APK（或再用 adb 读电视自己的真实值确认）。**

## 1. 怎么用（3 步）

1. 按电视背贴的**完整型号**（不是系列名）在下面的表里找一行。同一系列不同尺寸 / 年份可能是不同 SoC（例如小米电视 3S 48 英寸是 MStar 6A908，55 英寸是 Amlogic T968）。
2. 记下 **SoC 族** 和 **Android 版本**，去 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) 看同族 / 同版本那一行是怎么实测的。
3. 普通用户：把通用 APK 拷进 U 盘安装，见 [USB_INSTALL.md](USB_INSTALL.md)；有 adb 时也可以读出这台电视自己的值（见第 5 节），**以设备输出为准**。表里的「出厂 Android」可能被厂商 OTA 升级过，也可能因地区 / 批次不同。

硬性门槛（来自 APK 的 `minSdk`）：**Android 4.2（API 17）以下装不上**。表里 Android 4.1 的机型已标 ❌。Android 4.2+ 只说明「能装」，能不能进屏保、磁贴 1 是否可用、能否免 root，见实测表。

## 2. 主表（按品牌，2013–2018 为主）

| 品牌 | 型号（年份） | SoC | 出厂 / 官方 Android | 备注 | 来源 |
|---|---|---|---|---|---|
| 乐视 | 超级电视 X60（2013） | 高通骁龙 S4 Prime（Krait 四核 1.7GHz，Adreno 320） | **Android 4.1**（LetvUI 2.0） | ❌ 低于 `minSdk 17`，装不上 | [百度百科](https://baike.baidu.com/item/%e4%b9%90%e8%a7%86tv%c2%b7%e8%b6%85%e7%ba%a7%e7%94%b5%e8%a7%86x60/13215069) |
| 乐视 | X50 Air（2014） | MStar 6A918 | Android 4.3（LetvUI 3.0） | 未实测 | [ePrice](https://www.eprice.com.hk/tech/talk/1142/3125/1) |
| 乐视 | **X3-40 / 超3 X40（2015）** | **MStar Napoli** | **Android 4.3（API 18）** | ✅ **本仓库唯一真机实测**（有 SuperSU root） | [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) |
| 乐视 | 超3 X55（2015） | MStar 6A928（Cortex-A17 四核 1.4GHz，Mali-T760 MP4） | Android 5.0（EUI） | 未实测 | [天极](https://wap.yesky.com/product/product/958/958217/param.shtml) |
| 乐视 | 超4 X50（2016） | MStar 6A938（A72×2 + A53×2，Mali-T820 MP3） | Android 6.0（EUI 5.8） | 未实测 | [天极](https://wap.yesky.com/product/product/980/980178/param.shtml) |
| 乐视 | 超4 X55（2016） | MStar 6A938 | Android 6.0（EUI 5.8） | 未实测 | [天极](https://wap.yesky.com/product/product/986/986336/) |
| 小米 | 电视2 49 英寸（2014） | MStar 6A918（Cortex-A9 四核 1.5GHz，Mali-450 MP4） | Android 4.3 | 有资料写 4.4，以实机 `getprop` 为准 | [天极](https://wap.yesky.com/product/product/883/883843/param.shtml) |
| 小米 | 电视2 40 英寸 L40M2-AA（2015） | MStar 6A908（Cortex-A9 四核 1.45GHz） | Android 4.4（MIUI TV） | 未实测 | [百度百科](https://baike.baidu.com/item/%E5%B0%8F%E7%B1%B3L40M2-AA/19613952) |
| 小米 | 电视3 55 英寸（2015） | MStar 6A928 | Android 4.4（MIUI TV） | 未实测 | [ZOL 对比](https://wap.zol.com.cn/pk/400321_1102665.html) |
| 小米 | 电视3S 48 英寸（2016） | MStar 6A908（1GB/8GB） | Android 4.4（用户机 `getprop` 为 4.4.4） | 未实测 | [天极](https://wap.yesky.com/product/pk_994963_978738.shtml)、[ZNDS 用户帖](https://www.znds.com/archiver/tid-1260496.html) |
| 小米 | 电视3S 55 英寸（2016） | Amlogic T968（Cortex-A53 四核 1.8GHz，Mali-T830 MP2） | 参数页只写 PatchWall / MIUI TV，**Android 版本未标注** | 官网只写「Amlogic 64 位旗舰处理器」；社区有 Android 5.1 的说法，未证实 | [小米官网](https://www.mi.com/mitv3s/55/perfor)、[天极](https://interface.product.yesky.com/front/compare/productcompare.do?productids=1018751,994963&siteinfoid=1) |
| 小米 | 电视4A 32 英寸（`matrix`，2017） | Amlogic S905X | Android 6.0.1 | 海外版同尺寸为 Amlogic A53×4 + Mali-450 MP3，出厂 Android 6.0，后 OTA 到 Android TV 9 | [mi-tv4a-leanback-firmware](https://github.com/Kzs-HAOS/mi-tv4a-leanback-firmware)、[小米印度规格](https://www.mi.com/in/mi-led-smart-tv-4a-32/specs)、[FoneArena](https://www.fonearena.com/blog/290392/xiaomi-mi-tv-4a-pro-mi-tv-4c-pro-android-pie-mi-tv-4a.html/amp) |
| 小米 | 电视4A 43 / 49 / 55 / 65 英寸（2017） | Amlogic T962（Cortex-A53 四核 1.5GHz，Mali-450 MP5） | Android 6.0（PatchWall） | 以 55 英寸参数为例；43 英寸官网只写「四核 A53 1.5GHz + Mali-450」 | [ZNDS](https://www.znds.com/k-view-672.html)、[小米官网 4A 43](https://www.mi.com/mitv4A/43/specs?type=43) |
| 小米 | 电视4 55 英寸（2017） | Amlogic T968 | 参数页只写 Android，**版本未标注** | 未实测 | [沙发网](http://www.shafa.com/product/tv/zSuFS8Nt5eGny29h/params.html) |
| TCL | Q55H9700（2014） | MStar 6A928 | Android 4.2 | ZOL 参数页 CPU 栏同时写了 6A928 和 A9/A17，互相矛盾；按页面原文记录 | [ZOL 对比](https://detail.zol.com.cn/ProductComp_param_393636-405161.html) |
| TCL | XESS X1（2016） | MStar 6A938 | Android 6.0（TV+OS 3.0） | 未实测 | [PConline](https://tv.pconline.com.cn/850/8507241_3.html) |
| TCL | P6（2017） | MStar 6A838（页面写 `Mstar838C`，四核 1.6GHz，Mali-T720） | Android 6.0（TV+OS 3.0） | 1.5GB / 8GB | [天极对比](https://pinterface.yesky.com/front/compare/productcompare.do?productids=990043,1022808&siteinfoid=1) |
| TCL | S4 Fire TV Edition（AFTMD002，海外） | Amlogic T950D4（Cortex-A35×4 2GHz，Mali-G31 MP2） | Fire OS 7（Android 9 / API 28） | 非标准 Android TV，Google 服务与屏保入口可能不同 | [Amazon 开发者文档](https://developer.amazon.com/docs/device-specs/device-specifications-fire-tv-edition-smart-tv-na.html) |
| 海信 | LED55EC760UC（2015） | 海思 Hi3751 系列（参数页**未写型号**；Cortex-A53 四核 1.2GHz，Mali-450） | Android 4.4.2（VIDAA3） | SoC 具体型号未知 | [ZOL](https://tv.zol.com.cn/549/5496550_all.html)、[PChome](http://product.pchome.net/digital_tv/param/517061.html) |
| 海信 | 老款 VIDAA_TV（Hi3751V620，零售型号未确认） | 海思 Hi3751V620 | Android 5.1.1（API 22） | 用户机报告，无 root | [aerial-tv issue #808](https://github.com/pengchujin/aerial-tv/issues/808) |
| 海信 | 老款 VIDAA_TV（Hi3751V551） | 海思 Hi3751V551 | Android 5.1.1 | 用户机报告 | [yg-vodtv](https://github.com/XACPPP/yg-vodtv) |
| 海信 | MU9600 天玑（2017） | MStar MSD938（6A938） | VIDAA（基于 Android，**版本未标注**） | 未实测 | [百度百科](https://baike.baidu.com/item/%E6%B5%B7%E4%BF%A1%E5%A4%A9%E7%8E%91/20849225) |
| 创维 | S9300（55 / 65，2015） | MStar MSD6A928（Cortex-A17 四核 1.8GHz，Mali-T760） | 酷开 5.0（基于 Android，**版本未标注**） | 2.5GB / 16GB | [百度百科](https://baike.baidu.com/item/%E5%88%9B%E7%BB%B4S9300/18700336)、[PConline](https://tv.pconline.com.cn/725/7259570.html) |
| 创维 | 55G7200（2015） | 海思 Hi3751V600 | Android 5.0（API 21），酷开 6.2 | 社区实测记录（`getprop` 读到 5.0 / 21） | [skyworth-55g7200-debloat](https://github.com/Sisyphus1727/skyworth-55g7200-debloat) |
| 酷开 | U50（2015） | MStar 6A828（Cortex-A53 四核，Mali-450×6） | 酷开 5.0（底层**版本未标注**） | SoC 来自 2016 年芯片盘点文章；参数页只写 A53 四核 | [PConline](https://g.pconline.com.cn/product/lcd_tv/pk_604067_1061471.html)、[搜狐](https://m.sohu.com/a/57710872_116165) |
| 长虹 | 55Q3T / 60Q3T（2016） | MediaTek MT5891（**推断**：官方写 Cortex-A53 四核 + Mali-T860，未标 SoC 型号） | Android 5.1（虹领金） | 43–70 英寸全系；内存参数各页不一致 | [长虹官网 60Q3T](https://b2b.changhong.com/AgentProducts/details/260844)、[沙发网](http://www.shafa.com/product/tv/z1NTXYscAHaKx8DG/params.html)、[ZOL](https://tv.zol.com.cn/669/6699997_param.html) |
| 长虹 | 55Q3A（2016） | MediaTek MT5891（**推断**：官网写 64 位 4 核 + 双核 T860） | Android 5.1 | OLED 曲面 | [长虹官网](https://b2b.changhong.com/ProductCenter/NewDetails/261046) |
| 长虹 | 55Q2F（2015） | **未标注**（四核） | Android 4.4 | SoC 型号未知 | [天极](https://wap.yesky.com/product/product/951/951955/param.shtml) |
| 康佳 | KKTV LED55K60U（2014） | **未标注型号**（4 核 CPU + 4 核 Mali-450；与 MStar 6A918 同级） | Android 4.2 | SoC 未知 | [ZOL](https://tv.zol.com.cn/462/4624570_all.html)、[沙发网](http://www.shafa.com/product/tv/y8yzChL6T52fNc8b/params.html) |
| 康佳 | LED50M2600B（2015） | **未标注**（四核） | Android 4.4 | SoC 型号未知 | [PChome](https://product.pchome.net/digital_tv/param/381731.html) |
| 康佳 | 2015 款（零售型号未确认） | MStar 6A918 | Android 4.3 | 用户机报告，厂商魔改固件 | [NativeWasmTv issue #1](https://github.com/buhanzhe/NativeWasmTv/issues/1) |
| 飞利浦 | 55PUK7100/12（2015） | Marvell（QV151E 平台） | Android TV 5.1.1 | 用户机报告；固件自报 `49PUK7150/12`，背贴型号才是准的 | [cleanyourtv 设备记录](https://github.com/Gathin23/cleanyourtv/blob/main/docs/devices/philips-55puk7100.md) |
| 飞利浦 | 55PUS7101/12（2016） | 四核（**型号未标注**） | Android TV 6.0（Marshmallow） | | [Philips 对比页](https://www.philips.es/etc/philips/b2c/compareproducts.html?locale=es_ES&catalog=CONSUMER&ctn=55PUS7181/12,55PUS7101/12)、[AVCesar](https://www.avcesar.com/tv-led-ultra-hd-philips-pus7101-19084) |
| 飞利浦 | 49PUS6561/12、55PUS6581/12（2016） | MediaTek MT5890 | Android TV 8.0（社区机**当前**版本，多为 OTA 后） | | [cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 飞利浦 | 55POS9002/12（2017） | MediaTek MT5891 | Android TV 8.0（社区机当前版本） | OLED | [cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 飞利浦 | 55PUF6092/T3（2018，中国） | **未标注**（参数页 CPU 栏写 Cortex A73，疑似错填） | Android 4.4 | SoC 未知 | [天极对比](http://interface.product.yesky.com/front/compare/productcompare.do?productids=1040632,1012268&siteinfoid=1) |
| 索尼 | KD-55X8500C / KD-55X8509C（2015） | MediaTek（SVP-DTV15 平台，型号未细分） | Android TV 5.0（出厂）→ 社区机已升 Android TV 7.0 | | [Sony 规格](https://www.sony.co.in/electronics/support/televisions-projectors-lcd-tvs-android-/kd-49x8500c/specifications)、[cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 索尼 | KD-55X9300D（2016，日版 KJ-55X9300D） | MediaTek MT5890 | Android TV 6.0 → 社区机 7.0 | | [cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 索尼 | KD-55X9000E（2017） | MediaTek MT5891（Cortex-A53 四核，Mali-T860 MP2） | Android TV 7.0 → 社区机 9.0 | | [cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md)、[GFXBench](https://gfxbench.com/device.jsp?benchmark=gfx40&os=Android&api=gl&D=Sony%20Bravia%204K%20GB&testgroup=info) |
| 索尼 | KD-55X9500G（2019） | MediaTek MT5893 | Android TV 9.0 → 官方升级 Android 10 | | [Sony 中国升级通知](https://service.sony.com.cn/content/casch/download/firm/00002739.html)、[cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 索尼 | X9000H（2020，国行） | MediaTek MT5895 | Android 9（API 28）→ 社区机已升 Google TV 12 | | [aerial-tv issue #730](https://github.com/pengchujin/aerial-tv/issues/730)、[cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 索尼 | XR-X90J（2021） | MediaTek MT5895 | Google TV 12（社区机当前版本） | | [cleanyourtv 机型表](https://github.com/Gathin23/cleanyourtv/blob/main/README.nl.md) |
| 夏普 | LCD-50SU575A（2017） | 海思 Hi3751V500（双核 1.2GHz，六核 Mali-450） | Android 4.4 | | [PConline 对比](https://g.pconline.com.cn/product/lcd_tv/pk_604067_1061471.html) |
| 夏普 | 4T-M60Q6CA（中国） | CVTE / MStar（`mooney` 平台） | Android 6.0 | | [cleanyourtv 设备清单](https://github.com/Gathin23/cleanyourtv/blob/main/examples/README.md) |
| 松下 | TH-55CX500C（2015） | MStar 6A918 | Android 4.3 | | [PChome](https://article.pchome.net/content-1958534.html) |
| 雷鸟 FFalcon | r34a0（中国） | Amlogic T920（1GB） | Android 5.1.1 | | [cleanyourtv 设备清单](https://github.com/Gathin23/cleanyourtv/blob/main/examples/README.md) |
| PPTV | p34a4p（中国） | Amlogic（型号未标注） | Android 5.1.1（SDK 22） | | [cleanyourtv 设备清单](https://github.com/Gathin23/cleanyourtv/blob/main/examples/README.md) |
| Redmi | 电视（`MiTV-ANTL0`） | **未标注** | Android 5.1.1（**非 Android TV**，国内版） | | [cleanyourtv 设备清单](https://github.com/Gathin23/cleanyourtv/blob/main/examples/README.md) |

> 标注「**推断**」的 SoC 是按公开参数（核心数 + GPU）对照芯片规格推断的，官方页面没有写型号；标注「未标注」的是连推断都不够可靠。两者都不能当作实测。

## 3. 按 SoC 族速查（旧电视的「同代相似性」）

同一代 SoC 往往跨品牌出现在同一档位的电视上，这也是用户说的「旧电视 SoC 比较类似」的来源。但**同 SoC ≠ 同固件**，只能用来缩小范围。

| SoC 族 | 主要年份 | 常见出厂 Android | 代表机型（见上表） |
|---|---|---|---|
| MStar 6A908 | 2015 | 4.4 | 小米电视2 40、小米电视3S 48 |
| MStar 6A918 | 2014–2015 | 4.2–4.3 | 乐视 X50 Air、小米电视2 49、松下 TH-55CX500C、康佳 2015 款 |
| MStar 6A928 | 2015 | 4.2–5.0 | 乐视超3 X55、小米电视3、TCL Q55H9700、创维 S9300 |
| MStar 6A938 | 2016–2017 | 6.0 | 乐视超4、TCL XESS X1、海信 MU9600 天玑 |
| MStar 6A828 | 2015 | 酷开 5.0（底层未标注） | 酷开 U50 |
| Amlogic S905X | 2017 | 6.0.1 | 小米电视4A 32 |
| Amlogic T962 | 2017 | 6.0 | 小米电视4A 43–65 |
| Amlogic T968 | 2016–2017 | 5.x–6.x（多为 PatchWall / MIUI TV 封装，版本未标注） | 小米电视3S 55、小米电视4 55 |
| Amlogic T920 / T950D4 | 2015–2019 | 5.1.1 / Android 9（Fire OS 7） | 雷鸟 r34a0、TCL S4 Fire TV Edition |
| MediaTek MT5890 | 2015–2016 | 5.0–7.0（社区机多为 OTA 后版本） | 索尼 KD-55X9300D、飞利浦 49PUS6561 |
| MediaTek MT5891 | 2016–2017 | 7.0–9.0（多为 OTA 后版本） | 索尼 X9000E、飞利浦 55POS9002、长虹 Q3T / Q3A（推断） |
| MediaTek MT5893 / MT5895 | 2019–2022 | 9.0–12 | 索尼 X9500G / X9000H / XR-X90J |
| 海思 Hi3751（V500 / V551 / V600 / V620） | 2015–2017 | 4.4–7.0 | 海信 LED55EC760UC、海信老款 VIDAA_TV、创维 55G7200、夏普 LCD-50SU575A |
| 高通骁龙 S4 Prime | 2013 | 4.1 | 乐视超级电视 X60（❌ 低于 minSdk 17） |

## 4. 不是 Android 的电视（别把品牌名当系统）

| 品牌 / 系列 | 系统 | 说明 | 来源 |
|---|---|---|---|
| 三星 2015 年起智能电视（SUHD 等） | Tizen | 三星 2015 年全线智能电视改用 Tizen；更早的 Orsay 也不是 Android。**这个 APK 不适用** | [Samsung Newsroom](https://news.samsung.com/in/samsung-reinforces-tv-leadership-in-south-west-asia-with-suhd-tvs-curved-tvs-smart-tvs-powered-by-tizen-and-made-for-south-west-asia-televisions) |
| LG 2015 年 4K 系列 | webOS 2.0 | 2014 年起 webOS，更早是 NetCast，均非 Android | [LG 新闻室](https://www.lg.com/au/about-lg/press-and-media/technique-meets-technology-lg-reveals-next-generation-4k-ultra-hd-tv-line-up/) |
| 松下 2015 年欧洲 CX680 及以上 | Firefox OS（My Home Screen 2.0） | 同年松下部分入门机仍是旧自有系统，**也不是 Android** | [Digitalfernsehen](https://www.digitalfernsehen.de/news/technik/video/panasonic-firefox-os-nicht-auf-allen-neuen-smart-tvs-421331/) |

另外，北美 Roku 电视（Roku OS）、华为 / 荣耀智慧屏（HarmonyOS）等同样不是 Android，APK 不适用。同一个品牌在不同年份、不同地区可能换系统，**一定要看具体型号**，不要按品牌判断。

## 5. 读一台真实电视的型号与系统（adb）

```powershell
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'; $tv = '<电视IP>:5555'
& $adb connect $tv
& $adb -s $tv shell getprop ro.product.model
& $adb -s $tv shell getprop ro.product.device
& $adb -s $tv shell getprop ro.build.version.release
& $adb -s $tv shell getprop ro.build.version.sdk
& $adb -s $tv shell getprop ro.product.cpu.abi
& $adb -s $tv shell getprop ro.board.platform
& $adb -s $tv shell getprop ro.product.board
```

- `ro.build.version.sdk` 才是 APK 判断安装门槛用的值：`17` = Android 4.2，`18` = 4.3，`22` = 5.1，`23` = 6.0，`28` = 9，`31` = 12。
- `ro.board.platform` / `ro.product.board` 在不少旧电视上是空的或写厂商内部代号，**SoC 经常读不出来**；读不到就按表里的「来源」人工核对，不要猜。
- `ro.product.model` 可能与背贴型号不同（例如飞利浦 55PUK7100/12 的固件自报 49PUK7150/12），以背贴型号为准。

## 6. 给这张表补一台

欢迎 PR 补行，格式：品牌 | 型号（年份） | SoC | 出厂 Android | 备注 | 来源。要求：

- 写清**完整零售型号**（含地区后缀，如 `/12`、`/T3`），不要只写系列名；
- 来源优先：厂商官网 / 官方说明书 / 参数页 > 当年的评测 > 社区实测记录；同一机型来源矛盾时，两个都列出并说明；
- 有 `getprop` 实测的，直接贴 **API 级别、ABI、`ro.build.version.release`**，并注明是出厂还是 OTA 后；
- 没有来源的 SoC 宁可写「未标注」，不要填推测型号；推测请显式标「推断」并给出依据（核心数 + GPU）；
- 不要贴含 IP / 序列号 / 账号 / 日志原文的截图。

本表只解决「这台电视是什么」，**它能不能用本项目的 APK 仍以 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) 的实测为准**；安装流程见 [AGENT_INSTALL.md](AGENT_INSTALL.md)。
