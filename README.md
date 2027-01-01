# TV-screen-4-agent

向 Android 电视推送消息的 **Agent 屏保** 应用。

通过局域网 HTTP 推送文字 / 图片 / 幻灯片消息，屏保上以列表或全屏背景图展示，附带实时时钟、天气与扫码连接 QR。适合作为家庭信息屏、节日贺卡、公告板或 Agent 消息出口。

## 下载与安装（按 SoC 族 × Android 版本，不按品牌 / 型号）

**本项目的坐标是 SoC 族 × Android 版本。** 只有一个通用 APK（纯 Java、无 native 库、`minSdk 17` / `targetSdk 25`），所有 SoC 和 ABI 共用同一个文件：

**[下载 v1.2 AgentScreensaver.apk](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk)**（144353 字节，SHA-256 `CDA8D478858D1E76E89B51860CBE86CFBF5E4D84BC1F4557292431629E6A870B`）

| 坐标（SoC 族 × Android） | 常见代表（详见 [TV_MODELS.md](docs/TV_MODELS.md)） | 验证情况 |
|---|---|---|
| **MStar（晨星）Napoli · Android 4.3** | 乐视 X3-40 | ✅ 真机实测（需 root） |
| MStar 6A908 / 6A918 / 6A928 / 6A938 · Android 4.2–6.0 | 乐视超3 / 超4、小米电视2 / 3、TCL X1 等 | 按 Android 版本通用 · 未逐台验证 |
| Amlogic（S905X / T962 / T968 / T920）· Android 5.x–9 | 小米电视4A / 4、雷鸟 r34a0 等 | 按 Android 版本通用 · 未逐台验证 |
| MediaTek（MT5890 / 5891 / 5893 / 5895）· Android 5.0–12 | 索尼、飞利浦、长虹 | 按 Android 版本通用 · 未逐台验证 |
| HiSilicon（Hi3751V500 / 551 / 600 / 620）· Android 4.4–7.0 | 海信、创维、夏普 | 按 Android 版本通用 · 未逐台验证 |
| 其他 SoC（瑞芯微、全志、高通等）· Android 4.2+ | — | 按 Android 版本通用 · 未逐台验证 |

> Android 5.1.1 / 6.0 / 12 另在 x86 TV 模拟器上实测通过（5.1 / 6.0 为 root shell，12 免 root）；纯 Java 无 native 库，验证与 SoC 无关。**「未逐台验证」不等于不支持**——APK 按 Android 版本和 DreamService 框架工作，不按 SoC 分包。代码开源，个别型号遇到固件差异时，有 Agent 的用户可以读源码自己适配（见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) / [docs/AGENT_INSTALL.md](docs/AGENT_INSTALL.md)），也欢迎把适配 PR 回来。

**U 盘安装（这个项目最早的安装方式，乐视 X3-40 就是这么装的）**：把 APK 拷进 U 盘 → 插电视 → 用电视文件管理器安装 → 系统设置里选「Agent组合屏保」。查 SoC / Android 版本的步骤、U 盘安装细节见 **[docs/USB_INSTALL.md](docs/USB_INSTALL.md)**。

> **给 Agent**（坐标表覆盖不到时再走这条）：要替用户安装 / 更新，看 **[docs/AGENT_INSTALL.md](docs/AGENT_INSTALL.md)**——探测设备 → 选 root / 无 root 流程 → 权限被拒（ADB 未授权、SuperSU 弹窗、无 su、写设置被拒）时怎么办 → 验收清单。全流程排错见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md)。

## 支持的硬件

| 项目 | 说明 |
|---|---|
| 已验证设备 1 | Letv X3-40（乐视 X3-40 / 超3 X40） |
| 芯片平台 | MStar Napoli（MStar Semiconductor，晨星半导体） |
| CPU | ARMv7 四核，armeabi-v7a（纯 Java 实现，无 native 库，不依赖 ABI） |
| 内存 | 1.5 GB RAM（实测） |
| 系统 | Android 4.3（API 18） |
| 屏幕 | 1920×1080 @ 240 dpi |
| 已验证设备 2 | Android 12 TV 模拟器（`google_apis` x86_64，API 31，1920×1080；无 root）— 安装/启动/推送/屏保显示/开机自启均已实测（见下方「Android 12+」） |
| 已验证设备 3 | Android TV 模拟器（android-tv x86 系统镜像，API 22 = Android 5.1.1、API 23 = Android 6.0；**镜像 adbd 默认 root**，非无 root 真机）— 同一份 v1.2 APK 可安装/推送/进屏保/开机自启；非 root 的 5.1 上 `service call dreams 1` 被拒（`Access denied`） |
| 通用要求 | Android 4.2+（API 17+，`minSdk 17` / `targetSdk 25`），支持 DreamService 屏保框架；纯 Java、无 native 库，不限 CPU 架构与 SoC |
| root | **Android 4.x 电视需要 root**（安装走 `su -c 'pm install -r'`、开机自启、触发屏保走 `su`）；**Android 12 实测可免 root**：`adb install -r`、`am startservice`、`service call dreams 1/2` 都能直接工作（仅 API 31 模拟器实测，Android 7–11 未测）。Android 5.1 实测 uid 2000 调 `service call dreams 1` 会被拒（`Access denied`），所以 5.x 想「立即进屏保」仍需 root；磁贴 1「立即开始屏保」无 root 时打开系统设置页（见下） |
| 屏幕 / 芯片适配 | 界面密度按「屏幕短边 ÷ 720」统一换算（`UiCompat`），不依赖固件上报的 dpi |

> 其他 Android 电视只要满足「Android 4.2+、支持 DreamService」即可使用（未逐一验证）。**完整的 SoC – 安卓版本 – APK 支持列表见 [docs/SUPPORT_MATRIX.md](docs/SUPPORT_MATRIX.md)**（哪些真测过、哪些只是推断、每个版本能干什么都列了）。想按型号查「这台旧电视是什么 SoC、出厂 Android 几」：**[docs/TV_MODELS.md](docs/TV_MODELS.md)**（乐视、小米、TCL、海信、创维、长虹、康佳、飞利浦、索尼、夏普、松下等约 50 款，公开资料 / 社区报告汇编，**不是实测**）。Android 5.x / 6.0 / 12 及以上只在 TV 模拟器上验证过，**未在真实电视上实测**；不同厂商固件可能改掉系统「屏保」入口或限制 `service call dreams`，以实际输出为准。

### Android 12+（免 root）安装与启动

同一个 APK 同时支持老乐视（Android 4.3）、Android 5/6 和更高版本（`minSdk 17` / `targetSdk 25`，v1.1 起；v1.2 起 Android TV 5.x/6.x 的磁贴 1 兜底也可用）。

```bash
adb install -r build-out/AgentScreensaver.apk
adb shell am startservice -n com.agent.screensaver/.PushServerService   # v1.1 起 exported=true，shell 可直接拉起
adb shell am start -n com.agent.screensaver/.MainActivity
adb shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
adb shell settings put secure screensaver_enabled 1
adb shell service call dreams 1      # 立即进入屏保（Android 12 实测 shell 即可，无需 root）；停止用 dreams 2
curl http://<电视IP>:8899/status
```

- 无 root 时磁贴 1「立即开始屏保」无法强制启动屏保（普通应用没有 `WRITE_DREAM_STATE`，反射 `dream()` 抛 `SecurityException`，`su` 也不可用）→ 自动打开系统「屏保」设置页并提示选择「Agent组合屏保」；选中即预览，之后由系统自动启动。有 root 的旧电视仍走 `su -c 'service call dreams 1'` 兜底。Android TV 5.x/6.x 的系统设置没有独立的屏保页（v1.1 会 `ActivityNotFoundException`），v1.2 改为打开「显示」设置页（里面有 Daydream 磁贴）并提示「显示 → 屏保（Daydream）」。
- **Android 5.1 / 6.0 的实测范围**（见 [docs/SUPPORT_MATRIX.md](docs/SUPPORT_MATRIX.md)）：只测了 android-tv x86 模拟器（root shell）：可安装、可推送、屏保显示正常、可开机自启；但无 root（uid 2000）的 5.1 上 `service call dreams 1` 被拒（`Access denied`），所以**无 root 的 5/6 电视不能靠这条命令立即进屏保**，只能等系统自己触发或在系统设置里手动预览。Android 6.0 的非 root 未单独测；Android 7–11 未实测。
- 通知在 Android 8+ 走渠道 `push`；`logcat` 里 `E/PushSrv: setMode ...`（无 root 时反射改 appop 被拒）无害——底部横幅早已停用。

<p align="center">
  <img src="docs/hero_newyear.png" alt="屏保展示 2027 元旦贺卡（红色剪纸风）" width="100%">
</p>

## 特性

<div align="center">

| 磁贴式主界面 | 消息列表 + 背景图 |
|---|---|
| <img src="docs/main_ui_sm.png" width="100%"> | <img src="docs/dream_multi_sm.png" width="100%"> |

</div>

### 多图轮播

一条消息可携带 `slides` 数组（多张图片），屏保**选中该消息**后自动轮播，每 8s 切换一张（`interval` 可改），图片轮播会一直进行。若配了音频，音频轮播会在「轮播音频时长」到点后自动停止（默认 60s，App 磁贴 / `POST /audio_limit?sec=N` / 单条消息 `audioDuration` 毫秒均可设），图片继续轮播。音频只跟着「选中」走：选中带音消息时从头循环播放并开始计时，到点只停音频；换到别的消息或退出屏保即停音，再选回来会重新播放并重新计时。下图是同一消息轮播的三张 2027 元旦贺卡：

<div align="center">

| 中国红剪纸 | 国风水墨 | 现代霓虹 |
|---|---|---|
| <img src="docs/ny_s1_readme.png" width="100%"> | <img src="docs/ny_s2_readme.png" width="100%"> | <img src="docs/ny_s3_readme.png" width="100%"> |

</div>

### 主要能力

- **WP8 Metro 风格磁贴界面** — 3 列 × 3 行共 9 个彩色磁贴，DPAD 十字键导航，浮出 + 投影动画
- **Metro 实时磁贴 + 自动翻面** — 带背面的 6 个磁贴每 5s 轮流 3D 翻面：
  - 开始屏保：正面是实时时钟 + 日期，背面是「立即开始」说明
  - 消息容量：正面是 `2/30`，背面是最新两条消息
  - 地点：正面是地名，背面是天气详情（温度 / 天气 / 体感 / 更新时间）
  - 唤醒键：正面是键码，背面说明唤醒键的用途
  - 状态：正面是 IP 与队列，背面是 HTTP 接口清单（`GET /status`、`POST /push`、`POST /clear`、`GET /skill`）+ 扫码 QR + skill 地址
  - 熄屏延迟：正面是设定值，背面是距熄屏的剩余秒数（屏保计时中实时倒数）
- **多语言界面** — 中文 / English / Русский / Српски / Español / Deutsch 共 6 种语言：主界面、设置对话框、磁贴正反面、帮助与状态、屏保里的日期 / 星期 / 天气描述，以及省市地名（`PlaceNames`，78 个省市 × 6 种语言）全部本地化。在主界面点「界面语言」磁贴切换，或在屏保内直接按遥控器数字键 `1`–`6`
- **局域网 HTTP 推送** — 端口 `8899`，`curl` 一行命令推文字 / 颜色 / 图片 / 幻灯片 / 音频
- **UDP 自动发现** — 每 5s 广播一条 JSON（`type:"agentdream"`），局域网内任意设备自动发现
- **消息队列（FIFO）** — 默认 30 条，可设 1–200，超出丢最旧；列表纵向显示，自动 / 手动滚动
- **全屏背景图 / 多图轮播** — `image` 单图背景，`slides` 数组多图轮播（每图可选音频，音频时长可设、到点只停音频），`images` 批量图
- **自定义文字颜色** — 每条消息独立 `color`（`#RRGGBB`）
- **实时天气** — 右下角显示城市 · 天气 · 温度（Open-Meteo，纯 HTTP，10 分钟缓存）
- **时钟 + 日期 + 电视 IP** — 屏保右下角，日期后显示电视 IP 与扫码 QR
- **IR 唤醒键** — 一个「唤醒键」磁贴：未设置时直接按键捕获；已设置时弹窗选「重新设置 / 清除 / 取消」。设置后仅该键唤醒屏保；未设置时任意键唤醒
- **开机自启推送服务** — `PushServerService` 开机启动，无需手动拉起

## 快速开始

### 1. 构建 APK

```powershell
powershell -File build.ps1
# 产物：build-out/AgentScreensaver.apk
```

### 2. 安装

**Android 12 电视（免 root，实测于 API 31 模拟器；Android 7–11 未测）：**

```bash
adb connect <电视IP>:5555
adb install -r build-out/AgentScreensaver.apk
adb shell am startservice -n com.agent.screensaver/.PushServerService
adb shell am start -n com.agent.screensaver/.MainActivity
adb shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
adb shell settings put secure screensaver_enabled 1
adb shell service call dreams 1
curl http://<电视IP>:8899/status      # {"ok":true,"queue":N,...} 即服务正常
```

**老电视（Letv X3-40 / Android 4.3，需 root）：**

```bash
adb connect <电视IP>:5555
adb push build-out/AgentScreensaver.apk /data/local/tmp/AgentScreensaver.apk
adb shell su -c 'pm install -r /data/local/tmp/AgentScreensaver.apk'   # 期望输出 Success；勿用 adb install -r
adb shell su -c 'am startservice -n com.agent.screensaver/.PushServerService'
adb shell su -c 'am start -n com.agent.screensaver/.MainActivity'
curl http://<电视IP>:8899/status      # {"ok":true,"queue":N,...} 即服务正常
```

> 给自动化 agent 的完整操作手册（构建 → 安装 → 验证 → 按键注入 → 排错 → 误删恢复 → 回滚）见 **[docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md)**，安全红线见 **[AGENTS.md](AGENTS.md)**。
> 选机型 / 对版本：**[docs/SUPPORT_MATRIX.md](docs/SUPPORT_MATRIX.md)**（SoC – 安卓版本 – APK 实测支持列表）；按型号查芯片和 Android 版本：**[docs/TV_MODELS.md](docs/TV_MODELS.md)**（公开资料汇编，非实测）。

**Android 5.x / 6.0 电视（实测于 android-tv x86 模拟器，镜像默认 root shell）：**

```bash
adb install -r build-out/AgentScreensaver.apk
adb shell am startservice -n com.agent.screensaver/.PushServerService
adb shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
adb shell settings put secure screensaver_enabled 1
adb shell service call dreams 1     # 需要 root（或像模拟器那样 adbd 就是 root）；无 root 会被拒，见 SUPPORT_MATRIX
```

无 root 时磁贴 1 会打开系统「显示」设置页（里面有 Daydream）；系统没有 `su` 的 5/6 真机未实测。

### 3. 推送消息

```bash
# 纯文字（列表入队）
curl -X POST http://<电视IP>:8899/push -H "Content-Type: application/json" \
  -d '{"text":"你好"}'

# 自定义颜色
curl -X POST http://<电视IP>:8899/push -H "Content-Type: application/json" \
  -d '{"text":"橙色提醒","color":"#FF9800"}'

# 带背景图（image 为 base64 PNG/JPEG）
curl -X POST http://<电视IP>:8899/push -H "Content-Type: application/json" \
  --data-binary @msg_with_image.json

# 多图轮播（slides 数组）
curl -X POST http://<电视IP>:8899/push -H "Content-Type: application/json" \
  --data-binary @slides.json

# 查看状态 / 清空
curl http://<电视IP>:8899/status
curl -X POST http://<电视IP>:8899/clear
```

> 电视 IP 会变（DHCP）：以发现广播返回的 `host` 为准。广播 JSON 每 5s 更新，含 `push` / `status` / `skillUrl`。

## HTTP 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/push` | 追加一条消息（`title`/`text`/`image`/`slides`/`images`/`audio`/`color`/`duration`/`interval`/`audioDuration`） |
| POST | `/clear` | 清空整个消息队列 |
| GET/POST | `/limit` | 查询/设置消息上限（`max=1..200`，默认 30，FIFO 丢最旧） |
| GET/POST | `/audio_limit` | 查询/设置轮播音频时长（秒，`0..3600`，0 = 不限时，默认 60）：POST `?sec=N` 或 `{"sec":N}` |
| GET | `/status` | 查询队列大小 / 当前消息 / 唤醒键 / 上限 / 滚动速度 / 城市 / 轮播音频时长（`audioSec`） |
| GET | `/skill` | 返回本使用说明（`text/plain; charset=utf-8`，电视上可更新） |

### `/push` 请求体

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `title` | string | 否 | `"通知"` | 标题（列表模式下仅入队，不单独显示） |
| `text` | string | 否 | `""` | 主消息文本（支持 `\n` 换行，自动换行） |
| `image` | string | 否 | `""` | Base64 PNG/JPEG，作为屏保背景图（最后一条带图者生效） |
| `slides` | array | 否 | `[]` | 多图轮播，每项 `{image,audio}`；选中带图消息触发轮播 |
| `images` | array | 否 | `[]` | 批量图片（Base64 数组），等效多图轮播 |
| `audio` | string | 否 | `""` | 背景乐 / 幻灯片音频（Base64） |
| `color` | string | 否 | `""`（白） | 本条文字颜色（`#RRGGBB`），非法回退白 |
| `duration` | number | 否 | `0` | 已废弃（列表模式忽略） |
| `interval` | number | 否 | `8000` | 多图轮播切换间隔 ms |
| `audioDuration` | number | 否 | `0` | 本条轮播音频时长 ms（<=0 用全局 `/audio_limit` 的值）；到点只停音频，图片继续轮播 |

## 目录结构

```
AgentScreensaver-src/        # Android 源码（java + res + assets）
  java/com/agent/screensaver/
    MainActivity.java        # WP8 Metro 磁贴界面
    PushServerService.java   # HTTP/UDP 推送服务（8899）
    DreamSaver.java          # 屏保（DreamSaver）实现
    TileGridView.java        # GridView 子类（选中磁贴最上层）
    MsgStore.java            # 消息队列
    Settings.java            # 偏好设置（语言/上限/速度/地点/唤醒键/轮播音频时长）
    Lang.java                # 语言（zh/en/ru/sr/es/de）：切换、日期与天气描述的本地化
    PlaceNames.java          # 省市地名 6 语言对照（78 条）
    UiCompat.java            # 跨 SoC / 分辨率适配（UI 密度 = 短边 / 720）
build.ps1                    # 构建脚本（aapt + javac + d8 + apk 打包）
build-out/AgentScreensaver.apk   # 构建产物
AGENTS.md                    # 给自动化 agent 的操作须知与安全红线
docs/AGENT_RUNBOOK.md        # agent 自助运行手册：构建 / 安装 / 验证 / 排错 / 回滚
docs/                        # 截图 / 素材
```

## 局域网自动发现

`PushServerService` 开 **UDP 8899** 套接字（与 TCP HTTP 8899 并存）：

- 每 5s 广播一条 JSON 到 `255.255.255.255:8899` 与子网定向广播。
- 收到含 `discover` / `agentdream` 的包 → 单播应答。

```json
{"type":"agentdream","v":1,"name":"Agent屏保","host":"192.168.1.37","port":8899,
 "push":"http://192.168.1.37:8899/push","status":"http://192.168.1.37:8899/status",
 "skillUrl":"http://192.168.1.37:8899/skill",
 "city":"密云区","queue":2,"scrollSpeed":80,"ts":1798493670687}
```

监听示例（Windows PowerShell）：

```powershell
$u = New-Object System.Net.Sockets.UdpClient 8899
$ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
while ($true) { $b = $u.Receive([ref]$ep); [Text.Encoding]::UTF8.GetString($b) }
```

## 许可

[MIT](https://github.com/the-shop/mitnc) — © 2026 WalkyL
