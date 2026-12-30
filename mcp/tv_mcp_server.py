#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
tv_mcp_server.py — 轻量 MCP 服务器：乐视电视屏保推送 + DLNA/AirPlay/Miracast 入口
=================================================================================

标准 MCP 协议实现（stdio JSON-RPC 2.0，可选 HTTP/SSE），仅用 Python 标准库，无第三方依赖。
可被任意 MCP 客户端使用：DSH、Claude Code、Codex、grok-build、Hermes 等。

工具一览
--------
TV 发现/屏保（HTTP 8899，tv-push skill）:
  tv_discover    UDP 8899 发现电视（返回当前 host/push/status/skillUrl 等）
  tv_status      GET /status
  tv_push        POST /push  （title/text/image(base64)/images(多图轮播)/audio(URL或base64 MP3,图+音播放)/slides(每图各自音频)/interval/loop/color/duration/mode）
  tv_clear       POST /clear
  tv_limit       GET/POST /limit
  tv_skill       GET /skill  （skill 全文）
  tv_audio       POST /audio （url=http(s) MP3 或 b64=base64 MP3 或 action=stop，loop 循环）
  tv_audio_status GET /audio （当前是否在播放）

DLNA（UPnP AV，端口 49152）:
  dlna_discover  SSDP 发现 MediaRenderer
  dlna_state     GetTransportInfo + GetMediaInfo + GetVolume
  dlna_cast      投屏：接受外部 url 或本地 local_path（内置 Range(206) 服务，规避无声音 bug）
  dlna_play / dlna_pause / dlna_stop / dlna_seek
  dlna_volume    读/设音量

入口探测:
  airplay_check  探测 AirPlay 端口（7100/7000/5000）
  miracast_check 探测 Wi-Fi Direct/WFD（adb dumpsys wifi，adb 离线则报告降级）

用法
----
  python tv_mcp_server.py                       # stdio MCP（默认）
  python tv_mcp_server.py --http 9000           # HTTP/SSE MCP（远程 agent）
  python tv_mcp_server.py --tv 192.168.1.37     # 固定电视 IP（否则自动发现）

环境变量: TV_IP, TV_MCP_HTTP
"""
import sys, os, json, socket, subprocess, re, struct, threading, time, urllib.request, urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

NAME = "tv-agent-mcp"
VERSION = "1.0.0"
TV_PORT = 8899          # 电视 PushServerService TCP 端口
DLNA_PORT = 49152       # 电视 UPnP/DLNA 控制端口
SSDP_ADDR = ("239.255.255.250", 1900)

# ---------- 配置 ----------
TV_IP = os.environ.get("TV_IP", "").strip()
HTTP_PORT = int(os.environ.get("TV_MCP_HTTP") or "0")
def parse_args():
    global TV_IP, HTTP_PORT
    args = sys.argv[1:]
    i = 0
    while i < len(args):
        if args[i] == "--tv" and i+1 < len(args):
            TV_IP = args[i+1].strip(); i += 2
        elif args[i] == "--http" and i+1 < len(args):
            HTTP_PORT = int(args[i+1]); i += 2
        elif args[i] in ("--help", "-h"):
            print(__doc__); sys.exit(0)
        else:
            i += 1

# ---------- HTTP 帮助 ----------
def _http(method, url, body=None, headers=None, timeout=8, rng=None):
    req = urllib.request.Request(url, data=body, method=method)
    if headers:
        for k, v in headers.items():
            req.add_header(k, v)
    if rng:
        req.add_header("Range", rng)
    try:
        r = urllib.request.urlopen(req, timeout=timeout)
        return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()

def http_json(method, url, obj=None, timeout=8):
    body = None
    headers = {}
    if obj is not None:
        body = json.dumps(obj).encode("utf-8")
        headers["Content-Type"] = "application/json"
    st, h, data = _http(method, url, body, headers, timeout)
    txt = data.decode("utf-8", "replace")
    try:
        return st, json.loads(txt) if txt.strip() else None
    except Exception:
        return st, txt

# ---------- 电视发现 ----------
_TV_CACHE = {"ip": None, "ts": 0}

def _local_ip():
    """返回本机到电视/外网的出站 LAN IP。"""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        target = (_TV_CACHE["ip"] or "8.8.8.8", 80)
        s.connect(target)
        return s.getsockname()[0]
    except Exception:
        try:
            return socket.gethostbyname(socket.gethostname())
        except Exception:
            return "127.0.0.1"
    finally:
        s.close()

def udp_discover(timeout=3.0):
    """UDP 8899 发 discover 探测 + 收广播，返回电视信息 dict（含 _host）。"""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        s.bind(("", 8899))
    except Exception:
        try:
            s.bind(("", 0))
        except Exception:
            return None
    s.settimeout(1.0)
    try:
        s.sendto(json.dumps({"discover": 1, "v": 1}).encode(), ("255.255.255.255", 8899))
    except Exception:
        pass
    end = time.time() + timeout
    best = None
    while time.time() < end:
        try:
            data, addr = s.recvfrom(8192)
            j = json.loads(data.decode("utf-8", "replace"))
            if isinstance(j, dict) and (j.get("type") == "agentdream" or "skillUrl" in j):
                j["_host"] = j.get("host") or addr[0]
                best = j
        except Exception:
            pass
    s.close()
    return best

def ssdp_discover(timeout=3.0):
    """SSDP M-SEARCH 找 MediaRenderer，返回 dict（host/location/friendlyName/uuid）。"""
    st = "urn:schemas-upnp-org:device:MediaRenderer:1"
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        sock.bind(("", 0))
        lip = _local_ip()
        if lip and lip != "0.0.0.0":
            sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(lip))
    except Exception:
        pass
    sock.settimeout(1.0)
    msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
           "MX: 3\r\nST: %s\r\n\r\n" % st).encode()
    for _ in range(3):
        try:
            sock.sendto(msg, SSDP_ADDR)
        except Exception:
            break
    end = time.time() + timeout
    results = {}
    while time.time() < end:
        try:
            data, addr = sock.recvfrom(65535)
            txt = data.decode("utf-8", "replace")
            loc = None; usn = None
            for line in txt.split("\r\n"):
                if line.lower().startswith("location:"):
                    loc = line.split(":", 1)[1].strip()
                if line.lower().startswith("usn:"):
                    usn = line.split(":", 1)[1].strip()
            if loc:
                results[loc] = {"host": addr[0], "location": loc, "usn": usn}
        except Exception:
            break
    sock.close()
    if results:
        loc = list(results.keys())[0]
        return results[loc]
    return None

def resolve_tv(force=False):
    """返回 (ip, port)。优先 TV_IP，否则缓存，否则 UDP 发现，否则 SSDP。"""
    global TV_IP
    if TV_IP:
        return TV_IP, TV_PORT
    if not force and _TV_CACHE["ip"] and time.time() - _TV_CACHE["ts"] < 300:
        return _TV_CACHE["ip"], TV_PORT
    ip = None
    d = udp_discover(2.0)
    if d and d.get("_host"):
        ip = d["_host"]
    if not ip:
        r = ssdp_discover(2.0)
        if r and r.get("host"):
            ip = r["host"]
    if ip:
        _TV_CACHE["ip"] = ip
        _TV_CACHE["ts"] = time.time()
    return ip, TV_PORT

def base_url():
    ip, port = resolve_tv()
    if not ip:
        raise RuntimeError("未发现电视：请设置 --tv IP 或 TV_IP 环境变量，或确认电视开机且 PushServerService 运行")
    return "http://%s:%d" % (ip, port)

# ---------- UPnP SOAP ----------
def soap(ctrl_url, service, action, params=None, raw=None):
    if raw is None:
        p = "".join("<%s>%s</%s>" % (k, v, k) for k, v in (params or {}).items())
        body = ('<?xml version="1.0"?>'
                '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
                's:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">'
                '<s:Body><u:%s xmlns:u="urn:schemas-upnp-org:service:%s">%s</u:%s></s:Body></s:Envelope>'
                % (action, service, p, action)).encode()
    else:
        body = raw.encode()
    st, h, data = _http("POST", ctrl_url, body, {
        "Content-Type": 'text/xml; charset="utf-8"',
        "SOAPAction": '"urn:schemas-upnp-org:service:%s#%s"' % (service, action),
    }, 8)
    txt = data.decode("utf-8", "replace")
    if st >= 300:
        return {"_error": txt[:200]}
    out = {}
    for m in re.finditer(r"<([A-Za-z_][A-Za-z0-9_]*)>([^<]*)</", txt):
        if m.group(1) not in ("s:Envelope", "s:Body"):
            out[m.group(1)] = m.group(2)
    return out

def dlna_ctrl_url():
    ip, _ = resolve_tv()
    if not ip:
        raise RuntimeError("未发现电视（DLNA）")
    loc = ssdp_discover(2.0)
    base = None
    if loc and loc.get("location"):
        base = loc["location"].rsplit("/", 1)[0]
    if not base:
        base = "http://%s:%d" % (ip, DLNA_PORT)
    avt = base + "/_urn:schemas-upnp-org:service:AVTransport_control"
    rc = base + "/_urn:schemas-upnp-org:service:RenderingControl_control"
    return avt, rc

# ---------- 内置 Range(206) HTTP 服务（规避电视 DLNA 无声音/失败 bug） ----------
_range_state = {"server": None, "port": None}
def _start_range_server(root):
    """在本地起一个支持 Range(206) 的 HTTP 服务（线程），返回基础 URL。"""
    if _range_state["server"]:
        return _range_state["base"]
    class H(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        def _send_head(self):
            path = os.path.join(root, os.path.relpath(self.path.lstrip("/") or "index.html", "."))
            path = os.path.normpath(path)
            if not os.path.isfile(path):
                self.send_error(404); return None
            size = os.path.getsize(path)
            rng = self.headers.get("Range")
            start, end, status = 0, size - 1, 200
            if rng:
                m = re.match(r"bytes=(\d*)-(\d*)", rng)
                if m:
                    if m.group(1):
                        start = int(m.group(1))
                    if m.group(2):
                        end = int(m.group(2))
                    else:
                        end = size - 1
                    end = min(end, size - 1)
                    status = 206
            self.send_response(status)
            self.send_header("Content-Type", "video/mp4" if path.endswith(".mp4") else "application/octet-stream")
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(end - start + 1))
            if status == 206:
                self.send_header("Content-Range", "bytes %d-%d/%d" % (start, end, size))
            self.end_headers()
            return open(path, "rb"), start
        def do_GET(self):
            r = self._send_head()
            if r:
                f, start = r
                try:
                    f.seek(start)
                    while True:
                        b = f.read(65536)
                        if not b:
                            break
                        self.wfile.write(b)
                finally:
                    f.close()
        def do_HEAD(self):
            r = self._send_head()
            if r:
                r[0].close()
        def log_message(self, *a):
            pass
    srv = ThreadingHTTPServer(("0.0.0.0", 0), H)
    t = threading.Thread(target=srv.serve_forever, daemon=True)
    t.start()
    _range_state["server"] = srv
    _range_state["port"] = srv.server_address[1]
    _range_state["base"] = "http://127.0.0.1:%d" % srv.server_address[1]
    return _range_state["base"]

# ---------- 工具实现 ----------
def _tv(fn, *a, **kw):
    st, j = http_json("GET", base_url() + fn, *a, **kw)
    if st >= 300:
        raise RuntimeError("HTTP %d: %s" % (st, j))
    return j if isinstance(j, dict) else {"raw": j}

def tool_tv_discover():
    d = udp_discover(3.0)
    if not d:
        r = ssdp_discover(2.0)
        return {"found": False, "hint": "未收到广播；请确认电视开机且 PushServerService 运行", "ssdp": r}
    return d

def tool_tv_status():
    return _tv("/status")

def tool_tv_push(title=None, text=None, image=None, images=None, audio=None, slides=None,
                 color=None, duration=None, mode=None, interval=None, loop=None):
    obj = {}
    if title is not None: obj["title"] = title
    if text is not None: obj["text"] = text
    if image is not None: obj["image"] = image
    if images is not None: obj["images"] = images
    if audio is not None: obj["audio"] = audio
    if slides is not None: obj["slides"] = slides
    if color is not None: obj["color"] = color
    if duration is not None: obj["duration"] = duration
    if mode is not None: obj["mode"] = mode
    if interval is not None: obj["interval"] = int(interval)
    if loop is not None: obj["loop"] = bool(loop)
    st, j = http_json("POST", base_url() + "/push", obj)
    if st >= 300:
        raise RuntimeError("HTTP %d: %s" % (st, j))
    return j

def tool_tv_audio(url=None, b64=None, action=None, loop=None):
    """播放/停止 MP3。url=http(s) MP3 或本地文件；b64=base64 MP3；action=stop 停止；loop=True 循环。"""
    obj = {}
    if action is not None: obj["action"] = action
    if url is not None: obj["url"] = url
    if b64 is not None: obj["b64"] = b64
    if loop is not None: obj["loop"] = bool(loop)
    st, j = http_json("POST", base_url() + "/audio", obj)
    if st >= 300:
        raise RuntimeError("HTTP %d: %s" % (st, j))
    return j

def tool_tv_audio_status():
    return _tv("/audio")

def tool_tv_clear():
    st, j = http_json("POST", base_url() + "/clear")
    return j if st < 300 else {"ok": False, "err": j}

def tool_tv_limit(max=None):
    if max is None:
        st, j = http_json("GET", base_url() + "/limit")
    else:
        st, j = http_json("POST", base_url() + "/limit?max=%d" % int(max))
    return j if st < 300 else {"ok": False, "err": j}

def tool_tv_skill():
    st, h, data = _http("GET", base_url() + "/skill")
    return {"status": st, "skill": data.decode("utf-8", "replace")}

def tool_dlna_discover():
    loc = ssdp_discover(3.0)
    if not loc:
        return {"found": False, "hint": "SSDP 未发现 MediaRenderer；请确认电视 DLNA 开启"}
    return {"found": True, **loc}

def tool_dlna_state():
    avt, rc = dlna_ctrl_url()
    ti = soap(avt, "AVTransport:1", "GetTransportInfo", {"InstanceID": "0"})
    mi = soap(avt, "AVTransport:1", "GetMediaInfo", {"InstanceID": "0"})
    vol = soap(rc, "RenderingControl:1", "GetVolume", {"InstanceID": "0", "Channel": "Master"})
    return {"transport": ti, "media": {k: mi.get(k) for k in ("NrTracks", "MediaDuration", "CurrentURI")}, "volume": vol}

def tool_dlna_cast(url=None, local_path=None, title="cast", kind="video"):
    if local_path:
        base = _start_range_server(os.path.dirname(os.path.abspath(local_path)))
        url = "http://%s:%d/%s" % (_local_ip(), _range_state["port"], os.path.basename(local_path))
    if not url:
        raise RuntimeError("需提供 url 或 local_path")
    cls = "object.item.videoItem" if kind == "video" else "object.item.audioItem"
    mime = "video/mp4" if kind == "video" else "audio/wav"
    didl = ('<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" '
            'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">'
            '<item id="1" parentID="0" restricted="1"><dc:title>%s</dc:title><upnp:class>%s</upnp:class>'
            '<res protocolInfo="http-get:*:%s:*">%s</res></item></DIDL-Lite>') % (title, cls, mime, url)
    esc = didl.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    avt, rc = dlna_ctrl_url()
    raw = ('<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
           's:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>'
           '<u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">'
           '<InstanceID>0</InstanceID><CurrentURI>%s</CurrentURI><CurrentURIMetaData>%s</CurrentURIMetaData>'
           '</u:SetAVTransportURI></s:Body></s:Envelope>') % (url, esc)
    r1 = soap(avt, "AVTransport:1", "SetAVTransportURI", None, raw=raw)
    time.sleep(0.6)
    r2 = soap(avt, "AVTransport:1", "Play", {"InstanceID": "0", "Speed": "1"})
    time.sleep(1.0)
    st = tool_dlna_state()
    return {"set": r1, "play": r2, "state": st}

def tool_dlna_play():
    avt, _ = dlna_ctrl_url()
    return soap(avt, "AVTransport:1", "Play", {"InstanceID": "0", "Speed": "1"})

def tool_dlna_pause():
    avt, _ = dlna_ctrl_url()
    return soap(avt, "AVTransport:1", "Pause", {"InstanceID": "0"})

def tool_dlna_stop():
    avt, _ = dlna_ctrl_url()
    return soap(avt, "AVTransport:1", "Stop", {"InstanceID": "0"})

def tool_dlna_seek(target="0:00:00", unit="REL_TIME"):
    avt, _ = dlna_ctrl_url()
    return soap(avt, "AVTransport:1", "Seek", {"InstanceID": "0", "Unit": unit, "Target": target})

def tool_dlna_volume(value=None):
    _, rc = dlna_ctrl_url()
    if value is None:
        return soap(rc, "RenderingControl:1", "GetVolume", {"InstanceID": "0", "Channel": "Master"})
    return soap(rc, "RenderingControl:1", "SetVolume", {"InstanceID": "0", "Channel": "Master", "DesiredVolume": str(int(value))})

def tool_airplay_check(host=None):
    ip, _ = resolve_tv()
    ip = host or ip
    if not ip:
        return {"available": False, "reason": "未发现电视 IP"}
    res = {}
    for p, name in ((7100, "AirPlay(HTTP/7100)"), (7000, "AirPlay(video/7000)"), (5000, "RAOP(audio/5000)")):
        s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        s.settimeout(1.0)
        try:
            s.connect((ip, p)); res[p] = {"name": name, "open": True}
        except Exception:
            res[p] = {"name": name, "open": False}
        finally:
            s.close()
    open_ports = [p for p, v in res.items() if v["open"]]
    return {"host": ip, "ports": res, "available": bool(open_ports),
            "note": "AirPlay 为 Apple 私有协议；服务器仅探测入口。投屏建议用 DLNA(dlna_cast)。"}

def tool_miracast_check(host=None, adb=None):
    ip, _ = resolve_tv()
    ip = host or ip
    if not ip:
        return {"host": None, "wifi_direct": None, "adb_ok": False,
                "err": "未发现电视 IP",
                "note": "无法探测：未发现电视。请 --tv IP 或 TV_IP 环境变量，或确认电视开机。"}
    if not adb:
        adb = "adb"
    dev = "%s:5555" % ip
    # 尝试用 adb 查 Wi-Fi Direct / WFD 能力
    try:
        p = subprocess.run([adb, "-s", dev, "shell", "getprop", "dhcp.p2p.ipaddress"],
                           capture_output=True, timeout=8)
        p2p_ip = p.stdout.decode("utf-8", "replace").strip() if p.returncode == 0 else ""
        p2 = subprocess.run([adb, "-s", dev, "shell", "dumpsys", "wifi"],
                            capture_output=True, timeout=8)
        wifitxt = p2.stdout.decode("utf-8", "replace") if p2.returncode == 0 else ""
        p2p_addr = ""
        m = re.search(r"p2p_device_address=(\S+)", wifitxt)
        if m:
            p2p_addr = m.group(1)
        wfd = bool(p2p_addr or p2p_ip)
        return {"host": ip, "wifi_direct": wfd, "p2p_device_address": p2p_addr,
                "p2p_ip": p2p_ip,
                "note": "Miracast 走 Wi-Fi Direct(RTP)；服务器仅探测能力，实际投屏需电视/源端启用 WFD。",
                "adb_ok": True}
    except Exception as e:
        return {"host": ip, "wifi_direct": None, "adb_ok": False,
                "err": str(e),
                "note": "adb 不可用（电视可能睡眠/未连）；无法探测 Wi-Fi Direct。可用 --tv/环境变量指定 adb 路径。"}

# ---------- MCP 协议 ----------
TOOLS = [
    {"name": "tv_discover", "description": "UDP 8899 发现电视（返回当前 host/push/status/skillUrl/city/queue/scrollSpeed）", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "tv_status", "description": "查询电视屏保队列状态（/status）", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "tv_push", "description": "推送一条消息到屏保队列（追加，默认上限30条FIFO）。image 为 base64 PNG/JPEG 背景图；images 为 base64 图数组（多图轮播）；audio 为 MP3 URL/base64（图+音播放，收到即播，可 loop 循环）；slides 为 [{image,audio}] 每张图各自的音频；interval=轮播间隔ms；color 如 #FF9800。", "inputSchema": {"type": "object", "properties": {
        "title": {"type": "string", "description": "标题（默认 通知）"},
        "text": {"type": "string", "description": "主消息文本，支持真实换行"},
        "image": {"type": "string", "description": "base64 编码的 PNG/JPEG 背景图（单图）"},
        "images": {"type": "array", "items": {"type": "string"}, "description": "base64 图数组：多图轮播（幻灯片）"},
        "audio": {"type": "string", "description": "MP3：http(s) URL 或 base64 编码的 MP3（模式A 整套幻灯片的背景乐，收到即循环播）"},
        "slides": {"type": "array", "items": {"type": "object", "properties": {"image": {"type": "string"}, "audio": {"type": "string"}}}, "description": "模式B：每张图各自的音频（图切换时换音）"},
        "interval": {"type": "integer", "minimum": 500, "description": "多图轮播切换间隔 ms（默认 8000）"},
        "loop": {"type": "boolean", "description": "音频是否循环（默认 true）"},
        "color": {"type": "string", "description": "文字颜色 #RRGGBB"},
        "duration": {"type": "integer", "description": "已废弃，忽略"},
        "mode": {"type": "string", "enum": ["append", "replace"], "description": "append(默认) | replace(清空后推送)"}}, "required": []}},
    {"name": "tv_audio", "description": "播放/停止 MP3（url=http(s) MP3 或本地文件，b64=base64 MP3，action=stop 停止，loop=True 循环）", "inputSchema": {"type": "object", "properties": {
        "url": {"type": "string", "description": "MP3 http(s) URL 或电视本地文件路径"},
        "b64": {"type": "string", "description": "base64 编码的 MP3 字节"},
        "action": {"type": "string", "enum": ["play", "stop"]},
        "loop": {"type": "boolean", "description": "循环播放（默认 false）"}}}},
    {"name": "tv_audio_status", "description": "查询当前是否在播放（/audio GET）", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "tv_clear", "description": "清空屏保消息队列", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "tv_limit", "description": "查询(max省略)或设置队列上限(1-200)", "inputSchema": {"type": "object", "properties": {"max": {"type": "integer", "minimum": 1, "maximum": 200}}}},
    {"name": "tv_skill", "description": "获取 tv-push skill 全文（GET /skill）", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_discover", "description": "SSDP 发现电视 DLNA MediaRenderer", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_state", "description": "查询 DLNA 播放状态（GetTransportInfo/GetMediaInfo/GetVolume）", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_cast", "description": "投屏：url 外部地址 或 local_path 本地文件（内置 Range(206) 服务，规避电视无声音）。kind=video/audio。", "inputSchema": {"type": "object", "properties": {
        "url": {"type": "string"}, "local_path": {"type": "string"},
        "title": {"type": "string"}, "kind": {"type": "string", "enum": ["video", "audio"]}}}},
    {"name": "dlna_play", "description": "继续播放", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_pause", "description": "暂停", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_stop", "description": "停止", "inputSchema": {"type": "object", "properties": {}}},
    {"name": "dlna_seek", "description": "跳转 target（如 0:00:05）unit=REL_TIME", "inputSchema": {"type": "object", "properties": {"target": {"type": "string"}, "unit": {"type": "string"}}}},
    {"name": "dlna_volume", "description": "读(value省略)或设(0-100)音量", "inputSchema": {"type": "object", "properties": {"value": {"type": "integer", "minimum": 0, "maximum": 100}}}},
    {"name": "airplay_check", "description": "探测电视 AirPlay 入口（端口7100/7000/5000）", "inputSchema": {"type": "object", "properties": {"host": {"type": "string"}}}},
    {"name": "miracast_check", "description": "探测电视 Wi-Fi Direct/Miracast 能力（adb dumpsys wifi）", "inputSchema": {"type": "object", "properties": {"host": {"type": "string"}, "adb": {"type": "string"}}}},
]

def call_tool(name, args):
    args = args or {}
    fn = {
        "tv_discover": tool_tv_discover, "tv_status": tool_tv_status,
        "tv_push": lambda: tool_tv_push(**{k: args.get(k) for k in ("title", "text", "image", "images", "audio", "slides", "color", "duration", "mode", "interval", "loop") if k in args}),
        "tv_clear": tool_tv_clear, "tv_limit": lambda: tool_tv_limit(args.get("max")),
        "tv_skill": tool_tv_skill,
        "tv_audio": lambda: tool_tv_audio(args.get("url"), args.get("b64"), args.get("action"), args.get("loop")),
        "tv_audio_status": tool_tv_audio_status,
        "dlna_discover": tool_dlna_discover, "dlna_state": tool_dlna_state,
        "dlna_cast": lambda: tool_dlna_cast(**{k: args.get(k) for k in ("url", "local_path", "title", "kind") if k in args}),
        "dlna_play": tool_dlna_play, "dlna_pause": tool_dlna_pause, "dlna_stop": tool_dlna_stop,
        "dlna_seek": lambda: tool_dlna_seek(args.get("target", "0:00:00"), args.get("unit", "REL_TIME")),
        "dlna_volume": lambda: tool_dlna_volume(args.get("value")),
        "airplay_check": lambda: tool_airplay_check(args.get("host")),
        "miracast_check": lambda: tool_miracast_check(args.get("host"), args.get("adb")),
    }.get(name)
    if not fn:
        raise RuntimeError("未知工具: %s" % name)
    return fn()

def handle_rpc(msg):
    """处理一条 JSON-RPC 消息，返回响应 dict 或 None（notification）。"""
    method = msg.get("method")
    ident = msg.get("id")
    params = msg.get("params") or {}
    if method == "initialize":
        return {"jsonrpc": "2.0", "id": ident, "result": {
            "protocolVersion": params.get("protocolVersion") or "2024-11-05",
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": {"name": NAME, "version": VERSION}}}
    if method == "notifications/initialized":
        return None
    if method == "ping":
        return {"jsonrpc": "2.0", "id": ident, "result": {}}
    if method == "tools/list":
        return {"jsonrpc": "2.0", "id": ident, "result": {"tools": TOOLS}}
    if method == "tools/call":
        try:
            res = call_tool(params.get("name"), params.get("arguments") or {})
            text = json.dumps(res, ensure_ascii=False, indent=2)
            return {"jsonrpc": "2.0", "id": ident, "result": {"content": [{"type": "text", "text": text}]}}
        except Exception as e:
            return {"jsonrpc": "2.0", "id": ident, "result": {"isError": True,
                    "content": [{"type": "text", "text": "ERR: %s" % e}]}}
    if method in ("notifications/cancelled",):
        return None
    # 未知方法：返回 methodNotFound
    if ident is not None:
        return {"jsonrpc": "2.0", "id": ident, "error": {"code": -32601, "message": "method not found: %s" % method}}
    return None

def run_stdio():
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except Exception:
            continue
        resp = handle_rpc(msg)
        if resp is not None:
            sys.stdout.write(json.dumps(resp, ensure_ascii=False) + "\n")
            sys.stdout.flush()

def run_http(port):
    """HTTP/SSE MCP（兼容 MCP HTTP 传输）。"""
    import queue
    class H(BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass
        def do_POST(self):
            ln = int(self.headers.get("Content-Length") or 0)
            raw = self.rfile.read(ln) if ln else b"{}"
            try:
                msg = json.loads(raw.decode("utf-8"))
            except Exception:
                msg = {}
            resp = handle_rpc(msg)
            if resp is None:
                self.send_response(202); self.end_headers(); return
            body = json.dumps(resp, ensure_ascii=False).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        def do_GET(self):
            # SSE 事件流（MCP 经典 HTTP 传输）
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            try:
                while True:
                    self.wfile.write(b": keepalive\n\n")
                    self.wfile.flush()
                    time.sleep(15)
            except Exception:
                pass
    srv = ThreadingHTTPServer(("0.0.0.0", port), H)
    sys.stderr.write("[%s] HTTP/SSE MCP on :%d\n" % (NAME, port))
    srv.serve_forever()

def main():
    parse_args()
    if HTTP_PORT:
        run_http(HTTP_PORT)
    else:
        run_stdio()

if __name__ == "__main__":
    main()
