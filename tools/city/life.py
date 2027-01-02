# 街上的生活感（由 build_city.py 執行）：路邊與停車場的車、巷弄盆栽、電線、棚頂與高架車站
CARC = [lin(c, GLOSS) for c in ('#cdd0d1', '#d6d8d8', '#c9cccd', '#b9bdc0', '#a5aaae', '#6c7176', '#2a2c30', '#1f2124', '#7c1f22', '#26406b', '#8a7d68')]
GLS, TYR, LMP, TLP, PLT = lin('#20282e', GLOSS), lin('#1a1b1d', .1), lin('#f0f2ee', GLOSS), lin('#a5201c', GLOSS), lin('#e8eae6', .2)
def car(v, x, z, a, col, k):     # k：0 轎車 1 休旅 2 廂型車；車頭朝 +x
    c_, s_ = math.cos(a), math.sin(a); W_ = lambda p, q, y: (x + p * c_ + q * s_, y, z - p * s_ + q * c_); N_ = lambda a_, b_, e_: (a_ * c_ + e_ * s_, b_, -a_ * s_ + e_ * c_); U4 = [(0, 0)] * 4
    def hull(P, col, top=None, n0=0):    # P = [(前後, 高, 半寬)]，由車尾底部繞過車頂到車頭底部
        for s in (1, -1):
            R = [W_(p, s * w, y) for p, y, w in P]; R = R if s < 0 else R[::-1]; n = len(R); v.poly(R, [(0, 0)] * n, N_(0, .12, s), col, [i for j in range(1, n - 1) for i in (0, j, j + 1)], (c_, 0, -s_))
        for i, (p, q) in enumerate(zip(P, P[1:])): v.quad([W_(p[0], p[2], p[1]), W_(q[0], q[2], q[1]), W_(q[0], -q[2], q[1]), W_(p[0], -p[2], p[1])], U4, N_(-(q[1] - p[1]), q[0] - p[0], 0), top[i] if top else col)
    if k == 2: L, body, cab, roof = 2.2, [(-2.2, .3, .84), (-2.25, 1.0, .85), (2.0, 1.0, .85), (2.25, .7, .8), (2.25, .3, .8)], [(-2.22, 1.0, .83), (-2.1, 1.75, .76), (1.25, 1.75, .76), (2.0, 1.0, .82)], [(-2.1, 1.74, .78), (-2.05, 1.86, .74), (1.1, 1.86, .74), (1.26, 1.74, .78)]
    elif k == 1: L, body, cab, roof = 2.2, [(-2.2, .34, .88), (-2.25, .95, .9), (.95, 1.0, .9), (2.05, .9, .86), (2.25, .62, .82), (2.22, .34, .82)], [(-2.15, .96, .86), (-1.85, 1.5, .7), (.1, 1.55, .7), (.95, 1.0, .84)], [(-1.9, 1.5, .72), (-1.75, 1.61, .66), (-.05, 1.63, .66), (.14, 1.54, .72)]
    else: L, body, cab, roof = 2.25, [(-2.25, .32, .84), (-2.3, .82, .86), (-1.55, .92, .87), (.85, .9, .87), (2.05, .74, .82), (2.28, .52, .78), (2.25, .28, .78)], [(-1.75, .9, .82), (-.95, 1.36, .66), (.05, 1.39, .66), (.95, .88, .82)], [(-1.0, 1.35, .68), (-.85, 1.44, .62), (-.05, 1.46, .62), (.1, 1.38, .68)]
    v.quad([W_(-2.15, .8, .045), W_(2.15, .8, .045), W_(2.15, -.8, .045), W_(-2.15, -.8, .045)], U4, (0, 1, 0), lin('#0b0b0c'))      # 車底陰影
    hull(body, col, [mul(col, .8)] + [col] * (len(body) - 3) + [mul(col, .8)]); hull(cab, col, [GLS, col, GLS])
    (b0, t0, t1, b1) = cab; lp = lambda p, q, f: tuple(p[i] + (q[i] - p[i]) * f for i in range(3))      # 側窗嵌在車身色的窗框裡，看得到門柱
    for w0, w1 in (((.64, .95),) if k == 2 else ((.07, .49), (.53, .95))):
        R = [lp(lp(b0, b1, f), lp(t0, t1, f), g) for f, g in ((w0, .1), (w1, .1), (w1, .88), (w0, .88))]
        for s in (1, -1): Q = [W_(p, s * (w + .012), y) for p, y, w in R]; v.quad(Q if s > 0 else [Q[1], Q[0], Q[3], Q[2]], U4, N_(0, .2, s), GLS)
    ww = max(p[2] for p in body) + .012
    for f in (-1.38, 1.4):       # 輪拱
        for s in (1, -1):
            R = [W_(f + .42 * math.cos(t), s * (ww - .006), .3 + .42 * math.sin(t)) for t in [i * math.pi / 5 for i in range(6)]]; v.poly(R if s > 0 else R[::-1], [(0, 0)] * 6, N_(0, 0, s), lin('#0d0e10'), [i for j in range(1, 5) for i in (0, j, j + 1)], (c_, 0, -s_))
    for f in (-1.38, 1.4):
        for s in (1, -1):
            R = [W_(f + .33 * math.cos(t), s * (ww + .004), .33 + .33 * math.sin(t)) for t in [i * math.pi / 5 for i in range(10)]]; v.poly(R if s > 0 else R[::-1], [(0, 0)] * 10, N_(0, 0, s), TYR, [i for j in range(1, 9) for i in (0, j, j + 1)], (c_, 0, -s_))
            R = [W_(f + .19 * math.cos(t), s * (ww + .012), .33 + .19 * math.sin(t)) for t in [i * math.pi / 4 for i in range(8)]]; v.poly(R if s > 0 else R[::-1], [(0, 0)] * 8, N_(0, 0, s), lin('#7d8184', GLOSS), [i for j in range(1, 7) for i in (0, j, j + 1)], (c_, 0, -s_))
    def face(f, s, q0, q1, y0, y1, c): R = [W_(f, q0, y0), W_(f, q1, y0), W_(f, q1, y1), W_(f, q0, y1)]; v.quad(R if s < 0 else [R[1], R[0], R[3], R[2]], U4, N_(s, 0, 0), c)
    for s in (1, -1):
        q = sorted((s * .45, s * .76)); face(L + .07, 1, *q, .54, .68, LMP); face(-L - .07, -1, *q, .62, .8, TLP)
    face(L + .06, 1, -.2, .2, .4, .5, PLT); face(-L - .07, -1, -.2, .2, .5, .6, PLT)
npark = 0; PARKED = []; CGRID = {}; PERT = {}
def park(x, z, a, always=False, bay=False):
    global npark
    if not inside(x, z) or hilly(x - 4, z - 4, x + 4, z + 4): return
    g = (int(x // 6), int(z // 6))
    if any(math.dist((x, z), q) < 2.3 for i in (-1, 0, 1) for j in (-1, 0, 1) for q in CGRID.get((g[0] + i, g[1] + j), ())): return
    dx, dz = math.cos(a), -math.sin(a)
    if not all(free(x + dx * o, z + dz * o, .95) for o in (-1.5, 1.5)) or waterP.contains(Point(x, z)) or deckP.contains(Point(x, z)) or not bay and any(roadP.contains(Point(x + dx * o, z + dz * o)) for o in (-2, 0, 2)): return      # 不可以停在馬路上
    if not always and not bay and any(abs(x - p) < 2.4 and abs(z - q) < 2.4 for i in (-1, 0, 1) for j in (-1, 0, 1) for p, q in taken.get((int(x // 10) + i, int(z // 10) + j), ())): return
    tk = (x // 240, z // 240); PERT[tk] = PERT.get(tk, 0) + 1
    if PERT[tk] > (95 if bay else 75): return        # 每 240 公尺見方最多 75 台，手機才跑得動
    CGRID.setdefault(g, []).append((x, z)); u = hsh('ck', round(x, 1), round(z, 1)); car(M(VCOL, x, z, True), x, z, a + (math.pi if hsh('cd', round(x), round(z)) < .5 and always else 0), CARC[int(hsh('cc', round(x, 1), round(z, 1)) * len(CARC))], 0 if u < .55 else 1 if u < .88 else 2); npark += 1; PARKED.append((round(x), round(z)))
BSTOP = STRtree([Point(nodes[n]) for n, t in ntags.items() if t.get('highway') == 'bus_stop' and n in nodes])
for r in near_:      # 中型街道的路邊停車格（白線），七成有車
    if not r.get('bay'): continue
    for s in (-1, 1):
        for k, (x, z, a) in enumerate(along(r, 5.8, s * (r['w'] / 2 - 1.05))):
            if hsh('by', r['id'], s, k // 6) > .62 or k % 6 == 5 or not inside(x, z, -5) or jd(x, z) < r['w'] * .5 + 13 or len(BSTOP.query(Point(x, z).buffer(14), predicate='intersects')): continue
            d = (math.cos(a), -math.sin(a)); n_ = (-d[1] * s, d[0] * s)
            for e in (-2.9, 2.9): strip((x + d[0] * e - n_[0], z + d[1] * e - n_[1]), (x + d[0] * e + n_[0], z + d[1] * e + n_[1]), .1, .037, WHITE)
            strip((x - d[0] * 2.9 - n_[0], z - d[1] * 2.9 - n_[1]), (x + d[0] * 2.9 - n_[0], z + d[1] * 2.9 - n_[1]), .1, .037, WHITE)
            if hsh('bz', round(x, 1), round(z, 1)) < .72: park(x, z, a + (0 if s > 0 else math.pi), bay=True)
for r in near_:
    if r['c'] not in ('residential', 'unclassified', 'living_street', 'service'): continue
    for s in (-1, 1):
        for k, (x, z, a) in enumerate(along(r, 6.0, s * (r['w'] / 2 + .1))):
            if hsh('pr', r['id'], s, k // 4) < (.24 if r['c'] != 'service' else .1) and hsh('pq', r['id'], s, k) < .8 and jd(x, z) > r['w'] * .5 + 8: park(x, z, a + (0 if s > 0 else math.pi))
for x, z, a in STALLS:
    if hsh('st', round(x), round(z)) < .2: park(x, z, a, True)
for i, p, t in raw + list(polys()):
    if p is None or t.get('amenity') != 'parking_space' or not 7 < p.area < 30 or hsh('ps', i) > .6: continue
    e = list(p.minimum_rotated_rectangle.exterior.coords); a, b = (e[0], e[1]) if math.dist(e[0], e[1]) > math.dist(e[1], e[2]) else (e[1], e[2]); park(p.centroid.x, p.centroid.y, math.atan2(-(b[1] - a[1]), b[0] - a[0]), True)
# 巷弄盆栽
LC = [lin(c, 0) for c in ('#ffffff', '#dfeccf', '#f3e8c8')]; PC = [lin(c, .1) for c in ('#8a4b34', '#a89f92', '#3b3f42', '#e6e2d8', '#3f6a86')]; npot = 0
for r in near_:
    if r['c'] not in ('residential', 'living_street', 'service', 'unclassified'): continue
    for s in (-1, 1):
        for e in (0.0, .9, 1.7):
            for x, z, a in along(r, 1.2, s * (r['w'] / 2 + e)):
                if hsh('pt', round(x / 7), round(z / 7)) > .3 or hsh('pu', round(x, 1), round(z, 1)) > .45 or free(x, z, .75) or not free(x, z, .32) or not inside(x, z) or terr(x, z) > 0 or any(math.dist((x, z), q) < 2.6 for i in (-1, 0, 1) for j in (-1, 0, 1) for q in CGRID.get((int(x // 6) + i, int(z // 6) + j), ())): continue
                u = hsh('pv', round(x, 1), round(z, 1)); h = .28 + .2 * u; w = .32 + .3 * hsh('pw', round(x, 1)); M(VCOL, x, z, True).cyl(x, 0, z, .15 + .07 * u, h, PC[int(hsh('px', round(z, 1)) * 5)], 6, .19 + .08 * u); v = M(LEAF, x, z, True); H = .5 + .9 * u; npot += 1
                for q in (.3, 1.87): dx, dz = math.cos(q + a) * w, math.sin(q + a) * w; v.quad([(x - dx, h - .05, z - dz), (x + dx, h - .05, z + dz), (x + dx, h + H, z + dz), (x - dx, h + H, z - dz)], [(.03, .3), (.47, .3), (.47, .02), (.03, .02)], (0, 1, .2), LC[int(u * 3)])
# 電線：同一條巷子相鄰的電線桿
CBL = lin('#1d1e20', 0); nw = 0
def cable(p, q, y, sag):
    L = math.dist(p, q); d = unit(p, q); n_ = (-d[1], d[0]); v = M(VCOL, *p, True); K = 4; T_ = .022
    P = [(p[0] + (q[0] - p[0]) * k / K, y - sag * 4 * (k / K) * (1 - k / K), p[1] + (q[1] - p[1]) * k / K) for k in range(K + 1)]
    for a, b in zip(P, P[1:]):
        for s in (1, -1):
            R = [(a[0], a[1] - T_, a[2]), (b[0], b[1] - T_, b[2]), (b[0], b[1] + T_, b[2]), (a[0], a[1] + T_, a[2])]; v.quad(R if s > 0 else [R[1], R[0], R[3], R[2]], [(0, 0)] * 4, (n_[0] * s, .3, n_[1] * s), CBL)
        v.quad([(a[0] - n_[0] * T_, a[1], a[2] - n_[1] * T_), (b[0] - n_[0] * T_, b[1], b[2] - n_[1] * T_), (b[0] + n_[0] * T_, b[1], b[2] + n_[1] * T_), (a[0] + n_[0] * T_, a[1], a[2] + n_[1] * T_)], [(0, 0)] * 4, (0, -1, 0), CBL)
PT = STRtree([Point(p) for p in POLES]); done = set()
for i, p in enumerate(POLES):
    for j in sorted((j for j in PT.query(Point(p).buffer(52)) if j != i), key=lambda j: math.dist(p, POLES[j]))[:2]:
        if (min(i, j), max(i, j)) in done or math.dist(p, POLES[j]) < 9: continue
        ln = LineString([p, POLES[j]])
        if any(blds[b]['p'].intersects(ln) and blds[b]['h'] > 5.5 for b in btree.query(ln)): continue
        done.add((min(i, j), max(i, j))); d = unit(p, POLES[j]); n_ = (-d[1], d[0]); q = POLES[j]
        for o, y, sg in ((.5, 6.95, .5), (-.5, 6.95, .55), (.1, 5.6, .9)): cable((p[0] + n_[0] * o, p[1] + n_[1] * o), (q[0] + n_[0] * o, q[1] + n_[1] * o), y, sg); nw += 1
# 棚頂（加油站、市集）與高架車站
for p, h in canopies:
    if p is None or hilly(*p.bounds): continue
    st_ = h > 10; c = p.representative_point(); v = M(VCOL, c.x, c.y); q = list(p.exterior.coords)[:-1]; q = q if Polygon(q).exterior.is_ccw else q[::-1]; y0, y1 = (h - 1.2, h) if st_ else (h, h + .5); col = lin('#d5d8d6', .3)
    for a, b in zip(q, q[1:] + q[:1]):
        N = (b[1] - a[1], 0, a[0] - b[0])
        if math.hypot(N[0], N[2]) < .05: continue
        v.quad([(b[0], y0, b[1]), (a[0], y0, a[1]), (a[0], y1, a[1]), (b[0], y1, b[1])], [(0, 0)] * 4, N, col)
        if st_ and math.dist(a, b) > 6:       # 車站側牆（軌道兩側）
            for w_ in ((a, b), (b, a)): v.quad([(w_[0][0], 7.2, w_[0][1]), (w_[1][0], 7.2, w_[1][1]), (w_[1][0], 14.0, w_[1][1]), (w_[0][0], 14.0, w_[0][1])], [(0, 0)] * 4, N if w_[0] is a else (-N[0], 0, -N[2]), lin('#aab4b8', .5))
    V, T = tri(Polygon(q)); up = []
    for i, j, k in T.tolist(): up += [i, j, k] if (V[j][0] - V[i][0]) * (V[k][1] - V[i][1]) - (V[j][1] - V[i][1]) * (V[k][0] - V[i][0]) < 0 else [i, k, j]
    v.poly([(a, y1, b) for a, b in V], [(0, 0)] * len(V), (0, 1, 0), col, up, (1, 0, 0)); v.poly([(a, y0, b) for a, b in V], [(0, 0)] * len(V), (0, -1, 0), mul(col, .8), up[::-1], (1, 0, 0))
    e = list(p.minimum_rotated_rectangle.exterior.coords)[:4]
    for a, b in e:
        x, z = a + (c.x - a) * .12, b + (c.y - b) * .12
        if p.contains(Point(x, z)): v.cyl(x, 0, z, .45 if st_ else .16, y0, lin('#b9bcba', .2), 8, None, False)
log('停放車輛', npark, '盆栽', npot, '電線', nw, '棚頂', len(canopies))
log('停車樣本', [p for p in PARKED if -700 < p[0] < 0 and -700 < p[1] < 500][::60])
