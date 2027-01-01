# U 盘安装（不用电脑、不用 Agent）

适用：想给电视装上 Agent 屏保，但不想开 ADB、也不想用 Agent 的人。
**坐标是 SoC 族 × Android 版本**，不是品牌 / 型号；全项目只有一个通用 APK，所有 SoC 共用同一个文件。

## 1. 先确认坐标

| 要确认的 | 怎么查 |
|---|---|
| **Android 版本** | 电视「设置 → 关于 / 系统信息 / 设备偏好设置 → 关于」里找「Android 版本」或「版本号」，记下如 `4.3`、`5.1.1`、`6.0`、`9`、`12`。不同品牌菜单名不同，找「关于」即可 |
| **SoC** | 看背贴完整型号，到 [TV_MODELS.md](TV_MODELS.md) 查这一行；查不到就看说明书或官网参数。**查不到 SoC 也没关系**：APK 不按 SoC 分包，只要 Android 版本够 |

对照 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md) 看这个组合实测到哪一步（能装 ≠ 每个功能都能用）。

**硬门槛**：`minSdk 17` = **Android 4.2 以下装不上**（例如乐视超级电视 X60 是 Android 4.1 ❌）。

## 2. 下载 APK

- 下载 v1.2：<https://github.com/WalkyL/TV-screen-4-agent/releases/download/v1.2/AgentScreensaver.apk>
- 可选校验：SHA-256 `CDA8D478858D1E76E89B51860CBE86CFBF5E4D84BC1F4557292431629E6A870B`
- **不需要按 SoC 分别下载**：纯 Java、无 native 库，一个包覆盖所有 SoC 和 ABI。

## 3. 拷到 U 盘

- U 盘格式用 **FAT32**（老电视兼容性最好），把 `AgentScreensaver.apk` 放根目录或任意文件夹。
- 不要解压、不要改成 `.zip`；文件名保持 `AgentScreensaver.apk` 即可。

## 4. 在电视上安装

1. 把 U 盘插到电视 USB 口。
2. 打开电视自带的「文件管理 / 媒体中心 / 本地文件 / U 盘」，找到 `AgentScreensaver.apk`，确认安装。
3. 若提示「禁止安装未知来源应用」：到「设置 → 安全 / 应用」打开「允许未知来源」或「允许安装未知应用」再试。
4. 电视没有文件管理器时，看有没有自带的「应用安装器」；没有的话这一步可能做不了。

> **U 盘是本项目最早的安装方式**：乐视 X3-40（Android 4.3）最初就是把 APK 拷进 U 盘、在电视上装好的；adb 是后来为了自动化和批量操作才加的路（老乐视上 `adb install` 会 `Killed`，要走 `su -c 'pm install -r'`，见 [AGENT_INSTALL.md](AGENT_INSTALL.md)）。其他机型没有逐台验证，但 Android 4.2+ 的电视用 U 盘装 APK 是通用做法。个别机型如果被安装入口或「未知来源」限制拦住，按上面第 3 条处理；仍不行再走 adb。

## 5. 设为屏保

1. 先打开一次「Agent 屏保」App，确认能启动、能看到磁贴界面。
2. 进系统设置里的屏保 / Daydream：
   - 多数 Android TV / 手机式设置：**设置 → 屏保**；
   - Android TV 5.x / 6.x：**设置 → 显示 → 屏保（Daydream）**（没有独立「屏保」页）。
3. 选中 **「Agent组合屏保」**，即预览生效；之后系统空闲 / 休眠时会自动进入。
4. 能力边界（实测，见 [SUPPORT_MATRIX.md](SUPPORT_MATRIX.md)）：
   - Android 4.x 老电视：安装、立即进屏保、开机自启需要 root；
   - Android 5.x 无 root：能装、能推、能显示，但不能用 `service call dreams 1` 立即进屏保，只能等系统触发或在设置里手动预览；
   - Android 12 模拟器（无 root）：可安装 / 推送 / 立即进屏保 / 开机自启；真实 7–11 未实测。

## 6. 之后怎么推消息

电视和推送设备（电脑 / 手机 / Agent）在同一局域网，电视的 `PushServerService` 开 HTTP 8899：

- 浏览器打开 `http://<电视IP>:8899/status` 能看到 `{"ok":true,...}` 就说明服务正常；
- 推送文字用 `POST http://<电视IP>:8899/push`，请求体 `{"text":"你好"}`；字段说明见 [README.md](../README.md) 的 HTTP 接口一节。

查不到电视 IP 时：看 App 主界面「状态」磁贴，或让同一局域网里支持 UDP 广播的设备发现（每 5s 广播一次，详见 README）。
