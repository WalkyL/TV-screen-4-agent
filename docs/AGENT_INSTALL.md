# 给 Agent 的安装与取权限手册

**目标**：让一个没有人工干预的 agent 替用户把 AgentScreensaver 装到 Android 电视上，并在条件不满足时（没授权、没 root、找不到设置页）知道该做什么、该让用户做什么、以及什么不能做。

- 适用：APK **v1.2 及以后**（`versionCode ≥ 3`）。下载：<https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk>
- 配套：全流程与排错 [AGENT_RUNBOOK.md](AGENT_RUNBOOK.md) · 坐标表（SoC × Android 版本）[SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) · 普通用户 U 盘安装 [USB_INSTALL.md](USB_INSTALL.md) · 按型号查 SoC / Android 版本 [TV_MODELS.md](TV_MODELS.md)（公开资料汇编，非实测） · 安全红线 [../AGENTS.md](../AGENTS.md)
- 所有命令在 Windows PowerShell 下，`$adb = 'D:\Android\Sdk\platform-tools\adb.exe'`，`$tv = '<电视IP>:5555'`。先 `& $adb connect $tv`。

---

## 0. 三条底线（先读）

1. **不自行提权**：不利用漏洞、不刷机、不静默装 root 工具、不绕过电视上的授权弹窗。root 只能由设备所有者（用户）自己确认：在电视上点 SuperSU / Magisk 的「允许」、打开厂商设置里的 root 开关、或用用户自己的 root 固件。agent 能做的是：**检测已有 `su`、把授权弹窗指给用户、用户确认后重试、没 root 就走无 root 方案**。
2. **不清数据**：不 `pm uninstall` / `pm clear` / `POST /clear`；屏保运行时**不发**方向键 / OK / 删除键（会删当前高亮消息）。真机不 `reboot`、不按 POWER。
3. **先读输出再决定**：每条命令看结果（`Success` / `Failure [...]` / `uid=`），失败按 §4 查，不要盲目重试。

**TL;DR —— 权限不足时的标准动作**：

1. `adb devices` 是 `unauthorized` → 请用户在电视上点「允许 USB 调试」（§2.1）。
2. `adb shell id` 是 `uid=0` → 直接 root 流程（§3B）；是 `uid=2000` → `adb shell which su`。
3. 有 `su` → `adb shell "su -c id"`；被拒/卡住 = 电视上有授权弹窗 → 请用户点「允许」→ 重试（§2.2）。
4. 没有 `su` → **无 root 流程**（§3A）：能装能推能显示；但 5.x 无 root 不能 `service call dreams 1`，改走「打开系统设置页」兜底（§3C），并如实告诉用户边界（§2.3）。
5. 永远不为了拿权限去利用漏洞 / 刷机 / 静默装 root 工具 / 绕过弹窗。

---

## 1. 探测（只读，先做这一步）

```powershell
& $adb devices -l
$sdk  = (& $adb -s $tv shell getprop ro.build.version.sdk).Trim()        # 18 / 22 / 23 / 31 ...
$rel  = (& $adb -s $tv shell getprop ro.build.version.release).Trim()
$abi  = (& $adb -s $tv shell getprop ro.product.cpu.abi).Trim()
$id   = (& $adb -s $tv shell id).Trim()                                  # uid=0(root) 或 uid=2000(shell)
$su   = ((& $adb -s $tv shell "which su" 2>$null) -join '').Trim()       # 空 = 没找到 su
$char = (& $adb -s $tv shell getprop ro.build.characteristics).Trim()
```

判定：

| 探测结果 | 含义 | 去哪 |
|---|---|---|
| `adb devices` 没有设备 / `unauthorized` / `offline` | 调试没开或没授权 | §2.1 |
| `$sdk` 为空或 `< 17` | 不是 Android 或低于 `minSdk 17`（Android 4.2） | 告知用户不支持，停止 |
| `$id` 以 `uid=0` 开头 | adb 已经是 root shell（userdebug 模拟器常见） | §3B（root 流程） |
| `$id` 是 `uid=2000`，`$su` 非空 | 有 `su`，但需要授权 | §2.2 → §3B |
| `$id` 是 `uid=2000`，`$su` 为空 | 无 root | §3A（无 root 流程） |

> 模拟器 / 自己拥有的测试设备：可以 `adb root`（`restarting adbd as root`），之后 `adb shell id` 应为 `uid=0`。**生产固件的真机 `adb root` 会失败（`adbd cannot run as root in production builds`），不要反复试。**

---

## 2. 条件不满足时：怎么「取权限」

### 2.1 ADB 没连上 / 未授权（`unauthorized`）

- **`unauthorized`**：电视上会弹「允许 USB 调试吗？」，请用户用遥控器点 **允许**（可勾「一律允许」）；然后 `& $adb reconnect offline` 或 `& $adb connect $tv` 重试。用户点完前不要反复 `adb kill-server`。
- **完全没设备**：电视「设置 → 关于 → 连点版本号」打开开发者选项 → 打开「USB 调试 / ADB 网络调试」；或先用 USB 连一次 `& $adb tcpip 5555`。各品牌路径不同，给用户文字指引即可。
- **`offline` / `error: closed`**：`& $adb disconnect; & $adb connect $tv`；再不行 `& $adb kill-server; & $adb start-server; & $adb connect $tv`。

### 2.2 有 `su` 但被拒（SuperSU / Magisk 弹窗）

```powershell
& $adb -s $tv shell "su -c id"          # 期望：uid=0(root) gid=0(root) ...
```

- 若**卡住**或输出 `Permission denied` / 空：电视屏幕上大概率有 SuperSU / Magisk 授权弹窗。**截图确认**（`& $adb -s $tv exec-out screencap -p > D:\UserTemp\tv_screen.png`，若失败改用 `screencap -p /data/local/tmp/x.png` + `pull`），把看到的弹窗内容告诉用户，请用户在电视上点 **允许 / 授予 / Grant**（SuperSU 首次可能还要「记住选择」）。
- 用户点完再跑一次 `su -c id`，得到 `uid=0` 即拿到权限。
- 用户若明确说「你帮我点」：先截图看清弹窗位置，再用 `& $adb -s $tv shell input tap <x> <y>`（或 `input keyevent`）去点；**不要**在没确认弹窗内容时盲按。这是遥控器焦点不可控的场景，按错可能删消息。
- 一直 `Permission denied`：让用户打开 SuperSU / Magisk 应用看拒绝记录；仍不行按 §3A 无 root 处理。

### 2.3 没有 `su`（无 root）

**如实告诉用户**：这个 APK 能装、能推、屏保能显示；但 Android 5.x 无 root 时 `service call dreams 1` 被拒（实测 `Access denied`），**不能立即进屏保**，只能等系统休眠/空闲触发，或在系统设置里手动预览。Android 12（API 31）无 root 可以直接调。想「立即进屏保」的 5/6 电视需要 root——**root 是用户自己的决定**，agent 不代刷、不代装 root 工具、不利用漏洞。

无 root 仍然能做的：`adb install -r`、`am startservice`、`/status`、`/push`、`settings put secure screensaver_components` + `screensaver_enabled 1`（若被拒见 §2.4）、磁贴 1 打开系统设置页。

### 2.4 `settings put secure` 被拒（SecurityException / Permission Denial）

```powershell
& $adb -s $tv shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
& $adb -s $tv shell settings put secure screensaver_enabled 1
```

- 无 root 的 shell 被拒 → 有 root 的话改走 `& $adb -s $tv shell "su -c 'settings put secure …'"`。
- 都没有 → 只能请用户在电视 **设置 → 屏保 / Daydream** 里手动选「Agent组合屏保」（Android TV 5/6：显示 → Daydream）。

### 2.5 模拟器 / 测试设备（可以随便折腾）

```powershell
& $adb -s emulator-5560 root                     # userdebug 镜像
& $adb -s emulator-5560 shell id                 # uid=0(root)
```

---

## 3. 安装 + 启动（按 §1 判定选一条）

### 3A. 无 root 的新电视（Android 12 实测；Android 7–11 未测）

```powershell
& $adb -s $tv install -r build-out\AgentScreensaver.apk        # 期望：Success
& $adb -s $tv shell am startservice -n com.agent.screensaver/.PushServerService
& $adb -s $tv shell am start -n com.agent.screensaver/.MainActivity
& $adb -s $tv shell settings put secure screensaver_components com.agent.screensaver/.DreamSaver
& $adb -s $tv shell settings put secure screensaver_enabled 1
& $adb -s $tv shell service call dreams 1                     # API 31 实测成功；其他版本看输出，被拒转 §2.3
curl.exe -s http://<电视IP>:8899/status                        # {"ok":true,...}
```

### 3B. 有 root（Android 4.3 乐视必须走这条；5.1/6.0 想立即进屏保也要）

```powershell
& $adb -s $tv push build-out\AgentScreensaver.apk /data/local/tmp/AgentScreensaver.apk
& $adb -s $tv shell "su -c 'pm install -r /data/local/tmp/AgentScreensaver.apk'"   # 期望：Success；乐视勿用 adb install -r（会 Killed）
& $adb -s $tv shell "su -c 'am startservice -n com.agent.screensaver/.PushServerService'"
& $adb -s $tv shell "su -c 'am start -n com.agent.screensaver/.MainActivity'"
curl.exe -s http://<电视IP>:8899/status
```

- 已经 adb 是 root shell 的模拟器（API 22/23）：`adb install -r` 直接可用，`am startservice` 不用 `su`。
- 旧 AOSP `su`（API 22）**不支持 `-c`**：此时 adb 本身就是 uid 0，直接用 `adb shell pm install -r …` / `adb shell am startservice …` 即可。

### 3C. 设为系统屏保 / 立即进入（按能力选）

| 能力 | 做法 |
|---|---|
| 有 root（Letv 4.3、API 22/23 root shell） | `su -c 'service call dreams 1'` → `su -c 'dumpsys dreams'` 见 `mCurrentDreamName=ComponentInfo{com.agent.screensaver/com.agent.screensaver.DreamSaver}`、`su -c 'dumpsys power'` 见 `mWakefulness=Dreaming`；退出 `su -c 'service call dreams 2'` |
| 无 root 且 API 31（实测） | `adb shell service call dreams 1` / `2`（shell uid 2000 可调） |
| 无 root 的其他版本 | 先试 `adb shell service call dreams 1`，输出里出现 `ffffffff … 'A.c.c.e.'`（Access denied）即被拒 → 走下面兜底 |
| 无 root 兜底：打开系统设置页 | `adb shell am start -a android.settings.DREAM_SETTINGS`（Android 12 → `com.android.settings/.Settings$DreamSettingsActivity`）；Android TV 5/6 → `adb shell am start -n com.android.tv.settings/.device.display.DisplayActivity`（「显示」页 → Daydream）；还不行 `adb shell am start -a android.settings.SETTINGS` |
| 兜底后 | 请用户在电视上选中「Agent组合屏保」（选中即预览），之后由系统自动触发 |

> 磁贴 1「立即开始屏保」在 app 里会自动按上面顺序尝试（v1.2），agent 也可以直接走 §3C。

---

## 4. 常见失败 → 下一步

| 输出 / 现象 | 含义 | 下一步 |
|---|---|---|
| `adb install -r` 输出 `Killed` | 乐视 4.3 上不能用流式安装 | 走 §3B：`push` + `su -c 'pm install -r …'` |
| `Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]` | 签名不一致 | **不要卸载**（会清数据）；先备份 `shared_prefs`，找回原签名 keystore，或问用户 |
| `Failure [INSTALL_FAILED_OLDER_SDK]` | API < 17 | 不支持 |
| `Permission Denial: … not exported from uid …` | 装的是 v1.0 或更早 | 用 v1.2；或 `am start -n …/.MainActivity` 也会拉起服务 |
| `su: not found` / `Permission denied` | 无 su 或没授权 | §2.2 / §2.3 |
| `adb shell service call dreams 1` → `Parcel(… ffffffff … 'A.c.c.e.'…)` | Access denied（Android 5.1 非 root 实测） | 有 root 用 `su -c`；没 root 走 §3C 兜底 |
| 磁贴 1 打开「显示」页而非屏保页 | 正常（Android TV 5/6，v1.2 行为） | 在 Daydream 磁贴里选「Agent组合屏保」；日志出现 `open settings failed: … ActivityNotFoundException` 说明是 v1.1，升级 v1.2 |
| `settings put secure` 报 `SecurityException` | 无权限写 secure 设置 | §2.4 |
| `/status` 无响应 | 服务没起来 / IP 变了 | `am startservice …` 再试；确认 IP（DHCP）；开机后 Android 12 要等约 1.5 min |
| `dumpsys` 输出 `Permission Denial: can't dump …` | 非 root shell 不能 dump | 用 `su -c 'dumpsys …'`；无 root 时看 `/status` 和用户确认 |

**完整版**（安装、更新、按键注入、误删恢复、回滚、各版本实测）：[AGENT_RUNBOOK.md](AGENT_RUNBOOK.md)。

---

## 5. 验收清单（装完给用户的交代）

- [ ] `dumpsys package com.agent.screensaver` 的 `versionName` 是 `1.2`（`versionCode=3`）
- [ ] `/status` 返回 200，`queue` 数符合预期（新装为 0）
- [ ] `screensaver_components` = `com.agent.screensaver/.DreamSaver`、`screensaver_enabled` = 1（或已请用户在系统设置里选好）
- [ ] 屏保能显示（`mCurrentDreamName=…DreamSaver` / 截图确认），退出后服务仍存活、`/status` 仍 200
- [ ] 开机自启：真机未测的版本不要声称验证过
- [ ] 如实告诉用户：哪些是实测的（见 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md)），哪些只是推断；有没有用 root、root 是谁给的
- [ ] 清理电视上 `/data/local/tmp` 里的临时 APK / 截图；仓库不提交备份、截图、日志
