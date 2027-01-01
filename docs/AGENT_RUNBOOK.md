# Agent 自助运行手册：构建 · 安装 · 验证 · 排错

> 读者：没有人工在场、只有本仓库 + 一台 Android 电视（能 ADB 连上）的 agent。
> 本手册的命令都已在 **Letv X3-40 / Android 4.3（API 18，有 root）** 上实测；**Android 12（API 31）TV 模拟器（无 root）** 也已实测一条免 root 路径，见 §11。其他设备/固件以实际输出为准。
>
> **先判断电视是哪一代**：`adb shell getprop ro.build.version.sdk` → `18` 左右的老电视走 §3–§6（全走 `su`）；`≥ 26`（如 Android 12 = 31）走 §11（免 root）；`22/23`（Android 5.1 / 6.0，android-tv x86 模拟器）见 §12。
>
> **替用户安装 / 权限被拒（ADB 未授权、SuperSU 弹窗、无 su、写设置被拒）怎么办**：先看 [AGENT_INSTALL.md](AGENT_INSTALL.md)——里面有探测表、root / 无 root 两条流程、取权限的分支和验收清单。

---

## 0. 红线（先看）

| 禁止 | 原因 |
|---|---|
| `POST /clear`；屏保在前台时发 `CENTER(23)` / `DEL(67)` | 会删用户消息。**实测事故**：屏保在前台时发方向键+确认键删掉了一条消息，靠备份恢复 |
| 改 `lang`、`scroll_speed`、`audio_sec`、`sleep_min`、`city`、`wake_key`、队列上限/内容 | 都是用户设置。测试改过必须恢复原值（语言必须回到 `zh`） |
| 改系统 `screen_off_timeout` | 用户设为 `240000`（4 分钟） |
| `input keyevent 26`（POWER）、`reboot`、`svc power stayon true`（单独用） | 会让电视待机 / 改变屏幕常亮状态 |
| `pm uninstall` / `pm clear` / `adb uninstall` | 会清掉设置和消息队列 |
| `adb install -r` | 这台电视上会 `Killed`，不更新。必须 `su -c 'pm install -r'` |
| `uiautomator dump` | 会踢掉这台电视的 adb 连接 |
| 代用户发布任何内容到社交平台 | 用户自己发 |

**正确姿势**：操作前备份 `shared_prefs` → 只做必要操作 → 验证 → 把电视恢复成操作前的状态（屏保在跑就让它继续跑）→ 如实汇报。

---

## 1. 环境与已知事实

### 1.1 已验证设备

| 项 | 值 |
|---|---|
| 型号 | Letv X3-40（乐视超3 X40） |
| 系统 | Android 4.3 / API 18，MStar Napoli，ARMv7（armeabi-v7a），1920×1080 @ 240 dpi，1.5 GB RAM |
| root | 有 `su`（SuperSU；**首次**可能弹授权框，需在电视上点「允许」） |
| ADB | 网络调试已开：`192.168.1.37:5555`（DHCP，IP 可能变；以 `/status` 广播或 `adb devices` 为准） |
| 包名 | `com.agent.screensaver` |
| 入口 | `.MainActivity`（设置界面）、`.DreamSaver`（屏保，DreamService）、`.PushServerService`（HTTP 8899 推送服务） |
| 应用数据 | `/data/data/com.agent.screensaver/shared_prefs/settings.xml`、`msg.xml` |
| 已安装 APK | 路径以 `dumpsys package` 的 `codePath` 为准，形如 `/data/app/com.agent.screensaver-N.apk`（实测 N 在 1、2 之间轮换，**不要写死**） |
| 网络接口 | TCP 8899 = HTTP 推送（`/push` `/status` `/audio` `/clear` `/limit` `/audio_limit` `/skill`）；UDP 8899 = 发现广播 |
| 第二台已验证设备 | Android 12 TV 模拟器（AVD `agent_tv_api31`，google_apis x86_64，API 31，1920×1080，**无 root**，无 `su`）；同一个 APK（v1.2）装得上、跑得通，见 §11。真实 Android 12+ 电视尚未实测 |
| 第三台已验证设备 | Android TV 模拟器（android-tv x86 系统镜像，1920×1080，**镜像 adbd 默认 root**）：AVD `agent_tv_api22`（Android 5.1.1 / API 22）和 `agent_tv_api23`（Android 6.0 / API 23）；同一个 APK（v1.2）可安装/推送/进屏保/开机自启，但无 root 的 uid 2000 调 `service call dreams 1` 被拒，见 §12。真实 Android 5/6 电视尚未实测 |

### 1.2 工具与路径

```powershell
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'
$tv  = '192.168.1.37:5555'      # 换成实际 IP:5555
```

| 工具 | 路径 |
|---|---|
| adb | `D:\Android\Sdk\platform-tools\adb.exe` |
| aapt / d8 / zipalign / apksigner | `D:\Android\Sdk\build-tools\34.0.0\` |
| javac | `D:\Android\jdk-17\PFiles64\Eclipse Adoptium\jdk-17.0.20.101-hotspot\bin\javac.exe` |
| android.jar | `D:\Android\Sdk\platforms\android-35\android.jar` |
| 签名 keystore | `D:\workspaces\Retired-TV\tools\GlassLauncher43-build\debug.keystore`（`androiddebugkey`，storepass/keypass 都是 `android`） |

路径全部硬编码在 [build.ps1](../build.ps1) 顶部（`$BT` `$Jdk` `$Jar` `$Ks`），换机器只改这 4 行。

### 1.3 adb 不稳（重要）

这台电视的 adbd 经常掉线：`error: closed`、`offline`、`device` 突然消失、命令“发了没生效”。
**每次操作后都要验证效果，不要假设成功。** 掉线时按顺序试：

```powershell
& $adb disconnect $tv
& $adb connect $tv
& $adb devices
& $adb -s $tv get-state            # 期望 device
# 还不行：
& $adb kill-server; & $adb start-server; & $adb connect $tv
```

---

## 2. 构建

```powershell
cd D:\workspaces\Retired-TV\tools\screensaver
pwsh -NoProfile -File build.ps1
```

- 期望最后输出 **`BUILD OK`**；产物 `build-out\AgentScreensaver.apk`（v1.2：144353 字节，v1.1 同大小，v1.0 时约 140 KB）。
- 流程：aapt 打包资源 → javac → d8（`--min-api 17`）→ aapt add `classes.dex` → zipalign → apksigner（v1+v2+v3）。
- **build.ps1 开头会删除整个 `build-out\`**：要保留可回滚的旧 APK，先复制出去：
  ```powershell
  Copy-Item build-out\AgentScreensaver.apk "D:\UserTemp\AgentScreensaver-$(Get-Date -Format yyyyMMdd-HHmm).apk"
  ```

产物自检：

```powershell
& 'D:\Android\Sdk\build-tools\34.0.0\aapt.exe' dump badging build-out\AgentScreensaver.apk |
  Select-String '^package|sdkVersion|targetSdk'
# 期望：package: name='com.agent.screensaver' versionCode='3' versionName='1.2'
#       sdkVersion:'17'   targetSdkVersion:'25'
& 'D:\Android\Sdk\build-tools\34.0.0\apksigner.bat' verify --print-certs build-out\AgentScreensaver.apk
```

常见构建失败：

| 报错 | 处理 |
|---|---|
| `缺少构建依赖: <路径>` | 改 build.ps1 顶部对应变量（`$BT` `$Jdk` `$Jar` `$Ks`） |
| `javac 失败 exit=1` | 看上面的编译错误；代码按 `-source 8 -target 8`、`android-35` 的 bootclasspath 编译 |
| `未生成 dex` / `d8 失败` | 看 d8 报错；`classpath.txt` 用 `@file` 传入，路径别含特殊字符 |
| `aapt add 失败` | 确认 `build-out\dex\classes.dex` 存在 |
| `apksigner 失败` | keystore 路径 / 密码 |

> `versionCode`/`versionName` 在 `AndroidManifest.xml` 里手写，build.ps1 不自动改；当前为 **3 / 1.2**（v1.1 是 2 / 1.1，v1.0 是 1 / 1.0）。**不能只看版本号判断是否装上了新版**（见 §3.3）。

---

## 3. 安装（更新）

### 3.1 备份（先做）

**不要用 `adb shell su -c 'cat 大文件'` 抓备份**：`msg.xml` 有 2.6 MB（图片 base64），经 PowerShell 管道会静默截断（实测少 88 KB，备份不可用）。改为 `cp` 到 `/data/local/tmp` + `adb pull`，并核对字节数：

```powershell
$bak = 'D:\UserTemp\tvbak'; New-Item -ItemType Directory -Force $bak | Out-Null
foreach ($f in 'settings','msg') {
  & $adb -s $tv shell "su -c 'cp /data/data/com.agent.screensaver/shared_prefs/$f.xml /data/local/tmp/bak_$f.xml; chmod 644 /data/local/tmp/bak_$f.xml'"
  & $adb -s $tv pull "/data/local/tmp/bak_$f.xml" "$bak\$f.xml"
  $remote = (& $adb -s $tv shell "su -c 'ls -l /data/local/tmp/bak_$f.xml'") -replace '\s+',' '
  Write-Output "$f 远端: $remote"
  Write-Output ("$f 本地: " + (Get-Item "$bak\$f.xml").Length + " 字节")
  # 两边字节数必须一致；msg.xml 还可用 [xml] 解析并 ConvertFrom-Json 验证 queue 条数
}
```

`msg.xml` 里是用户的真实消息（隐私），备份**不要提交仓库、不要贴到公开地方**。`settings.xml` 很小（~380 字节），`cat` 一般没问题，但统一用上面这套更稳。

### 3.2 推送并安装

```powershell
& $adb connect $tv
& $adb -s $tv get-state                                   # device
& $adb -s $tv push build-out\AgentScreensaver.apk /data/local/tmp/AgentScreensaver.apk
& $adb -s $tv shell "su -c 'pm install -r /data/local/tmp/AgentScreensaver.apk'"
```

- 期望输出 `Success`。
- `-r` 保留应用数据（设置 + 消息队列）。首次安装也可以直接 `-r`。
- 安装会杀掉应用进程：**屏保会退出、8899 服务要重新拉起**（§3.4）。

### 3.3 确认装的是新版

```powershell
$pkg = (& $adb -s $tv shell "su -c 'dumpsys package com.agent.screensaver'") -join "`n"
($pkg -split "`r?`n") | Select-String 'codePath|lastUpdateTime|versionName|versionCode'
# 装完路径会变：实测在 /data/app/com.agent.screensaver-1.apk 与 -2.apk 之间轮换（每次 -r 后可能变化），不要写死
$codePath = (($pkg -split "`r?`n") | Select-String 'codePath=' | Select-Object -First 1).Line.Split('=')[1].Trim()
& $adb -s $tv shell "su -c 'ls -l $codePath'"     # 字节数应等于本地 build-out\AgentScreensaver.apk 的 Length
```

看 `lastUpdateTime` 是否是刚刚，以及 `codePath` 指向的 APK 字节数是否等于本地 `build-out\AgentScreensaver.apk` 的 `Length`（v1.2 本次构建 144353 字节，v1.1 同大小，v1.0 是 140257）。

### 3.4 重新拉起服务 + 界面

```powershell
& $adb -s $tv shell "su -c 'am startservice -n com.agent.screensaver/.PushServerService'"
& $adb -s $tv shell "su -c 'am start -n com.agent.screensaver/.MainActivity'"
Start-Sleep -Seconds 5
curl.exe -s http://192.168.1.37:8899/status
```

- `/status` 期望 `{"ok":true,"port":8899,"queue":N,...}`。若 PowerShell 里中文乱码：用 `curl.exe -s`，或 `[Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray())`。
- **冷启动很慢**（可达 20–30 秒）。期间可能弹「无响应」对话框：`su -c 'input keyevent 4'`（BACK）关掉 → 重新 `am start` 或按 CENTER(23)。不要反复 `am force-stop`。
- 新打开的主界面**选中第 0 个磁贴**（界面语言）。操作其他磁贴先移动焦点（§5）。
- 屏幕若显示电视自己的「数字电视」界面（`com.stv.signalsourcemanager/.MainActivity`，唤醒后常盖在最上面），重新 `am start -n com.agent.screensaver/.MainActivity` 即可。

### 3.5 确认设置 / 消息没被改动

```powershell
& $adb -s $tv shell "su -c 'cat /data/data/com.agent.screensaver/shared_prefs/settings.xml'"
```

逐项与 §3.1 的备份对比，尤其 `lang`（应为 `zh`）、`scroll_speed`、`audio_sec`、`sleep_min`、`city`、`wake_key`、`msg.xml` 的 `queue` 条数。正常安装更新后这些都不应变化。

---

## 4. 验证清单（装完 / 改完必须过）

- [ ] `pm install` 输出 `Success`，`lastUpdateTime` 已更新，`codePath` 指向的 APK 大小与本地一致
- [ ] `GET /status` 返回 `ok:true`，`queue` 与备份一致，`city`、`scrollSpeed`、`audioSec` 正常
- [ ] `dumpsys activity activities` 里 `mFocusedActivity` 是 `com.agent.screensaver/.MainActivity`（或对话框）
- [ ] 截图能看到标题与 9 个磁贴，界面是中文
- [ ] 需要屏保在跑时：`dumpsys dreams` 有 `mCurrentDreamName=ComponentInfo{com.agent.screensaver/com.agent.screensaver.DreamSaver}`；`dumpsys power` 有 `mWakefulness=Dreaming`
- [ ] `settings get system screen_off_timeout` 仍是 `240000`
- [ ] 备份的 `settings.xml` 关键项、`msg.xml` 队列条数与操作前一致

### 4.1 截图（不唤醒电视）

```powershell
& $adb -s $tv shell "su -c 'screencap -p /data/local/tmp/y.png; chmod 644 /data/local/tmp/y.png'"
& $adb -s $tv pull /data/local/tmp/y.png D:\UserTemp\tv.png
```

- 拉下来先确认文件存在且 > 50 KB 再打开看。
- **每次 `su -c` 都会弹 SuperSU toast**（「ADB shell (SHELL) 已被授予 超级用户权限: <命令>」），盖在屏幕中间约 3–4 秒，`screencap` 会把它拍进去。截完图等 4–5 秒再截一次，或忽略中间那块。
- `adb pull` 的进度行打在 stderr，PowerShell 会显示成 `NativeCommandError` / exit 1，**文件其实已拉下来**；以文件是否存在、大小是否正确为准。
- **不要在屏保运行时用 POWER 键唤醒**——会退出屏保。`service call power 6 i32 <uptime_ms 低 32 位> i32 0` 能唤醒，但同样会结束屏保。
- 不截图也能断言文字：`dumpsys activity top` 的 View 树里带 `text=...`。

### 4.2 取证用 dumpsys

| 命令 | 看什么 |
|---|---|
| `dumpsys activity activities` | `mFocusedActivity` / `mResumedActivity`（当前前台） |
| `dumpsys activity top` | 当前界面 View 树（`text=` 文案） |
| `dumpsys window windows` | 窗口列表（是否有对话框） |
| `dumpsys package com.agent.screensaver` | `lastUpdateTime`、`codePath`、`dataDir` |
| `dumpsys dreams` | `mCurrentDreamName` / `mCurrentDreamToken` |
| `dumpsys power` | `mWakefulness=Dreaming/Awake`、`mScreenOn`、`mStayOn` |
| `dumpsys media.player` | 播放器客户端、`AudioTrack` 采样率/声道/`active`（音频排查） |

---

## 5. 驱动界面（按键注入）

- 全部走 root：`& $adb -s $tv shell "su -c 'input keyevent <code>'"`（非 root 的 `input` 会被拒）。
- 键码：`BACK 4`、`HOME 3`、`UP 19`、`DOWN 20`、`LEFT 21`、`RIGHT 22`、`CENTER/ENTER 23`、`DEL 67`、数字 `1–6` = `8–13`。
- 每发一个键后 `Start-Sleep -Milliseconds 600`（冷启动/弹窗更久），必要时截图或 `dumpsys activity top` 确认。
- **选中态怎么认**：当前选中磁贴会被放大 + 白色描边（1920×1080 上选中项宽约 640 px、其余约 610 px）。发键后马上截图可能还是过渡画面，**等 3–5 秒**（也等 SuperSU toast 消失）再截图判断；不放心就再发一次同方向键会移动两格，别盲发。

主界面 9 个磁贴（3×3，打开时选中 0）：

| | 列 0 | 列 1 | 列 2 |
|---|---|---|---|
| 行 0 | 0 界面语言 | 1 立即开始屏保 | 2 消息容量 |
| 行 1 | 3 滚动速度 | 4 地点 | 5 唤醒键 |
| 行 2 | 6 查看状态 | 7 熄屏延迟 | 8 轮播音频 |

- 对话框：列表型焦点从第 0 行开始，`DOWN`×N 再 `CENTER`；确认/取消对话框默认焦点在左侧按钮；数字输入对话框直接键入。
- `BACK` 在对话框里 = 关闭对话框；在主界面 = 退出 Activity。
- **屏保在前台时**：只有数字键 `1–6`（切换界面语言）是安全的；`UP/DOWN/LEFT/RIGHT` 会滚动/切图，`CENTER/DEL` 会**删除高亮消息**——除非明确要操作，否则别发。

---

## 6. 启动 / 停止屏保

- 磁贴 1「立即开始屏保」：先试反射（`testDream()` / `dream()` …；本机被拒：WRITE_DREAM_STATE 是 signature 权限）→ 走 su 兜底 `service call dreams 1`。
- 手动等价命令（本机 2027-01-01 实测）：

```powershell
& $adb -s $tv shell "su -c 'service call dreams 1'"     # 进入屏保
& $adb -s $tv shell "su -c 'service call dreams 2'"     # 停止屏保（等价 HOME/BACK）
```

- **不要用 `service call dreams 3`**：本机固件上它触发 Nap →「Nap time... / Waking up from nap...」立刻醒来、不进屏保；紧接着再调 `dreams 1` 也起不来（实测）。只要 `dreams 1` 一条就够。`dreams 2` 停掉之后屏幕会回到电视自己的 `com.stv.signalsourcemanager/.MainActivity`（数字电视）或本应用界面，再 `am start -n com.agent.screensaver/.MainActivity` 即可。
- 停止：`service call dreams 2`，或 HOME 键。
- 验证（等 2–3 秒再查，dream 启动有延迟）：

```powershell
(& $adb -s $tv shell "su -c 'dumpsys dreams'") -join "`n" | Select-String 'mCurrentDreamName|mCurrentDreamToken'
(& $adb -s $tv shell "su -c 'dumpsys power'") -join "`n" | Select-String 'mWakefulness='
```

- 在屏保运行时 `am start -n com.agent.screensaver/.MainActivity` **不会**把屏保盖掉（屏保窗口在最上层；`mFocusedActivity` 会显示 MainActivity 但屏幕仍是屏保）。要看到设置界面先 `service call dreams 2`。
- **无 root 的 Android 12 电视**（模拟器实测，v1.1 起）：磁贴 1 反射 `dream()` 抛 `SecurityException`（缺 `WRITE_DREAM_STATE`），`su` 也不存在 → 不再只弹失败提示，而是**打开系统「屏保」设置页**（`android.settings.DREAM_SETTINGS`）并提示「请在弹出的系统屏保设置里选择 Agent组合屏保」。agent 的等价做法：`adb shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver` → `adb shell settings put secure screensaver_enabled 1` → `adb shell service call dreams 1`（**无需 root**，shell uid 2000 就能调）；停止 `adb shell service call dreams 2`。详见 §11。
- **Android TV 5.x / 6.0**（android-tv x86 模拟器实测，v1.2）：这两代 AOSP TV Settings **没有** `DREAM_SETTINGS` 页面，v1.1 的兜底会 `ActivityNotFoundException`。v1.2 改为：`android.settings.DREAM_SETTINGS` → 失败则 `com.android.tv.settings/.device.display.DisplayActivity`（「显示」页，里面有 Daydream 磁贴）→ 再失败则 `android.settings.SETTINGS`；Toast 为 `toast_open_tv_dream_settings`（「请在系统设置的『显示 → 屏保（Daydream）』里选择 Agent组合屏保」）。**注意**：5.x 上无 root 的 uid 2000 调 `service call dreams 1` 会被拒（`Access denied`），所以只能等系统自己触发或在设置页手动预览；root shell 可正常进屏保。详见 §12。

---

## 7. 排错

### 7.1 先取证

```powershell
& $adb -s $tv logcat -c
# —— 复现问题 ——
& $adb -s $tv logcat -d -v time | Select-String 'MainActivity|PushSrv|DreamSaver|AndroidRuntime|ActivityManager'
```

- PowerShell 的 `>` 重定向写出来是 UTF-16：读用 `Get-Content -Encoding Unicode`，或 `[IO.File]::WriteAllText(..., [Text.Encoding]::UTF8)`。
- 日志/备份里有用户消息，别提交仓库。

### 7.2 故障速查表

| 现象 | 先查 | 处理 |
|---|---|---|
| `adb devices` 空 / `offline` / `error: closed` | `& $adb devices`；`ping <IP>` | `adb disconnect` → `adb connect`；还不行 `adb kill-server; adb start-server; adb connect`（§1.3） |
| `adb install -r` 输出 `Killed` | — | 改用 `adb push` + `su -c 'pm install -r'` |
| `Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]` | 签名变了（换了 keystore） | 不能保数据覆盖。**不要卸载**（会清设置和消息）；先备份 `shared_prefs`，找回原签名 keystore，或与用户确认后再处理 |
| `Failure [INSTALL_FAILED_OLDER_SDK]` | 设备 API < 17 | 设备不支持 |
| `Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]` | `df /data` | 删 `/data/local/tmp` 里的旧 APK 等腾空间 |
| `su` 命令卡住 / `Permission denied` | 电视上是否弹 SuperSU 授权框 | 需要有人在电视上点「允许」；点之前不要狂重试 |
| 装完 `/status` 无响应 | `logcat` 里有无 `PushSrv` | `su -c 'am startservice -n com.agent.screensaver/.PushServerService'`；确认电视 IP 没变（DHCP） |
| 界面不出现 / 前台是别的 app | `dumpsys activity activities` | `su -c 'am start -n com.agent.screensaver/.MainActivity'`；唤醒后 `com.stv.signalsourcemanager/.MainActivity` 会盖住，重新 `am start` |
| 冷启动卡住 / 弹「无响应」 | 等 20–30 s；看 `dumpsys activity top` | `su -c 'input keyevent 4'` 关掉对话框 → 重新 `am start` 或 `CENTER(23)` |
| 按键没反应 | 焦点是否在 MainActivity；是否在 ANR 对话框 | 等界面出来；确认用了 `su -c`；必要时截图 |
| 点磁贴 1 屏保没出来 | `logcat` 找 `MainActivity: startDream reflection failed -> su fallback` | 等 2–3 秒；或按 §6 手动 `su -c 'service call dreams 1'`（**不要**先 `dreams 3`）；`dumpsys dreams` 确认 |
| 屏保没起来 / 被停了 | `dumpsys dreams` 无 `mCurrentDreamName` | 重新 `su -c 'service call dreams 1'`；或磁贴 1 |
| 推送返回 ok 但屏保没显示 | `/status` 的 `queue` 数；屏保是否在刷新 | 屏保刷新周期内会显示；`am force-stop` 后需重新 `am startservice` 再进屏保 |
| 屏保语言/天气不对 | `/status` 的 `city`；`settings.xml` 的 `lang` | 主界面磁贴 0 切语言（或屏保内数字键 1–6）；磁贴 4 改地点；测试后恢复 `zh` |
| 音频没声 | `logcat` 里 `PushSrv: mp error what=`；`dumpsys media.player` | 格式不支持（Opus/APE/ALAC）或 URL 电视访问不到；换 MP3/M4A/WAV/MIDI 等（MIDI 实测可播，Sonivox 合成） |
| 误删消息 | `msg.xml` | 见 §8 |
| 输出乱码 / 日志太长 | — | `logcat -c` 清缓冲再复现；`>` 重定向是 UTF-16，用 `-Encoding Unicode` 读 |
| （新系统）`am startservice` 报 `Permission Denial: ... not exported from uid 10145` | 装的是 v1.0 或更早 | v1.1 起 `PushServerService` 为 `exported="true"`；重装 v1.1 或改用 `am start -n .../.MainActivity`（会顺带拉起服务） |
| （新系统）`su: Permission denied` / `Cannot run program "su"` | 电视/模拟器没有 `su` | 正常，不用 root：走 §11 的 `adb shell service call dreams 1`；磁贴 1 会自动打开系统屏保设置页 |
| （Android TV 5/6）磁贴 1 打开的是「显示」页（里面有 Daydream 磁贴），不是独立屏保页 | 这两代 TV Settings 没有 `DREAM_SETTINGS` Activity | 正常（v1.2 行为）：在 Daydream 磁贴里选「Agent组合屏保」即可；Toast 会提示路径。若装的是 v1.1，日志会有 `open DREAM_SETTINGS failed: ActivityNotFoundException`，升级到 v1.2 |
| （Android 5.1）`adb shell service call dreams 1` 返回 `Parcel(… ffffffff … 'A.c.c.e.'…)` / 屏保没起来 | 无 root（uid 2000）被拒（`Access denied`），与 API 31 不同 | 用 root：`adb shell su -c 'service call dreams 1'`（或 adbd root shell）；无 root 的 5.x 只能等系统自动触发或在系统设置里手动预览。Android 6.0 的非 root 未单独测 |
| （新系统）logcat `E/PushSrv: setMode ... InvocationTargetException` | 无 root 时反射 `AppOpsManager.setMode` 被拒 | **无害**（底部横幅早已停用，不影响 HTTP/UDP 与屏保）；v1.1 已降为 `I/PushSrv: setMode not allowed (harmless...)` |
| （新系统）`PushSrv: discover reply -> /10.0.2.15` 刷屏 | 模拟器 NAT 把广播回送给自己 | 无害噪声，真机一般不会这样 |
| （新系统）开机后 `/status` 无响应 | `adb shell getprop sys.boot_completed` 是否 1；`ps -A \| grep agent` | Android 12 模拟器实测：`BOOT_COMPLETED` 延迟约 1.5 分钟才投递，`BootReceiver` 随后 `Start proc ... for broadcast`，`/status` 恢复 200；稍等再试，不要急着重启/force-stop |

---

## 8. 误删消息 / 数据恢复

背景：屏保前台时 `CENTER/OK` 会删除高亮消息（实测发生过一次，已从备份完整恢复）。

1. 先保存现场：`su -c 'cp /data/data/com.agent.screensaver/shared_prefs/msg.xml /data/local/tmp/msg_before.xml; chmod 644 /data/local/tmp/msg_before.xml'` → `adb pull /data/local/tmp/msg_before.xml msg_before.xml`（**别用 `adb shell cat`**，2.6 MB 会被 PowerShell 管道截断，见 §3.1）。
2. 停应用：`su -c 'am force-stop com.agent.screensaver'`。
3. 编辑 `msg.xml` 里的 `<string name="queue">…</string>`：内容是一个 **JSON 数组**（每条含 `title`/`text`/`image`/`audio`/`ts`/`color`/`code` 等字段，`code` 是 4 位标识）。把丢失的那条按原字段插回数组，保证仍是合法 JSON（可用 `ConvertFrom-Json` 先验证）。
4. **XML 转义**：`&`→`&amp;`、`<`→`&lt;`、`>`→`&gt;`、`"`→`&quot;`，且**只转义一次**（JSON 字符串里的引号先按 JSON 写好，再整体转义）。
5. 写回：对已存在文件截断写，保持属主不变，例如
   `& $adb -s $tv push msg_fixed.xml /data/local/tmp/msg_fixed.xml` 然后
   `su -c 'cat /data/local/tmp/msg_fixed.xml > /data/data/com.agent.screensaver/shared_prefs/msg.xml'`
   （别 `rm` 后新建，属主变 root 可能让应用写不回；写前 `ls -l` 确认属主仍是应用 uid）。
6. 重启服务：`su -c 'am startservice -n com.agent.screensaver/.PushServerService'` → `curl /status` 看 `queue` 数 → 重开屏保确认两条都在。
7. 确认无误后删掉 `/data/local/tmp` 里的临时文件；备份（含隐私）不要提交仓库。

---

## 9. 回滚

- 装之前把旧 APK 复制出去（build.ps1 会清空 `build-out\`）。
- 回滚 = 用旧 APK 重复 §3（同样 `su -c 'pm install -r'`，数据保留）。
- **不要** `adb uninstall` / `pm uninstall`（清数据）；确需卸载先备份 `shared_prefs`，重装后以正确属主恢复。

---

## 10. 其他设备 / 其他 SoC

- 最低要求：Android 4.2+（API 17）、DreamService 框架；**Android 4.x 需要 root（`su`）**。**免 root 只在 Android 12（API 31）模拟器上实测过**（见 §11）；Android 5.1 实测 uid 2000 调 `service call dreams 1` 被拒，Android 7–11 未测。逐版本对照见 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md)。
- 纯 Java、无 native 库，与 ABI 无关；界面密度用 `UiCompat`（短边 ÷ 720）自适应，不依赖固件上报 dpi。
- 新设备接入：电视开 ADB 调试 → `adb connect <IP>:5555`；默认端口没开就先 USB 连一次 `adb tcpip 5555`。
- 不同固件的 `dumpsys` 字段可能不同（API 19+ 有变化），以实际输出为准。
- 未验证过的设备不要声称已验证；验证过了补进 README 的硬件表。

---

## 11. Android 12（免 root，实测于 API 31 模拟器）

> 实测环境：AVD `agent_tv_api31`（google_apis x86_64，Android 12 / API 31，1920×1080 TV 皮肤，**无 root、无 `su`**，adbd 默认 shell uid 2000），APK v1.2（`versionCode 3`，`minSdk 17` / `targetSdk 25`；v1.1 也在同一环境跑通过）。**真实 Android 12+ 电视尚未实测**；以下命令是模拟器上跑通的，真机若厂商改了屏保入口或限制 `service call`，以实际输出为准。

### 11.1 安装 / 拉起（不用 su）

```powershell
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'; $tv = '<电视IP>:5555'
& $adb connect $tv
& $adb -s $tv install -r build-out\AgentScreensaver.apk          # 期望 Success（新系统可流式安装；只有乐视 4.3 才 Killed）
& $adb -s $tv shell am startservice -n com.agent.screensaver/.PushServerService   # v1.1 起 exported=true，shell 可直接拉起
& $adb -s $tv shell am start -n com.agent.screensaver/.MainActivity
& $adb -s $tv forward tcp:18899 tcp:8899                           # 或直接用 http://<IP>:8899
curl.exe -s http://127.0.0.1:18899/status                           # {"ok":true,...}
```

- 安装会杀进程（屏保退出、服务停）；装完按上面重新拉起。`-r` 保留 `shared_prefs`（设置 + 消息队列），实测从 v1.0 升 v1.1 队列原样保留。
- 模拟器上 `am start -n .../.MainActivity` 也能用；`am startservice` 在 v1.0 会 `Permission Denial: ... not exported from uid 10145`，v1.1 修好。

### 11.2 设为系统屏保 + 立即进入

```powershell
& $adb -s $tv shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
& $adb -s $tv shell settings put secure screensaver_enabled 1
& $adb -s $tv shell settings get secure screensaver_components   # com.agent.screensaver/.DreamSaver
& $adb -s $tv shell service call dreams 1                        # 进入屏保（API 31 实测 shell 即可，无需 root）
& $adb -s $tv shell "dumpsys dreams | grep mCurrentDreamName"    # mCurrentDreamName=ComponentInfo{com.agent.screensaver/com.agent.screensaver.DreamSaver}
& $adb -s $tv shell service call dreams 2                        # 停止屏保
```

- `settings put secure screensaver_components` 在 Android 12 上 shell 也能写；`screensaver_enabled 1` + `screensaver_components` 设好后，系统休眠/停靠时自动进入（模拟器上 `screensaver_activate_on_dock=1`）。
- 系统「屏保」设置页：`adb shell am start -a android.settings.DREAM_SETTINGS`（API 31 解析为 `com.android.settings/.Settings$DreamSettingsActivity`，能看到当前屏保「Agent组合屏保」；选中即预览）。注意：模拟器上这个开关的勾选态显示与 `screensaver_enabled` 读数曾出现不一致（读数=1 时界面仍显示未勾选），点一下开关反而会立刻进入预览——以 `dumpsys dreams` 的 `mCurrentDreamName` 和实际画面为准，别只信界面开关。
- 模拟器上**不要发 `input keyevent 23`（CENTER）给正在跑的屏保**：和真机一样会删掉高亮消息（本次调试中误删过模拟器里的一条测试消息，仅测试数据）。停止屏保用 `service call dreams 2` 或 `HOME(3)`。
- 验证：`dumpsys power | grep mWakefulness=` 应为 `Dreaming`；`dumpsys activity activities | grep mResumedActivity` 为 `com.agent.screensaver/android.service.dreams.DreamActivity`。

### 11.3 无 root 时磁贴 1 的行为

- 普通应用在 Android 5+ 没有 `WRITE_DREAM_STATE`：反射 `IDreamManager.dream()` 抛 `SecurityException`，`su` 也不存在（模拟器无 `su` 二进制）→ v1.2 的 `openDreamSettings()` 依次尝试：① `android.settings.DREAM_SETTINGS` → ② `com.android.tv.settings/.device.display.DisplayActivity`（Android TV 5.x/6.x 的「显示」页，里面有 Daydream）→ ③ `android.settings.SETTINGS`；分别 Toast `toast_open_dream_settings` / `toast_open_tv_dream_settings` / `toast_start_fail`。
- 实测：点磁贴 1 后前台变成 `com.android.settings/.Settings$DreamSettingsActivity`，`dumpsys dreams` 仍为空（没有误启动/误操作）。
- 有 root 的老电视（Android 4.3）行为不变：反射失败 → `su -c 'service call dreams 1'` 成功（v1.1 增加了对 `su` 退出码的检查，返回非 0 会当失败处理）。
- 通知：v1.1 起在 Android 8+ 创建通知渠道 `push`（`NotificationChannel` + `Notification.Builder(this, "push")`），`PendingIntent` 在 API 23+ 加 `FLAG_IMMUTABLE`；`dumpsys notification` 可见 `Notification(channel=push ...)`。

### 11.4 Android 12 实测结果（v1.1 首次验证；v1.2 回归于 2027-01-01 同样通过）

| 项目 | 结果 |
|---|---|
| `adb install -r` | Success，`versionName=1.1`，旧数据保留（queue 1） |
| `adb shell am startservice -n .../.PushServerService`（shell uid） | 成功，进程起来，`/status` 200 |
| `am start -n .../.MainActivity` + 遥控键 | 界面/磁贴正常渲染，RIGHT/CENTER 响应 |
| `POST /push`（中文 JSON） | 200，入队，`/status` 可见 |
| 通知渠道 | `dumpsys notification` 显示 `channel=push`，无 `notify` 报错 |
| `service call dreams 1`（shell） | `mCurrentDreamName` 为本应用 DreamSaver，屏保画面（消息、时钟/日期/天气、QR）正常 |
| `service call dreams 2` / HOME 退出 | 正常，进程与 PushServerService 存活，`/status` 仍 200 |
| 后台存活 | 停屏保回桌面后约 2 分钟 `/status` 仍 200（`START_STICKY`；targetSdk 25 未受 Android 8+ 后台服务限制影响） |
| 磁贴 1（无 root） | 反射失败 + su 不存在 → 打开系统屏保设置页，无崩溃 |
| `adb reboot` 后 | 约 78 s 到 `sys.boot_completed=1`；`BOOT_COMPLETED` 延迟约 1.5 分钟投递，`BootReceiver` 自动 `startService`，`/status` 200、队列保留 |
| 无 root 时的无害日志 | `I/PushSrv: setMode not allowed (harmless, overlay disabled)`；模拟器 `discover reply -> /10.0.2.15` 刷屏属 NAT 噪声 |

> v1.2 回归（`versionCode 3`）：全新数据分区冷启动后 `adb install -r` Success、`am startservice` → `/status` 200、`POST /push` 200 入队（code 7365）、`service call dreams 1` 进入屏保且截图核对画面、`service call dreams 2` 退出后进程存活、`/status` 200；点磁贴 1（无 root）→ 前台 `com.android.settings/.Settings$DreamSettingsActivity`；`adb reboot` 后 `boot_completed=1`（约 98 s），`/status` 200、队列保留（`BOOT_COMPLETED` 约 1.5 min 后投递，同 v1.1）。

### 11.5 模拟器（本机）

```powershell
# 启动（无窗口；AVD agent_tv_api31 已存在）
& 'D:\Android\Sdk\emulator\emulator.exe' -avd agent_tv_api31 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -port 5560
& $adb -s emulator-5560 shell getprop sys.boot_completed   # 约 80 s 后为 1
# 关闭：& $adb -s emulator-5560 emu kill
```

---

## 12. Android 5.1 / 6.0（android-tv x86 模拟器，v1.2）

> 实测环境：AVD `agent_tv_api22`（Android 5.1.1 / API 22，android-tv x86，1920×1080，端口 5556）与 `agent_tv_api23`（Android 6.0 / API 23，android-tv x86，端口 5558）。两份镜像都是 **userdebug，adbd 默认 root（`adb shell id` = uid 0）**，带 `/system/xbin/su`。**真实 Android 5/6 电视尚未实测**；无 root 真机（尤其是 6.0）的表现未验证。

### 12.1 结论（先看）

| 项目 | Android 5.1.1（API 22） | Android 6.0（API 23） |
|---|---|---|
| `adb install -r` | Success（root shell），`versionName=1.2` | 同左 |
| `am startservice` / `/status` / `POST /push` 中文 | 200，入队 | 200，入队 |
| `settings put secure screensaver_components …/.DreamSaver` + `screensaver_enabled 1` | 成功 | 成功 |
| `service call dreams 1`（uid 0） | 成功：`mCurrentDreamName=…DreamSaver`、`mWakefulness=Dreaming`，截图核对画面正常 | 同左 |
| `service call dreams 2`（退出） | Awake，进程存活，`/status` 200 | 同左 |
| 开机自启 `BootReceiver` | ✅ 冷启动后 logcat `Start proc ... for broadcast com.agent.screensaver/.BootReceiver`，`/status` 200、队列保留 | ✅ `adb reboot` 后 `sys.boot_completed=1`（约 15 s），同上 |
| **uid 2000 非 root** `service call dreams 1` | ❌ 被拒：`echo 'service call dreams 1' \| su shell` 返回 `Result: Parcel(00000000 ffffffff 00000059 … 'A.c.c.e.'…)`（Access denied / SecurityException），即**无 root 的 5.x 不能靠这条命令立即进屏保** | 未单独测（只在 root shell 下跑过） |
| 磁贴 1「立即开始屏保」 | v1.1：反射失败 → `su` 兜底失败（老 AOSP `su` 不支持 `-c`）→ `DREAM_SETTINGS` 不存在 → `ActivityNotFoundException`。**v1.2**：打开 `com.android.tv.settings/.device.display.DisplayActivity`（「显示」页，有 Daydream 磁贴），截图核对中文 Toast 正确 | v1.1 同样 `ActivityNotFoundException`；**v1.2** 打开同一个 DisplayActivity，`logcat` 无 `open settings failed` |

**为什么 v1.1 在 5/6 上磁贴 1 失败**：`com.android.tv.settings` 这两代**没有** `DREAM_SETTINGS` Activity（设置里只有 `…device.display.DisplayActivity` 和 `…device.display.daydream.DaydreamVoiceAction`），所以 v1.1 的 `startActivity(new Intent("android.settings.DREAM_SETTINGS"))` 抛 `ActivityNotFoundException`。v1.2 改为依次尝试 `DREAM_SETTINGS` → `com.android.tv.settings/.device.display.DisplayActivity` → `android.settings.SETTINGS`，对应 Toast `toast_open_tv_dream_settings`。

### 12.2 操作步骤（模拟器，root shell）

```powershell
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'; $e = 'emulator-5556'   # 6.0 是 emulator-5558
& $adb -s $e install -r build-out\AgentScreensaver.apk
& $adb -s $e shell am startservice -n com.agent.screensaver/.PushServerService
& $adb -s $e forward tcp:18898 tcp:8899        # 6.0 用 18900
curl.exe -s http://127.0.0.1:18898/status
curl.exe -s -X POST http://127.0.0.1:18898/push -H "Content-Type: application/json" -d '{"title":"Android 5.1 验证","text":"安卓 5.1 老电视兼容测试","code":"5151"}'
& $adb -s $e shell "settings put secure screensaver_components com.agent.screensaver/.DreamSaver; settings put secure screensaver_enabled 1"
& $adb -s $e shell "service call dreams 1"
& $adb -s $e shell "dumpsys dreams | grep mCurrentDreamName; dumpsys power | grep mWakefulness="
& $adb -s $e shell screencap -p /data/local/tmp/x.png   # 模拟器 /sdcard 只读，写 /data/local/tmp
& $adb -s $e pull /data/local/tmp/x.png D:\UserTemp\x.png; & $adb -s $e shell rm /data/local/tmp/x.png
& $adb -s $e shell "service call dreams 2"
```

- 5.1 镜像的 `/system/xbin/su` 是旧 AOSP su，**不支持 `-c`**（`su -c …` 会被当成用户名）；`echo 'cmd' | su shell` 可用来降权到 uid 2000 做非 root 测试。
- 模拟器上 `dumpsys`、`screencap` 不需要 root，但真机（Letv）上 `dumpsys power/dreams/package` 要用 `su -c '…'`。
- **API 23 首次冷启动**可能停在 `com.android.sdksetup/.DefaultActivity` + KeyguardScrim（黑屏、`sys.boot_completed` 一直为空）。用 `adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME` 拉起 Launcher 后 `boot_completed` 变 1；之后 `adb reboot` 约 15 s 到 1。纯属模拟器镜像问题，与 APK 无关。
- 验证屏保别用 `uiautomator dump`（模拟器上也会报 `could not get idle state`，因为界面一直在动）——用 `screencap`。
- 模拟器上发键给 MainActivity：`am start -n com.agent.screensaver/.MainActivity` 等界面出来后 `input keyevent 22`（RIGHT）+ `input keyevent 23`（CENTER）。**第一下 RIGHT 可能被 GridView 拿去拿焦点**，表现为 CENTER 打开了磁贴 0（语言）；此时 `input keyevent 4`（BACK）关掉弹窗，再 RIGHT + CENTER 即可。屏保运行时**不要**发任何键。

### 12.3 本机模拟器与磁盘

- AVD：`agent_tv_api22`（5556，保留）、`agent_tv_api31`（5560，保留）、`agent_tv_api23`（5558，**已删除**：测试完成后删掉了 AVD 与 `system-images\android-23` 腾磁盘）。需要复测 6.0 时先 `sdkmanager "system-images;android-23;android-tv;x86"` 再 `avdmanager create avd`。
- 启动示例：`& 'D:\Android\Sdk\emulator\emulator.exe' -avd agent_tv_api22 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 -port 5556`（后台运行；API 31 同 §11.5）。
- Android 5.0（API 21）的 android-tv x86 镜像内核 3.4，本机 emulator 37.1.11 要求内核 ≥ 3.10，**起不来 → 未实测**。
- D 盘空间紧张；测完 kill 模拟器（`adb -s emulator-5556 emu kill`），并清理 `/data/local/tmp` 里的测试截图/APK。
