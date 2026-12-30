# TV-screen-4-agent

向 Android 电视（如乐视 X3 系列）推送消息/信息的 Agent 屏保应用。

## 功能

- **WP8 Metro 风格磁贴界面**：2 列彩色磁贴，DPAD 十字键导航
- **局域网 HTTP 推送**：端口 `8899`，`curl` 推文本/JSON
- **UDP 自动发现**：每 5s 广播一条 JSON（`局域网自动发现`）
- **磁贴选中态**：浮出放大（1.05x）+ 灰色投影阴影，去白框
- **消息队列**：列表显示（FIFO，默认 30 条），支持天气/自定义颜色/上下滚动
- **IR 唤醒键**：设置遥控器唤醒键，任意键唤醒屏保
- **屏保右下角**：日期后显示**电视 IP** + **小 QR 码**（编码 `http://<ip>:8899/skill`，手机 agent 扫码连接 skill）

## 目录

```
AgentScreensaver-src/        # Android 源码（java + res + assets）
  java/com/agent/screensaver/
    MainActivity.java        # 磁贴界面 + 浮出/阴影
    PushServerService.java   # HTTP/UDP 推送服务（8899）
    DreamSaver.java          # 屏保（DreamSaver）实现
    TileGridView.java        # GridView 子类（选中磁贴最上层）
    MsgStore.java            # 消息队列
build.ps1                    # 构建脚本（aapt + javac + d8 + apk 打包）
build-out/AgentScreensaver.apk   # 构建产物
```

## 构建

```powershell
powershell -File build.ps1
# 产物：build-out/AgentScreensaver.apk
```

## 安装（需 root）

```bash
adb push build-out/AgentScreensaver.apk /data/local/tmp/
adb shell su -c 'pm install -r /data/local/tmp/AgentScreensaver.apk'
adb shell am start -n com.agent.screensaver/.MainActivity
```

## 推送消息

```bash
# 推送文本（列表入队）
curl -X POST http://<电视IP>:8899/push -H "Content-Type: application/json" \
  -d '{"text":"你好"}'

# 查看状态 / 清空
curl http://<电视IP>:8899/status
curl -X POST http://<电视IP>:8899/clear
```

## 自动发现

监听 UDP `8899`，每 5s 广播一条 JSON（含电视 IP、端口），局域网内任意设备可发现。

## 许可

[MIT](LICENSE)
