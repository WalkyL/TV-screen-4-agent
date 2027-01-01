# AGENTS.md — 给自动化 agent 的操作须知

本仓库是 Android TV 屏保 **AgentScreensaver**（包名 `com.agent.screensaver`）：通过局域网 HTTP 8899 向电视推送消息、图片、音频。

## 先读哪份

| 文档 | 内容 |
|---|---|
| [README.md](README.md) | 功能、HTTP 接口、`/push` 字段、硬件支持 |
| [docs/AGENT_INSTALL.md](docs/AGENT_INSTALL.md) | **替用户安装 / 取权限**：探测设备 → root / 无 root 流程 → ADB 未授权、SuperSU 弹窗、无 su、写设置被拒时怎么办 → 验收清单。**安装/更新先看这份** |
| [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) | **构建 → 安装 → 验证 → 排错** 全流程，agent 自助安装/调试照这份做 |
| [docs/SUPPORT_MATRIX.md](docs/SUPPORT_MATRIX.md) | SoC – 安卓版本 – APK 支持列表：哪些真测过、哪些只是推断、每个版本能干什么 |
| [docs/USB_INSTALL.md](docs/USB_INSTALL.md) | U 盘安装（本项目最早的安装方式，乐视 X3-40 就是这样装的）：先确认 SoC / Android 版本坐标 → 下载通用 APK → 电视上安装并设为屏保（其他机型未逐台验证） |
| [docs/TV_MODELS.md](docs/TV_MODELS.md) | 品牌 – 型号 – SoC – Android 版本速查（公开资料 / 社区报告汇编，**不是实测**）：用户报出电视型号时先查这里判断大概属于哪一类 |
| [AgentScreensaver-src/assets/skill.md](AgentScreensaver-src/assets/skill.md) | 推送 API 的完整说明（电视上 `GET /skill` 返回同一份） |

## 铁律（先看；违反会损坏用户数据或电视状态）

1. **别删 / 别清用户消息**：`POST /clear` 清空队列；**屏保在前台时 `CENTER(23)` / `DEL` 会删除当前高亮消息**（实测事故：屏保在前台时发导航键误删了消息，靠备份恢复）。屏保运行时**不要**发方向键、OK、删除键。
2. **别改用户设置**：界面语言（用户为中文）、滚动速度、音频时长、熄屏延迟、地点、唤醒键、消息队列；不要改系统 `screen_off_timeout`（这台电视是 `240000`）。测试若改过必须恢复原值。
3. **别让电视待机 / 重启**：不要发 `input keyevent 26`（POWER），不要 `reboot`；不要 `pm uninstall` / `pm clear`（会清掉设置和消息）。（本地 TV 模拟器可随意重启/清数据，但用户真机不行）
4. **老乐视（Android 4.3）安装更新**用 `su -c 'pm install -r …'`；**不要用 `adb install -r`**（在这台电视上会 `Killed`，不更新）。**Android 12 新电视**可直接 `adb install -r`（实测成功，见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) §11）；Android TV 5.1/6.0 模拟器（镜像 adbd 默认 root）也可直接 `adb install -r`（§12）。真机 Android 5/6/7–11 未实测。
5. 不要在这台乐视上 `uiautomator dump`（会踢掉 adb 连接；模拟器上可以用）；不要代用户发布任何内容到社交平台。
6. 操作前先备份 `shared_prefs`；操作后把电视恢复成原状态（屏保在跑就让它继续跑）并如实汇报做了什么、验证了什么。
7. **取权限的红线**：不利用漏洞、不刷机、不静默装 root 工具、不绕过电视上的授权弹窗。有 `su` 时先 `su -c id`；被拒就让用户在电视上点「允许」后再试；没 root 就按 [docs/AGENT_INSTALL.md](docs/AGENT_INSTALL.md) §2.3 如实告知用户无 root 的能力边界（能装能推能显示，但 5.x 无 root 不能 `service call dreams 1` 立即进屏保）。root 只能由设备所有者自己确认。

## 最快路径（PowerShell）

```powershell
cd D:\workspaces\Retired-TV\tools\screensaver
pwsh -NoProfile -File build.ps1          # 末尾必须是 BUILD OK
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'; $tv = '192.168.1.37:5555'
& $adb connect $tv
& $adb -s $tv push build-out\AgentScreensaver.apk /data/local/tmp/AgentScreensaver.apk
& $adb -s $tv shell "su -c 'pm install -r /data/local/tmp/AgentScreensaver.apk'"   # 期望 Success
& $adb -s $tv shell "su -c 'am startservice -n com.agent.screensaver/.PushServerService'"
& $adb -s $tv shell "su -c 'am start -n com.agent.screensaver/.MainActivity'"
curl.exe -s http://192.168.1.37:8899/status
```

每一步的期望输出、验证命令与失败处理见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md)。

## 环境（这台机器已装好）

- Windows + PowerShell（`pwsh`）；adb：`D:\Android\Sdk\platform-tools\adb.exe`
- 构建依赖（aapt / d8 / zipalign / apksigner、JDK 17、android-35 的 `android.jar`、签名 keystore）路径硬编码在 [build.ps1](build.ps1) 顶部
- 实测设备：Letv X3-40，Android 4.3（API 18），`armeabi-v7a`，1920×1080，有 root（`su`），`192.168.1.37:5555`（DHCP，IP 可能变）
- 第二台已验证设备：Android 12 TV 模拟器 AVD `agent_tv_api31`（API 31，google_apis x86_64，1920×1080，**无 root**），adb 序列号 `emulator-5560`；同一份 v1.2 APK 可免 root 安装/推送/进屏保。流程见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) §11；真机 Android 12+ 尚未实测
- 第三台已验证设备：Android TV 模拟器 AVD `agent_tv_api22`（Android 5.1.1 / API 22，android-tv x86，端口 5556，`emulator-5556`）和 `agent_tv_api23`（Android 6.0 / API 23，android-tv x86，端口 5558，**AVD 已删除**）。两份镜像 adbd 默认 root（uid 0），v1.2 可安装/推送/进屏保/开机自启；但无 root 的 uid 2000 在 5.1 上调 `service call dreams 1` 被拒（`Access denied`），6.0 非 root 未单独测。流程见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) §12；真机 Android 5/6 尚未实测
- 当前版本：v1.2（`versionCode 3`），`build-out\AgentScreensaver.apk` 144353 字节，SHA-256 `CDA8D478858D1E76E89B51860CBE86CFBF5E4D84BC1F4557292431629E6A870B`；已发布到 GitHub Release `v1.2`（`v1.1` 仍可下载）
- 代码约束：纯 Java、无 native 库；`minSdk 17 / targetSdk 25`；界面文案 6 语言（zh/en/ru/sr/es/de）需同步改 `res/values-*`、`Lang.java`、`PlaceNames.java`
- 提交：不要把截图、日志、`shared_prefs` 备份（含用户消息）、keystore 提交进仓库；`*.png`、`build-out/`、`mcp/` 已在 `.gitignore`
