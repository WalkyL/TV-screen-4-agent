# TV Agent MCP 服务器

给**任意 MCP 客户端**用的轻量 MCP 服务器：把乐视电视屏保推送 + DLNA / AirPlay / Miracast 入口包装成 MCP 工具。
**纯 Python 标准库**（无第三方依赖），stdio + 可选 HTTP/SSE，**不限于 DSH**——Claude Code、Codex、grok-build、Hermes 等任何支持 MCP 的 agent 都能接。

```
mcp/tv_mcp_server.py          # 服务器（单文件）
```

## 启动

```bash
# stdio MCP（默认，供本机 agent 用）
python tv_mcp_server.py

# 指定电视 IP（否则自动发现；电视 DHCP 换地址后会自动重新发现）
python tv_mcp_server.py --tv 192.168.1.37

# HTTP/SSE MCP（远程 agent / 跨机）
python tv_mcp_server.py --http 9000
```

环境变量：`TV_IP`（电视 IP）、`TV_MCP_HTTP`（HTTP 端口）。电视 IP 变化时**无需重启**（服务自动重新发现，`tv_discover` 可强制刷新）。

## 工具

### 电视发现 / 屏保推送（tv-push skill，HTTP 8899）
| 工具 | 说明 |
|---|---|
| `tv_discover` | UDP 8899 发现电视，返回当前 `host`/`push`/`status`/`skillUrl`/`city`/`queue`/`scrollSpeed` |
| `tv_status` | 查询队列状态（`queue`/`max`/当前消息/`wakeKey`/`scrollSpeed`/`city`） |
| `tv_push` | 追加一条消息：`title`/`text`/`image`(base64 PNG/JPEG 背景)/`images`(base64 图数组，多图轮播)/`audio`(MP3 URL 或 base64，模式A 背景乐，收到即循环)/`slides`([{image,audio}] 每图各自音频)/`interval`(轮播间隔ms)/`loop`(音频循环)/`color`/`mode`(append/replace)/`duration`(废弃) |
| `tv_audio` | 播放/停止 MP3：`url`(http(s) MP3 或电视本地文件) / `b64`(base64 MP3) / `action`=stop / `loop`=True 循环 |
| `tv_audio_status` | 查询当前是否在播放（`{"playing":bool}`） |
| `tv_clear` | 清空队列 |
| `tv_limit` | 读（省略 `max`）或设（1–200）队列上限 |
| `tv_skill` | 获取 tv-push skill 全文 |

### DLNA（UPnP AV，端口 49152）
| 工具 | 说明 |
|---|---|
| `dlna_discover` | SSDP 发现 MediaRenderer（IP/`friendlyName`/UUID/控制端点） |
| `dlna_state` | 播放状态（GetTransportInfo + GetMediaInfo + GetVolume） |
| `dlna_cast` | 投屏：`url` 外部地址 **或** `local_path` 本地文件（**内置 Range(206) 服务**）；`kind`=video/audio |
| `dlna_play` / `dlna_pause` / `dlna_stop` | 播放控制 |
| `dlna_seek` | 跳转（`target` 如 `0:00:05`，`unit`=REL_TIME） |
| `dlna_volume` | 读（省略 `value`）或设（0–100）音量 |

> ⚠️ **关键**：`dlna_cast` 用 `local_path` 时走**内置 Range(206) 服务器**——电视 DLNA 播放器**依赖 Range(206)**，普通 `http.server` 返回 200 全文件会导致**没声音/播放失败**。用 `local_path` 即可规避。

### 入口探测
| 工具 | 说明 |
|---|---|
| `airplay_check` | 探测 AirPlay 端口（7100/7000/5000）；AirPlay 为 Apple 私有协议，仅探测入口 |
| `miracast_check` | 探测 Wi-Fi Direct/Miracast 能力（adb `dumpsys wifi`，adb 离线则降级报告） |

## 接入其它 agent

该服务器为标准 MCP（JSON-RPC 2.0，stdio），任何 MCP 客户端以 **stdio 子进程**方式接入即可。

### Claude Code
项目根 `.mcp.json`（或 `claude mcp add tv -- python ...`）：
```json
{
  "mcpServers": {
    "tv": {
      "command": "python",
      "args": ["<本仓库>/mcp/tv_mcp_server.py"],
      "env": { "TV_IP": "192.168.1.37" }
    }
  }
}
```

### Codex（OpenAI Codex CLI）
`~/.codex/config.toml`：
```toml
[mcp_servers.tv]
command = "python"
args = ["<本仓库>/mcp/tv_mcp_server.py", "--tv", "192.168.1.37"]
```

### DSH
在 MCP 配置里加一个 stdio 服务器（同 wechat-use-kiri 方式）：
```json
{
  "tv": {
    "command": "python",
    "args": ["<本仓库>/mcp/tv_mcp_server.py"],
    "env": { "TV_IP": "192.168.1.37" }
  }
}
```

### grok-build / hermes / 其它
任何支持 **stdio MCP** 的 agent：以 `python <本仓库>/mcp/tv_mcp_server.py` 为命令接入；支持 HTTP 的用 `--http 9000`（`http://<host>:9000`，SSE）。

> 通用规则：`command` = `python`，`args` = `["<绝对路径>/mcp/tv_mcp_server.py"]`（可加 `--tv <IP>`），`env.TV_IP` 可选。

## 示例

```bash
# 推送一条消息（经 MCP 工具 tv_push，参数 {"text":"北京 晴 22°C","color":"#FF9800"}）
# 投屏本地视频（自动 Range 服务 + 规避没声音 bug）
# dlna_cast 参数 {"local_path":"/path/movie.mp4","kind":"video","title":"movie"}
```

## 说明
- 电视 IP 变化（DHCP）自动发现；也可固定 `--tv`/`TV_IP`。
- DLNA/AirPlay/Miracast 为电视端 HappyCast（DMR-1.50）提供；`airplay_check`/`miracast_check` 仅探测入口，实际 AirPlay/Miracast 投屏需对应协议客户端。
