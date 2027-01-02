"""用台北街頭實景照片（src/photo，來源見 README）做外牆與店面貼圖。在 make_textures.py 之後執行。
用法: python3 photo_tex.py <assets/textures>
整棟照片: p_mustard p_grey p_teal p_stone；拼貼老公寓: p_pink p_conc；店面: 換掉 tw_front.png 裡的 6 格"""
import math, os, sys, random
import numpy as np, cv2
from PIL import Image
OUT = sys.argv[1]; D = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'src'); S = 1024
img = lambda n: cv2.imread(f'{D}/photo/{n}.jpg').astype(np.float32)
lum = lambda a: a @ np.array([.114, .587, .299], np.float32)
def smooth(e0, e1, x): t = np.clip((x - e0) / (e1 - e0), 0, 1); return t * t * (3 - 2 * t)
def wrapblur(a, s): p = int(s * 3) | 1; p = min(p, a.shape[0] - 1); return cv2.GaussianBlur(cv2.copyMakeBorder(a, p, p, p, p, cv2.BORDER_WRAP), (0, 0), s)[p:-p, p:-p]
def flat(a, mean, k=.75):   # 去掉整片明暗不均，重複貼才看不出接縫
    l = lum(a); lo = wrapblur(l, 150); a = a * ((lo.mean() / lo) ** k)[..., None]; return a * (mean / lum(a).mean())
def seam(a, n=14):   # 接縫兩側交叉淡化
    for ax in (0, 1):
        a = np.moveaxis(a, ax, 0); w = np.linspace(.5, 0, n)[:, None, None]; h, t = a[:n].copy(), a[-n:][::-1].copy(); a[:n] = h * (1 - w) + t * w; a[-n:][::-1][:] = t * (1 - w) + h * w; a = np.moveaxis(a, 0, ax)
    return a
def save(name, a, m, bump=1.0):
    a = np.clip(a, 0, 255); Image.fromarray(np.dstack([a[..., ::-1], np.clip(m, 0, 1) * 255]).astype('u1'), 'RGBA').save(f'{OUT}/tw_{name}.webp', quality=88, method=6, exact=True)   # exact: 透明處的顏色也要保留
    l = lum(a); h = cv2.resize(wrapblur(l, 1.0) - wrapblur(l, 14), (512, 512), interpolation=cv2.INTER_AREA) / 255 * bump * (1 - .7 * cv2.resize(np.float32(m), (512, 512)))
    gx = np.roll(h, -1, 1) - np.roll(h, 1, 1); gy = np.roll(h, -1, 0) - np.roll(h, 1, 0); n = np.dstack([-gx, gy, np.ones_like(h) * .55]); n /= np.linalg.norm(n, axis=2, keepdims=True)
    cv2.imwrite(f'{OUT}/tw_{name}_nrm.jpg', ((n[..., ::-1] * .5 + .5) * 255).astype('u1'), [1, 90])
def grid(xs, ys):   # 玻璃遮罩：xs/ys 是 0~1 的區段
    m = np.zeros((S, S), np.float32)
    for x0, x1 in xs:
        for y0, y1 in ys: m[int(y0 * S):int(y1 * S), int(x0 * S):int(x1 * S)] = 1
    return cv2.GaussianBlur(m, (0, 0), 1.2)
# 芥黃磁磚＋玻璃窗（南京西路）：4 開間 x 7 樓
m = grid([((k * 256 + 26) / S, (k * 256 + 226) / S) for k in range(4)], [(k / 7 + .006, k / 7 + .073) for k in range(7)]); save('p_mustard', seam(flat(img('mustard'), 128)), m * .8)
# 灰褐磁磚大樓：5 層
m = grid([(.02, .15), (.2, .35), (.4, .69), (.7, .79), (.835, .965)], [(k / 5 + .004, k / 5 + .09) for k in range(5)]); save('p_grey', seam(flat(img('grey'), 128)), m * .8)
a = flat(img('teal'), 120, .6); hsv = cv2.cvtColor((np.clip(a, 0, 255) / 255).astype('f4'), cv2.COLOR_BGR2HSV); m = grid([(0, 1)], [(k / 3 + .01, k / 3 + .17) for k in range(3)]); hsv[..., 1] *= .72; a = cv2.cvtColor(hsv, cv2.COLOR_HSV2BGR) * 255
save('p_teal', seam(a), m * .85)
a = flat(img('stone'), 140); hsv = cv2.cvtColor((np.clip(a, 0, 255) / 255).astype('f4'), cv2.COLOR_BGR2HSV)
a[880:1010, 480:680] = a[880:1010, 690:890]; a[975:1012, 290:380] = a[975:1012, 190:280]   # 蓋掉前景的樹與路燈
m = cv2.GaussianBlur(((hsv[..., 0] > 70) & (hsv[..., 0] < 250)).astype('f4'), (0, 0), 3) * (lum(a) < 190); save('p_stone', seam(a), m * .8)

# 老公寓拼貼：每格 256x256 = 一個開間 x 一層樓（3.2 x 3.35 公尺）
def apt(name, wall, parts, seed, slab, tint=1.0):
    r = random.Random(seed); m = np.zeros((S, S), np.float32); rs = np.random.RandomState(seed)
    con = cv2.resize(cv2.imread(D + '/concrete034.jpg').astype('f4'), (S, S)); con = con / lum(con).mean()
    drip = cv2.resize(rs.rand(5, 160).astype('f4'), (S, S), interpolation=cv2.INTER_CUBIC); wall = wall * (.7 + .3 * lum(con))[..., None] * (1 - .30 * np.clip(drip - .55, 0, 1) * 2)[..., None]
    for j in range(4): y = j * 256; wall[y + 238:y + 252] *= slab; wall[y + 252:y + 256] *= .55; wall[y:y + 10] *= .8
    def put(src, x, y, w, h, glass):
        q = cv2.resize(src, (w, h), interpolation=cv2.INTER_AREA); q = q * np.clip(118 / lum(q).mean(), .8, 1.5) * r.uniform(.92, 1.06); xs = np.arange(x, x + w) % S
        sh = np.ones((S, S), np.float32); sh[y + 6:min(S, y + h + 16)][:, (np.arange(x + 3, x + w + 9)) % S] = .62; wall[:] *= cv2.GaussianBlur(sh, (0, 0), 5)[..., None]
        wall[np.ix_(range(y, y + h), xs)] = q
        e = np.zeros((h, w), np.float32); e[h // 10:-h // 6, w // 14:-w // 14] = 1; m[np.ix_(range(y, y + h), xs)] = cv2.GaussianBlur(e, (0, 0), 3) * smooth(150, 70, lum(q)) * glass
        for xx in (x + 4, x + w - 6):      # 窗角往下流的水痕
            for k in range(60): wall[(y + h + k) % S, xx % S - 1:xx % S + 3] *= 1 - .16 * (1 - k / 60)
    for j in range(4):
        i = 0; last = None
        while i < 4:
            n, span, w, h, dy, g = r.choice([p for p in parts if p[0] != last and p[1] <= 4 - i]); last = n
            put(img(n), i * 256 + (span * 256 - w) // 2 + r.randint(-8, 8), j * 256 + dy, w, h, g); i += span
    save(name, seam(wall * tint, 6), m, 1.2)
P = flat(img('pink'), 218, .9); P[690:1024, :120] = P[300:634, 120:240]
white = np.hstack([P, P[:, ::-1], P, P[:, ::-1]]); white = cv2.resize(white, (S // 2, S // 2), interpolation=cv2.INTER_AREA); white = np.tile(white, (2, 2, 1))
apt('p_pink', white.copy(), [('cage', 2, 490, 222, 12, .8), ('winac', 1, 176, 206, 22, .9), ('win1', 1, 146, 142, 54, .9), ('bay', 1, 222, 168, 44, .9), ('plants', 1, 216, 190, 36, .8), ('lattice', 1, 206, 190, 34, .8)], 3, (.8, .8, .8))
con = cv2.resize(cv2.imread(D + '/concrete034.jpg').astype('f4'), (S, S)); con = flat(con, 176, .8); con = np.clip(con, 60, 240) * np.array([.93, .99, 1.03], 'f4')
apt('p_conc', con, [('accage', 1, 236, 186, 36, .6), ('cage2', 1, 232, 178, 44, .8), ('win2', 1, 132, 176, 40, .7), ('win3', 1, 140, 166, 46, 1), ('strip', 2, 480, 150, 50, .9), ('mul', 1, 196, 176, 38, 1), ('teal2', 1, 216, 178, 40, 1), ('lattice', 1, 206, 190, 34, .8)], 8, (1.12, 1.12, 1.12))

# ---- 第二批大樓（南京東路玻璃帷幕、建國北路米色辦公樓、南京西路褐磚旅館、松江路直條大樓、松江路紅磚公寓）
g = flat(img('glass5'), 150, .8); g = np.vstack([g, g[:, ::-1]]); save('p_glass5', seam(g), .42 * smooth(62, 100, lum(g)))
def teal(a, lo=70, hi=250, s=.10): h = cv2.cvtColor((np.clip(a, 0, 255) / 255).astype('f4'), cv2.COLOR_BGR2HSV); return h, cv2.GaussianBlur(((h[..., 0] > lo) & (h[..., 0] < hi) & (h[..., 1] > s)).astype('f4'), (0, 0), 2)
a = flat(img('cream8'), 150, .7); h, m = teal(a, 130, 220, .2); h[..., 1] *= np.where(m > .5, .5, .35); save('p_cream', seam(cv2.cvtColor(h, cv2.COLOR_HSV2BGR) * 255), m * .85)
a = flat(img('hotel0'), 138, .7); h = cv2.cvtColor((np.clip(a, 0, 255) / 255).astype('f4'), cv2.COLOR_BGR2HSV); h[..., 1] *= .78; a = cv2.cvtColor(h, cv2.COLOR_HSV2BGR) * 255
m = grid([(.045, .20), (.46, .645)], [(k / 5 + .045, k / 5 + .108) for k in range(5)]) * (lum(a) < 120); save('p_hotel', seam(a), m * .85)
a = flat(cv2.resize(cv2.imread(D + '/concrete034.jpg').astype('f4'), (S, S)), 138, .9) * np.array([.93, .98, 1.02], 'f4'); m = np.zeros((S, S), 'f4'); r = random.Random(8); gl = img('glass5'); gl = cv2.resize(gl, (S, S)); ys_ = [round(k * S / 12) for k in range(13)]
for j in range(12):      # 直條大樓：凸出的直柱之間，每層一扇窗加一段窗台牆
    for i in range(4):
        x, y0, y1 = i * 256, ys_[j], ys_[j + 1]; x0, x1 = x + 30, x + 226; yw = y0 + 54; a[yw:y1, x0:x1] *= .78; a[yw:yw + 4, x0:x1] *= 1.3; a[y0:y1, x0 - 5:x0] *= .5; a[y0:y1, x1:x1 + 5] *= .5
        q = gl[r.randrange(0, 900):][:54]; q = np.resize(q, (54, S, 3)); o = r.randrange(0, 800); w = q[:, o:o + x1 - x0]; w = w * (62 / max(1, lum(w).mean())) * np.linspace(.6, 1.15, 54)[:, None, None]
        if r.random() < .45: n = r.randrange(10, 46); c0 = r.choice((0, 98)); w[:n, c0:c0 + 98] = np.array([138, 150, 156]) * (.85 + .15 * (np.arange(98) % 7 > 1))[None, :, None]
        a[y0:yw, x0:x1] = w; a[y0:y0 + 5, x0:x1] *= .45
        for xx in (x0, x0 + 96, x1 - 4): a[y0:yw, xx:xx + 4] = (96, 100, 100)
        m[y0 + 5:yw, x0 + 4:x1 - 4] = 1
save('p_strip', seam(a, 4), cv2.GaussianBlur(m, (0, 0), 1) * .85)
b = cv2.resize(img('b_wall')[:350], (44, 104), interpolation=cv2.INTER_AREA); b = flat(np.tile(np.vstack([np.hstack([b, b[:, ::-1]])] * 2), (5, 12, 1))[:S, :S], 118, .9)
apt('p_brick', b, [('b_win', 1, 150, 184, 34, 1), ('b_win2', 1, 190, 190, 32, 1), ('b_balc', 2, 440, 196, 30, .7), ('b_win', 1, 150, 184, 34, 1)], 5, (1.25, 1.35, 1.35))
# 側牆（沒有臨街的那幾面）：白磁磚與水泥，零星小窗、冷氣、落水管、雨水痕
w0 = white.copy(); w0[:, 512:] = con[:, 512:] * 1.12; r = random.Random(4)
for x in (18, 500, 770): w0[:, x:x + 9] = (150, 160, 162); w0[:, x + 9:x + 13] *= .55
for q in range(26):
    x, y, l = r.randrange(S - 30), r.randrange(S), r.randrange(120, 420); b = r.randrange(10, 30); e = np.sin(np.linspace(0, math.pi, b))[None, :, None] ** 1.5 * np.linspace(1, 0, l)[:, None, None] ** .8; w0[np.arange(y, y + l) % S, x:x + b] *= 1 - r.uniform(.12, .3) * e * (1.2, 1.05, 1)
def side(name, wall, seed):
    r = random.Random(seed); m = np.zeros((S, S), 'f4')
    for j in range(4):
        for i in range(4):
            u = r.random(); n, w, h, dy = ('win1', 110, 104, 70) if u < .22 else ('win2', 92, 120, 62) if u < .36 else ('winac', 130, 156, 56) if u < .46 else ('win3', 100, 112, 66) if u < .52 else (None, 0, 0, 0)
            if not n: continue
            x = i * 256 + r.randint(40, 110); y = j * 256 + dy; q_ = cv2.resize(img(n), (w, h), interpolation=cv2.INTER_AREA); wall[y + 4:y + h + 10, x + 2:x + w + 8] *= .7; wall[y:y + h, x:x + w] = q_; m[y + 12:y + h - 16, x + 10:x + w - 10] = smooth(150, 70, lum(q_))[12:-16, 10:-10] * .9
            for k in range(90): wall[(y + h + k) % S, x:x + w] *= 1 - .13 * (1 - k / 90)
    save(name, seam(wall, 6), m, 1.1)
side('p_side', w0, 11)

# 地面：R 柏油、G 人行道磚、B 龜裂，平均都是 0.5（著色器再乘上地面顏色）
def nrm(a, k): a = a - wrapblur(a, 120); return np.clip(.5 + a / 255 * k, 0, 1)
asp, crk = (lum(cv2.resize(cv2.imread(f'{D}/{n}.jpg'), (S, S)).astype('f4')) for n in ('asphalt031', 'asphalt026c'))
t = lum(cv2.resize(cv2.imread(D + '/concrete034.jpg'), (S, S)).astype('f4')); rs = np.random.RandomState(2); pv = np.zeros((S, S), 'f4'); bw, bh = 128, 64       # 一塊磚 25 x 12.5 公分、交丁
for j in range(S // bh):
    for i in range(S // bw + 1):
        x = i * bw - (j % 2) * bw // 2; v = rs.normal(0, 16); ys = slice(j * bh + 2, j * bh + bh - 2); xs = np.arange(x + 2, x + bw - 2) % S; pv[ys, xs] = 128 + (rs.normal(0, 16) if 0 <= x and x + bw <= S else 0)
pv = np.where(pv == 0, 62, pv) + (t - t.mean()) * .9 + (asp - asp.mean()) * .5
Image.fromarray((np.dstack([nrm(asp, 1.5), np.clip(pv / pv.mean() * .5, 0, 1), nrm(crk, 4.5)]) * 255).astype('u1')).save(f'{OUT}/ground.webp', quality=90, method=6)

# 樹：左半是遠處行道樹的去背圖，右半是綠籬用的密葉
T = cv2.imread(f'{D}/photo/tree.png', cv2.IMREAD_UNCHANGED).astype('f4'); al = T[..., 3:] / 255; c = T[..., :3].copy(); w_ = al[..., 0].copy(); acc = c * al
for s_ in (3, 9, 27, 81): k = cv2.GaussianBlur(w_, (0, 0), s_); c = np.where(al > .5, c, cv2.GaussianBlur(acc, (0, 0), s_) / np.maximum(k, 1e-3)[..., None] if s_ == 3 else np.where(k[..., None] > .02, c, cv2.GaussianBlur(acc, (0, 0), s_) / np.maximum(k, 1e-4)[..., None]))
leaf = cv2.imread(f'{D}/photo/hedge.png').astype('f4')
t_ = cv2.resize(np.dstack([c, al * 255]), (512, 512), interpolation=cv2.INTER_AREA); Image.fromarray(np.clip(np.hstack([t_, np.dstack([leaf, np.full((512, 512), 255.)])]), 0, 255).astype('u1')[..., [2, 1, 0, 3]], 'RGBA').save(f'{OUT}/leaf.webp', quality=88, method=6, exact=True)

# 店面：第 2~7 格換成實拍，再加第三列 4 格
A = cv2.imread(f'{OUT}/tw_front.png', cv2.IMREAD_UNCHANGED).astype('f4')
A = np.vstack([A, np.zeros((1024, 2048, 4), 'f4')])
for k, n, g, e in ((0, 's_mart', 1.0, 1), (1, 's_window', .8, 1), (12, 's_noodle', .8, 1), (13, 's_resto', .9, 1), (14, 's_bakery', .9, 1), (15, 's_stair', .7, 1), (8, 's_drink', .9, 1), (9, 's_door', .3, 1.1), (10, 's_glassdoor', .7, 1), (11, 's_lobby', .6, 1), (2, 's_nomad', 1.0, 1), (3, 's_cloth', .9, .9), (4, 's_rack', .9, .9), (5, 's_shutter', .0, 1.1), (6, 's_tailor', .55, 1.1), (7, 's_cafe', .9, 1.15)):
    a = img(n) * e; l = lum(a); y, x = k // 4 * 512, k % 4 * 512; A[y:y + 512, x:x + 512] = np.dstack([a, g * np.clip(60 + l * .9, 0, 235)])
Image.fromarray(np.clip(A, 0, 255).astype('u1')[..., [2, 1, 0, 3]], 'RGBA').save(f'{OUT}/tw_front.webp', quality=90, method=6, exact=True); os.remove(f'{OUT}/tw_front.png')
for n in ('apt', 'balc', 'tower', 'office', 'glass', 'hotel'):      # 手繪外牆全部由實拍取代
    for e in ('.png', '_nrm.jpg'): os.remove(f'{OUT}/tw_{n}{e}')
