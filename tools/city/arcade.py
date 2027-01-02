# 騎樓（由 build_city.py 在蓋房子之前執行）：臨大馬路的樓房一樓往內縮，外側留柱子，人可以走在底下
ARC_H, ARC_D = 3.05, 2.4       # CityMap.java 也用 3.05 認出騎樓的一樓
def _faces(b):
    q = b['q']; o = []
    if not b['det'] or b['base'] or b['e'] or b['kind'] in ('temple', 'school', 'church', 'hospital', 'roof', 'hangar') or b['h'] <= 7.5: return o
    for i, (a, c) in enumerate(zip(q, q[1:] + q[:1])):
        L = math.dist(a, c)
        if L < 3.6: continue
        n = ((c[1] - a[1]) / L, -(c[0] - a[0]) / L); m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2); P = Point(m[0] + n[0] * 1.2, m[1] + n[1] * 1.2)
        if b['p'].contains(Point(m[0] + n[0] * .05, m[1] + n[1] * .05)) or any(blds[j] is not b and blds[j]['p'].contains(P) for j in btree.query(P)): continue
        r = redg[roadEdge.nearest(P)]; d = P.distance(LineString(r['p'])) - r['w'] / 2
        if not .6 < d < 11: continue
        if hsh('arc', b['id']) < (.88 if r['c'] in ('primary', 'secondary', 'tertiary') else .3 if r['w'] >= 6 else 0): o.append((i, a, c, L, n))
    return o
def _strip(f, e0, e1, D=ARC_D):
    _, a, c, L, n = f; u = ((c[0] - a[0]) / L, (c[1] - a[1]) / L)
    P = lambda s, d: (a[0] + u[0] * s - n[0] * d, a[1] + u[1] * s - n[1] * d)
    return Polygon([P(e0, -.01), P(L - e1, -.01), P(L - e1, D), P(e0, D)])
FC_ = {}
for k, b in enumerate(blds):
    f = _faces(b)
    if not f: continue
    r = b['p'].difference(unary_union([_strip(x, 0, 0) for x in f]).buffer(.002, join_style=2))
    if isinstance(r, Polygon) and not r.interiors and r.area > .5 * b['p'].area and not r.buffer(-1.2).is_empty: FC_[k] = f
ends_ = [(Point(p), k, f) for k, F in FC_.items() for f in F for p in (f[1], f[2])]; ET_ = STRtree([e[0] for e in ends_]); narc = 0
def _open(p, k, f):       # 隔壁也有騎樓就相通，否則留一道側牆
    return any(ends_[j][0].distance(p) < .6 and ends_[j][2] is not f and (ends_[j][1] == k or ends_[j][2][4][0] * f[4][0] + ends_[j][2][4][1] * f[4][1] > .95) for j in ET_.query(p.buffer(.6)))
for k, F in FC_.items():
    b = blds[k]; S_ = [(f, _open(Point(f[1]), k, f), _open(Point(f[2]), k, f)) for f in F]
    void = unary_union([_strip(f, 0 if o0 else .25, 0 if o1 else .25) for f, o0, o1 in S_]); inn = b['p'].difference(void.buffer(.002, join_style=2))
    if not isinstance(inn, Polygon) or inn.interiors or inn.is_empty: continue
    qi = list(inn.exterior.coords)[:-1]; sa = lambda q: sum(q[i - 1][0] * q[i][1] - q[i][0] * q[i - 1][1] for i in range(len(q)))
    if (sa(qi) > 0) != (sa(b['q']) > 0): qi = qi[::-1]
    b['arc'] = ({f[0] for f in F}, S_, void.intersection(b['p']), qi); narc += 1
log('騎樓', narc)
def build_arc(b, tc):
    _, S_, void, qi = b['arc']; bd = b['p'].exterior; tc4 = tc; cc = mul(tc[:3] + (.1,), .82); pk_ = [(.62, .60, .57), (.50, .40, .34), (.66, .62, .52), (.44, .47, .48), (.56, .50, .47)][int(hsh('pc', b['id']) * 5)]; pc4 = tuple(tc[j] * pk_[j] for j in range(3)) + (tc[3],)      # 柱子貼深淺不同的磚
    for a, c in zip(qi, qi[1:] + qi[:1]):
        L = math.dist(a, c); m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2)
        if L < .08 or bd.distance(Point(m)) < .05: continue
        N = (c[1] - a[1], 0, a[0] - c[0]); P = [(c[0], 0, c[1]), (a[0], 0, a[1]), (a[0], ARC_H, a[1]), (c[0], ARC_H, c[1])]
        if L > 2.6: u = max(1, round(L / 4)) / 4; M(F_SHOP, *m).quad(P, [(0, 1), (u, 1), (u, 1 - ARC_H / 4), (0, 1 - ARC_H / 4)], N, tc4)
        else: M(F_BLANK, *m).quad(P, [(0, .25), (L / 12, .25), (L / 12, 0), (0, 0)], N, tc4)
    for f, o0, o1 in S_:
        _, a, c, L, n = f; u = ((c[0] - a[0]) / L, (c[1] - a[1]) / L); yaw = math.atan2(-u[1], u[0]); m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2); v = M(VCOL, *m); k = max(1, round(L / 4.8))
        P = lambda s, d: (a[0] + u[0] * s - n[0] * d, a[1] + u[1] * s - n[1] * d)
        for i in range(k + 1):
            s = .3 + (L - .6) * i / k
            if (i == 0 and not o0) or (i == k and not o1): continue      # 側牆本身就是柱子
            x, z = P(s, .3); K_ = [(x + (u[0] * p + n[0] * q) * .25, z + (u[1] * p + n[1] * q) * .25) for p, q in ((-1, 1), (1, 1), (1, -1), (-1, -1))]; w_ = M(F_BLANK, *m)
            for e, g_ in zip(K_, K_[1:] + K_[:1]):
                nq = ((e[0] + g_[0]) / 2 - x, (e[1] + g_[1]) / 2 - z); e, g_ = (e, g_) if (g_[1] - e[1]) * nq[0] - (g_[0] - e[0]) * nq[1] > 0 else (g_, e)
                w_.quad([(g_[0], 0, g_[1]), (e[0], 0, e[1]), (e[0], ARC_H, e[1]), (g_[0], ARC_H, g_[1])], [(0, .25), (.042, .25), (.042, 0), (0, 0)], (nq[0], 0, nq[1]), pc4)
            g_ = M(VCOL, *m, True); g_.box(x, .3, z, .54, .6, .54, mul(cc, .55), yaw, False)      # 柱腳的深色磚
        for o, s in ((o0, .12), (o1, L - .12)):
            if o:      # 店面兩側的牆柱，也貼磚
                x, z = P(s, ARC_D); w_ = M(F_BLANK, *m); C4 = [(x + u[0] * p + n[0] * q, z + u[1] * p + n[1] * q) for p, q in ((-.12, .5), (.12, .5), (.12, -.5), (-.12, -.5))]
                for e, g_ in zip(C4, C4[1:] + C4[:1]):
                    nq = ((e[0] + g_[0]) / 2 - x, (e[1] + g_[1]) / 2 - z); e, g_ = (e, g_) if (g_[1] - e[1]) * nq[0] - (g_[0] - e[0]) * nq[1] > 0 else (g_, e); t_ = math.dist(e, g_) / 12
                    w_.quad([(g_[0], 0, g_[1]), (e[0], 0, e[1]), (e[0], ARC_H, e[1]), (g_[0], ARC_H, g_[1])], [(0, .25), (t_, .25), (t_, 0), (0, 0)], (nq[0], 0, nq[1]), pc4)
        g = M(VCOL, *m, True)
        for i in range(k): x, z = P(L * (i + .5) / k, 1.3); g.box(x, ARC_H - .05, z, 1.2, .07, .16, lin('#f4f1e2', GLOW), yaw)      # 日光燈
    for g in getattr(void, 'geoms', [void]):
        if not isinstance(g, Polygon) or g.area < .2: continue
        V, T = tri(g); dn = []
        for i, j, k in T.tolist(): dn += [i, j, k] if (V[j][0] - V[i][0]) * (V[k][1] - V[i][1]) - (V[j][1] - V[i][1]) * (V[k][0] - V[i][0]) > 0 else [i, k, j]
        c = g.representative_point(); M(VCOL, c.x, c.y).poly([(x, ARC_H, z) for x, z in V], [(0, 0)] * len(V), (0, -1, 0), mul(cc, .75), dn, (1, 0, 0))
        fc = [lin(h, .15) for h in ('#b7a694', '#a8a49c', '#9c6f5c', '#c4bba8')][int(hsh('af', b['id']) * 4)]; flat(GROUND, g, .03, fc)
