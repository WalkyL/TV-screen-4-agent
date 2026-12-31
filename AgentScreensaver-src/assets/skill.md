---
name: tv-push
description: 推送到乐视电视屏保（AgentScreensaver PushServerService，端口 8899）。需要向电视屏保显示文字/图片消息（列表显示 + 天气 + 自定义颜色 + 上下滚动）、查询/清空屏保内容、或设置 IR 唤醒键时使用。
---

# TV 屏保推送（乐视 X3-4011c / 192.168.1.37）

> 💡 **电视 IP 会变（DHCP）**：本机地址以**发现广播返回的 `host`/`push`/`skillUrl` 为准**（服务每 5s 用当前 IP 重新广播，换地址后自动更新）。下文示例中的 `192.168.1.37` 仅作占位，请替换为广播 `host`。
>
> 📱 **手机 agent 扫码连接**：屏保右下角日期后显示**电视 IP** + **小 QR 码**（编码 `http://<ip>:8899/skill`）。用手机相机/扫码 app 扫 QR → 打开该 URL 即得本 skill 全文（含全部端点），无需预知 IP。

推送服务运行在电视 `192.168.1.37:8899`，由 `com.agent.screensaver/.PushServerService` 提供。

## 端点

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/push` | **追加**一条消息到队列（JSON body；`color` 可自定义文字颜色） |
| POST | `/clear` | 清空整个消息队列 |
| GET/POST | `/limit` | 查询/设置消息上限（`max=1..200`，默认 **30**，FIFO 丢最旧） |
| GET/POST | `/audio_limit` | 查询/设置**轮播音频时长**（秒，`0..3600`，0=不限时，默认 **60**）：POST `?sec=N` 或 `{"sec":N}`；到点只停音频，图片继续轮播 |
| GET  | `/status` | 查询队列大小 / 当前消息 / 唤醒键（`wakeKey`）/ 上限（`max`）/ 滚动速度（`scrollSpeed`）/ 城市（`city`）/ 轮播音频时长（`audioSec`）/ 是否在播放 MP3（`playing`） |
| GET/POST | `/audio` | **图+MP3 播放**：POST `{"url":"http(s)://...mp3"}` 或 `{"b64":"<base64 MP3>"}` 播放（`loop`:true 循环）；POST `{"action":"stop"}` 停止；GET 查询 `{"playing":bool}` |
| GET  | `/skill` | 返回本 **skill 全文**（`text/plain; charset=utf-8`，电视上可更新，见「局域网自动发现」） |

## `/push` 请求体（JSON）

**精确格式**：`{"title":"...","text":"...","image":"<base64>","images":["<base64>",...],"audio":"<MP3 URL 或 base64>","slides":[{"image":"<base64>","audio":"<MP3>"}],"interval":8000,"loop":true,"color":"#RRGGBB","duration":8000}`（全部字段可选）。

| 字段 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `title` | string | 否 | `"通知"` | 标题（列表模式下仅入队，不单独显示） |
| `text` | string | 否 | `""` | 主消息文本（大字，**支持真实 `\n` 换行**，自动换行） |
| `image` | string | 否 | `""` | **Base64 编码的 PNG/JPEG**，作为屏保**背景图**；空串则无背景（**最后一条带图者**生效） |
| `images` | string[] | 否 | `[]` | **多图轮播（模式A 幻灯片）**：base64 图数组，每 `interval` ms 切换一张作背景；**最后一条带图者**生效 |
| `audio` | string | 否 | `""` | **模式A 背景乐**：`http(s)://...` URL、电视本地文件路径、或 **Base64 音频**（MP3 最稳；系统支持的 AAC/M4A/FLAC/OGG/WAV/MIDI 等也可，实测 MIDI 可播）；与 `images` 一起用时**只在屏保里高亮这条消息时才播**（`loop` 控制循环；推送本身不播音） |
| `slides` | object[] | 否 | `[]` | **模式B：每张图各自的音频**：`[{"image":"<base64>","audio":"<MP3>"},...]`；**图切换时换音**（显示该图播其音频，切走即停） |
| `interval` | number | 否 | `8000` | 多图轮播切换间隔 ms（≥500） |
| `audioDuration` | number | 否 | `0` | 本条轮播**音频**时长 ms（`>0` 时覆盖全局 `/audio_limit` 的值）；到点只停音频，图片继续轮播 |
| `loop` | boolean | 否 | `true` | `audio`（模式A 背景乐）是否**循环**；`false` 播一次即止 |
| `color` | string | 否 | `""`（白色） | 本条**文字颜色**，如 `"#FF9800"`/`"#00BCD4"`；非法值回退白色 |
| `duration` | number | 否 | `0` | 已废弃（列表模式忽略；所有消息同屏纵向排列） |

> ⚠️ `image`/`images`/`slides[i].image` 是 **Base64 字符串**（`MsgStore` 存 `image_b64`），`DreamSaver` 用 `BitmapFactory.decodeByteArray` 解码。
> ⚠️ **配对**：图+音在**同一条 `/push` 消息里**配对——模式A（`images`+`audio`）一套图 + 一段背景乐（循环）；模式B（`slides`）每张图各自的音频（图切换换音）。两者都让「最后一条带图消息」成为当前幻灯片。
> ⚠️ `audio`/`slides[i].audio` 是音频的 http URL、本地文件路径、或 Base64（**MP3 最稳**；AAC/M4A、FLAC、OGG Vorbis、WAV、MIDI 等系统解码器支持的也可以——MIDI 走 Sonivox 合成器，实测能播）；base64 解码到缓存文件再播（`MediaPlayer`，流式支持 http；扩展名固定 `.mp3`，按内容识别）。**只有屏保里高亮（选中）该消息才出声**：选中即播（模式A 从头循环、模式B 播当前张），到 `audioDuration`/全局「轮播音频时长」后只停音频；换到别的消息或退出屏保即停音。`POST /audio {"action":"stop"}` 立即停止。
> ⚠️ JSON 里的换行用**真实 `\n`**（`[IO.File]::WriteAllText` 写文件），勿用 PowerShell 单引号里的 backtick-n（会成字面 `` `n ``）。

## 多图轮播 + 音频（图/音配对 + 遥控器操作）

- **配对**：图+音在**同一条 `/push` 消息**里配对——模式A（`images`+`audio`）一套图 + 一段背景乐（`audio` 循环，**选中（高亮）该消息时才开始从头循环播**并开始计时）；模式B（`slides`）每张图各自的音频（显示该图播其音频，切走即停）。**推送本身不播音**。
- **背景/轮播**：**最后一条带图消息**成为当前幻灯片；多图（`images` 或 `slides` 长度>1）则每 `interval` ms（默认 8000）切换一张作背景。
- **轮播音频时长**：选中轮播消息后，图片轮播**一直进行**；音频轮播播 `audioDuration`（ms）或全局「轮播音频时长」（默认 60s，`GET/POST /audio_limit?sec=N`，0=不限时）后自动停止，之后切图不再出声。换到另一条消息（非轮播消息或退出屏保）即停音；再选回该消息会**重新播放并重新计时**。
- **遥控器（屏保运行时）**：
  - **◀ ▶（DPAD_LEFT/RIGHT）**：手动切上一张/下一张幻灯片（多图时），并重置图片轮播间隔（音频时限不重置）；
  - **⏸ 暂停 / ▶ 播放（MEDIA_PAUSE/PLAY_PAUSE/PLAY）**：**切换暂停/恢复**当前音乐（背景乐 + 当前张音频），再按一次恢复；
  - **⏹ 停止（MEDIA_STOP）**：停止当前音乐；
  - **▲▼（DPAD_UP/DOWN）**：上下滚动消息；**OK/删除**：删除选中消息；**HOME/BACK**：退出屏保（**退出即自动停音乐**）；
  - **数字键 1–6**：直接切换界面语言（1 中文 / 2 English / 3 Русский / 4 Српски / 5 Español / 6 Deutsch），设置立即生效。

## 消息列表（当前模型）

- `/push` **追加**到队列（默认上限 **30 条**，超出**丢最旧** FIFO；上限可经 `POST /limit?max=N` 设置，范围 1–200，设置时立即裁剪现有队列）。
- 屏保**纵向列表**：所有消息按入队序显示，每条 = 内容（34sp 多行）+ 日期时间（`yyyy-MM-dd HH:mm` 19sp）；**非轮播**。
- **自动滚动**：内容超高时列表**慢速连续上滚**（默认 40px/s，可经「滚动速度设置」改 10–200，存 `scroll_speed`，`/status` 返回 `scrollSpeed`），滚到底暂停 5s 后回到顶部循环；**DPAD_UP/DOWN 手动滚动**（`scrollBy(±260)`，手动后暂停自动 12s 再恢复）。
- `/status` 返回 `queue`（条数）+ `index`（当前索引，恒 0）+ 当前 `title/text` + `wakeKey`/`wakeKeyName` + `scrollSpeed` + `city`。
- `/clear` 清空整个队列。

## 天气（右下角，紧邻时钟）

- 显示 `<城市> · <天气中文> · <温度>°C`，如 `密云区 · 晴 · -5°C`；失败显示 `<城市> · --`。
- 数据源：`http://api.open-meteo.com/v1/forecast?latitude=<lat>&longitude=<lon>&current_weather=true`（**纯 HTTP**；电视 2013 OpenSSL 无法 TLS1.2 握手，HTTPS 会 `SSLProtocolException`）。
- 地点可经 App「地点设置」**省市/城市两级点选**（30 省级单位，北京含全部 16 区 + 密云/延庆/怀柔/平谷等），或「手动输入经纬度」填城市名（预设自动填坐标）/经纬度；存 `city`/`lat`/`lon` 偏好，`/status` 返回 `city`。默认北京 `39.9042,116.4074`；缓存 10 分钟（`WEATHER_TTL`）；每 60s `tick` 刷新。

## 内容限制（实测/代码分析）

| 维度 | 限制 | 说明 |
|---|---|---|
| `text` | 建议 ≤200 字符 | 多行自动换行；超长会超出屏幕（可上下滚动） |
| `image` | **建议原图 ≤1080p、文件 ≤1–2MB** | base64 后约 +33%；1920×1080 ARGB≈8.3MB 安全，超大图/超大 body 有 OOM 风险（电视仅 1.5GB RAM） |
| `audio` | **建议 ≤5MB、时长 ≤60s** | base64 后约 +33%；`MediaPlayer` 流式/缓存播放，超长持续占用播放器，新推送自动替换 |
| body 总大小 | **实践建议 ≤10MB**（无硬性上限） | `PushServerService` 按 `Content-Length` 分配 `byte[]`，无上限检查；超大体会 OOM |
| 队列上限 | **默认 30 条**（可设 1–200，`POST /limit?max=N`） | 超出**丢最旧**（FIFO）；设置时立即裁剪 |
| `color` | 任意 hex | `Color.parseColor`；非法回退白 |

## 示例

```bash
# 纯文字推送（追加到队列；UTF-8 中文，用 --data-binary @file 避免 PowerShell 编码问题）
echo '{"title":"天气","text":"北京 晴 22°C"}' > /tmp/p.json
curl -X POST http://192.168.1.37:8899/push --data-binary @/tmp/p.json

# 带自定义颜色
echo '{"text":"橙色提醒","color":"#FF9800"}' > /tmp/c.json
curl -X POST http://192.168.1.37:8899/push --data-binary @/tmp/c.json

# 多行（真实 \n，用 WriteAllText 写文件）
[IO.File]::WriteAllText("$env:TEMP\n.json", '{"text":"第一行`n第二行`n第三行"}', [Text.Encoding]::UTF8)
curl -X POST http://192.168.1.37:8899/push --data-binary @$env:TEMP\n.json

# 带背景图（图片 → base64 → JSON；追加）
base64 -w0 photo.png > /tmp/pb64
echo "{\"title\":\"相册\",\"text\":\"\",\"image\":\"$(cat /tmp/pb64)\"}" > /tmp/pimg.json
curl -X POST http://192.168.1.37:8899/push --data-binary @/tmp/pimg.json

# 图+MP3（图片+音频一起推：显示背景图 + 播放 MP3，收到即播一次）
base64 -w0 photo.png > /tmp/pb64
base64 -w0 song.mp3 > /tmp/ab64
echo "{\"title\":\"图音\",\"text\":\"看图听歌\",\"image\":\"$(cat /tmp/pb64)\",\"audio\":\"$(cat /tmp/ab64)\"}" > /tmp/pa.json
curl -X POST http://192.168.1.37:8899/push --data-binary @/tmp/pa.json
# 或 audio 用 http URL（电视直连同网段/公网）：
echo '{"text":"看图听歌","audio":"http://192.168.1.37:8899/..."}' > /tmp/pau.json
curl -X POST http://192.168.1.37:8899/push --data-binary @/tmp/pau.json
# 停止播放：curl -X POST http://192.168.1.37:8899/audio --data '{"action":"stop"}'

# 查询 / 清空
curl http://192.168.1.37:8899/status
curl -X POST http://192.168.1.37:8899/clear
```

## 响应

- `/push` 成功：`{"ok":true,"ts":<毫秒>,"queue":<条数>}`
- `/status`：`{"ok":true,"port":8899,"queue":<条数>,"index":0,"title":"...","text":"...","ts":<毫秒>,"wakeKey":<键码>,"wakeKeyName":"...","scrollSpeed":<40>,"city":"...","playing":<bool>,"time":<毫秒>}`
- `/clear` 成功：`{"ok":true,"queue":0}`
- 失败：`{"ok":false,"err":"..."}`

## 屏保显示逻辑

- 时间/日期**缩小放右下角**：`HH:mm` 30sp + `yyyy年M月d日 EEEE` 20sp。
- 消息占屏幕绝大多数空间：`ScrollView`（weight=1）内纵向列表（每条 = 34sp 内容 + 19sp 日期时间）。
- 天气在右下角紧邻时钟（见上）；背景图 = 最后一条带图消息。
- 推送只写 SharedPreferences（`msg`），屏保下次刷新即显示；`/status` 可确认队列。

## 设置界面（MainActivity，WP8 Metro 磁贴，2026-12-29 实测）

打开 App（launcher「Agent屏保」橙块）为 **Windows Phone 8 Metro 风格**：黑背景 + 3 列 × 3 行彩色磁贴（`GridView`，DPAD 十字导航，选中=浮出放大+灰色投影）+ 顶部状态行 + 底部提示。9 个磁贴：

| # | 磁贴（WP8 accent 色） | 功能 |
|---|---|---|
| 0 | **界面语言** #D24726 | 国旗列表选屏保显示语言（中/英/俄/塞/西/德） |
| 1 | **立即开始屏保** #68217A | 手动触发屏保：先试反射 `testDream()` / `dream()`（本机被拒：WRITE_DREAM_STATE 是 signature 权限），失败后走 su 兜底：`service call dreams 1`（**必须 root**；首次会弹 SuperSU 授权框，点「授权」；建议取消勾选「再次询问」=永久授权）。注：本机 Android 4.3 实测 `dreams 1` 即直接进屏保；不要先调 `dreams 3`（会 Nap→立刻醒，之后起不来）。新系统（Android 7+ 无 root）见文末「更高安卓版本」 |
| 2 | **消息容量** #1BA1E2 | 数字对话框设队列上限（1–200，默认 30），等价 `POST /limit?max=N`；**输入框易误加字符，需先清空再输** |
| 3 | **滚动速度** #00B294 | 数字对话框设自动滚动速度（10–200 px/s，默认 40），存 `scroll_speed`，`/status` 返回 `scrollSpeed` |
| 4 | **地点设置** #008A00 | **省市/城市两级点选**（见「天气」；选 北京 → 密云区 等），或「手动输入经纬度」按钮进旧式手输对话框 |
| 5 | **唤醒键** #E3008C | 见「IR 唤醒键」：未设置→直接进入 30 秒窗口按想用键；已设置→弹窗选「重新设置 / 清除 / 取消」 |
| 6 | **查看状态** #555555 | 弹「状态/使用说明」对话框（包名/IP/上限/速度/地点/唤醒键 + 队列消息列表 + curl 推送方法 + 自动发现说明） |
| 7 | **熄屏延迟** #825A2C | 数字对话框设屏保显示 N 分钟后自动熄屏（1–120 分钟） |
| 8 | **轮播音频** #0063B1 | 数字对话框设轮播音频时长（秒，0–3600，0=不限时，默认 60）；到点只停音频，图片继续轮播 |

> ⚠️ App 内注入输入（`input keyevent`）**必须 `su -c`**（shell uid=2000 被拒）；**勿按 BACK**（会退出 MainActivity）；`input text` 不能打中文；触摸 `input tap` 也可靠。

## 局域网自动发现（UDP 8899，2026-12-29 实测）

服务启动后，`PushServerService` 开一个 **UDP 8899** 套接字（与 TCP HTTP 8899 并存，不冲突）：

- **每 5s 广播**一条 JSON 到 `255.255.255.255:8899` 和子网定向广播 `<subnet>.255:8899`（如 `192.168.1.255:8899`），供局域网其他机器被动发现。
- **on-demand 应答**：收到含 `discover`/`agentdream` 的 UDP 包 → 单播回一条同样的 JSON。
- 广播 JSON（`type:"agentdream"`）：

```json
{"type":"agentdream","v":1,"name":"Agent屏保","host":"192.168.1.37","port":8899,
 "push":"http://192.168.1.37:8899/push","status":"http://192.168.1.37:8899/status",
 "skillUrl":"http://192.168.1.37:8899/skill",
 "city":"密云区","queue":2,"scrollSpeed":80,"ts":1798493670687}
```

| 字段 | 说明 |
|---|---|
| `type` | 恒 `agentdream`（识别魔数） |
| `name` | `Agent屏保` |
| `host`/`port` | 服务 IP / TCP 端口（8899） |
| `push`/`status` | 便捷 HTTP URL |
| `skillUrl` | 完整 skill（使用说明）URL：GET 即得本 skill 全文 |
| `city`/`queue`/`scrollSpeed` | 实时状态（城市/队列条数/滚动速度） |
| `ts` | 广播毫秒时间戳 |

> ℹ️ **电视地址会变（DHCP）**：广播里 `host`/`push`/`status`/`skillUrl` 都**每次用当前 IP 生成**，电视换地址后 5s 内广播自动更新；客户端以广播 `host` 为准。
>
> 📄 **skill 存放在电视上**（打包在 APK `assets/skill.md`），电脑关机不影响 `/skill`。**更新无需重装 APK**：`adb push skill.md /data/data/com.agent.screensaver/files/skill.md`（root）即优先返回外部副本；删除该文件回退 APK 内置版。skill 内容以 `/skill` 返回为准（含本 IP 提示的说明）。

**监听示例**（Windows PowerShell，绑 UDP 8899 收广播；无需 root/安装任何东西）：

```powershell
$u = New-Object System.Net.Sockets.UdpClient 8899
$ep = New-Object System.Net.IPEndPoint([System.Net.IPAddress]::Any, 0)
while ($true) { $b = $u.Receive([ref]$ep); [Text.Encoding]::UTF8.GetString($b) }  # 每 5s 一条
```

> ⚠️ 若收不到，检查 Windows 防火墙是否放行 UDP 8899 入站；`Receive` 的源地址 `192.168.1.37` 即电视。

## IR 唤醒键（2026-12-29 实测）
- **设置入口**：打开 App（launcher「Agent屏保」橙块）→ 点「唤醒键」→ 未设置时直接进入（已设置则弹窗选「重新设置」）→ **30 秒窗口**按遥控器上想用的键 → 程序记录该键码（存 `msg` 偏好 `wake_key`），**IR 发送器发送此键即可唤醒屏保**。
- 设置后屏保**仅该键唤醒**（其余键忽略：`key X != wakeKey N -> 仅滚动不唤醒`）；上下键始终滚动；HOME/BACK 放行退出。
- 「唤醒键」磁贴弹窗里点「清除」可清除（恢复任意键唤醒）；未设置时任意键唤醒。
- `/status` 返回 `wakeKey`（键码）/`wakeKeyName`（中文名），如 `wakeKey:8, wakeKeyName:"1"`。
- **⚠️ 测试注入键必须 `su -c 'input keyevent <code>'`**（shell uid=2000 跨 uid 注入被拒）；**切勿发 POWER(26)**（会把电视切到待机，需 WOL/手动开机）。

## 备注

- 推送服务绑 TCP 8899（HTTP）；**发现广播同号 UDP 8899**（协议不同不冲突）；`screenflyter` 的 PushServerService **不能**同时绑 TCP 8899（端口冲突）。
- 若重启后服务未运行（`/status` 无响应）：`adb shell su -c 'am startservice -n com.agent.screensaver/.PushServerService'`（本机 **必须 root**；shell uid=2000 会被 `user=-2` 拒绝）。新系统（Android 7+ / v1.1）shell 可直接 `adb shell am startservice ...`，见文末。
- 屏保组件：`com.agent.screensaver/.DreamSaver`；触发：`su -c 'service call dreams 1'`（IDreamManager.dream()，需 WRITE_DREAM_STATE → 本机必须 root；实测直接进入屏保）；停止：`su -c 'service call dreams 2'`。⚠️ 不要调 `dreams 3`：本机固件上它是 Nap → 立刻醒，紧接着调 `dreams 1` 起不了屏保（实测）。Android 12 上 shell 直接 `service call dreams 1/2` 即可，无需 root（见文末）。
- 中文推送：Windows PowerShell 用 `curl.exe --data-binary @file`（UTF-8 字节），别用 `Invoke-WebRequest`。
- 安装更新：`adb push` 到 `/data/local/tmp/` + `su -c 'pm install -r'`（**勿用 `adb install -r`**，会 Killed 不更新）。

## 更高安卓版本（Android 7+ / Android 12，v1.1 起）

- 同一个 APK（`minSdk 17` / `targetSdk 25`）同时装老乐视和 Android 12 电视，**新系统不需要 root**（在 Android 12 TV 模拟器 / API 31 上实测）。
- 安装更新：`adb install -r AgentScreensaver.apk`（新系统可正常流式安装；只有乐视 4.3 才 Killed、需 `su -c 'pm install -r'`）。
- 拉起服务 / 界面（shell 直接跑，不用 `su`）：`adb shell am startservice -n com.agent.screensaver/.PushServerService`；`adb shell am start -n com.agent.screensaver/.MainActivity`（v1.1 起 `PushServerService` 为 `exported="true"`，v1.0 会 Permission Denial）。
- 设为系统屏保：`adb shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver`，`settings put secure screensaver_enabled 1`；立即进入：`adb shell service call dreams 1`；停止：`adb shell service call dreams 2`（Android 12 上 shell uid 2000 即可调用，无需 root）。
- 磁贴 1「立即开始屏保」：Android 5+ 普通应用没有 `WRITE_DREAM_STATE`，无 root 时反射 `dream()` 抛 `SecurityException`、`su` 也不可用 → 自动打开系统「屏保」设置页并提示选择「Agent组合屏保」（选中即预览）。有 root 的旧电视仍走 `su -c 'service call dreams 1'` 兜底。
- 通知：Android 8+ 走通知渠道 `push`（Android 12 已验证）。`logcat` 里 `I/PushSrv: setMode not allowed (harmless...)`（无 root 时反射改 appop 被拒）无害，底部横幅早已停用。
