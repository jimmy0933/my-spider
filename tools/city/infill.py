# 補齊地圖上缺的房子（由 build_city.py exec）
# 1. 建照套繪圖上有、OSM 與 Overture 都沒有的大樓  2. 老街廓裡圍在房子中間、沒有任何用途標記的空缺，依隔壁的方向與樓高補民宅
def still(ps):
    t_ = STRtree([b['p'] for b in blds]); return lambda p: unary_union([blds[j]['p'] for j in t_.query(p)])
cover = still(0); np_ = 0; seen = []
closed = unary_union([p.buffer(0) for i, p, t in raw if t.get('leisure') in ('park', 'pitch', 'garden', 'playground', 'track', 'swimming_pool', 'common', 'dog_park', 'golf_course', 'fitness_station', 'recreation_ground') or t.get('natural') or t.get('amenity') in ('parking', 'parking_space', 'motorcycle_parking', 'school', 'university', 'college', 'hospital', 'fuel', 'fountain', 'grave_yard', 'kindergarten', 'bus_station', 'place_of_worship', 'marketplace')
    or t.get('landuse') in ('grass', 'construction', 'brownfield', 'greenfield', 'military', 'religious', 'cemetery', 'forest', 'meadow', 'recreation_ground', 'flowerbed', 'railway', 'allotments', 'farmland') or t.get('highway') or t.get('place') == 'square' or t.get('man_made') or t.get('railway') or (t.get('building') and p.area > 0 and num(t.get('layer')) >= 0)])
for f, p in sorted(FLO, key=lambda q: -q[1].area):
    if p.area < 45 or f < 1 or not areaP.contains(p.representative_point()): continue
    g = clean(p.difference(unary_union([cover(p).buffer(.05), roadU.intersection(box(*p.bounds)).buffer(.4)] + [q for q in seen if q.intersects(p)])))
    if g is None or g.area < max(45, .6 * p.area): continue
    seen.append(g); n0 = len(blds); add_b(g, min(f, 50) * 3.3 + 1, 0, 'yes', ''); np_ += len(blds) - n0
cover = still(0); BT = STRtree([b['p'] for b in blds]); BL_ = list(blds)
paths = unary_union([LineString([nodes[x] for x in n if x in nodes]).buffer(1.6, quad_segs=1) for w, (n, t) in ways.items() if t.get('highway') in ('footway', 'path', 'steps', 'pedestrian', 'cycleway', 'living_street') and sum(x in nodes for x in n) > 1]).intersection(area)
solid_ = unary_union([b['p'] for b in BL_ if b['det']]).buffer(.35, quad_segs=1)
rest = area.difference(unary_union([solid_, roadU.buffer(1.7, quad_segs=1), laneU.buffer(.5, quad_segs=1), walkU, paths, closed, unary_union([LineString(r['p']).buffer(r['w'] / 2 + 2) for r in roads if r['br']])]))
rest = rest.buffer(-3.7, join_style=2).buffer(3.6, join_style=2); INFILL = []; SKIP = {tuple(k) for k in _js.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'infill_skip.json')))} if os.path.exists(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'infill_skip.json')) else set()
for R in getattr(rest, 'geoms', [rest]):
    if R.area < 45: continue
    for ci in range(int(R.bounds[0] // 60), int(R.bounds[2] // 60) + 1):
        for cj in range(int(R.bounds[1] // 60), int(R.bounds[3] // 60) + 1):
            C_ = R.intersection(box(ci * 60, cj * 60, ci * 60 + 60, cj * 60 + 60)) if R.area > 900 else (R if (ci, cj) == (int(R.bounds[0] // 60), int(R.bounds[1] // 60)) else None)
            if C_ is None or C_.area < 45: continue
            ctx = C_.centroid.buffer(48); nb = [BL_[j] for j in BT.query(ctx) if BL_[j]['p'].distance(C_) < 30 and not BL_[j]['base']]
            if len(nb) < 5 or sum(b['p'].intersection(ctx).area for b in nb) < .24 * ctx.area: continue
            k_ = min(nb, key=lambda b: (b['p'].distance(C_), -b['p'].area)); e = list(k_['p'].minimum_rotated_rectangle.exterior.coords); a_, b_ = e[0], e[1]
            an = math.degrees(math.atan2(b_[1] - a_[1], b_[0] - a_[0])); o = C_.centroid; Q = affinity.rotate(C_, -an, origin=o); x0, z0, x1, z1 = Q.bounds
            nx, nz = max(1, round((x1 - x0) / 11)), max(1, round((z1 - z0) / 11)); low = sorted(b['h'] for b in nb); med = low[len(low) // 2]
            if med > 23: continue      # 新式大樓社區的中庭不補
            med = min(18, med)
            for i in range(nx):
                for j in range(nz):
                    q = Q.intersection(box(x0 + (x1 - x0) * i / nx, z0 + (z1 - z0) * j / nz, x0 + (x1 - x0) * (i + 1) / nx, z0 + (z1 - z0) * (j + 1) / nz)).buffer(-1.2, join_style=2).buffer(1.15, join_style=2)
                    for g in getattr(q, 'geoms', [q]):
                        if g.area < 34: continue
                        g = clean(affinity.rotate(g, an, origin=o))
                        if g is None: continue
                        c = g.representative_point(); key = (round(c.x), round(c.y)); fl = max(1, min(5, round((med - .8) / 3.35) - (hsh('if', *key) < .35) - (g.area < 50)))
                        INFILL.append((key, g));
                        if key not in SKIP: add_b(g, fl * 3.35 + .8, 0, 'yes', '')
log('建照補上', np_, '街廓補上', len(INFILL), '空拍排除', len(SKIP))
