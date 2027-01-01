"""產生台北風格外牆、騎樓店面與直式招牌貼圖。用法: python3 make_textures.py <assets/textures>
每張外牆 = 4 個開間 x 4 層樓；alpha = 玻璃/發光遮罩（夜晚會亮燈）。"""
import sys, random
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter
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
# 6 騎樓店面：整張高度 = 一層樓 (4m)，寬 16m = 4 間店
t = T((206, 200, 190), 9); names = [('好鄰居便利店', (28, 128, 76), 'W'), ('阿嬤牛肉麵', (176, 34, 30), 'Y'), ('中山藥局', (30, 92, 168), 'W'), ('鐵門', None, None)]
for i, (nm, col, tx) in enumerate(names):
    x = i * C; t.rect(x, 0, C, S, (150, 144, 136), 60)
    if col:
        t.rect(x + 20, 300, 216, 640, (92, 108, 112), 80, 255); t.rect(x + 20, 300, 216, 640, (226, 206, 168), 80, 200)
        for k in range(6):
            yy = 430 + k * 84; t.rect(x + 28, yy, 200, 8, (120, 104, 84), 110, 90)
            for q in range(9): hh = t.r.randint(34, 62); t.rect(x + 32 + q * 22, yy - hh, 17, hh, t.r.choice([(206, 64, 54), (238, 196, 70), (70, 130, 84), (64, 104, 168), (240, 236, 226), (222, 132, 60)]), 100, 150)
        t.rect(x + 20, 300, 7, 640, (190, 194, 196), 200); t.rect(x + 124, 300, 8, 640, (190, 194, 196), 200); t.rect(x + 229, 300, 7, 640, (190, 194, 196), 200)
        t.rect(x + 6, 60, 244, 200, col, 235, 210); f = font(244 // len(nm) - 2)
        fc = (255, 255, 255) if tx == 'W' else (255, 226, 90)
        im = Image.new('L', (244, 64), 0); d = ImageDraw.Draw(im); b = d.textbbox((0, 0), nm, font=f); d.text((122 - (b[0] + b[2]) / 2, 32 - (b[1] + b[3]) / 2), nm, font=f, fill=255); im = im.resize((244, 190))
        t.a.paste(fc, (x + 6, 65), im)
    else:
        t.rect(x + 14, 200, 228, 760, (168, 172, 174), 110)
        for k in range(0, 760, 26): t.rect(x + 14, 200 + k, 228, 5, (132, 136, 138), 60)
        t.rect(x + 40, 560, 90, 120, (236, 232, 222), 130)
    t.rect(x, 940, C, 84, (122, 116, 108), 120); t.rect(x - 9 if i else 0, 0, 22, S, (196, 188, 176), 245)
t.save('tw_shop', .6)
# 直式招牌 8x3
L = ['牛肉麵', '珍珠奶茶', '中山藥局', '牙醫診所', '眼鏡行', '機車行', '便當', '文理補習班', '豆漿大王', '滷肉飯', '美髮沙龍', '停車場', '水果行', '五金行', '大書局', '小火鍋',
     '鍋貼水餃', '鐘錶', '中藥房', '自助洗衣', '熱炒海鮮', '大旅社', '芒果冰', '麵包坊']
P = [((196, 28, 32), (255, 255, 255)), ((250, 250, 244), (200, 24, 30)), ((16, 92, 60), (255, 255, 255)), ((26, 74, 150), (255, 255, 255)), ((248, 204, 50), (190, 20, 24)), ((250, 250, 244), (20, 70, 150)), ((232, 112, 28), (255, 255, 255)), ((90, 40, 110), (255, 236, 120))]
A = Image.new('RGB', (1024, 1536)); d = ImageDraw.Draw(A)
for k, s in enumerate(L):
    x, y = k % 8 * 128, k // 8 * 512; bg, fg = P[(k * 5 + k // 8) % 8]; d.rectangle((x, y, x + 127, y + 511), fill=bg); d.rectangle((x + 5, y + 5, x + 122, y + 506), outline=fg, width=4)
    st = 480 / len(s); z = int(min(104, st * .96)); f = font(z)
    for q, ch in enumerate(s):
        b = d.textbbox((0, 0), ch, font=f); d.text((x + 64 - (b[0] + b[2]) / 2, y + 16 + st * (q + .5) - (b[1] + b[3]) / 2), ch, font=f, fill=fg, stroke_width=2, stroke_fill=fg)
A.save(f'{OUT}/tw_signs.png', optimize=True)
