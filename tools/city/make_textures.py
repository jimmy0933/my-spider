"""產生台北風格外牆與騎樓店面貼圖。用法: python3 make_textures.py <assets/textures>
每張外牆 = 4 個開間 x 4 層樓；alpha = 玻璃/發光遮罩（夜晚會亮燈）。"""
import sys, random
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os
SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'src/concrete034.jpg')   # ambientCG Concrete034 (CC0)
OUT = sys.argv[1]; S = 1024; C = 256
F1 = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
def font(n): return ImageFont.truetype(F1, n)
class T:
    def __init__(s, wall, seed):
        s.r = random.Random(seed); s.a = Image.new('RGB', (S, S), wall); s.m = Image.new('L', (S, S), 0); s.h = Image.new('L', (S, S), 128)
        s.da, s.dm, s.dh = ImageDraw.Draw(s.a), ImageDraw.Draw(s.m), ImageDraw.Draw(s.h)
    def rect(s, x, y, w, h, col, hgt=None, glass=0):
        b = (x, y, x + w - 1, y + h - 1); s.da.rectangle(b, fill=col); s.dm.rectangle(b, fill=glass)
        if hgt is not None: s.dh.rectangle(b, fill=hgt)
    def tiles(s, tw, th, dark):
        for y in range(0, S, th): s.da.line((0, y, S, y), fill=dark)
        for y in range(0, S, th):
            for x in range((y // th % 2) * tw // 2, S, tw): s.da.line((x, y, x, y + th), fill=dark)
    def glass(s, x, y, w, h, tone=(70, 88, 98)):
        s.rect(x, y, w, h, tone, 70, 255)
        k = s.r.random()
        if k < .45: c = s.r.choice([(168, 160, 145), (150, 165, 172), (176, 150, 138)]); ww = int(w * s.r.uniform(.25, .5)); s.da.rectangle((x, y, x + ww, y + h - 1), fill=c)
        s.da.polygon([(x + w * .55, y), (x + w * .8, y), (x + w * .45, y + h - 1), (x + w * .2, y + h - 1)], fill=tuple(min(255, v + 18) for v in tone))
    def frame(s, x, y, w, h, n, col=(196, 200, 202), t=6):
        for b in ((x - t, y - t, w + 2 * t, t), (x - t, y + h, w + 2 * t, t), (x - t, y, t, h), (x + w, y, t, h)): s.rect(*b, col, 170)
        for i in range(1, n): s.rect(x + w * i // n - 2, y, 5, h, col, 150)
    def ac(s, x, y):
        s.rect(x, y, 62, 44, (214, 212, 204), 235); s.da.ellipse((x + 6, y + 6, x + 38, y + 38), fill=(120, 122, 120)); s.da.ellipse((x + 17, y + 17, x + 27, y + 27), fill=(190, 190, 186))
        for i in range(5): s.da.line((x + 44, y + 8 + i * 7, x + 58, y + 8 + i * 7), fill=(150, 150, 146))
        s.rect(x - 2, y + 44, 66, 5, (110, 104, 98), 200)
    def grille(s, x, y, w, h):   # 鐵窗
        c = s.r.choice([(206, 210, 210), (150, 155, 150), (236, 236, 230)])
        for i in range(0, w + 1, 18): s.da.line((x + i, y, x + i, y + h), fill=c, width=3); s.dm.line((x + i, y, x + i, y + h), fill=0, width=3); s.dh.line((x + i, y, x + i, y + h), fill=225, width=3)
        for i in range(0, h + 1, h // 3): s.da.line((x, y + i, x + w, y + i), fill=c, width=4); s.dm.line((x, y + i, x + w, y + i), fill=0, width=4); s.dh.line((x, y + i, x + w, y + i), fill=225, width=4)
        s.rect(x - 4, y + h, w + 8, 9, tuple(v - 50 for v in c), 235)
    def save(s, name, stain=.5, strength=2.2):
        a = np.asarray(s.a, float); m = np.asarray(s.m, float) / 255; rs = np.random.RandomState(7)
        def noise(n, sy=1):
            q = rs.rand(n * sy, n); q = np.vstack([q, q[:1]]); q = np.hstack([q, q[:, :1]])
            im = Image.fromarray((q * 255).astype('u1')).resize((S + S // n, S + S // (n * sy)), Image.BICUBIC); return np.asarray(im, float)[:S, :S] / 255
        drip = np.asarray(Image.fromarray((rs.rand(4, 128) * 255).astype('u1')).resize((S, S), Image.BICUBIC), float) / 255
        k = 1 - stain * (.20 * noise(6) + .12 * noise(24) + .26 * np.clip(drip - .62, 0, 1)) ; k = k * (1 - .05 * rs.rand(S, S))
        c = np.asarray(Image.open(SRC).resize((S, S // 2), Image.LANCZOS), float); c = np.vstack([c, c[:, ::-1]]); c = (c - c.mean()) / max(1, c.std())
        sill = np.zeros((S, S)); gm = m > .5     # 玻璃下方往下流的水痕
        for y in range(1, S * 2): sill[y % S] = np.maximum(sill[(y - 1) % S] * .982, gm[(y - 1) % S] & ~gm[y % S])
        k = k * (1 + .055 * np.clip(c, -2.5, 2.5)) * (1 - .30 * stain * sill * np.clip(drip * 1.8 - .5, 0, 1))
        a = a * (m + (1 - m) * k)[..., None]
        Image.fromarray(np.dstack([np.clip(a, 0, 255), m * 255]).astype('u1'), 'RGBA').save(f'{OUT}/{name}.png', optimize=True)
        h = np.asarray(s.h.filter(ImageFilter.GaussianBlur(1.2)).resize((512, 512), Image.LANCZOS), float) / 255 * strength
        gx = np.roll(h, -1, 1) - np.roll(h, 1, 1); gy = np.roll(h, -1, 0) - np.roll(h, 1, 0)
        n = np.dstack([-gx, gy, np.ones_like(h) * .55]); n /= np.linalg.norm(n, axis=2, keepdims=True)
        Image.fromarray(((n * .5 + .5) * 255).astype('u1')).save(f'{OUT}/{name}_nrm.jpg', quality=92)
def cells(t):
    for j in range(4):
        for i in range(4): yield i, j, i * C, j * C, t.r.random()
W = (226, 224, 218)
# 0 老公寓：小口磚、鐵窗、冷氣
t = T(W, 1); t.tiles(16, 8, (204, 201, 194))
for j in range(4): t.rect(0, j * C + 236, S, 16, (206, 202, 194), 190)
for i, j, x, y, u in cells(t):
    w = 150 if u < .6 else 176; x0 = x + (C - w) // 2 - (18 if u < .5 else 0)
    t.glass(x0, y + 62, w, 116); t.frame(x0, y + 62, w, 116, 2 if w < 160 else 3)
    if u < .62: t.grille(x0 - 10, y + 50, w + 20, 138)
    if u < .5 or u > .85: t.ac(x + 188 if u < .5 else x + 92, y + 186 if u > .85 else y + 130)
    if .3 < u < .45: t.rect(x0 - 14, y + 34, w + 28, 14, (74, 128, 98), 250)
t.save('tw_apt', 1.0)
# 1 陽台外推公寓：橫帶＋鋁窗
t = T(W, 2); t.tiles(20, 10, (206, 203, 196))
for i, j, x, y, u in cells(t):
    t.rect(x, y + 150, C, 92, (232, 228, 220), 215); t.rect(x, y + 146, C, 8, (190, 186, 178), 240); t.rect(x, y + 242, C, 10, (120, 116, 110), 60)
    if u < .68: t.glass(x + 8, y + 36, 240, 108, (78, 96, 104)); t.frame(x + 8, y + 36, 240, 108, 4, (188, 192, 194))
    else:
        t.rect(x, y + 22, C, 126, (72, 70, 68), 20); t.glass(x + 60, y + 40, 110, 106, (60, 70, 78))
        for k in range(3): t.rect(x + 20 + k * 74, y + 62, 44, 70, t.r.choice([(206, 92, 84), (236, 232, 224), (92, 132, 172), (226, 196, 110)]), 90)
        for k in range(0, C, 20): t.rect(x + k, y + 118, 5, 32, (210, 212, 210), 220)
    if u > .5: t.ac(x + 96, y + 176)
t.save('tw_balc', .9)
# 2 新大樓：二丁掛磚＋內凹陽台
t = T((214, 208, 200), 3); t.tiles(32, 12, (190, 184, 176))
for i in range(4): t.rect(i * C, 0, 26, S, (236, 230, 220), 215)
for i, j, x, y, u in cells(t):
    if i % 2: t.glass(x + 62, y + 44, 160, 150, (66, 86, 98)); t.frame(x + 62, y + 44, 160, 150, 2, (96, 92, 88)); t.rect(x + 50, y + 200, 184, 12, (238, 234, 226), 235)
    else:
        t.rect(x + 26, y + 26, 230, 214, (84, 80, 76), 18); t.glass(x + 44, y + 44, 194, 160, (58, 74, 84)); t.frame(x + 44, y + 44, 194, 160, 3, (88, 86, 84))
        for k in range(28, 256, 16): t.rect(x + k, y + 166, 4, 68, (60, 58, 56), 190)
        t.rect(x + 26, y + 160, 230, 8, (70, 68, 66), 220); t.rect(x + 26, y + 232, 230, 18, (240, 236, 228), 240)
t.save('tw_tower', .5)
# 3 辦公樓：水平帶窗
t = T((222, 220, 214), 4); t.tiles(64, 32, (204, 202, 196))
for i, j, x, y, u in cells(t):
    t.glass(x, y + 48, C, 138, (64, 86, 96)); t.rect(x, y + 42, C, 8, (150, 152, 152), 170); t.rect(x, y + 184, C, 12, (236, 234, 228), 230)
    for k in (0, 128): t.rect(x + k, y + 48, 8, 138, (130, 134, 136), 180)
    t.rect(x + 8, y + 150, C - 8, 5, (130, 134, 136), 160)
t.save('tw_office', .6)
# 4 玻璃帷幕
t = T((120, 132, 138), 5)
for i, j, x, y, u in cells(t):
    for k in (0, 128): t.rect(x + k, y, 128, 196, (int(58 + u * 22), int(88 + u * 20), int(100 + u * 18)), 110, 235); 
    t.rect(x, y + 196, C, 60, (62, 78, 86), 100, 60); t.rect(x, y + 192, C, 6, (176, 184, 188), 200); t.rect(x, y + 250, C, 6, (176, 184, 188), 200)
    for k in (0, 128): t.rect(x + k, y, 7, C, (186, 194, 198), 240)
t.save('tw_glass', .1)
# 5 飯店：整齊方窗
t = T((232, 226, 216), 6); t.tiles(64, 64, (216, 210, 200))
for i, j, x, y, u in cells(t):
    t.rect(x + 34, y + 30, 188, 186, (206, 198, 186), 60); t.glass(x + 48, y + 44, 160, 158, (74, 88, 96)); t.frame(x + 48, y + 44, 160, 158, 2, (120, 104, 84)); t.rect(x + 26, y + 216, 204, 14, (244, 240, 232), 235)
t.save('tw_hotel', .35)
# 7 側牆：水漬磁磚
t = T((218, 214, 206), 8); t.tiles(16, 8, (198, 194, 186))
for j in range(4): t.rect(0, j * C + 240, S, 8, (200, 196, 188), 150)
for k in (180, 690): t.rect(k, 0, 14, S, (186, 188, 184), 230)
t.save('tw_blank', .7)
# 6 騎樓：前景只有柱子與橫樑（alpha = 開口，著色器會往內算出 3 公尺深的走廊），整張 = 4 個開間 x 4 公尺高
t = T((208, 203, 194), 9); t.tiles(16, 8, (186, 181, 172))
for i in range(4):
    x = i * C; t.rect(x + 20, 250, 216, 774, (40, 40, 42), 40, 255); t.rect(x + 20, 244, 216, 8, (150, 146, 138), 220)
    for xx in (x, x + 236): t.rect(xx, 944, 20, 80, (126, 120, 112), 150)
t.save('tw_shop', .9)
# 騎樓裡的 8 種店面（每格 4 公尺寬 x 3 公尺高，512x512）；alpha = 夜晚會亮的程度
q = 512; A = Image.new('RGBA', (q * 4, q * 2)); r = random.Random(21)
def shop(k, f):
    im = Image.new('RGB', (q * 2, q * 2), (196, 190, 180)); m = Image.new('L', im.size, 0); d, e = ImageDraw.Draw(im), ImageDraw.Draw(m)
    def R(x, y, w, h, c, g=0): b = (int(x), int(y), int(x + w - 1), int(y + h - 1)); d.rectangle(b, fill=c); e.rectangle(b, fill=g)
    def txt(x, y, s_, n, c): d.text((x, y), s_, font=font(n), fill=c, anchor='mm')
    def grad(x, y, w, h, c0, c1, g):
        for j in range(int(h)): u = j / h; R(x, y + j, w, 1, tuple(int(a + (b - a) * u) for a, b in zip(c0, c1)), g)
    def lamps(n, y):
        for j in range(n): R(70 + j * (900 / n), y, 620 / n, 14, (255, 252, 240), 255)
    def person(x, y, c, h=300):
        d.ellipse((x - 26, y - h, x + 26, y - h + 60), fill=(214, 178, 150)); d.pieslice((x - 29, y - h - 8, x + 29, y - h + 52), 180, 360, fill=(44, 36, 32)); d.rounded_rectangle((x - 46, y - h + 62, x + 46, y - 110), 20, fill=c); d.rectangle((x - 34, y - 112, x + 34, y), fill=(52, 54, 64))
    def doors(x, w, n, c=(178, 184, 188)):
        for j in range(n + 1): R(x + w * j / n - 7, 120, 14, 880, c)
        R(x, 112, w, 14, c); R(x, 986, w, 18, c)
    f(R, txt, grad, lamps, person, doors, d)
    R(0, 1004, q * 2, 20, (110, 104, 98))
    im = im.filter(ImageFilter.GaussianBlur(.8)).resize((q, q), Image.LANCZOS); m = m.resize((q, q), Image.LANCZOS)
    a = np.asarray(im, float); rs = np.random.RandomState(k); n_ = np.asarray(Image.fromarray((rs.rand(9, 9) * 255).astype('u1')).resize((q, q), Image.BICUBIC), float) / 255; a *= (.86 + .2 * n_)[..., None] * (1 - .04 * rs.rand(q, q))[..., None]
    o = Image.fromarray(np.dstack([np.clip(a, 0, 255), np.asarray(m, float)]).astype('u1'), 'RGBA'); A.paste(o, (k % 4 * q, k // 4 * q))
GO = [(190, 62, 52), (232, 186, 66), (74, 132, 84), (66, 104, 164), (236, 232, 222), (214, 126, 58), (120, 82, 140), (90, 170, 180)]
def shelf(R, x, y, w, rows, hh, g=130):
    for j in range(rows):
        yy = y + (j + 1) * hh; X = x + 4
        while X < x + w - 14:
            c = r.choice(GO); n = r.randint(2, 5); ww = r.randint(9, 19); h = r.randint(int(hh * .4), int(hh * .78))
            for _ in range(n):
                if X > x + w - 14: break
                R(X, yy - h, ww, h, tuple(int(v * r.uniform(.85, 1)) for v in c), g); R(X, yy - h * .62, ww, h * .24, (236, 234, 226), g); X += ww + 2
        R(x, yy, w, 9, (206, 206, 202), g)
def f0(R, txt, grad, lamps, person, doors, d):   # 便利商店型
    grad(0, 100, 1024, 900, (246, 246, 238), (196, 200, 196), 235); lamps(4, 130); lamps(3, 176); shelf(R, 30, 250, 440, 6, 112); shelf(R, 720, 300, 280, 5, 128); R(500, 620, 200, 380, (226, 226, 220), 200); R(500, 600, 200, 24, (70, 130, 90), 200); person(590, 640, (70, 140, 96), 230); doors(0, 1024, 4)
def f1(R, txt, grad, lamps, person, doors, d):   # 麵店：開放廚房
    grad(0, 100, 1024, 900, (238, 218, 180), (168, 140, 108), 215); lamps(2, 128); R(560, 190, 430, 210, (150, 32, 28), 200)
    for j, s_ in enumerate(['牛肉麵', '陽春麵', '滷肉飯', '餛飩湯', '燙青菜', '滷味']): txt(560 + 72 + j % 3 * 143, 250 + j // 3 * 90, s_, 40, (250, 232, 170))
    R(40, 560, 470, 440, (176, 182, 184), 90); R(40, 548, 470, 20, (214, 218, 220), 120); R(60, 640, 430, 6, (130, 136, 138), 60)
    for x in (110, 250, 390): R(x, 470, 100, 82, (196, 200, 202), 120); R(x - 8, 462, 116, 12, (226, 228, 228), 130)
    R(40, 200, 470, 30, (190, 194, 196), 120); person(300, 760, (238, 236, 230), 420)
    for x in (600, 830): R(x, 740, 170, 16, (150, 96, 58), 90); R(x + 70, 756, 20, 240, (70, 62, 56), 20); R(x - 30, 860, 50, 12, (190, 50, 44), 60); R(x - 12, 872, 12, 128, (80, 80, 80), 20); R(x + 150, 860, 50, 12, (190, 50, 44), 60)
def f2(R, txt, grad, lamps, person, doors, d):   # 手搖飲櫃檯
    grad(0, 100, 1024, 900, (214, 232, 214), (130, 168, 146), 225); R(40, 150, 944, 190, (30, 74, 60), 235)
    for j in range(4):
        for k in range(4): R(70 + j * 232, 180 + k * 38, r.randint(90, 140), 12, (240, 240, 226), 235); R(70 + j * 232 + 160, 180 + k * 38, 32, 12, (250, 210, 110), 235)
    person(330, 720, (240, 238, 230), 330); person(640, 720, (60, 110, 90), 330); R(0, 620, 1024, 384, (236, 232, 222), 120); R(0, 606, 1024, 22, (150, 108, 70), 130)
    for j in range(12): R(j * 86 + 6, 640, 74, 356, (222, 216, 204), 110)
    for j in range(6): R(720 + j * 44, 540, 30, 66, r.choice([(196, 140, 90), (150, 96, 60), (230, 200, 150)]), 160)
    txt(512, 810, '營業中', 90, (60, 120, 92))
def f3(R, txt, grad, lamps, person, doors, d):   # 服飾店
    grad(0, 100, 1024, 900, (248, 240, 228), (206, 190, 172), 230); lamps(5, 130)
    for x in (60, 560): 
        R(x, 330, 400, 8, (120, 120, 120), 120)
        for j in range(15): R(x + 8 + j * 26, 340, 22, r.randint(210, 290), tuple(int(v * .8 + 40) for v in r.choice(GO)), 140)
    for x, c in ((190, (196, 70, 80)), (512, (60, 80, 120)), (830, (226, 200, 150))): d.ellipse((x - 20, 470, x + 20, 520), fill=(232, 224, 212)); d.polygon([(x - 50, 530), (x + 50, 530), (x + 66, 860), (x - 66, 860)], fill=c); R(x - 8, 860, 16, 120, (200, 196, 190), 60)
    doors(0, 1024, 3, (52, 50, 50))
def f4(R, txt, grad, lamps, person, doors, d):   # 藥局／診所
    grad(0, 100, 1024, 900, (250, 252, 250), (214, 224, 224), 245); lamps(4, 130); shelf(R, 40, 240, 944, 3, 118, 200); R(120, 660, 780, 340, (240, 244, 244), 190); R(120, 650, 780, 16, (70, 150, 130), 190)
    R(480, 720, 60, 180, (56, 150, 96), 230); R(420, 780, 180, 60, (56, 150, 96), 230); person(300, 680, (246, 248, 248), 200); doors(0, 1024, 4, (210, 214, 216))
def f5(R, txt, grad, lamps, person, doors, d):   # 拉下的鐵捲門
    R(0, 0, 1024, 1004, (150, 154, 152), 0)
    for y in range(0, 1000, 26): R(0, y, 1024, 5, (118, 122, 122)); R(0, y + 5, 1024, 5, (176, 180, 178))
    R(380, 560, 150, 190, (232, 228, 216)); txt(455, 620, '出租', 60, (190, 50, 44)); R(600, 620, 110, 80, (226, 200, 90)); R(0, 880, 1024, 120, (132, 132, 128))
def f6(R, txt, grad, lamps, person, doors, d):   # 公寓大門＋信箱
    R(0, 0, 1024, 1004, (196, 188, 176), 0)
    for y in range(0, 1000, 32): R(0, y, 1024, 3, (168, 160, 148))
    for x in range(0, 1024, 64): R(x, 0, 3, 1004, (168, 160, 148))
    R(330, 170, 370, 834, (120, 40, 34)); 
    for k in range(6): R(350 + k * 56, 200, 40, 420, (54, 30, 28)); R(350 + k * 56, 660, 40, 310, (98, 32, 28))
    R(312, 150, 406, 22, (96, 92, 88)); R(680, 560, 14, 60, (210, 190, 120))
    for j in range(8): R(60 + j % 2 * 112, 330 + j // 2 * 84, 100, 72, (74, 104, 88)); R(70 + j % 2 * 112, 346 + j // 2 * 84, 80, 10, (30, 40, 36))
    R(770, 420, 60, 110, (200, 200, 198)); R(780, 130, 120, 26, (255, 246, 214), 255); R(790, 800, 190, 200, (70, 110, 74)); R(810, 900, 150, 104, (150, 88, 62))
def f7(R, txt, grad, lamps, person, doors, d):   # 咖啡／早餐店：木框玻璃
    grad(0, 100, 1024, 900, (255, 222, 166), (150, 104, 68), 225); R(60, 170, 420, 240, (44, 46, 44), 180)
    for k in range(6): R(90, 200 + k * 34, r.randint(160, 300), 9, (226, 222, 206), 180)
    for x in (560, 720, 880): R(x - 2, 120, 4, 120, (40, 36, 32), 60); d.pieslice((x - 50, 210, x + 50, 310), 180, 360, fill=(60, 52, 46)); R(x - 20, 258, 40, 14, (255, 250, 220), 255)
    R(60, 560, 420, 440, (120, 78, 50), 90); R(50, 548, 440, 18, (190, 140, 92), 120); person(250, 660, (70, 64, 60), 270)
    for x in (620, 850): R(x - 70, 740, 140, 14, (176, 122, 76), 110); R(x - 6, 754, 12, 240, (50, 44, 40), 20); person(x + 96, 960, r.choice([(90, 120, 150), (180, 90, 80)]), 330)
    doors(0, 1024, 4, (92, 62, 42))
for k, f in enumerate((f0, f1, f2, f3, f4, f5, f6, f7)): shop(k, f)
A.save(f'{OUT}/tw_front.png', optimize=True)
