# AGENTS.md — 给自动化 agent 的操作须知

本仓库是 Android TV 屏保 **AgentScreensaver**（包名 `com.agent.screensaver`）：通过局域网 HTTP 8899 向电视推送消息、图片、音频。

## 先读哪份

| 文档 | 内容 |
|---|---|
| [README.md](README.md) | 功能、HTTP 接口、`/push` 字段、硬件支持 |
| [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) | **构建 → 安装 → 验证 → 排错** 全流程，agent 自助安装/调试照这份做 |
| [AgentScreensaver-src/assets/skill.md](AgentScreensaver-src/assets/skill.md) | 推送 API 的完整说明（电视上 `GET /skill` 返回同一份） |

## 铁律（先看；违反会损坏用户数据或电视状态）

1. **别删 / 别清用户消息**：`POST /clear` 清空队列；**屏保在前台时 `CENTER(23)` / `DEL` 会删除当前高亮消息**（实测事故：屏保在前台时发导航键误删了消息，靠备份恢复）。屏保运行时**不要**发方向键、OK、删除键。
2. **别改用户设置**：界面语言（用户为中文）、滚动速度、音频时长、熄屏延迟、地点、唤醒键、消息队列；不要改系统 `screen_off_timeout`（这台电视是 `240000`）。测试若改过必须恢复原值。
3. **别让电视待机 / 重启**：不要发 `input keyevent 26`（POWER），不要 `reboot`；不要 `pm uninstall` / `pm clear`（会清掉设置和消息）。（本地 TV 模拟器可随意重启/清数据，但用户真机不行）
4. **老乐视（Android 4.3）安装更新**用 `su -c 'pm install -r …'`；**不要用 `adb install -r`**（在这台电视上会 `Killed`，不更新）。**Android 7+ / Android 12 新电视**可直接 `adb install -r`（实测成功，见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) §11）。
5. 不要在这台乐视上 `uiautomator dump`（会踢掉 adb 连接；模拟器上可以用）；不要代用户发布任何内容到社交平台。
6. 操作前先备份 `shared_prefs`；操作后把电视恢复成原状态（屏保在跑就让它继续跑）并如实汇报做了什么、验证了什么。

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
- 第二台已验证设备：Android 12 TV 模拟器 AVD `agent_tv_api31`（API 31，google_apis x86_64，1920×1080，**无 root**），adb 序列号 `emulator-5560`；同一份 v1.1 APK 可免 root 安装/推送/进屏保。流程见 [docs/AGENT_RUNBOOK.md](docs/AGENT_RUNBOOK.md) §11；真机 Android 12+ 尚未实测
- 代码约束：纯 Java、无 native 库；`minSdk 17 / targetSdk 25`；界面文案 6 语言（zh/en/ru/sr/es/de）需同步改 `res/values-*`、`Lang.java`、`PlaceNames.java`
- 提交：不要把截图、日志、`shared_prefs` 备份（含用户消息）、keystore 提交进仓库；`*.png`、`build-out/`、`mcp/` 已在 `.gitignore`
