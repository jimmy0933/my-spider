# 依 OpenStreetMap 真實位置放 YouBike 站、捷運出入口；店門口的立牌（由 build_city.py 執行）
YB_Y, YB_W, BLK, STL = lin('#f2b705', .5), lin('#eceeea', .5), lin('#1b1c1f', .2), lin('#8f979b', .4); nyb = nbike = nmrt = nsb = 0; BOXES = []
def near_road(c):
    ri = roadEdge.nearest(Point(c)); ln = roadEdge.geometries[ri]; s = ln.project(Point(c)); a, b = ln.interpolate(max(0, s - 1)), ln.interpolate(s + 1); q = ln.interpolate(s); d = unit((a.x, a.y), (b.x, b.y)); n = (-d[1], d[0])
    sg = 1 if (c[0] - q.x) * n[0] + (c[1] - q.y) * n[1] >= 0 else -1; return d, (n[0] * sg, n[1] * sg), (q.x, q.y), redg[ri]['w'] / 2
def clear_(x, z, r): return inside(x, z, -5) and free(x, z, r) and not roadP.intersects(Point(x, z).buffer(r)) and not deckP.contains(Point(x, z)) and not waterP.contains(Point(x, z)) and terr(x, z) <= 0
def busy(x, z, m): return any(abs(x - a) < m and abs(z - b) < m for i in (-1, 0, 1) for j in (-1, 0, 1) for a, b in taken.get((int(x // 10) + i, int(z // 10) + j), ()))
def bike(v, x, z, d):       # 車頭朝 d
    n = (-d[1], d[0]); P = lambda f, y, s=0: (x + d[0] * f + n[0] * s, y, z + d[1] * f + n[1] * s)
    def bar(p, q, w, c):      # 兩面都看得到的扁管
        dy, df = q[1] - p[1], q[0] - p[0]; L = math.hypot(dy, df) or 1; u = (-dy / L * w / 2, df / L * w / 2)
        for s in (1, -1):
            R = [P(p[0] + u[0], p[1] + u[1], s * .022), P(q[0] + u[0], q[1] + u[1], s * .022), P(q[0] - u[0], q[1] - u[1], s * .022), P(p[0] - u[0], p[1] - u[1], s * .022)]; A, B_ = np.array(R[1]) - R[0], np.array(R[3]) - R[0]; N = np.cross(A, B_); v.quad(R if (N[0] * n[0] + N[2] * n[1]) * s > 0 else [R[1], R[0], R[3], R[2]], [(0, 0)] * 4, (n[0] * s, 0, n[1] * s), c)
    for f in (-.52, .52):
        K = [(f + .31 * math.cos(t), .32 + .31 * math.sin(t)) for t in [i * math.pi / 4 for i in range(8)]]
        for a, b in zip(K, K[1:] + K[:1]): bar(a, b, .05, BLK)
        bar((f - .28, .32), (f + .28, .32), .012, STL); bar((f, .05), (f, .6), .012, STL)
    bar((-.52, .32), (-.08, .3), .06, YB_W); bar((-.08, .3), (.4, .72), .1, YB_W); bar((-.08, .3), (-.2, .82), .06, YB_W); bar((.52, .32), (.38, .98), .06, YB_Y); bar((-.62, .66), (-.3, .62), .1, YB_Y)
    yaw = math.atan2(-d[1], d[0]); p = P(-.22, .86); v.box(*p, .26, .08, .17, BLK, yaw); p = P(.36, 1.02); v.box(*p, .07, .05, .56, BLK, yaw); p = P(.58, .8); v.box(*p, .3, .24, .34, lin('#3a3d40', .2), yaw)
for n, t in ntags.items():
    if t.get('amenity') != 'bicycle_rental' or n not in nodes or not inside(*nodes[n], -12): continue
    c = nodes[n]; d, o, q, hw = near_road(c); cap = int(t['capacity']) if t.get('capacity', '').isdigit() else 14; K = min(22, max(6, cap)); best = []
    for e in (math.dist(c, q), hw + 2.0, hw + 2.8, hw + 1.5, hw + 4.5):      # 先試圖資位置，再試人行道
        if e < hw + 1.2: continue
        for dr in (d, o):
            m = (q[0] + o[0] * e, q[1] + o[1] * e); S_ = [(m[0] + dr[0] * (i - K / 2) * .72, m[1] + dr[1] * (i - K / 2) * .72) for i in range(K)]; S_ = [p for p in S_ if clear_(*p, .75) and not busy(*p, .9)]
            if len(S_) > len(best): best = S_; bd_ = dr
        if len(best) >= K * .8: break
    if len(best) < 4: continue
    nyb += 1; f_ = (-bd_[1], bd_[0]); f_ = f_ if f_[0] * o[0] + f_[1] * o[1] < 0 or bd_ is o else (-f_[0], -f_[1]); yaw = math.atan2(-bd_[1], bd_[0])
    for i, (x, z) in enumerate(best):
        v = M(VCOL, x, z, True); X, Z = x - f_[0] * .78, z - f_[1] * .78
        v.box(X, .42, Z, .16, .84, .2, YB_W, yaw); v.box(X, .88, Z, .18, .1, .24, YB_Y, yaw); taken.setdefault((int(x // 10), int(z // 10)), []).append((x, z))
        if hsh('yb', n, i) < .62: bike(v, x, z, (-f_[0], -f_[1])); nbike += 1
    x, z = best[0][0] - bd_[0] * .95, best[0][1] - bd_[1] * .95
    if clear_(x, z, .3):
        v = M(VCOL, x, z, True); v.box(x, 1.1, z, .5, 2.2, .22, YB_W, yaw); v.box(x, 2.0, z, .54, .5, .26, YB_Y, yaw)
        for s in (1, -1): nn = (f_[0] * s, f_[1] * s); sign(x + nn[0] * .14, 1.35, z + nn[1] * .14, (nn[1], -nn[0]), nn, .4, .8, '微笑單車', '#eceeea', 3, 'v')
STN = [(nodes[n], t['name']) for n, t in ntags.items() if t.get('railway') in ('station', 'halt') and t.get('name') and n in nodes]
for n, t in ntags.items():
    if t.get('railway') != 'subway_entrance' or n not in nodes or not inside(*nodes[n], -12): continue
    c = nodes[n]; d, o, q, hw = near_road(c); st_ = min(STN, key=lambda s: math.dist(s[0], c), default=None)
    if not st_ or math.dist(st_[0], c) > 450: continue
    nm_s = re.sub(r'^捷運|站$', '', st_[1]); nm_s = ''.join(re.findall(r'[\u4e00-\u9fff]+', nm_s)) or '捷運'; W_, L_ = 3.0, 6.4; pos = None
    for e in [math.dist(c, q)] + [hw + 2.1 + .4 * i for i in range(12)]:
        for sh in (0, 3, -3, 6, -6, 9, -9):
            m = (q[0] + o[0] * e + d[0] * sh, q[1] + o[1] * e + d[1] * sh)
            if all(clear_(m[0] + d[0] * k, m[1] + d[1] * k, W_ / 2 + .05) for k in (-2, 0, 2)) and not any(busy(m[0] + d[0] * k, m[1] + d[1] * k, 1.9) for k in (-2.4, 0, 2.4)): pos = m; break
        if pos: break
    ttl = nm_s + '站' ; ex = re.sub(r'\D', '', t.get('ref') or t.get('name') or '')[:2]
    if pos is None:            # 出口在大樓裡：只立指標柱
        p = next((p for e in np.arange(hw + .9, hw + 5, .5) for p in [(q[0] + o[0] * e, q[1] + o[1] * e)] if clear_(*p, .4) and not busy(*p, 1.0)), None)
        if p is None: continue
        x, z = p; yaw = math.atan2(-d[1], d[0]); v = M(VCOL, x, z, True); v.cyl(x, 0, z, .07, 3.6, STL, 8, None, False); v.box(x, 3.3, z, .95, .95, .95, lin('#1d4f91', .5), yaw)
        for nn in (d, o, (-d[0], -d[1]), (-o[0], -o[1])): sign(x + nn[0] * .49, 3.3, z + nn[1] * .49, (nn[1], -nn[0]), nn, .9, .9, '捷運', '#1d4f91', 0, 'h')
        taken.setdefault((int(x // 10), int(z // 10)), []).append(p); nmrt += 1; continue
    nmrt += 1; x, z = pos; yaw = math.atan2(-d[1], d[0]); v = M(VCOL, x, z); g = lambda a, s: (x + d[0] * a + o[0] * s, z + d[1] * a + o[1] * s); B_ = lambda a, y, s, l, h, w, col: v.box(g(a, s)[0], y, g(a, s)[1], l, h, w, col, yaw)
    STN_, GLZ, FR = lin('#8d8a84', .2), lin('#6f8f97', .5), lin('#d4d8d9', .4)
    for s in (-1.4, 1.4):
        B_(0, .5, s, L_, 1.0, .2, STN_); B_(0, 1.75, s, L_ - .1, 1.45, .05, GLZ)
        for a in (-3.1, -1.05, 1.05, 3.1): B_(a, 1.4, s, .1, 2.8, .14, FR)
    B_(-3.1, 1.35, 0, .2, 2.7, 2.8, STN_); B_(.1, 2.84, 0, L_ + .9, .16, 3.4, FR); B_(3.5, 2.62, 0, .12, .5, 3.0, lin('#1d4f91', .5)); B_(-.6, 1.35, 0, .1, 2.7, 2.6, lin('#17191c')); B_(1.2, .06, 0, 3.6, .1, 2.6, lin('#6b6862', .2)); B_(2.9, .08, 0, .35, .12, 2.6, lin('#d9b11e', .3)); B_(.9, 2.7, 0, 2.4, .05, .25, lin('#f6f3e6', GLOW))
    sign(g(3.57, 0)[0], 2.62, g(3.57, 0)[1], (d[1], -d[0]), d, 2.9, .46, '捷運' + ttl + (ex and ' ' + ex), '#1d4f91', 0, 'h')
    for s in (1.52, -1.52): nn = (o[0] * (1 if s > 0 else -1), o[1] * (1 if s > 0 else -1)); sign(*[(g(0, s)[0]), 2.3, g(0, s)[1]], (nn[1], -nn[0]), nn, 2.6, .42, '捷運' + ttl, '#1d4f91', 0, 'h')
    BOXES.append(([g(-3.2, -1.5), g(3.2, -1.5), g(3.2, 1.5), g(-3.2, 1.5)], 0.0, 2.92, 0))
    for k in (-2.4, 0, 2.4): p = g(k, 0); taken.setdefault((int(p[0] // 10), int(p[1] // 10)), []).append(p)
# 店門口的立牌與花盆
MENU = ['今日特餐', '歡迎光臨', '營業中', '現做便當', '手工水餃', '外帶九折', '牛肉麵', '珍珠奶茶', '午間套餐', '新品上市']; MC = [('#23262a', 1), ('#8e1f1b', 0), ('#f3e9cf', 2), ('#1f5f48', 0), ('#f2c21f', 3)]
for i, a, c, (ox, oz), L, dist, rn, h, e0, shop, kind in walls:
    if not shop or L < 3.4 or e0 or hsh('sb', i, round(a[0])) > .3: continue
    f = .18 + .64 * hsh('sc', i, round(a[1])); x, z = a[0] + (c[0] - a[0]) * f + ox * .75, a[1] + (c[1] - a[1]) * f + oz * .75; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L)
    if not clear_(x, z, .42) or busy(x, z, 1.3): continue
    u = hsh('sd', i, round(a[0])); nsb += 1; taken.setdefault((int(x // 10), int(z // 10)), []).append((x, z)); bg, tc = MC[int(u * 97) % 5]
    for nn in ((r[0], r[1]), (-r[0], -r[1])): sign(x + nn[0] * .07, .62, z + nn[1] * .07, (nn[1], -nn[0]), nn, .58, 1.06, MENU[int(u * 1000) % 10], bg, tc, 'v')
    M(VCOL, x, z, True).box(x, .6, z, .66, 1.16, .1, lin('#5b4634' if u < .5 else '#2c2e31', .1), math.atan2(-oz, ox), False)
log('YouBike 站', nyb, '車', nbike, '捷運出入口', nmrt, '立牌', nsb)
