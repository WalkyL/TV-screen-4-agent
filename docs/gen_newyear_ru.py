# -*- coding: utf-8 -*-
"""生成《В лесу родилась ёлочка》（俄语新年歌：森林里的小枞树）纯器乐版 mp3（自合成，无版权音频）。
旋律音名取自 notecascade.com 的钢琴谱（C 大调 2/4）：соль ми ми ре ми до соль соль / ми ми ре ля соль соль /
ля ля фа фа ми ре до соль / ми ми ре ми до соль；伴奏和弦 C C C G7 F C G7 C。
"""
import math
import wave
import numpy as np

SR = 44100
BPM = 104.0
Q = 60.0 / BPM          # 一拍（四分音符）秒数
E = Q / 2.0             # 八分音符

SEMI = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}


def f(name):
    """'G4' -> Hz（G4=67）"""
    p = name[0]
    octv = int(name[1:])
    m = 12 * (octv + 1) + SEMI[p]
    return 440.0 * 2 ** ((m - 69) / 12.0)


def tone(freq, dur, amp, decay=0.6, attack=0.008, release=0.05, harm=(1.0, 0.30, 0.10, 0.04)):
    n = int(SR * dur)
    t = np.arange(n) / SR
    x = np.zeros(n)
    for k, a in enumerate(harm, start=1):
        x += a * np.sin(2 * math.pi * freq * k * t)
    env = np.exp(-t / decay)
    env *= np.minimum(1.0, t / max(attack, 1e-4))
    rn = max(1, int(SR * release))
    if rn < n:
        env[-rn:] *= np.linspace(1.0, 0.0, rn)
    return amp * x * env


def add(buf, pos, sig):
    i = int(pos * SR)
    j = min(len(buf), i + len(sig))
    if j > i:
        buf[i:j] += sig[: j - i]


# ---- 一个完整乐句（4 句 = 主歌一段），单位：八分音符 ----
# bar1..bar8 的和弦（来自谱面）：C C C G7 F C G7 C
STANZA = [
    # (音名, 八分音符个数)
    ('G4', 1),                                              # 弱起 "В"
    ('E5', 1), ('E5', 1), ('D5', 1), ('E5', 1),             # В ле-су ро-ди
    ('C5', 1), ('G4', 1), ('G4', 2),                        # лась ё-лоч-ка
    ('E5', 1), ('E5', 1), ('D5', 1), ('A5', 1),             # В ле-су о-на
    ('G5', 2), ('G5', 2),                                   # рос-ла
    ('A5', 1), ('A5', 1), ('F5', 1), ('F5', 1),             # Зи-мой и ле-том
    ('E5', 1), ('D5', 1), ('C5', 1), ('G4', 1),             # строй-на-я
    ('E5', 1), ('E5', 1), ('D5', 1), ('E5', 1),             # Зе-лё-на-я бы...
    ('C5', 1), ('G4', 1), ('G4', 2),                        # ла
]
# 每个和弦覆盖的八分音符数（与 STANZA 对齐，从弱起后的第一小节起）
CHORDS = [('C', 4), ('C', 4), ('C', 4), ('G', 4), ('F', 4), ('C', 4), ('G', 4), ('C', 4)]

CHORD_NOTES = {
    'C': ('C3', ['E4', 'G4', 'C5']),
    'G': ('G2', ['G3', 'B3', 'D4']),
    'G7': ('G2', ['G3', 'B3', 'F4']),
    'F': ('F2', ['F3', 'A3', 'C4']),
}


def build_stanza(buf, t0, scale=1.0):
    """把一个乐句写入 buf，返回结束时间（秒）"""
    t = t0
    for name, units in STANZA:
        d = units * E
        add(buf, t, tone(f(name), d * 0.96, 0.42 * scale, decay=0.75))
        t += d
    # 伴奏：弱起 1 个单位后，每小节 4 个单位
    tc = t0 + E
    for name, units in CHORDS:
        dur = units * E
        bass_name, triad = CHORD_NOTES[name]
        # 低音：小节开始一下
        add(buf, tc, tone(f(bass_name), dur * 0.55, 0.30 * scale, decay=0.5, harm=(1.0, 0.25, 0.05)))
        # 和弦：第二拍（第 3 个八分）轻拨一下
        for i, n in enumerate(triad):
            add(buf, tc + dur * 0.5 + i * 0.012, tone(f(n), dur * 0.5, 0.085 * scale, decay=0.35,
                                                      harm=(1.0, 0.2, 0.06)))
        tc += dur
    return t


def main(out_wav, stanzas=3):
    total = (1 + sum(u for _, u in STANZA) + 4) * E * stanzas + 1.2
    buf = np.zeros(int(SR * total))
    t = 0.5
    for i in range(stanzas):
        t = build_stanza(buf, t, scale=1.0 if i < stanzas - 1 else 0.98)
    # 简易回声（大厅感）
    d1 = int(SR * 0.13)
    d2 = int(SR * 0.29)
    wet = buf.copy()
    wet[d1:] += 0.16 * buf[:-d1]
    wet[d2:] += 0.08 * buf[:-d2]
    buf = wet
    # 尾部淡出
    fade = int(SR * 0.6)
    buf[-fade:] *= np.linspace(1.0, 0.0, fade)
    peak = np.max(np.abs(buf))
    buf = buf / peak * 0.88
    # 头尾留 0.2s 静音
    lead = np.zeros(int(SR * 0.2))
    buf = np.concatenate([lead, buf, lead])
    pcm = (buf * 32767).astype(np.int16)
    with wave.open(out_wav, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    print('wav', out_wav, 'sec=%.2f' % (len(pcm) / SR))


if __name__ == '__main__':
    import sys
    main(sys.argv[1] if len(sys.argv) > 1 else 'newyear_ru.wav')
