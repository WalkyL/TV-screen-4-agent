# SoC · 安卓版本 · APK 支持列表

> 最后实测更新：2027-01-01 · 当前版本 **[v1.2](https://github.com/WalkyL/TV-screen-4-agent/releases/tag/v1.2)**（`versionCode 3`，144353 字节，SHA-256 `CDA8D478858D1E76E89B51860CBE86CFBF5E4D84BC1F4557292431629E6A870B`）

**只有一个通用 APK。** 纯 Java、无 native 库、`minSdk 17`（Android 4.2）/ `targetSdk 25`，不按 SoC 或 CPU 架构分包：
**[下载 v1.2 AgentScreensaver.apk](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk)**

图例：✅ = 在下述环境里实际装过、跑过（能装、能推、屏保真的显示出来）；⚠️ = 未逐台验证，按「Android 4.2+ 且系统保留 DreamService 屏保」推断可用（**不是不支持**）；❌ = 实测失败。

> **这是下载选型的主入口，坐标 = SoC 族 × Android 版本**（不是品牌 / 型号）。普通用户：在本页找到自己的坐标 → 下载同一个通用 APK → 按 [USB_INSTALL.md](USB_INSTALL.md) 用 U 盘安装。背贴型号 → SoC / Android 版本的辅助对照见 [TV_MODELS.md](TV_MODELS.md)。
> **Agent 要替用户安装 / 取权限**：看 [AGENT_INSTALL.md](AGENT_INSTALL.md)（探测 → root / 无 root 流程 → 权限被拒时怎么办 → 验收清单）。
> **想知道某台旧电视是什么芯片、什么 Android 版本**：看 **[TV_MODELS.md](TV_MODELS.md)**（品牌 – 型号 – SoC – Android 版本速查，公开资料 / 社区报告汇编，**不是**实测；只有下表 4 个环境是实测过的）。

## 已实测的组合

| SoC / 平台 | 设备 | Android（API） | ABI | root | APK | 状态 | 实测内容与备注 |
|---|---|---|---|---|---|---|---|
| **MStar Napoli**（晨星） | Letv X3-40 真机（超3 X40） | 4.3（18） | armeabi-v7a | 有（SuperSU） | [v1.2](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk) | ✅ | `su -c 'pm install -r'` → Success；`/status` 200，队列 2 条、编号 `6637,6242` 原样保留；设置项（滚动 80 / 音频 60 / 熄屏 10 / 密云区 / 语言 ru）更新前后一致；更新后 `su` 发 RIGHT+CENTER 重新进入屏保（`mCurrentDreamName=…DreamSaver`、`mWakefulness=Dreaming`） |
| 模拟器（QEMU x86，**非真机 SoC**） | `agent_tv_api22`（android-tv x86 系统镜像，1920×1080） | 5.1.1（22） | x86 | 镜像 adbd 默认 root（uid 0，带 `su`） | [v1.2](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk) | ✅（仅 root shell） | `adb install -r` Success；`am startservice` → `/status` 200；`POST /push` 中文消息入队；`settings put secure screensaver_components …/.DreamSaver` + `screensaver_enabled 1` + `service call dreams 1` → 进入屏保并截图核对（标题、时间、天气、二维码正常）；`service call dreams 2` 退出后进程仍存活、`/status` 200；冷启动后 `BootReceiver` 自动拉起服务，队列保留 |
| 模拟器（QEMU x86） | `agent_tv_api23`（android-tv x86，1920×1080） | 6.0（23） | x86 | 同上（root shell，带 `su`） | [v1.2](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk) | ✅（仅 root shell） | 同上（安装 / 推送 / 进屏保并截图 / 退出后存活）；另测 `adb reboot`：`sys.boot_completed=1` 后 `BootReceiver` 自动拉起服务，`/status` 200、队列保留 |
| 模拟器（QEMU x86_64） | `agent_tv_api31`（google_apis x86_64，TV 皮肤 1920×1080） | 12（31） | x86_64 | **无 root**（shell uid 2000，无 `su`） | [v1.2](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk) | ✅ | 免 root：`adb install -r`、`am startservice`、`/status`、`POST /push`、`service call dreams 1/2` 全部成功；屏保画面截图核对；无 root 点磁贴 1 打开系统屏保设置页；`adb reboot` 后 `BootReceiver` 自动拉起（`/status` 200，队列保留） |

> 5.1 / 6.0 两行是 **TV 系统镜像的模拟器**（android-tv x86），不是真机；这两代镜像的 adb shell 默认就是 root（uid 0），所以「非 root 真机」的表现**未实测**（见下）。真实 Android 5.x / 6.0 电视尚未实测。
> 12 那一行是 google_apis 系统镜像 + TV 皮肤（`ro.build.characteristics=emulator`），也不是真机；真实 Android 12+ 电视尚未实测。

## 不同 Android 版本的能力（按实测）

| 能力 | 4.3 Letv 真机（有 root） | 5.1.1 TV 模拟器 | 6.0 TV 模拟器 | 12 模拟器（无 root） | 7–11 |
|---|---|---|---|---|---|
| 安装 APK | `su -c 'pm install -r …'` ✅（`adb install -r` 会 `Killed`，勿用） | `adb install -r` ✅（root shell） | 同左 ✅ | `adb install -r` ✅ | 未实测 |
| 推送服务 `/status` `/push` | ✅ | ✅ | ✅ | ✅ | 未实测 |
| 开机自启（`BootReceiver`） | ✅ | ✅（冷启动后进程由 `BootReceiver` 拉起） | ✅（`adb reboot` 后） | ✅（`adb reboot` 后约 1.5 min 投递） | 未实测 |
| `adb shell service call dreams 1` 立即进屏保 | 需 `su`（uid 2000 被拒） | 仅 root shell 实测成功；**uid 2000 被拒（`Access denied`）** | 仅 root shell 实测成功；uid 2000 未单独测 | ✅ shell uid 2000 即可，无需 root | 未实测 |
| 磁贴 1「立即开始屏保」 | 有 root → `su -c 'service call dreams 1'` 直接进屏保 ✅ | root shell 走 `su`；无 root → 打开系统「显示」设置页（v1.2，见下） | 同左 | 无 root → 打开系统「屏保」设置页（v1.1 起） | 未实测 |

**结论（实话）：**

- **Android 5.1 / 6.0 能装、能推、屏保能正常显示**（TV 模拟器实测，root shell）。有 root 的旧电视（如 4.3 的 Letv）走 `su` 那套不变。
- **但无 root 的 Android 5.x 不能靠 `service call dreams 1` 立即进屏保**：实测把 shell 降到 uid 2000 后该命令返回 `Access denied`（API 31 上同样调用却成功，所以这是版本差异，不是配置问题）。Android 6.0 的非 root 未单独测，不要想当然。
- 所以 **Android 5/6 无 root 时**：推送服务、屏保渲染都正常，但只能靠系统自带的屏保触发时机（休眠 / 空闲）进入，或者用遥控器在系统设置里手动选「Agent组合屏保」预览；磁贴 1 会把你送到系统设置页。
- 想用「adb / 磁贴立即进屏保」的 Android 5/6 电视，目前需要 root（`su`）。Android 7–11 没测过，别当成已验证。

## 磁贴 1「立即开始屏保」在无 root 时的行为（v1.2）

普通应用没有 `WRITE_DREAM_STATE`，反射 `IDreamManager.dream()` 会抛 `SecurityException`，`su` 也不可用。这时按顺序尝试打开系统设置页：

| 环境 | 打开的页面 | 说明 |
|---|---|---|
| 手机 / Android 12 TV / 多数厂商 TV | `android.settings.DREAM_SETTINGS` | 标准屏保设置页（API 31 上解析为 `com.android.settings/.Settings$DreamSettingsActivity`）✅ |
| Android TV 5.1.1 / 6.0（AOSP `com.android.tv.settings`） | `com.android.tv.settings/.device.display.DisplayActivity`（「显示」设置页，里面有 **Daydream** 磁贴） | 这两代 TV Settings **没有** `DREAM_SETTINGS` 页面，v1.1 会 `ActivityNotFoundException` 并只弹失败提示；**v1.2 修复**：自动打开「显示」页并 Toast 提示「显示 → 屏保（Daydream）」✅ |
| 其他固件 | 兜底打开 `android.settings.SETTINGS` | 用户自行找到屏保 / Daydream 入口 |

## 未逐台验证的 SoC（同一个 APK，按 Android 版本支持）

| SoC 家族 | 状态 | 说明 |
|---|---|---|
| 晨星 MStar（Letv X3-40 以外机型） | ⚠️ 未验证 | 唯一实测的 MStar 是 Letv X3-40（Android 4.3） |
| 晶晨 Amlogic | ⚠️ 未验证 | 纯 Java 无 native 库，ABI 无关；需系统保留 DreamService 屏保框架 |
| 瑞芯微 Rockchip | ⚠️ 未验证 | 同上 |
| 联发科 MediaTek（电视线） | ⚠️ 未验证 | 同上 |
| 海思 HiSilicon | ⚠️ 未验证 | 同上 |
| 全志 Allwinner | ⚠️ 未验证 | 同上 |
| 高通 Qualcomm / 三星 Samsung / 各品牌自研或定制主板 | ⚠️ 未验证 | 同上 |

不逐台验证的原因：手里只有 Letv X3-40 一台真机和 x86 模拟器，而这是一个**软件项目，不是电视厂商的兼容性认证**——同一份纯 Java 代码按 Android 版本和 DreamService 框架工作，不依赖 SoC。**只要电视是 Android 4.2+ 且系统没删掉屏保（Daydream / Screensaver）框架，这个 APK 就能装；** 但「能不能立即进屏保」取决于该机型是否有 root（见上表），不同厂商固件也可能改掉屏保设置入口或限制 `service call dreams`，以实际输出为准。遇到个别型号的固件差异，有 Agent 的用户可以直接读源码适配（[AGENT_RUNBOOK.md](AGENT_RUNBOOK.md) / [AGENT_INSTALL.md](AGENT_INSTALL.md)），适配结果欢迎 PR 回来。

具体到「品牌 – 型号 – SoC – Android 版本」的常见旧电视清单（乐视、小米、TCL、海信、创维、长虹、康佳、飞利浦、索尼、夏普、松下等约 50 款），见 **[TV_MODELS.md](TV_MODELS.md)**。那张表是公开资料 / 社区报告汇编，用来判断「这台电视大概是哪一类」；**任何一行都不代表本仓库实测过**。

## 没测到的

| 项目 | 情况 |
|---|---|
| 真实 Android 5.0 / 5.1 / 6.0 电视 | 未实测（只测了 android-tv x86 模拟器，且是 root shell） |
| 真实 Android 12+ 电视 | 未实测（只测了 google_apis x86_64 模拟器，无 root） |
| Android 7 / 8 / 9 / 10 / 11 | 未实测（README 里的「Android 7+ 免 root」目前只有 Android 12 实测支撑） |
| Android 5.0（API 21） | android-tv x86 系统镜像的内核只有 3.4，本机 emulator 37.1.11 要求 ≥ 3.10，起不来 → **未实测**（不是「不支持」，是没跑起来；同代的 5.1 已实测） |
| Android 4.2 / 4.4 | 未实测（只测过 4.3） |
| 非中文 / 非英文界面 | 6 语言资源已同步（v1.2 新增文案 6 语言都有），但只截图核对过中文 |

## APK 版本对照

| 版本 | 下载 | SHA-256 | 实测覆盖 |
|---|---|---|---|
| **v1.2**（最新） | [AgentScreensaver.apk](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk) | `CDA8D478858D1E76E89B51860CBE86CFBF5E4D84BC1F4557292431629E6A870B` | Letv X3-40（4.3 真机）、API 22（5.1.1 TV）、API 23（6.0 TV）、API 31（12，无 root） |
| v1.1 | [AgentScreensaver.apk](https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.1/AgentScreensaver.apk) | `C47E7760927A1B12E20A55B6A850CF1B3980778D69D96DEAB799725B894806BF` | Letv X3-40（4.3 真机）、API 31（12，无 root）。Android 5/6 上磁贴 1 的无 root 兜底会失败（v1.2 修复） |

v1.2 相对 v1.1 只改了一处行为（外加 6 语言各 1 条新文案、版本号 2→3 / 1.1→1.2）：无 root 且没有 `DREAM_SETTINGS` 页面时，磁贴 1 改为打开 Android TV 5.x/6.x 的「显示」设置页（Daydream 入口）。其余代码未动。

## 自己复现 / 验证一台新电视

```powershell
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'; $tv = '<电视IP>:5555'
& $adb connect $tv
& $adb -s $tv install -r build-out\AgentScreensaver.apk                  # 4.3 的 Letv 不要用这行
& $adb -s $tv shell am startservice -n com.agent.screensaver/.PushServerService
& $adb -s $tv shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
& $adb -s $tv shell settings put secure screensaver_enabled 1
& $adb -s $tv shell service call dreams 1                                # 无 root 的 Android 5.x 会被拒
& $adb -s $tv shell "dumpsys dreams | grep mCurrentDreamName"            # …/DreamSaver 即已进入
curl.exe -s http://<电视IP>:8899/status
```

更多操作细节、排错与安全红线见 [AGENT_RUNBOOK.md](AGENT_RUNBOOK.md) 与 [../AGENTS.md](../AGENTS.md)。
