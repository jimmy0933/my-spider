# 街道家具與標線（由 build_city.py 執行）：紅綠燈、公車站、變電箱、標線型人行道、停止線、機車停等區、箭頭、人孔蓋
TSET = {(t[0], t[1]) for t in trees}
SG = lin('#8d9693', .3); DK_ = lin('#22262a', .2); GRN = lin('#3f8f63', .2); RED_ = lin('#c9413a', .25); nstreet = {}; POLES = []
def cnt(k): nstreet[k] = nstreet.get(k, 0) + 1
def unit(a, b): L = math.dist(a, b) or 1; return (b[0] - a[0]) / L, (b[1] - a[1]) / L
def rect(c, d, l, w, col, y=.036):   # 沿 d 方向長 l、寬 w 的色塊
    strip((c[0] - d[0] * l / 2, c[1] - d[1] * l / 2), (c[0] + d[0] * l / 2, c[1] + d[1] * l / 2), w, y, col)
def arrow(c, d):
    rect((c[0] - d[0] * .7, c[1] - d[1] * .7), d, 2.6, .16, WHITE); n = (-d[1], d[0]); y = .036 + terr(*c)
    A = [(c[0] + d[0] * .6 + n[0] * .42, y, c[1] + d[1] * .6 + n[1] * .42), (c[0] + d[0] * 2.0, y, c[1] + d[1] * 2.0), (c[0] + d[0] * .6 - n[0] * .42, y, c[1] + d[1] * .6 - n[1] * .42)]
    M(GROUND, *c, True).poly(A, [(0, 0), (.3, 0), (0, .1)], (0, 1, 0), WHITE, [0, 1, 2], (1, 0, 0))
# 有行人穿越道的路口：停止線、機車停等區、箭頭
for n, t in ntags.items():
    if t.get('highway') != 'crossing' or n not in nr: continue
    r, k = nr[n]; P = r['p']
    if r['c'] == 'residential' or not inside(*P[k], -12) or hilly(P[k][0] - 20, P[k][1] - 20, P[k][0] + 20, P[k][1] + 20): continue
    for s in ((1,) if r['one'] else (1, -1)):        # s=1 沿路線方向開過來的車
        q = P[k - 1] if s == 1 and k > 0 else P[k + 1] if s == -1 and k + 1 < len(P) else None
        if q is None or math.dist(q, P[k]) < 15: continue
        d = unit(q, P[k]); rt = (-d[1], d[0]); hw = r['w'] / 2 - .5; o0 = -hw if r['one'] else .25; w_ = hw - o0; oc = (hw + o0) / 2
        def at(back, o): return P[k][0] - d[0] * back + rt[0] * o, P[k][1] - d[1] * back + rt[1] * o
        if jd(*at(11, oc)) < r['w'] * .5 + 1: continue
        c = at(2.6, oc); rect(c, rt, w_, .3, WHITE)
        c = at(6.6, oc); rect(c, rt, w_, .2, WHITE); ln = max(1, round(w_ / 3.2)); cnt('停等區')
        for l in range(ln):
            o = o0 + (l + .5) * w_ / ln; arrow(at(11, o), d)
            c = at(4.6, o); rect(c, d, 1.5, .1, WHITE); rect(at(3.9, o), rt, .5, .1, WHITE)      # 停等區裡的機車符號（簡化）
# 巷弄的綠色標線型人行道（白線＋紅線），只畫在一側
WALK = lin('#4f9a76', .25)
for r in near_:
    if r['c'] != 'residential' or r['w'] < 5 or hsh('gw', r['id']) > .55 or hilly(*LineString(r['p']).buffer(1).bounds): continue
    sd = 1 if hsh('gs', r['id']) < .5 else -1; D = densify(r['p'], r['y'], 9.0)
    for a, b in zip(D, D[1:]):
        a, b = a[:2], b[:2]; m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        if not inside(*m) or jd(*m) < r['w'] * .5 + 5: continue
        o = sd * (r['w'] / 2 - .75); strip(*offs(a, b, o), 1.25, .03, WALK); strip(*offs(a, b, o - sd * .68), .12, .036, WHITE); cnt('標線人行道')
# 人孔蓋與柏油修補
for r in near_:
    if r['c'] not in ('residential', 'tertiary', 'secondary', 'primary'): continue
    for x, z, a in along(r, 23, 0):
        if not inside(x, z, -5): continue
        o = (hsh('mh', round(x), round(z)) - .5) * r['w'] * .7; d = (math.cos(a), -math.sin(a)); c = (x - d[1] * o, z + d[0] * o); y = .034 + terr(*c); g = lin('#4a4b4c', .25)
        if hsh('mk', round(x), round(z)) < .5: M(GROUND, *c, True).poly([(c[0] + .38 * math.cos(-q * math.pi / 5), y, c[1] + .38 * math.sin(-q * math.pi / 5)) for q in range(10)], [(0, 0)] * 10, (0, 1, 0), g, [j for q in range(1, 9) for j in (0, q, q + 1)], (1, 0, 0))
        else: rect(c, d, 3 + 15 * hsh('pl', round(x), round(z)) ** 2, .7 + 1.3 * hsh('pw', round(x), round(z)), lin('#5f5d5a' if hsh('pc', round(x)) < .6 else '#918e88', .3), .028)
# 紅綠燈：台灣橫式三燈，架在大路路口右前方
legs = {}
for r in ground:
    if r['c'] in ('service', 'pedestrian'): continue
    for k, n in enumerate(r['n']):
        for q in (k - 1, k + 1):
            if 0 <= q < len(r['p']) and deg.get(n, 0) > 2: legs.setdefault(n, []).append((r, unit(r['p'][k], r['p'][q])))
def put_near(c, d, lo, hi, m):   # 從路口往外找第一個放得下的人行道位置
    for s in np.arange(lo, hi, .8):
        p = (c[0] + d[0] * s, c[1] + d[1] * s)
        if spot(*p, m): return p
for n, L_ in legs.items():
    big_ = [q for q in L_ if q[0]['c'] in ('primary', 'secondary', 'tertiary')]; c = nodes[n]
    if len(L_) < 3 or len(big_) < 2 or not inside(*c, -12) or terr(*c) > 0: continue
    for r, d in big_[:4]:          # 對著「往路口開、方向 -d」的車
        rt = (d[1], -d[0]); g = unit((0, 0), (-d[0] + rt[0], -d[1] + rt[1])); p = put_near(c, g, r['w'] * .55 + 2, r['w'] * .55 + 13, 2.2)
        if p is None: continue
        v = M(VCOL, *p, True); v.cyl(p[0], 0, p[1], .1, 6.0, SG, 6, .08, False); yaw = math.atan2(-rt[1], rt[0]); arm = 3.4
        v.box(p[0] - rt[0] * arm / 2, 5.8, p[1] - rt[1] * arm / 2, arm, .1, .1, SG, yaw); hx, hz = p[0] - rt[0] * (arm - .4), p[1] - rt[1] * (arm - .4); v.box(hx, 5.55, hz, 1.25, .42, .22, DK_, yaw)
        on = int(hsh('tl', n, round(d[0], 1)) * 2) * 2
        for j, cc in enumerate(('#ff3a2a', '#ffc02a', '#35e08a')):
            X, Z = hx + rt[0] * (.4 - j * .4) * -1 + d[0] * .125, hz + rt[1] * (.4 - j * .4) * -1 + d[1] * .125; K_ = [(X + rt[0] * .15 * math.cos(t), 5.55 + .15 * math.sin(t), Z + rt[1] * .15 * math.cos(t)) for t in [q * math.pi / 4 for q in range(8)]]
            nn = np.cross(np.array(K_[2]) - K_[0], np.array(K_[4]) - K_[0]); K_ = K_ if nn[0] * d[0] + nn[2] * d[1] > 0 else K_[::-1]
            v.poly(K_, [(0, 0)] * 8, (d[0], 0, d[1]), lin(cc, GLOW) if j == on else mul(lin(cc, .3), .12)[:3] + (.3,), [w for q in range(1, 7) for w in (0, q, q + 1)], (rt[0], 0, rt[1]))
        v.box(p[0] - rt[0] * .2, 3.1, p[1] - rt[1] * .2, .3, .62, .2, DK_, yaw); cnt('紅綠燈')
# 公車站：OpenStreetMap 的真實站位
for n, t in ntags.items():
    if t.get('highway') != 'bus_stop' or n not in nodes: continue
    c = nodes[n]
    if not inside(*c, -12) or terr(*c) > 0: continue
    ri = roadEdge.nearest(Point(c)); ln = roadEdge.geometries[ri]; s = ln.project(Point(c)); a, b = ln.interpolate(max(0, s - 1)), ln.interpolate(s + 1); q = ln.interpolate(s); d = unit((a.x, a.y), (b.x, b.y)); o = unit((q.x, q.y), c); hw = redg[ri]['w'] / 2
    p = next((p for e in np.arange(hw + 1.0, hw + 4, .6) for p in [(q.x + o[0] * e, q.y + o[1] * e)] if spot(*p, 3)), None)
    if p is None: continue
    yaw = math.atan2(-d[1], d[0]); v = M(VCOL, *p, True); v.cyl(p[0], 0, p[1], .05, 2.7, SG, 6, None, False); v.box(p[0], 2.3, p[1], .5, .75, .07, lin('#f2f3f0', .3), yaw); v.box(p[0], 2.78, p[1], .5, .2, .08, lin('#1f6fb0', .3), yaw); cnt('公車站牌')
    e = (p[0] + o[0] * .9 + d[0] * 3.2, p[1] + o[1] * .9 + d[1] * 3.2)
    if all(free(e[0] + d[0] * j, e[1] + d[1] * j, 1.1) and not roadP.intersects(Point(e[0] + d[0] * j, e[1] + d[1] * j).buffer(.9)) for j in (-2, 0, 2)):
        B_ = lambda al, y, ou, w, h, dd, col: v.box(e[0] + d[0] * al + o[0] * ou, y, e[1] + d[1] * al + o[1] * ou, w, h, dd, col, yaw)
        for al in (-2, 2): B_(al, 1.25, .5, .1, 2.5, .1, SG)
        B_(0, 2.55, .1, 4.6, .1, 1.5, lin('#4b5a5e', .4)); B_(0, 1.3, .52, 3.8, 1.5, .04, lin('#7f979b', .5)); B_(0, .45, .2, 2.6, .07, .4, lin('#9a7350')); B_(-1, .22, .2, .08, .44, .3, SG); B_(1, .22, .2, .08, .44, .3, SG); B_(1.95, 1.3, -.1, .1, 1.7, 1.0, lin('#dfe6e4', .9)); cnt('候車亭')
        taken.setdefault((int(e[0] // 10), int(e[1] // 10)), []).append(e)
# 變電箱、消防栓、郵筒、巷口反射鏡
for r in near_:
    if r['c'] == 'pedestrian' or hilly(*LineString(r['p']).buffer(1).bounds): continue
    bigr = r['c'] in ('primary', 'secondary', 'tertiary')
    for o in (r['w'] / 2 + 1.3, -(r['w'] / 2 + 1.3)):
        for x, z, a in along(r, 47 if bigr else 38, o):
            u = hsh('fx', round(x), round(z))
            if u > .75 or not spot(x, z, 3): continue
            v = M(VCOL, x, z, True)
            if bigr and u < .4: v.box(x, .62, z, 1.5, 1.24, .62, lin('#5f7f6c', .2), a); v.box(x, 1.27, z, 1.56, .06, .68, lin('#4e6a5a', .2), a); v.box(x, .05, z, 1.7, .1, .8, lin('#a5a29a'), a); cnt('變電箱')
            elif bigr and u < .52: v.cyl(x, 0, z, .13, .62, lin('#c22a22', .4), 8, .11); v.cyl(x, .62, z, .15, .14, lin('#c22a22', .4), 8, .05); cnt('消防栓')
            elif bigr and u < .6:
                for j, cc in ((-.3, '#1d7a46'), (.3, '#c02c24')): X, Z = x + math.cos(a) * j, z - math.sin(a) * j; v.box(X, .85, Z, .46, .9, .42, lin(cc, .4), a); v.box(X, .2, Z, .2, .4, .2, lin(cc, .3), a, False)
                cnt('郵筒')
            elif not bigr and u < .3: v.cyl(x, 0, z, .11, 7.6, lin('#a7a49b'), 7, .085, False); v.box(x, 6.9, z, 1.5, .1, .1, lin('#8d8a82'), a); v.cyl(x + .3, 5.7, z, .2, .7, lin('#9aa09d', .2), 7); cnt('電線桿'); POLES.append((x, z))
            elif not bigr and u < .42: v.cyl(x, 0, z, .05, 2.4, lin('#e07a22', .3), 6, None, False); v.box(x, 2.6, z, .7, .7, .06, lin('#e07a22', .3), a); v.box(x, 2.6, z, .56, .56, .1, lin('#c9d6de', .9), a); cnt('反射鏡')
# 大馬路邊：路緣石、紅線、行道樹下的綠籬
LG = [lin(c, 0) for c in ('#ffffff', '#e6f0d8', '#d4e2c4', '#f4ecd0')]
def hedge(a, b, o, h, w, col):
    L = math.dist(a, b); d = unit(a, b); n_ = (-d[1], d[0]); k = max(1, round(L / 1.5)); v = M(LEAF, *a, True); m0 = (a[0] + n_[0] * o, a[1] + n_[1] * o)
    def P(s, e, y): return m0[0] + d[0] * s + n_[0] * e, y, m0[1] + d[1] * s + n_[1] * e
    for j in range(k):
        s0, s1 = L * j / k, L * (j + 1) / k; u0 = .5 + .25 * (j % 2); U_ = [(u0, .5), (u0 + .25, .5), (u0 + .25, .25), (u0, .25)]; g = .05 * hsh('hg', round(a[0]), j)
        for e, sg in ((w / 2, 1), (-w / 2, -1)):
            Q = [P(s0, e, 0), P(s1, e, 0), P(s1, e * .85, h - g), P(s0, e * .85, h - g)]; v.quad(Q if sg < 0 else [Q[1], Q[0], Q[3], Q[2]], U_, (n_[0] * sg, .45, n_[1] * sg), col)
        v.quad([P(s0, w * .425, h - g), P(s1, w * .425, h - g), P(s1, -w * .425, h - g), P(s0, -w * .425, h - g)], U_, (0, 1, 0), mul(col, 1.1)[:3] + (0,))
    for s, sg in ((0, -1), (L, 1)):
        Q = [P(s, -w / 2, 0), P(s, w / 2, 0), P(s, w * .425, h), P(s, -w * .425, h)]; v.quad(Q if sg < 0 else Q[::-1], U_ if sg < 0 else U_[::-1], (d[0] * sg, .2, d[1] * sg), col)
CURB, REDL = lin('#aaa79e', .1), lin('#c23a30', .25)
for r in near_:
    if r['c'] not in ('primary', 'secondary', 'tertiary'): continue
    D = densify(r['p'], r['y'], 7.0)
    for k, (a, b) in enumerate(zip(D, D[1:])):
        a, b = a[:2], b[:2]; m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2); L = math.dist(a, b)
        if L < 2 or not inside(*m, -5) or jd(*m) < r['w'] * .5 + 7 or terr(*m) > 0: continue
        d = unit(a, b); yaw = math.atan2(-d[1], d[0])
        for s in (-1, 1):
            p = offs(a, b, s * (r['w'] / 2 + .12)); c = ((p[0][0] + p[1][0]) / 2, (p[0][1] + p[1][1]) / 2); e = offs(a, b, s * (r['w'] / 2 + .9)); ce = ((e[0][0] + e[1][0]) / 2, (e[0][1] + e[1][1]) / 2)
            if roadP.contains(Point(ce)) or deckP.contains(Point(ce)) or waterP.contains(Point(ce)): continue
            M(VCOL, *c, True).box(c[0], .07, c[1], L + .02, .14, .22, CURB, yaw)
            if hsh('rl', r['id'], s, k // 8) < .6: strip(*offs(a, b, s * (r['w'] / 2 - .12)), .1, .036, REDL)
            if hsh('hd', r['id'], s, k // 5) < (.18 if r['name'].endswith('街') else .62) and L > 5 and free(*ce, .7) and not any(abs(ce[0] - x) < 3.2 and abs(ce[1] - z) < 3.2 and (x, z) not in TSET for i in (-1, 0, 1) for j in (-1, 0, 1) for x, z in taken.get((int(ce[0] // 10) + i, int(ce[1] // 10) + j), ())):
                q = .6 / L; A_, B_ = (a[0] + (b[0] - a[0]) * q, a[1] + (b[1] - a[1]) * q), (b[0] - (b[0] - a[0]) * q, b[1] - (b[1] - a[1]) * q); hedge(A_, B_, s * (r['w'] / 2 + .9), .62 + .25 * hsh('hh', r['id'], s), .85, LG[int(hsh('hc', r['id'], s, k // 5) * 4)]); cnt('綠籬')
                taken.setdefault((int(ce[0] // 10), int(ce[1] // 10)), []).append(ce)
log('街道', nstreet)
