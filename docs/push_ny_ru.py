# -*- coding: utf-8 -*-
"""元旦三图轮播 + 俄语新年歌《В лесу родилась ёлочка》器乐版（模式A：images + audio 循环背景乐）。
用法: python push_ny_ru.py [host]
"""
import base64
import json
import sys
import urllib.request

sys.stdout.reconfigure(encoding="utf-8")
HOST = sys.argv[1] if len(sys.argv) > 1 else "192.168.1.37"
D = r"D:\workspaces\Retired-TV\tools\screensaver\docs"

images = []
for f in ("ny_ru_1.jpg", "ny_ru_2.jpg", "ny_ru_3.jpg"):
    images.append(base64.b64encode(open(f"{D}\\{f}", "rb").read()).decode())

audio = base64.b64encode(open(f"{D}\\newyear_ru.mp3", "rb").read()).decode()

payload = {
    "title": "2027元旦",
    "text": "元旦快乐",
    "color": "#FF5454",
    "images": images,
    "audio": audio,
    "loop": True,
    "interval": 8000,
}

data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
req = urllib.request.Request(f"http://{HOST}:8899/push", data=data,
                             headers={"Content-Type": "application/json"})
with urllib.request.urlopen(req, timeout=180) as r:
    print("push newyear_ru ->", r.read().decode())
