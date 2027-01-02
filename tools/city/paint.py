# 路面文字與空地圍籬（由 build_city.py 執行）
import cv2
_gl = {}
def stroke(ch):       # 把字的輪廓變成三角形；座標 0–1，y 向上
    if ch in _gl: return _gl[ch]
    im = Image.new('L', (200, 200), 0); ImageDraw.Draw(im).text((100, 100), ch, font=ImageFont.truetype(FONT, 180), fill=255, anchor='mm', stroke_width=4, stroke_fill=255); _gl[ch] = shape_(np.array(im))
    return _gl[ch]
def shape_(im):
    C, H = cv2.findContours((im > 127).astype('u1'), cv2.RETR_CCOMP, cv2.CHAIN_APPROX_SIMPLE); o = []
    for i, c in enumerate(C):
        if H[0][i][3] >= 0: continue
        A = lambda c: [(x / 200, 1 - y / 200) for x, y in cv2.approxPolyDP(c, 2.4, True)[:, 0]]; q = A(c); hs, j = [], H[0][i][2]
        while j >= 0:
            if cv2.contourArea(C[j]) > 60 and len(A(C[j])) > 2: hs.append(A(C[j]))
            j = H[0][j][0]
        if len(q) > 2:
            p = Polygon(q, hs).buffer(0); o += [tri(g) for g in getattr(p, 'geoms', [p]) if g.area > .0005]
    return o
_im = np.zeros((200, 200), 'u1')      # 行人圖案：大人牽小孩
cv2.circle(_im, (82, 30), 15, 255, -1); cv2.fillPoly(_im, [np.array([(66, 50), (98, 50), (122, 96), (113, 101), (96, 76), (96, 112), (114, 176), (100, 180), (82, 126), (62, 180), (48, 176), (68, 112), (68, 76), (50, 104), (42, 98)])], 255)
cv2.circle(_im, (146, 92), 10, 255, -1); cv2.fillPoly(_im, [np.array([(136, 105), (156, 105), (168, 134), (161, 137), (154, 122), (154, 142), (164, 178), (154, 180), (146, 152), (136, 180), (126, 178), (137, 142), (137, 122), (124, 110), (128, 104)])], 255); _gl['@'] = shape_(_im)
def paint(ch, c, d, w, h, col, y=.042):      # d：閱讀者前進的方向
    rt = (-d[1], d[0]); m = M(GROUND, *c, True); y += terr(*c)
    for V, T in stroke(ch):
        P = [(c[0] + rt[0] * (x - .5) * w + d[0] * (q - .5) * h, y, c[1] + rt[1] * (x - .5) * w + d[1] * (q - .5) * h) for x, q in V]; ix = []
        for i, j, k in T.tolist(): ix += [i, k, j] if (P[j][0] - P[i][0]) * (P[k][2] - P[i][2]) - (P[j][2] - P[i][2]) * (P[k][0] - P[i][0]) > 0 else [i, j, k]
        m.poly(P, [(p[0] / 4, p[2] / 4) for p in P], (0, 1, 0), col, ix, (1, 0, 0))
WORN = lin('#dcdcd4', .25); npt = nfe = 0; FENCES = []
for r in near_:
    if r['c'] not in ('residential', 'tertiary', 'unclassified', 'living_street') or r['w'] < 4.5 or hilly(*LineString(r['p']).buffer(1).bounds): continue
    gw = r['c'] == 'residential' and r['w'] >= 5 and hsh('gw', r['id']) <= .55; sd = 1 if hsh('gs', r['id']) < .5 else -1
    if gw:
        for k, (x, z, a) in enumerate(along(r, 7.5, sd * (r['w'] / 2 - .75))):
            d = (math.cos(a), -math.sin(a)); j = k % 5
            if j > 1 or not inside(x, z, -5) or jd(x, z) < r['w'] * .5 + 9: continue
            if j == 0: paint('@', (x, z), d, 1.15, 1.9, WORN)
            else:
                for i, ch in enumerate('道行人'): paint(ch, (x + d[0] * (i - 1) * 1.45, z + d[1] * (i - 1) * 1.45), d, .95, 1.25, WORN)
            npt += 1
    P = r['p']; Lr = LineString(P).length
    if Lr < 34: continue
    ln = LineString(P)
    for e in ((1,) if r['one'] else (1, -1)):       # 靠近路口前的「慢」與速限
        s = Lr - 15 if e > 0 else 15; p, q = ln.interpolate(s - e * .5), ln.interpolate(s + e * .5); d = unit((p.x, p.y), (q.x, q.y)); rt = (-d[1], d[0]); o = 0 if r['one'] else r['w'] * .22; c = (p.x + rt[0] * o, p.y + rt[1] * o); u = hsh('slow', r['id'], e)
        if u > .62 or not inside(*c, -5): continue
        if u < .4: paint('慢', c, d, 1.7, 2.9, WORN)
        else:
            for i, ch in enumerate('30' if r['w'] < 9 else '50'): paint(ch, (c[0] + rt[0] * (i - .5) * .95, c[1] + rt[1] * (i - .5) * .95), d, 1.6, 2.9, WORN)
        npt += 1
# 沒有房子的空地：臨路那側有圍籬或矮牆，留出入口；停車場立招牌
sb = unary_union([b['p'] for b in blds if b['det']]).buffer(1.0); lots = base.intersection(area).difference(sb).buffer(-2.0).buffer(1.7); edge_ = prep(unary_union([roadU, walkU, laneU]).buffer(2.6)); nlot = 0
for g in getattr(lots, 'geoms', [lots]):
    if g.area < 130 or g.area > 9000 or hilly(*g.bounds) or not inside(*g.representative_point().coords[0], -5): continue
    c0 = g.representative_point(); u = hsh('lot', round(c0.x), round(c0.y)); pk = any(g.contains(Point(s[0], s[1])) for s in STALLS if abs(s[0] - c0.x) < 60 and abs(s[1] - c0.y) < 60); q = list(g.simplify(.6).exterior.coords); nlot += 1; signed = False
    for a, b in zip(q, q[1:]):
        L = math.dist(a, b); m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        if L < 3 or not edge_.contains(Point(m)): continue
        d = unit(a, b); rn_ = redg[roadEdge.nearest(Point(m))]
        if rn_['c'] in ('primary', 'secondary', 'tertiary') and Point(m).distance(LineString(rn_['p'])) < rn_['w'] / 2 + 9 and not (u < .1 and not pk):      # 大馬路旁是開放廣場：只放矮花台
            for e in np.arange(2.5, L - 2.5, 9.0):
                x, z = a[0] + d[0] * e, a[1] + d[1] * e
                if not all(free(x + d[0] * k, z + d[1] * k, .8) and not roadP.contains(Point(x + d[0] * k, z + d[1] * k)) for k in (-1.9, 0, 1.9)) or busy(x, z, 2.4): continue
                M(VCOL, x, z, True).box(x, .22, z, 3.8, .44, 1.1, lin('#9c978c', .15), math.atan2(-d[1], d[0])); hedge((x - d[0] * 1.75, z - d[1] * 1.75), (x + d[0] * 1.75, z + d[1] * 1.75), 0, .95, .85, LG[int(hsh('pb', round(x), round(z)) * 4)]); taken.setdefault((int(x // 10), int(z // 10)), []).append((x, z))
            continue
        gap = 5.5 if L > 9 else 0; runs = [(0, L - gap)] if gap else [(0, L)]
        if pk and not signed and gap:
            x, z = a[0] + d[0] * (L - gap + .5), a[1] + d[1] * (L - gap + .5); signed = True; M(VCOL, x, z, True).cyl(x, 0, z, .07, 3.0, SG, 6, None, False); yw = math.atan2(-d[1], d[0]); M(VCOL, x, z, True).box(x, 3.5, z, .9, 1.9, .2, lin('#d9dbd8', .2), yw)
            for sg in (1, -1): nn = (-d[1] * sg, d[0] * sg); sign(x + nn[0] * .13, 3.5, z + nn[1] * .13, (nn[1], -nn[0]), nn, .84, 1.84, '停車場', '#f2c21f', 3, 'v')
        for s0, s1 in runs:
            for i in range(max(1, int((s1 - s0) // 12) + 1)):
                n_ = max(1, int((s1 - s0) // 12) + 1); t0, t1 = s0 + (s1 - s0) * i / n_, s0 + (s1 - s0) * (i + 1) / n_; x, z = a[0] + d[0] * (t0 + t1) / 2, a[1] + d[1] * (t0 + t1) / 2; w_ = t1 - t0; yaw = math.atan2(-d[1], d[0]); v = M(VCOL, x, z, True)
                if not free(x, z, .2) or roadP.contains(Point(x, z)) or deckP.contains(Point(x, z)): continue
                H = .75 if pk else 2.4 if u < .45 else 1.9; nfe += 1
                if pk: v.box(x, H / 2, z, w_, H, .18, lin('#b6b2a6', .1), yaw); v.box(x, H + .03, z, w_, .06, .26, lin('#8f8c82', .1), yaw)
                elif u < .45:      # 綠色鐵皮圍籬
                    v.box(x, H / 2, z, w_, H, .07, lin('#3f7f5f', .25), yaw); v.box(x, H, z, w_, .08, .14, lin('#d8dad4', .3), yaw); v.box(x, .12, z, w_, .24, .16, lin('#9a978c'), yaw)
                    for e in np.arange(1.5, w_, 3.0): X, Z = a[0] + d[0] * (t0 + e), a[1] + d[1] * (t0 + e); v.box(X, H / 2, Z, .07, H - .1, .13, lin('#356e52', .25), yaw, False)
                else: v.box(x, H / 2, z, w_, H, .2, lin('#a8a296', .05), yaw); v.box(x, H + .04, z, w_, .08, .3, lin('#8b877c', .05), yaw)
                hx, hz, tx, tz = d[0] * w_ / 2, d[1] * w_ / 2, -d[1] * .1, d[0] * .1; FENCES.append(([(x - hx - tx, z - hz - tz), (x + hx - tx, z + hz - tz), (x + hx + tx, z + hz + tz), (x - hx + tx, z - hz + tz)], 0, H, 0))
    if not pk and u > .3:        # 荒地上的雜樹
        bx = g.bounds
        for s_ in range(int(g.area / 60) + 1):
            x = bx[0] + (bx[2] - bx[0]) * rng.random(); z = bx[1] + (bx[3] - bx[1]) * rng.random()
            if g.contains(Point(x, z)) and free(x, z, 1.8) and spot(x, z, 4): trees.append((x, z, .6 + rng.random() * .5))
log('路面文字', npt, '空地', nlot, '圍籬', nfe)
