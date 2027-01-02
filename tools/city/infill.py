# 補齊地圖上缺的房子（由 build_city.py exec）
# 1. 建照套繪圖上有、OSM 與 Overture 都沒有的大樓  2. 對照空拍找到的屋頂，依隔壁的方向與樓高補房子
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
# land.json：對照空拍找出的屋頂輪廓（已排除馬路、公園、停車場、管制區）與綠地；樓高依隔壁推估
LAND = _js.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'land.json'))); nl_ = 0
BL_ = [b for b in blds if b['det']]; BT = STRtree([b['p'] for b in BL_]); INFILL = []; done_ = []
for *q, (big1, comp, pr) in sorted(LAND['b'], key=lambda q: -Polygon(q[:-1]).area):
    g = Polygon(q)
    if not areaP.contains(g.centroid): continue
    nb = [BL_[j] for j in BT.query(g.buffer(28)) if BL_[j]['p'].distance(g) < 28 and not BL_[j]['base']]; hs_ = sorted(b['h'] for b in nb); med = hs_[len(hs_) // 2] if hs_ else 8
    if med > 23 and (comp < 260 or pr < .8): continue       # 新式大樓社區：只補大片且很確定的
    if len(nb) < 2 and comp < 120: continue
    g = clean(g.difference(unary_union([b['p'] for b in nb]).buffer(.05))) if nb else clean(g)
    if g is None or g.area < 32 or g.buffer(-1.6).is_empty: continue
    c = g.representative_point(); key = (round(c.x), round(c.y)); u = hsh('if', *key); fl = max(1, round((min(med, 18 if not big1 else 30) - .8) / 3.35) - (u < .3) + (u > .88)); fl = min(fl, 2) if med > 23 and not big1 else fl
    n0 = len(blds); add_b(g, fl * 3.35 + .8, 0, 'yes', ''); nl_ += len(blds) - n0; INFILL.append((key, g))
GREENS = [Polygon(q).buffer(0) for q in LAND['g']]; GREENS = [q for q in GREENS if q.area > 12 and areaP.contains(q.representative_point())]; SKIP = ()
log('建照補上', np_, '空拍比對補上', nl_, '綠地', len(GREENS))
