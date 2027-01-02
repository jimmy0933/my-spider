# 街上的生活感（由 build_city.py 執行）：路邊與停車場的車、巷弄盆栽、電線、棚頂與高架車站
CARC = [lin(c, GLOSS) for c in ('#cdd0d1', '#d6d8d8', '#c9cccd', '#b9bdc0', '#a5aaae', '#6c7176', '#2a2c30', '#1f2124', '#7c1f22', '#26406b', '#8a7d68')]
GLS, TYR, LMP, TLP, PLT = lin('#20282e', GLOSS), lin('#1a1b1d', .1), lin('#f0f2ee', GLOSS), lin('#a5201c', GLOSS), lin('#e8eae6', .2)
CARS = {}
# 車身：沿車長的截面 (前後, 半寬, 底高, 腰線高, 頂高, 頂半寬)，共用頂點算出圓滑的曲面
SHAPE = [
    dict(S=[(-2.28, .72, .44, .70, .76, .56), (-2.2, .82, .32, .84, .93, .64), (-1.72, .87, .25, .90, 1.0, .68), (-.98, .885, .23, .915, 1.39, .58), (-.2, .89, .23, .915, 1.455, .6), (.3, .89, .23, .91, 1.41, .585), (1.12, .885, .23, .90, .97, .70), (1.75, .87, .25, .83, .89, .66), (2.12, .82, .3, .72, .77, .6), (2.28, .70, .40, .58, .63, .5)], roof=(3, 5), back=2, front=6, ax=(-1.36, 1.4), R=.32),
    dict(S=[(-2.2, .78, .45, .8, .9, .62), (-2.14, .87, .34, .96, 1.12, .66), (-1.9, .905, .28, 1.0, 1.56, .62), (-1.0, .91, .27, 1.0, 1.655, .64), (.2, .91, .27, .99, 1.6, .625), (1.05, .905, .27, .985, 1.07, .74), (1.75, .89, .28, .93, 1.0, .7), (2.1, .84, .34, .82, .87, .64), (2.25, .74, .44, .66, .7, .54)], roof=(2, 4), back=1, front=5, ax=(-1.32, 1.36), R=.35),
    dict(S=[(-2.28, .80, .4, 1.0, 1.72, .68), (-2.2, .85, .32, 1.05, 1.86, .74), (-.5, .86, .28, 1.06, 1.93, .75), (1.15, .86, .28, 1.05, 1.88, .73), (1.95, .85, .28, 1.02, 1.12, .72), (2.25, .8, .34, .86, .92, .66), (2.33, .7, .42, .66, .7, .56)], roof=(1, 3), back=0, front=4, ax=(-1.4, 1.5), R=.33)]
def car_build(v, col, k):
    Q_ = SHAPE[k]; S = Q_['S']; U4 = [(0, 0)] * 4; n = len(S); m = 11; dark = lin('#101113', .25); trim = lin('#191a1c', .1)
    ring = lambda s: [(s[0], y, w) for w, y in [(-s[1] * .9, s[2]), (-s[1] * .99, s[2] + (s[3] - s[2]) * .32), (-s[1], s[2] + (s[3] - s[2]) * .72), (-s[1] * .965, s[3]), (-s[5], s[4] - .035), (0, s[4]), (s[5], s[4] - .035), (s[1] * .965, s[3]), (s[1], s[2] + (s[3] - s[2]) * .72), (s[1] * .99, s[2] + (s[3] - s[2]) * .32), (s[1] * .9, s[2])]]
    P = np.array([ring(s) for s in S]); N = np.zeros_like(P); F = []
    for h in range(n - 1):
        for i in range(m - 1): F += [((h, i), (h, i + 1), (h + 1, i)), ((h + 1, i), (h, i + 1), (h + 1, i + 1))]
    for f in F: q = np.cross(P[f[1]] - P[f[0]], P[f[2]] - P[f[0]]); [N.__setitem__(t, N[t] + q) for t in f]
    sg = 1 if N[n // 2, 5, 1] > 0 else -1; N *= sg; N[0, :, 0] -= .05; N[-1, :, 0] += .05; b0 = v.n
    for h in range(n):
        for i in range(m): v.poly([tuple(P[h, i])], [(0, 0)], N[h, i], col, [], (1, 0, 0))
    ix = lambda t: b0 + t[0] * m + t[1]
    for f in F: v.i += [ix(f[0]), ix(f[1] if sg > 0 else f[2]), ix(f[2] if sg > 0 else f[1])]
    for h, d in ((0, -1), (n - 1, 1)):
        R = [tuple(t) for t in P[h]]; R = R if np.cross(P[h][5] - P[h][0], P[h][10] - P[h][0])[0] * d > 0 else R[::-1]; v.poly(R, [(0, 0)] * m, (d, .15, 0), mul(col, .9), [t for i in range(1, m - 1) for t in (0, i, i + 1)], (0, 0, 1))
    def at(f, t, sd, o=.014):      # 車側玻璃面上的點：f 前後，t 0=腰線 1=車頂邊
        h = max(t_ for t_ in range(n - 1) if S[t_][0] <= f); g = (f - S[h][0]) / (S[h + 1][0] - S[h][0]); i = (7, 6) if sd > 0 else (3, 4); q = [(P[h, j] * (1 - g) + P[h + 1, j] * g) for j in i]; r = q[0] * (1 - t) + q[1] * t; r = r + np.array((0, o * .5, o * sd)); return tuple(r)
    def face(R, c, want): e = np.cross(np.subtract(R[1], R[0]), np.subtract(R[2], R[0])); R = R if e @ np.array(want, float) > 0 else R[::-1]; e = np.cross(np.subtract(R[1], R[0]), np.subtract(R[2], R[0])); v.quad(R, U4, tuple(e), c)
    r0, r1 = Q_['roof']; fb0, fb1, ff0, ff1 = S[Q_['back']][0], S[r0][0], S[r1][0], S[Q_['front']][0]; xb, xf = fb0 + (fb1 - fb0) * .45 if k != 1 else fb1 + .06, ff1 - (ff1 - ff0) * .22
    if k == 2: cuts = [(.05, .05, 1.08, 1.62)]
    else: mid = (fb1 + ff0) / 2 + .02; cuts = [(xb, fb1 + (.04 if k != 1 else .12), mid - .05, mid - .05), (mid + .05, mid + .05, ff0 - .02, xf)]
    for sd in (1, -1):
        for p0, p1, p2, p3 in cuts: face([at(p0, .1, sd), at(p3, .1, sd), at(p2, .86, sd), at(p1, .86, sd)], GLS, (0, 0, sd))
    def lid(h0, h1, w, t0, t1):      # 前後擋風玻璃
        A, B = P[h0], P[h1]; g = lambda i, t: A[i] * (1 - t) + B[i] * t; d = np.sign(S[h0][0] - S[h1][0]); o = np.array((d * .02, .02, 0)); R = [g(5, t) + (g(i, t) - g(5, t)) * w + o for i, t in ((4, t0), (5, t0), (6, t0), (6, t1), (5, t1), (4, t1))]
        face([tuple(R[0]), tuple(R[1]), tuple(R[4]), tuple(R[5])], GLS, (d, 1, 0)); face([tuple(R[1]), tuple(R[2]), tuple(R[3]), tuple(R[4])], GLS, (d, 1, 0))
    lid(Q_['front'], r1, .9, .08, .93)
    if k < 2: lid(Q_['back'], r0, .88, .12, .9)
    else: face([(-2.3, 1.12, -.62), (-2.3, 1.12, .62), (-2.27, 1.62, .6), (-2.27, 1.62, -.6)], GLS, (-1, 0, 0))
    R_ = Q_['R']; wm = max(s[1] for s in S)
    for f in Q_['ax']:
        for sd in (1, -1):
            for r, o, c, e in ((R_ + .075, .004, lin('#08090a', 0), 10), (R_, .018, TYR, 12), (R_ * .66, .026, lin('#8d9194', .5), 10), (R_ * .6, .032, lin('#26282a', .2), -10)):
                star = e < 0; e = abs(e)      # 負數：星形，做出輪圈的縫
                C = [(f + r * (1 - .62 * star * (i_ % 2)) * math.cos(t), R_ + r * (1 - .62 * star * (i_ % 2)) * math.sin(t), sd * (wm + o)) for i_, t in enumerate([i * 2 * math.pi / e for i in range(e)])] if star else [(f + r * math.cos(t), R_ + r * math.sin(t), sd * (wm + o)) for t in [i * 2 * math.pi / e for i in range(e)]]; C = [(p[0], max(.02, p[1]), p[2]) for p in C]; v.poly([(f, R_, C[0][2])] * star + (C if sd > 0 else C[::-1]), [(0, 0)] * (e + star), (0, 0, sd), c, [t for i in range(e) for t in (0, 1 + i, 1 + (i + 1) % e)] if star else [t for i in range(1, e - 1) for t in (0, i, i + 1)], (1, 0, 0))
    lowy = S[n // 2][2]
    for sd in (1, -1):
        w = wm + .006; yb = S[n // 2][3]; face([(Q_['ax'][0] + .42, lowy, sd * w), (Q_['ax'][1] - .42, lowy, sd * w), (Q_['ax'][1] - .42, lowy + .09, sd * w), (Q_['ax'][0] + .42, lowy + .09, sd * w)], trim, (0, 0, sd))      # 側裙
        for f in ((-.95, -.02, 1.0) if k < 2 else (.02, 1.1)):      # 門縫
            face([(f, lowy + .1, sd * (w + .002)), (f + .014, lowy + .1, sd * (w + .002)), (f + .014, yb - .03, sd * (w - .012)), (f, yb - .03, sd * (w - .012))], lin('#17181a', .1), (0, 0, sd))
        for f in ((-.28, .72) if k < 2 else (.2,)): face([(f - .08, yb - .135, sd * (w + .004)), (f + .08, yb - .135, sd * (w + .004)), (f + .08, yb - .105, sd * (w + .004)), (f - .08, yb - .105, sd * (w + .004))], mul(col, .55), (0, 0, sd))      # 門把
        mx = xf - .1; v.box(mx, yb + .1, sd * (w + .1), .13, .13, .2, mul(col, .92))      # 後照鏡
        H, T = S[-1], S[0]; fy, by = H[3] + .03, T[3] - .02 if k < 2 else .95
        def lamp(X, Y, Z, hx, hy, hz, c, d):      # 正面加外側面
            face([(X + d * hx, Y - hy, Z - hz), (X + d * hx, Y - hy, Z + hz), (X + d * hx, Y + hy, Z + hz), (X + d * hx, Y + hy, Z - hz)], c, (d, 0, 0)); face([(X - hx, Y - hy, Z + sd * hz), (X + hx, Y - hy, Z + sd * hz), (X + hx, Y + hy, Z + sd * hz), (X - hx, Y + hy, Z + sd * hz)], c, (0, 0, sd)); face([(X - hx, Y + hy, Z - hz), (X + hx, Y + hy, Z - hz), (X + hx, Y + hy, Z + hz), (X - hx, Y + hy, Z + hz)], c, (0, 1, 0))
        lamp(H[0] - .05, fy, sd * .56, .1, .065, .15, LMP, 1); lamp(T[0] + .04, by, sd * (.6 if k < 2 else .7), .07, .08 if k < 2 else .17, .13 if k < 2 else .06, TLP, -1)
    f1, f0 = S[-1][0], S[0][0]
    for X, Y, hy, hz, c, d in ((f1 + .03, S[-1][3] + .03, .05, .39, dark, 1), (f1 + .04, .42, .065, .575, trim, 1), (f0 - .04, .44, .065, .6, trim, -1)):      # 水箱罩與保險桿
        face([(X, Y - hy, -hz), (X, Y - hy, hz), (X, Y + hy, hz), (X, Y + hy, -hz)], c, (d, 0, 0)); face([(X, Y + hy, -hz), (X, Y + hy, hz), (X - d * .12, Y + hy, hz), (X - d * .12, Y + hy, -hz)], c, (0, 1, 0))
        pl = lambda X, Y, d: face([(X, Y - .065, -.17), (X, Y - .065, .17), (X, Y + .065, .17), (X, Y + .065, -.17)], PLT, (d, 0, 0)); pl(f1 + .05, .5, 1); pl(f0 - .05, .64 if k < 2 else .8, -1)
    v.quad([(-2.2, .035, .9), (2.2, .035, .9), (2.2, .035, -.9), (-2.2, .035, -.9)], U4, (0, 1, 0), lin('#0b0b0c'))      # 車底陰影
def car(v, x, z, a, col, k):
    if (col, k) not in CARS: CARS[col, k] = Mesh(); car_build(CARS[col, k], col, k)
    v.append(CARS[col, k], x, 0, z, a)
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
    if PERT[tk] > (80 if bay else 60): return        # 每 240 公尺見方最多 75 台，手機才跑得動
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
log('停放車輛', npark, '每台頂點', [m.n for m in CARS.values()][:3], '盆栽', npot, '電線', nw, '棚頂', len(canopies))
log('停車樣本', [p for p in PARKED if -700 < p[0] < 0 and -700 < p[1] < 500][::60])
