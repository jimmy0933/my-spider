# 手工加細節的地點（由 build_city.py 最後執行）
def front(name, face):      # 朝著馬路那側（face 是方向）最長的牆
    b = next(b for b in blds if b['name'] == name); E = []
    for a, c in zip(b['q'], b['q'][1:] + b['q'][:1]):
        L = math.dist(a, c)
        if L > .5: o = ((c[1] - a[1]) / L, -(c[0] - a[0]) / L); E.append((L * max(0, o[0] * face[0] + o[1] * face[1]), (0, a, c, o, L)))
    return b, max(E)[1]
def ball(v, c, r, col, yaw=0, n=12, m=7):      # 橢球；r = (前後, 高, 左右)，前方朝 yaw
    C_, S_ = math.cos(yaw), math.sin(yaw); T = lambda p: (c[0] + p[0] * C_ + p[2] * S_, c[1] + p[1], c[2] - p[0] * S_ + p[2] * C_)
    def pt(i, j): a, e = i * 2 * math.pi / n, -math.pi / 2 + j * math.pi / m; return (r[0] * math.cos(e) * math.cos(a), r[1] * math.sin(e), r[2] * math.cos(e) * math.sin(a))
    for j in range(m):
        for i in range(n):
            P = [pt(i + 1, j), pt(i, j), pt(i, j + 1), pt(i + 1, j + 1)]; q = [sum(p[k] for p in P) / 4 / r[k] ** 2 for k in range(3)]; N = (q[0] * C_ + q[2] * S_, q[1], -q[0] * S_ + q[2] * C_); v.quad([T(p) for p in P], [(0, 0)] * 4, N, col)
def kiwi(v, x, y, z, s, yaw):      # 奇異鳥：圓身體、小頭、長嘴、兩隻腳
    C_, S_ = math.cos(yaw), math.sin(yaw); A = lambda p, h, q: (x + (p * C_ + q * S_) * s, y + h * s, z + (-p * S_ + q * C_) * s); B, D, BK = lin('#7a4f2c'), lin('#8d6239'), lin('#e8c48a', .2)
    ball(v, A(-.05, .62, 0), (.46 * s, .38 * s, .36 * s), B, yaw); ball(v, A(.08, .56, 0), (.34 * s, .28 * s, .33 * s), lin('#a87c4c'), yaw); ball(v, A(.38, 1.0, 0), (.22 * s, .21 * s, .2 * s), D, yaw); ball(v, A(.24, .84, 0), (.2 * s, .22 * s, .18 * s), D, yaw)
    for k in range(5): ball(v, A(.56 + k * .075, .95 - k * .05 - k * k * .006, 0), (.06 * s, (.045 - k * .006) * s, (.045 - k * .006) * s), BK, yaw, 6, 4)
    for q in (-1, 1):
        ball(v, A(.5, 1.07, q * .13), (.045 * s, .05 * s, .045 * s), lin('#f6f6f2', .5), yaw, 8, 5); ball(v, A(.53, 1.07, q * .15), (.028 * s, .032 * s, .028 * s), lin('#0c0c0e', .5), yaw, 6, 4)
        a = A(0, .15, q * .15); v.box(a[0], a[1], a[2], .07 * s, .3 * s, .07 * s, BK, yaw, False)
        for t in (-.45, 0, .45): a = A(.1, .025, q * .15 + t * .2); v.box(a[0], a[1], a[2], .24 * s, .05 * s, .05 * s, BK, yaw + t)
KB, KW = front('奇異鳥美語松江校', (-1, 0)); _, a, c, (ox, oz), L, *_r = KW; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L); ky = math.atan2(-oz, ox); e0 = KB['e']; q_ = min(.5, 13.5 / L); mx, mz = a[0] + (c[0] - a[0]) * q_, a[1] + (c[1] - a[1]) * q_      # 289 號在這面牆靠南這端
W_ = min(L * .82, 13.0); D_ = .45
sign(mx + ox * (D_ + .02), 5.0 + e0, mz + oz * (D_ + .02), r, (ox, oz), W_, 1.7, '奇異鳥美語', '#f6c414', 4, 'h', f=3, sub="Annie's School"); M(VCOL, mx, mz).box(mx + ox * D_ / 2, 5.0 + e0, mz + oz * D_ / 2, W_ + .2, 1.9, D_, lin('#2f9a4a', .3), math.atan2(-r[1], r[0]))
RB = ['#e8483c', '#f59a23', '#f6d32d', '#4caf50', '#2f9bd8', '#8a5bc7']
for fl_ in range(3):      # 2～4 樓的彩色窗帶
    y = 6.35 + fl_ * 3.4 + e0
    for k in range(12):
        f = (k + .5) / 12 - .5; X, Z = mx + r[0] * W_ * f, mz + r[1] * W_ * f; M(VCOL, mx, mz, True).box(X + ox * .1, y, Z + oz * .1, W_ / 12, .5, .2, lin(RB[(k + fl_) % 6], .3), math.atan2(-r[1], r[0]))
v = M(VCOL, mx, mz)
for f in (-.36, .36): kiwi(v, mx + r[0] * W_ * f + ox * .3, 5.95 + e0, mz + r[1] * W_ * f + oz * .3, 1.5, ky + (1.15 if f < 0 else -1.15))
for q_, sg in ((-.5, 1), (.5, 1)):      # 兩側直式招牌
    X, Z = mx + r[0] * (W_ * q_ + (-.5 if q_ < 0 else .5)) + ox * .85, mz + r[1] * (W_ * q_ + (-.5 if q_ < 0 else .5)) + oz * .85
    for s_ in (1, -1): nn = (r[0] * s_, r[1] * s_); sign(X + nn[0] * .16, 9.6 + e0, Z + nn[1] * .16, (nn[1], -nn[0]), nn, 1.1, 6.0, '奇異鳥美語', '#2f9a4a', 0, 'v', f=3, look=1)
    M(VCOL, X, Z).box(X, 9.6 + e0, Z, 1.15, 6.05, .16, lin('#f6c414', .3), math.atan2(-oz, ox))
for t in (1.5, 2.2, 3.0):      # 門口立一隻，放在離牆最近又不擋路的人行道上
    X, Z = mx + r[0] * W_ * .3 + ox * t, mz + r[1] * W_ * .3 + oz * t
    if free(X, Z, .5) and not roadP.contains(Point(X, Z)): kiwi(v, X, .05, Z, 1.3, ky + 1.0); taken.setdefault((int(X // 10), int(Z // 10)), []).append((X, Z)) if 'taken' in globals() else None; break
SB, SW = front('時春詠園', (-1, 0)); _, a, c, (ox, oz), L, *_r = SW; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L); mx, mz = (a[0] + c[0]) / 2, (a[1] + c[1]) / 2; e0 = SB['e']; yw = math.atan2(-r[1], r[0]); w_ = min(6.0, L * .6)
v = M(VCOL, mx, mz); v.box(mx + ox * .75, 3.3 + e0, mz + oz * .75, w_ + .8, .3, 1.5, lin('#4a3a30', .3), yw)      # 大門雨遮
dx_ = r[0] * (w_ / 2 + 1.1), r[1] * (w_ / 2 + 1.1); X, Z = mx + dx_[0], mz + dx_[1]; v.box(X + ox * .2, 6.6 + e0, Z + oz * .2, 1.35, 4.7, .4, lin('#3b2f2a', .4), yw)      # 大門旁的直式石材招牌
sign(X + ox * .42, 6.6 + e0, Z + oz * .42, r, (ox, oz), 1.05, 4.4, '時春詠園', '#d9b566', 6, 'cutv', f=4); u_ = L / 2 - 1.5; sign(mx + r[0] * u_ + ox * .12, SB['h'] + e0 - 4.9, mz + r[1] * u_ + oz * .12, r, (ox, oz), 1.8, 7.6, '時春詠園', '#d9b566', 6, 'cutv', f=4)
log('指定地點', KB['name'], round(KB['h']), [round(q) for q in (*KW[1], *KW[2])], 'arc' in KB, SB['name'], round(SB['h']), [round(q) for q in (*SW[1], *SW[2])], 'arc' in SB)
for w, half in ((KW, 11), (SW, 9)):      # 門前的行道樹會擋住招牌，移開
    _, a, c, o, L = w; q_ = min(.5, 13.5 / L) if w is KW else .5; X, Z = a[0] + (c[0] - a[0]) * q_, a[1] + (c[1] - a[1]) * q_; u = ((c[0] - a[0]) / L, (c[1] - a[1]) / L); n_ = len(trees)
    trees[:] = [t for t in trees if not (abs((t[0] - X) * u[0] + (t[1] - Z) * u[1]) < half and 0 < (t[0] - X) * o[0] + (t[1] - Z) * o[1] < 24)]; log('移開樹', n_ - len(trees))
