"""把 OpenStreetMap 的台北市中山區（整個行政區）轉成遊戲城市。
用法: python3 build_city.py <資料夾> <輸出資料夾 assets/city>
資料夾內容（下載方式見 README）:
  osm.xml            OpenStreetMap 匯出
  places.parquet     Overture Maps 店家
  buildings.parquet  Overture Maps 建築（補 OSM 沒畫的）
  floors.json        臺北市建築執照套繪圖的樓層數（floors.py 產生，可省略）
  N25E121.hgt.gz     地形高度
座標: x=東, z=南 (公尺), 原點在 LAT0/LON0。輸出:
  world.bin          邏輯資料（建築輪廓、道路網、人行道、名稱、光環點、地形）
  lod.bin            全區簡化網格（一直留在記憶體）
  t_<i>_<j>.bin      480 公尺見方的精細網格（靠近才載入）
  glyphs.bin         招牌字型圖集（單色）
"""
import sys, glob, math, struct, random, zlib, os, gzip, re, time
from multiprocessing import get_context
import xml.etree.ElementTree as ET
import numpy as np, mapbox_earcut as earcut
from shapely.geometry import Polygon, MultiPolygon, LineString, Point, box
from shapely.ops import unary_union, linemerge, polygonize
from shapely.strtree import STRtree
from shapely import affinity

SRC, OUT = sys.argv[1], sys.argv[2]
LAT0, LON0, CHUNK, TILE = 25.0568, 121.5285, 240.0, 480.0
KX, KZ = math.cos(math.radians(LAT0)) * 111320.0, 110760.0
rng = random.Random(1040)
T00 = time.time()
def log(*a): print(f'[{time.time() - T00:5.1f}s]', *a, flush=True)
def hsh(*a): return (zlib.crc32(repr(a).encode()) % 100000) / 100000.0

# ---------------------------------------------------------------- 讀 OSM
nodes, ntags, ways, rels = {}, {}, {}, {}
for ev, e in ET.iterparse(SRC + '/osm.xml'):
    if e.tag not in ('node', 'way', 'relation'): continue
    t = {k.get('k'): k.get('v') for k in e.findall('tag')}
    if e.tag == 'node':
        nodes[e.get('id')] = ((float(e.get('lon')) - LON0) * KX, -(float(e.get('lat')) - LAT0) * KZ)
        if t: ntags[e.get('id')] = t
    elif e.tag == 'way': ways[e.get('id')] = ([n.get('ref') for n in e.findall('nd')], t)
    else: rels[e.get('id')] = ([(m.get('type'), m.get('ref'), m.get('role')) for m in e.findall('member')], t)
    e.clear()
ways['772392444'][1].update({'name': '時春詠園', 'building': 'apartments', 'building:levels': '12'})      # 建國北路二段 107～113 號
ways['364955309'][1].update({'name': '奇異鳥美語松江校'})      # 松江路 289 號（康寧大廈 2～4 樓）
log('OSM', len(nodes), len(ways))
def pts(w): return [nodes[n] for n in ways[w][0] if n in nodes]
def clean(p):
    p = p if p.is_valid else p.buffer(0)
    if isinstance(p, MultiPolygon): p = max(p.geoms, key=lambda g: g.area)
    return p if isinstance(p, Polygon) and not p.is_empty else None
def polys():
    for w, (n, t) in ways.items():
        q = pts(w)
        if len(q) > 3 and n[0] == n[-1]: yield 'w' + w, clean(Polygon(q)), t
    for r, (m, t) in rels.items():
        if t.get('type') != 'multipolygon': continue
        ls = [LineString(pts(x)) for k, x, ro in m if k == 'way' and ro != 'inner' and x in ways and len(pts(x)) > 1]
        for g in polygonize(unary_union(ls)) if ls else []: yield 'r' + r, clean(g), t
def num(s):
    try: return float(str(s).split()[0].replace('m', ''))
    except Exception: return 0.0
def rel_poly(name):
    for r, (m, t) in rels.items():
        if t.get('name') == name and t.get('boundary') == 'administrative':
            return max(polygonize(unary_union([LineString(pts(x)) for k, x, ro in m if k == 'way' and x in ways and len(pts(x)) > 1])), key=lambda g: g.area)
DIST = rel_poly('中山區')
PLAY = DIST.buffer(70).simplify(8)                       # 可以活動的範圍
area = DIST.buffer(95).simplify(8)                       # 精細建模的範圍
data = box(-2850, -5150, 4560, 2250)
lodA = DIST.buffer(900).simplify(20).intersection(data)  # 遠景也用真實建築
from shapely.prepared import prep
areaP, lodP = prep(area), prep(lodA)
TILES_ = []
for i in range(-8, 12):
    for j in range(-12, 7):
        b = box(i * TILE, j * TILE, (i + 1) * TILE, (j + 1) * TILE)
        if b.intersects(lodA): TILES_.append((i, j, b, b.intersects(area)))
DET = {(i, j) for i, j, b, d in TILES_ if d}
detA = unary_union([b for i, j, b, d in TILES_ if d])

# ---------------------------------------------------------------- 道路
WID = dict(motorway=3.6, motorway_link=3.6, secondary_link=3.2, primary_link=3.3, trunk=3.5, trunk_link=3.5, primary=3.4, secondary=3.3, tertiary=3.2, tertiary_link=3.2, residential=3.0, unclassified=3.0,
           living_street=3.0, service=2.2, busway=3.4, pedestrian=4.0)
LANES = dict(motorway=3, motorway_link=1, secondary_link=1, primary_link=1, trunk=2, trunk_link=1, primary=4, secondary=3, tertiary=2, tertiary_link=1, residential=2, unclassified=2, living_street=1, service=2, busway=1, pedestrian=1)
roads = []; HW = ('trunk', 'trunk_link', 'motorway', 'motorway_link', 'rail'); tunnelN = set()
for w, (n, t) in ways.items():
    c = t.get('highway')
    if t.get('railway') in ('subway', 'rail', 'light_rail'):
        if t.get('tunnel') or num(t.get('layer')) < 0: tunnelN.update(n); continue
        q = [x for x in n if x in nodes]
        if len(q) > 1 and lodA.intersects(LineString([nodes[x] for x in q])) and not t.get('service'): roads.append(dict(id=w, n=q, c='rail', w=3.9, ln=1, one=True, br=True, name=t.get('name', '') or '捷運高架'))
        continue
    if c not in WID or t.get('tunnel') or t.get('area') == 'yes' or num(t.get('layer')) < 0: continue
    q = [x for x in n if x in nodes]
    if len(q) < 2 or not lodA.intersects(LineString([nodes[x] for x in q])): continue
    ln = int(num(t.get('lanes'))) or LANES[c]
    one = t.get('oneway') in ('yes', '1', 'true') or c in HW
    if t.get('oneway') == '-1': q = q[::-1]; one = True
    if c == 'residential' and not t.get('lanes') and not one: ln = 2
    roads.append(dict(id=w, n=q, c=c, w=max(3.6 if c == 'service' else 5.0, ln * WID[c] + (1.2 if c in ('primary', 'secondary') else 0.4)),
                      ln=ln, tg=int(num(t.get('lanes'))), one=one, br=bool(t.get('bridge')) and c in HW, name=t.get('name', '')))
import shapely
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'widths.py')).read())
DECK, DECKR = 8.4, 12.5
touch = {}
for r in roads:
    for i, n in enumerate(r['n']): touch.setdefault(n, []).append(r)
def elev(r):  # 高架路每個節點的高度；與平面道路相接處降到地面
    L = [0.0]; P = [nodes[n] for n in r['n']]
    for a, b in zip(P, P[1:]): L.append(L[-1] + math.dist(a, b))
    if not r['br']: 
        return [0.0] * len(P)
    top = DECKR if r['c'] == 'rail' else DECK
    if r['c'] == 'rail':
        def end(n): return 0.0 if n in tunnelN else top
    else:
        def end(n): return 0.0 if any(not x['br'] for x in touch[n]) else top
    a, b = end(r['n'][0]), end(r['n'][-1])
    if a == b: return [top if a == top else min(top, 0.09 * min(s, L[-1] - s)) for s in L]
    return [min(top, (s if a == 0 else L[-1] - s) * top / max(40.0, min(L[-1], 120.0))) for s in L]
def densify(P, Y, step):
    out = [(P[0][0], P[0][1], Y[0])]
    for (a, ya), (b, yb) in zip(zip(P, Y), zip(P[1:], Y[1:])):
        k = max(1, int(math.dist(a, b) / step))
        for i in range(1, k + 1): f = i / k; out.append((a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, ya + (yb - ya) * f))
    return out
for r in roads: r['p'] = [nodes[n] for n in r['n']]; r['y'] = elev(r)
ground = [r for r in roads if not r['br']]
big = [r for r in ground if r['c'] in ('primary', 'secondary', 'tertiary')]
log('道路', len(roads))
roadU = unary_union([LineString(r['p']).buffer(r['w'] / 2, cap_style=1, join_style=1, quad_segs=3) for r in ground if r['c'] not in ('service', 'pedestrian')]).intersection(detA)
laneU = unary_union([LineString(r['p']).buffer(r['w'] / 2, cap_style=2, quad_segs=2) for r in ground if r['c'] == 'service']).intersection(detA).difference(roadU)
bigU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + 4.2, quad_segs=3) for r in big])
midU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + 1.5, quad_segs=3) for r in ground if r['c'] in ('residential', 'unclassified')])
walkU = unary_union([bigU, midU]).intersection(detA).difference(roadU)

# ---------------------------------------------------------------- 地形：表面高程去掉建築高度，市區壓平，只留真正的山
from scipy import ndimage
GS = 30.0; GX0, GZ0, GNX, GNZ = -2880.0, -5160.0, 249, 248
def terrain():
    a = np.frombuffer(gzip.open(SRC + '/N25E121.hgt.gz').read(), '>i2').reshape(3601, 3601).astype(float)
    X, Z = np.meshgrid(GX0 + np.arange(GNX) * GS, GZ0 + np.arange(GNZ) * GS)
    g = ndimage.map_coordinates(a, [(26 - (LAT0 - Z / KZ)) * 3600, (LON0 + X / KX - 121) * 3600], order=1)
    g = ndimage.gaussian_filter(np.maximum(0, ndimage.grey_opening(g, size=(7, 7)) - 15), 1.2); g[Z > -1900] = 0
    hw = STRtree([LineString(r['p']) for r in roads if r['c'] in HW or r['c'] in ('primary', 'secondary')])
    for j, i in zip(*np.nonzero(g > .05)):       # 大馬路與高架沿線壓平
        q = Point(X[j, i], Z[j, i]); d = q.distance(hw.geometries[hw.nearest(q)]); f = min(1, max(0, (d - 45) / 90)); g[j, i] *= f * f * (3 - 2 * f)
    g[g < .6] = 0
    return ndimage.gaussian_filter(g, .6) * (ndimage.maximum_filter(g, 3) > 0)
TER = terrain()
TER = np.round(TER, 1)
def terr(x, z):
    fx, fz = (x - GX0) / GS, (z - GZ0) / GS; i, j = min(GNX - 2, max(0, int(fx))), min(GNZ - 2, max(0, int(fz))); fx -= i; fz -= j
    a, b, c, d = TER[j, i], TER[j, i + 1], TER[j + 1, i], TER[j + 1, i + 1]
    return float((a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz) if a or b or c or d else 0.0
log('地形 最高', TER.max())

# ---------------------------------------------------------------- 建築
raw = [(i, p, t) for i, p, t in polys() if p is not None]
parts = [(p, t) for i, p, t in raw if 'building:part' in t]
ptree = STRtree([p for p, t in parts])
OVERRIDE = {'台北晶華酒店': 76, '台北捷運行政大樓': 62, '國際聯合大樓': 48, '長榮海運': 50, '行天宮': 11, '台北新福宮': 12, '美麗華百樂園': 30}
mainl = STRtree([LineString(r['p']) for r in big])
def near_big(p): return p.distance(mainl.geometries[mainl.nearest(p)])
blds = []
def TER_MAYBE(c): return c.y < -1800
def add_b(p, h, base, kind, name):
    p = clean(p.simplify(0.35))
    if p is None or p.area < 14 or h - base < 2.2: return
    p = Polygon(p.exterior.coords)
    c = p.representative_point()
    det = areaP.contains(c)
    if not det and (not lodP.contains(c) or p.area < 70): return
    q = list(p.exterior.coords)[:-1]
    if not Polygon(q).exterior.is_ccw: q = q[::-1]   # 統一方向，使外側法線 = (dz, -dx)
    blds.append(dict(p=Polygon(q), q=q, h=float(h), base=float(base), kind=kind, name=name, id=len(blds), d=near_big(p), det=det, c=(c.x, c.y), e=round(max(0, min(terr(*v) for v in q)), 2) if TER_MAYBE(c) else 0.0))
# 建築執照上的真實樓層數（臺北市政府開放資料，floors.py 產生）；沒有檔案就略過
import json as _js
FLO = [(f, Polygon([((x - LON0) * KX, -(z - LAT0) * KZ) for x, z in q]).buffer(0)) for f, q in _js.load(open(SRC + '/floors.json'))] if os.path.exists(SRC + '/floors.json') else []
FTREE = STRtree([p for _, p in FLO]); FN = [0]
def permit(p):
    best, cov = {}, 0
    for j in FTREE.query(p):
        a = FLO[j][1].intersection(p).area; cov += a; best[FLO[j][0]] = best.get(FLO[j][0], 0) + a
    if cov < .35 * p.area: return 0
    return max((f for f, a in best.items() if a > .18 * p.area), default=0)
def est(p, t, d):
    k = t.get('building', 'yes'); n = t.get('name', '')
    for key, v in OVERRIDE.items():
        if n == key: return v
    h = num(t.get('height')); lv = num(t.get('building:levels'))
    if h: return h
    if lv: return lv * 3.35 + 0.8
    fl = permit(p)
    if fl: FN[0] += 1; return min(fl, 60) * 3.3 + 1.0
    a = p.area; u = hsh('h', round(p.centroid.x), round(p.centroid.y))
    if k in ('temple', 'church'): return 9 + 4 * u
    if k in ('school',): return 14.5
    if k in ('shed', 'outbuilding', 'service', 'parking'): return 4.5
    if k == 'house': return 3.35 * (2 + int(u * 3)) + .8
    if k in ('office', 'commercial', 'hotel') : return 3.5 * (7 + int(u * 8)) if d < 30 else 3.5 * (5 + int(u * 5))
    if d < 26 and a > 260: return 3.35 * (8 + int(u * 7)) + .8
    if d < 26: return 3.35 * (5 + int(u * 5)) + .8
    return 3.35 * (4 + int(u * 2)) + .8 if a < 700 else 3.35 * (6 + int(u * 6)) + .8
# OSM 沒畫的房子，用衛星影像辨識的輪廓補上
import pyarrow.parquet as pq
from shapely import from_wkb
have = STRtree([p for i, p, t in raw if t.get('building')]); rb_ = prep(roadU); add_ = 0
solidU = prep(unary_union([p.buffer(0) for i, p, t in raw if t.get('leisure') == 'pitch' or t.get('natural') == 'water']))
for o in pq.read_table(SRC + '/buildings.parquet').to_pylist():
    if o['ds'] == 'OpenStreetMap': continue
    g = from_wkb(o['wkb']); g = clean(Polygon([((x - LON0) * KX, -(z - LAT0) * KZ) for x, z in (g.exterior if g.geom_type == 'Polygon' else max(g.geoms, key=lambda k: k.area).exterior).coords]))
    if g is None or g.area < 30 or not lodP.contains(g.centroid) or solidU.contains(g.centroid): continue
    if rb_.intersects(g):
        k = clean(g.difference(roadU.intersection(box(*g.buffer(5).bounds)).buffer(.6)))
        if k is None or k.area < .6 * g.area: continue
        g = k
    near_b = [have.geometries[j] for j in have.query(g)]
    if near_b:
        u_ = unary_union(near_b)
        if g.intersection(u_).area > .3 * g.area: continue
        g = clean(g.difference(u_.buffer(.05)))
        if g is None or g.area < 30: continue
    raw.append(('o' + o['id'], g, {'building': 'yes'})); add_ += 1
log('補上衛星辨識建築', add_)
temples = []; canopies = []
for i, p, t in raw:
    k = t.get('building')
    n = t.get('name', '')
    if not k or k == 'no' or t.get('location') == 'underground' or not lodP.contains(p.centroid): continue
    if num(t.get('layer')) < 0 and (k in ('transportation', 'train_station') or any(w in n for w in ('地下', '捷運', '停車'))): continue      # 其他標成地下層的其實都是地面上的大樓
    if k == 'roof':
        if 25 < p.area < 5000 and areaP.contains(p.centroid) and '轉換段' not in n: canopies.append((clean(p), 4.6))
        continue
    if k == 'train_station' and areaP.contains(p.centroid): canopies.append((clean(p), 18.0)); continue
    if n == '主樓' and t.get('building') == 'hotel': continue      # 圓山大飯店主樓另外建模
    sub = [parts[j] for j in ptree.query(p) if parts[j][0].representative_point().within(p)]
    cov = sum(q.area for q, _ in sub)
    d = near_big(p); H = est(p, t, d)
    if k == 'temple' and p.area > 60: temples.append((p, n)); add_b(p, 5.2, 0, 'temple', n); continue
    if sub and cov > .55 * p.area and any('height' in x or 'building:levels' in x for _, x in sub):
        for q, x in sub:
            hh = num(x.get('height')) or num(x.get('building:levels')) * 3.35 or H
            add_b(q, hh, num(x.get('min_height')) or num(x.get('building:min_level')) * 3.35, k, n)
    else: add_b(p, H, 0, k, n)
# 去掉重複或被包住且更矮的
tree = STRtree([b['p'] for b in blds]); drop = set()
for b in blds:
    for j in tree.query(b['p']):
        o = blds[j]
        if o is b or j in drop or o['base'] > 0 or b['base'] > 0: continue
        if b['p'].intersection(o['p']).area > .8 * b['p'].area and (o['h'] > b['h'] or (o['h'] == b['h'] and j < b['id'])): drop.add(b['id']); break
blds = [b for b in blds if b['id'] not in drop]
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'infill.py')).read())
# 建築不可擋在高架路上
deckU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + .6) for r in roads if r['br']])
blds = [b for b in blds if b['p'].intersection(deckU).area < 6 or b['h'] < DECK - 2]
for i, b in enumerate(blds): b['id'] = i
btree = STRtree([b['p'] for b in blds])
log('建築', len(blds), '精細', sum(b['det'] for b in blds), '採用執照樓層', FN[0])
def free(x, z, r=0.0):
    g = Point(x, z).buffer(r) if r else Point(x, z)
    return not any(blds[j]['p'].intersects(g) for j in btree.query(g))

# ---------------------------------------------------------------- 網格
class Mesh:
    def __init__(s): s.v = []; s.i = []; s.n = 0
    def np(s):
        a = np.array(s.v, float); return a, np.array(s.i, np.uint32)
    def quad(s, P, UV, N, col, T=None):  # P 由外面看逆時針
        s.poly(P, UV, N, col, [0, 1, 2, 0, 2, 3], T)
    def poly(s, P, UV, N, col, idx, T=None):
        nx, ny, nz = float(N[0]), float(N[1]), float(N[2]); l = math.sqrt(nx * nx + ny * ny + nz * nz) or 1; nx /= l; ny /= l; nz /= l
        if T is None: T = (P[1][0] - P[0][0], P[1][1] - P[0][1], P[1][2] - P[0][2])
        d = T[0] * nx + T[1] * ny + T[2] * nz; tx, ty, tz = T[0] - nx * d, T[1] - ny * d, T[2] - nz * d; l = math.sqrt(tx * tx + ty * ty + tz * tz)
        if l > 1e-6: tx /= l; ty /= l; tz /= l
        else: tx, ty, tz = (1., 0., 0.) if abs(nx) < .9 else (0., 0., 1.)
        q = tangent_quat((round(tx, 4), round(ty, 4), round(tz, 4)), (round(nx, 4), round(ny, 4), round(nz, 4)))
        c = tuple(int(max(0, min(255, round(x * 255)))) for x in col)
        for p, uv in zip(P, UV): s.v.append((*p, *q, *uv, *c))
        s.i += [s.n + k for k in idx]; s.n += len(P)
    def append(s, o, x, y, z, yaw):
        c, n = math.cos(yaw), math.sin(yaw); qy, qw = math.sin(yaw / 2), math.cos(yaw / 2)
        for v in o.v:
            a, b, e, i, j, k, w = v[:7]; q = [qw * i + qy * k, qw * j + qy * w, qw * k - qy * i, qw * w - qy * j]
            if q[3] < 0: q = [-t for t in q]
            s.v.append((x + a * c + e * n, y + b, z - a * n + e * c, *(int(round(t)) for t in q[:3]), max(1, int(round(q[3]))), *v[7:]))
        s.i += [s.n + k for k in o.i]; s.n += o.n
    def box(s, x, y, z, w, h, d, col, yaw=0, top=True):
        c, n = math.cos(yaw), math.sin(yaw)
        def R(a, b, e): return (x + a * c + e * n, y + b, z - a * n + e * c)
        def D(a, b, e): return (a * c + e * n, b, -a * n + e * c)
        X, Y, Z = w / 2, h / 2, d / 2; U = [(0, 1), (1, 1), (1, 0), (0, 0)]
        s.quad([R(-X, -Y, Z), R(X, -Y, Z), R(X, Y, Z), R(-X, Y, Z)], U, D(0, 0, 1), col)
        s.quad([R(X, -Y, -Z), R(-X, -Y, -Z), R(-X, Y, -Z), R(X, Y, -Z)], U, D(0, 0, -1), col)
        s.quad([R(X, -Y, Z), R(X, -Y, -Z), R(X, Y, -Z), R(X, Y, Z)], U, D(1, 0, 0), col)
        s.quad([R(-X, -Y, -Z), R(-X, -Y, Z), R(-X, Y, Z), R(-X, Y, -Z)], U, D(-1, 0, 0), col)
        if top: s.quad([R(-X, Y, Z), R(X, Y, Z), R(X, Y, -Z), R(-X, Y, -Z)], U, (0, 1, 0), col)
    def cyl(s, x, y, z, r, h, col, n=10, r2=None, cap=True):
        r2 = r if r2 is None else r2; ring = [(math.cos(k / n * 2 * math.pi), math.sin(k / n * 2 * math.pi)) for k in range(n + 1)]
        for (a, b), (c, d) in zip(ring, ring[1:]):
            s.quad([(x + c * r, y, z + d * r), (x + a * r, y, z + b * r), (x + a * r2, y + h, z + b * r2), (x + c * r2, y + h, z + d * r2)],
                   [(1, 1), (0, 1), (0, 0), (1, 0)], (a + c, (r - r2) / max(h, .01) * 2, b + d), col)
        if cap and r2 > .02:
            P = [(x + a * r2, y + h, z + b * r2) for a, b in ring[:-1]][::-1]
            s.poly(P, [(0, 0)] * n, (0, 1, 0), col, [k for j in range(1, n - 1) for k in (0, j, j + 1)], (1, 0, 0))
from functools import lru_cache
@lru_cache(200000)
def tangent_quat(T, N):
    """與 filament::math::packTangentFrame 相同的編碼（右手系，w 恆正）。"""
    (a, d, g), (c, f, i) = T, N; b, e, h = f * g - i * d, i * a - c * g, c * d - f * a   # B = N x T；矩陣欄 = T, B, N
    tr = a + e + i
    if tr > 0: S = math.sqrt(tr + 1) * 2; q = [(h - f) / S, (c - g) / S, (d - b) / S, S / 4]
    elif a > e and a > i: S = math.sqrt(max(1e-9, 1 + a - e - i)) * 2; q = [S / 4, (b + d) / S, (c + g) / S, (h - f) / S]
    elif e > i: S = math.sqrt(max(1e-9, 1 + e - a - i)) * 2; q = [(b + d) / S, S / 4, (f + h) / S, (c - g) / S]
    else: S = math.sqrt(max(1e-9, 1 + i - a - e)) * 2; q = [(c + g) / S, (f + h) / S, S / 4, (d - b) / S]
    l = math.sqrt(sum(v * v for v in q)); l = -l if q[3] < 0 else l; q = [v / l for v in q]
    if q[3] < 1 / 32767: k = math.sqrt(1 - 1 / 32767 ** 2); q = [q[0] * k, q[1] * k, q[2] * k, 1 / 32767]
    return tuple(int(round(v * 32767)) for v in q)
meshes = {}
def M(mat, x=0, z=0, near=False):  # near=True 只在靠近時顯示的細節
    k = (mat, int(math.floor(x / CHUNK)), int(math.floor(z / CHUNK)), near); return meshes.setdefault(k, Mesh())
LOD = {}
def ML(mat, x, z):   # 遠景版，以 480 公尺區塊為單位
    return LOD.setdefault((mat, int(math.floor(x / TILE)), int(math.floor(z / TILE))), Mesh())
def lin(h, a=0.0):
    h = h.lstrip('#'); return tuple((int(h[i:i + 2], 16) / 255) ** 2.2 for i in (0, 2, 4)) + (a,)
def mul(c, k): return (c[0] * k, c[1] * k, c[2] * k, c[3])

# 材質代號（與 CityAssets.java 一致）
F_APT, F_BALC, F_TOWER, F_OFFICE, F_GLASS, F_HOTEL, F_SHOP, F_BLANK, VCOL, GROUND, SIGN, P_MUST, P_GREY, P_TEAL, P_STONE, P_PINK, P_CONC, P_GLASS, P_CREAM, P_HOTEL, P_STRIP, P_BRICK, P_SIDE, LEAF = range(24)
# 貼圖一張涵蓋幾個開間、幾層樓；每開間寬、每層高（公尺）
FAC = {P_GLASS: (12, 4, 1.35, 3.7), P_CREAM: (3, 4, 3.3, 3.5), P_HOTEL: (4, 5, 3.6, 3.5), P_STRIP: (4, 12, 2.3, 3.5), P_BRICK: (4, 4, 3.2, 3.35), P_SIDE: (4, 4, 3.2, 3.35),
       P_MUST: (4, 7, 6.0, 3.5), P_GREY: (5, 5, 4.4, 3.4), P_TEAL: (8, 3, 2.05, 3.7), P_STONE: (10, 6, 3.6, 3.5), P_PINK: (4, 4, 3.2, 3.35), P_CONC: (4, 4, 3.2, 3.35)}
OLD = (P_PINK, P_CONC, P_BRICK)
MATTE, GLOSS, GLOW = 0.0, 0.5, 1.0     # 頂點 alpha 的意義
TILES = [lin(c, 0) for c in ('#f3ead8', '#e6dccb', '#efe6dd', '#d9cfc2', '#e9d8c8', '#dfe3e0', '#cfc6b8', '#ead9d0', '#c9b8a6', '#dcd3c0')]
DARKT = [lin(c, 0) for c in ('#d9cdbb', '#b08d78', '#cdbba6', '#a79a8e', '#e3dccf', '#c2bcb2', '#e8dfd0', '#c9a78f', '#b9b4ae', '#d6d3cc')]
def tri(p):
    R = [np.array(r.coords)[:-1] for r in [p.exterior, *p.interiors]]; v = np.vstack(R); ends = np.cumsum([len(r) for r in R]).astype(np.uint32)
    return v, earcut.triangulate_float64(v, ends).reshape(-1, 3)
def flat(mat, p, y, col, near=False, uv=1 / 4.0, drape=False, lod=False):
    for g in getattr(p, 'geoms', [p]):
        if not isinstance(g, Polygon) or g.area < .05: continue
        v, T = tri(g); idx = []
        for a, b, c in T:  # 朝上
            s = (v[b][0] - v[a][0]) * (v[c][1] - v[a][1]) - (v[b][1] - v[a][1]) * (v[c][0] - v[a][0])
            idx += [int(a), int(c), int(b)] if s > 0 else [int(a), int(b), int(c)]
        c = g.representative_point()
        (ML(mat, c.x, c.y) if lod else M(mat, c.x, c.y, near)).poly([(x, y + (terr(x, z) if drape else 0), z) for x, z in v], [(x * uv, z * uv) for x, z in v], (0, 1, 0), col, idx, (1, 0, 0))
from shapely import clip_by_rect, set_precision
def hilly(x0, z0, x1, z1):
    i0, i1, j0, j1 = int((x0 - GX0) // GS), int((x1 - GX0) // GS) + 1, int((z0 - GZ0) // GS), int((z1 - GZ0) // GS) + 1
    return TER[max(0, j0):j1 + 1, max(0, i0):i1 + 1].max(initial=0) > 0
_clip = clip_by_rect
def clip_by_rect(g, *e):      # 偶爾有退化的細碎多邊形讓快速裁切失敗，改用一般交集
    try: return _clip(g, *e)
    except Exception: return g.buffer(0).intersection(box(*e))
def chunked(mat, geom, y, col, vary=0):
    """鋪地面：精細區塊切 240 公尺（山坡再切 30 公尺貼合地形），遠景版用簡化的輪廓。"""
    for ti, tj, tb, det in TILES_:
        g0 = clip_by_rect(geom, *tb.bounds)
        if g0.is_empty: continue
        for lod in (False, True):
            if not lod and not det: continue
            g1 = g0.simplify(1.5) if lod else g0; st = TILE if lod else CHUNK; x0, z0 = tb.bounds[:2]; k = int(TILE // st)
            if not g1.is_valid: g1 = g1.buffer(0)
            for a in range(k):
                for b in range(k):
                    bx = (x0 + a * st, z0 + b * st, x0 + (a + 1) * st, z0 + (b + 1) * st); g2 = clip_by_rect(g1, *bx) if k > 1 else g1
                    if g2.is_empty: continue
                    if not hilly(*bx): flat(mat, g2, y, col, lod=lod); continue
                    ss = GS * (2 if lod else 1)
                    for c in range(int(st // ss)):
                        for d in range(int(st // ss)):
                            e = (bx[0] + c * ss, bx[1] + d * ss, bx[0] + (c + 1) * ss, bx[1] + (d + 1) * ss); g3 = clip_by_rect(g2, *e)
                            if not g3.is_empty: flat(mat, g3, y, mul(col, 1 - vary + 2 * vary * hsh('gv', e[0], e[1])) if vary else col, drape=True, lod=lod)

# 地面
def U(f, mn=0): return unary_union([p.buffer(0) for i, p, t in raw if p.area > mn and p.intersects(lodA) and f(t)])
waterF = U(lambda t: t.get('natural') == 'water' and t.get('water') not in ('pool', 'fountain', 'basin'), 250).intersection(unary_union([tb for _, _, tb, _ in TILES_]))
water = waterF.difference(unary_union([roadU, laneU]).buffer(.6)).buffer(0)
rwy = U(lambda t: t.get('aeroway') in ('runway', 'taxiway', 'apron'))
rwy = unary_union([rwy] + [LineString(pts(w)).buffer(22 if t['aeroway'] == 'runway' else 11, cap_style=2) for w, (n, t) in ways.items() if t.get('aeroway') in ('runway', 'taxiway') and len(pts(w)) > 1]).intersection(lodA).difference(unary_union([roadU, laneU, water]))
wood = U(lambda t: t.get('natural') in ('wood', 'scrub') or t.get('landuse') == 'forest').intersection(lodA)
hill_ = unary_union([box(GX0 + i * GS - 15, GZ0 + j * GS - 15, GX0 + i * GS + 15, GZ0 + j * GS + 15) for j, i in zip(*np.nonzero(TER > 4))]).simplify(1).intersection(lodA)   # 山坡沒標示的也當樹林
wood = unary_union([wood, hill_]).difference(unary_union([roadU, laneU, water, rwy]))
parks = U(lambda t: t.get('leisure') in ('park', 'garden', 'golf_course') or t.get('landuse') in ('grass', 'meadow', 'recreation_ground', 'cemetery') or t.get('natural') == 'grassland').intersection(lodA).difference(unary_union([roadU, water, wood, rwy]))
pitch = U(lambda t: t.get('leisure') in ('pitch', 'track')).intersection(lodA).difference(unary_union([roadU, walkU, laneU, water]))
plaza = U(lambda t: t.get('highway') in ('pedestrian', 'footway') and t.get('area') == 'yes').intersection(lodA)
parks = unary_union([parks, unary_union(GREENS).difference(unary_union([roadU, water, wood, rwy]))]); parks = parks.difference(unary_union([walkU, laneU, pitch, plaza])); wood = wood.difference(unary_union([walkU, pitch])); walkU = unary_union([walkU, plaza.difference(roadU)]).difference(unary_union([laneU, water, rwy, pitch, wood]))
base = unary_union([tb for _, _, tb, _ in TILES_]).difference(unary_union([roadU, walkU, laneU, parks, pitch, water, rwy, wood]).buffer(.01))
chunked(GROUND, base, 0, lin('#a09b90', .1)); chunked(GROUND, laneU, 0, lin('#85817a', .2)); chunked(GROUND, parks, 0, lin('#5d7a42', 0)); chunked(GROUND, pitch, 0, lin('#a5533c', .1))
chunked(GROUND, wood, 0, lin('#3f5c34', 0), .22); chunked(GROUND, rwy, 0, lin('#55575a', .2))
chunked(GROUND, walkU, 0, lin('#9d958a', .15)); chunked(GROUND, roadU, 0, lin('#7f7c77', .3))
WY = -2.2; wbank = prep(waterF.boundary.buffer(1.2))
chunked(GROUND, waterF, WY, lin('#3c5a58', 1))
for g in getattr(water, 'geoms', [water]):      # 河岸與橋側
    if g.area < 30: continue
    for ring in [g.exterior, *g.interiors]:
        q = list(ring.coords)
        for a, c in zip(q, q[1:]):
            L = math.dist(a, c)
            if L < .2: continue
            n = ((c[1] - a[1]) / L, -(c[0] - a[0]) / L); m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2)
            if not g.contains(Point(m[0] + n[0] * .05, m[1] + n[1] * .05)): a, c = c, a; n = (-n[0], -n[1])
            bridge = not wbank.contains(Point(m))
            lo = -1.3 if bridge else WY - .3; P = [(c[0], lo, c[1]), (a[0], lo, a[1]), (a[0], .0, a[1]), (c[0], .0, c[1])]
            for mm in (M(VCOL, *m) if (int(m[0] // TILE), int(m[1] // TILE)) in DET else None, ML(VCOL, *m)):
                if mm: mm.quad(P, [(0, 0)] * 4, (n[0], 0, n[1]), lin('#a19d94', .05))
log('地面')
WHITE, YEL = lin('#f2f2ec', .25), lin('#f4bd2a', .25)
def strip(a, b, w, y, col, mat=GROUND):
    dx, dz = b[0] - a[0], b[1] - a[1]; L = math.hypot(dx, dz)
    if L < .05: return
    nx, nz = -dz / L * w / 2, dx / L * w / 2
    ya, yb = (y if isinstance(y, tuple) else (y, y))
    if not isinstance(y, tuple): ya += terr(*a); yb += terr(*b)
    M(mat, a[0], a[1], not isinstance(y, tuple)).quad([(a[0] + nx, ya, a[1] + nz), (b[0] + nx, yb, b[1] + nz), (b[0] - nx, yb, b[1] - nz), (a[0] - nx, ya, a[1] - nz)], [(0, 0), (L / 4, 0), (L / 4, w / 4), (0, w / 4)], (0, 1, 0), col)
from functools import lru_cache as _lc
PLAYG = {m: prep(DIST.buffer(95 + m).simplify(6)) for m in (-130, -12, -5, 0, 20)}
def inside(x, z, m=0): return PLAYG[m].contains(Point(x, z))
deg = {}
for r in ground:
    if r['c'] in ('service', 'pedestrian'): continue
    for k, n in enumerate(r['n']): deg[n] = deg.get(n, 0) + (1 if k in (0, len(r['n']) - 1) else 2)
junc = [Point(nodes[n]) for n, d in deg.items() if d > 2]; jt = STRtree(junc)
def jd(x, z): return Point(x, z).distance(junc[jt.nearest(Point(x, z))])
def offs(a, b, o): L = math.dist(a, b) or 1; nx, nz = -(b[1] - a[1]) / L * o, (b[0] - a[0]) / L * o; return (a[0] + nx, a[1] + nz), (b[0] + nx, b[1] + nz)
near_ = [r for r in ground if areaP.intersects(LineString(r['p']))]
for r in near_:
    if r['c'] not in ('primary', 'secondary', 'tertiary', 'residential') or (r['c'] == 'residential' and (r['one'] or r['w'] < 6)): continue
    D = densify(r['p'], r['y'], 7.0); clear = r['w'] * .5 + 5
    for k, (a, b) in enumerate(zip(D, D[1:])):
        a, b = a[:2], b[:2]; mx, mz = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        if not inside(mx, mz) or jd(mx, mz) < clear: continue
        if not r['one']:
            if r['c'] == 'residential':
                if k % 2 == 0: strip(a, b, .13, .035, YEL)
            else:
                if r['ln'] == 2:
                    if k % 2 == 0: strip(a, b, .13, .035, YEL)
                else:
                    for o in (-.14, .14): strip(*offs(a, b, o), .11, .035, YEL)
        lanes = r['ln']
        if r['c'] != 'residential':
            for l in range(1, lanes):
                o = (l / lanes - .5) * (r['w'] - .8)
                if (not r['one'] and abs(o) < .8) or k % 2: continue
                strip(*offs(a, b, o), .12, .035, WHITE)
        for s in (-1, 1): strip(*offs(a, b, s * (r['w'] / 2 - .45)), .11, .035, WHITE if r['c'] != 'residential' else lin('#d8403a', .2))
# 斑馬線
nr = {}
for r in ground:
    if r['c'] in ('primary', 'secondary', 'tertiary', 'residential'):
        for k, x in enumerate(r['n']): nr.setdefault(x, (r, k))
for n, t in ntags.items():
    if t.get('highway') != 'crossing' or n not in nr: continue
    r, k = nr[n]; P = r['p']; a, b = P[max(0, k - 1)], P[min(len(P) - 1, k + 1)]; L = math.dist(a, b)
    if L < .2 or not inside(*P[k]): continue
    d = ((b[0] - a[0]) / L, (b[1] - a[1]) / L); m = int((r['w'] - .8) / 1.0)
    for i in range(m):
        o = (i - (m - 1) / 2) * 1.0; c = (P[k][0] - d[1] * o, P[k][1] + d[0] * o)
        strip((c[0] - d[0] * 1.7, c[1] - d[1] * 1.7), (c[0] + d[0] * 1.7, c[1] + d[1] * 1.7), .5, .04, WHITE)

# 空地畫成停車格
STALLS = []
for g in getattr(base.intersection(area), 'geoms', [base]):
    if g.area < 330: continue
    lot = g.difference(unary_union([b['p'] for b in [blds[j] for j in btree.query(g)]]).buffer(1.2)).buffer(-2.0) if len(btree.query(g)) else g.buffer(-2.0)
    for q in getattr(lot, 'geoms', [lot]):
        if not isinstance(q, Polygon) or q.area < 330: continue
        mr = q.minimum_rotated_rectangle; e = [np.array(c) for c in list(mr.exterior.coords)[:4]]
        if np.linalg.norm(e[1] - e[0]) < np.linalg.norm(e[2] - e[1]): e = e[1:] + e[:1]
        u_ = e[1] - e[0]; Lu = np.linalg.norm(u_); u_ /= Lu; v_ = e[2] - e[1]; Lv = np.linalg.norm(v_); v_ /= Lv
        if hilly(*q.bounds): continue
        for iv in range(int(Lv // 16)):
            for iu in range(int(Lu // 2.6)):
                for o in (0, 5.2):
                    A_ = e[0] + u_ * (iu * 2.6 + .6) + v_ * (iv * 16 + 2 + o); B_ = A_ + v_ * 4.8
                    if q.contains(LineString([A_, B_])) and inside(*A_):
                        strip(A_, B_, .1, .035, WHITE); m_ = (A_ + B_) / 2 + u_ * 1.3
                        if q.contains(Point(m_).buffer(2.2)): STALLS.append((m_[0], m_[1], math.atan2(-v_[1], v_[0])))

# 高架道路
CONC, CONC2 = lin('#a9a7a1', 0), lin('#8c8a85', 0); decks = []
for r in roads:
    if not r['br']: continue
    D = densify(r['p'], r['y'], 14.0); w = r['w'] + (1.0 if r['c'] != 'rail' else .6); run = 0
    for (x0, z0, y0), (x1, z1, y1) in zip(D, D[1:]):
        mx, mz = (x0 + x1) / 2, (z0 + z1) / 2; L = math.dist((x0, z0), (x1, z1))
        if L < .1: continue
        if max(y0, y1) > .5: ML(VCOL, mx, mz).box(mx, (y0 + y1) / 2 - .3, mz, L + .3, 1.5, w, CONC, math.atan2(-(z1 - z0), x1 - x0))
        if not inside(mx, mz, 20): continue
        ux, uz = (x1 - x0) / L, (z1 - z0) / L; x0, z0, x1, z1 = x0 - ux * .15, z0 - uz * .15, x1 + ux * .15, z1 + uz * .15
        nx, nz = -uz * w / 2, ux * w / 2; c = M(VCOL, mx, mz); th = 1.3
        A, B, C_, E = (x0 + nx, z0 + nz), (x1 + nx, z1 + nz), (x1 - nx, z1 - nz), (x0 - nx, z0 - nz)
        strip((x0, z0), (x1, z1), w, (y0 + .02, y1 + .02), lin('#55575b' if r['c'] != 'rail' else '#77736c', .25))
        for o in (-w / 2 + .9, w / 2 - .9): strip(*offs((x0, z0), (x1, z1), o), .12, (y0 + .05, y1 + .05), WHITE)
        for p, q, s in ((A, B, 1), (C_, E, -1)):
            yp, yq = (y0, y1) if s == 1 else (y1, y0); N = (nx * s, 0, nz * s)
            H = .95
            c.quad([(q[0], yq - th, q[1]), (p[0], yp - th, p[1]), (p[0], yp + H, p[1]), (q[0], yq + H, q[1])], [(0, 0)] * 4, N, CONC)
            k = .35 / (w / 2); pi = (p[0] - nx * s * k, p[1] - nz * s * k); qi = (q[0] - nx * s * k, q[1] - nz * s * k)
            c.quad([(pi[0], yp, pi[1]), (qi[0], yq, qi[1]), (qi[0], yq + H, qi[1]), (pi[0], yp + H, pi[1])], [(0, 0)] * 4, (-N[0], 0, -N[2]), CONC)
            c.quad([(p[0], yp + H, p[1]), (pi[0], yp + H, pi[1]), (qi[0], yq + H, qi[1]), (q[0], yq + H, q[1])], [(0, 0)] * 4, (0, 1, 0), CONC)
        c.quad([(A[0], y0 - th, A[1]), (B[0], y1 - th, B[1]), (C_[0], y1 - th, C_[1]), (E[0], y0 - th, E[1])], [(0, 0)] * 4, (0, -1, 0), CONC2)
        run += L; ym = (y0 + y1) / 2
        if ym > 3.6:
            decks.append(([A, B, C_, E], ym - th, ym, r['name']))
            if run > 27:
                run = 0
                if 1:
                    yaw = math.atan2(-uz, ux)
                    c.box(mx, (ym - th - 3) / 2, mz, 1.5, ym - th + 3, min(2.4, w * .4), CONC2, yaw, False); c.box(mx, ym - th - .5, mz, 1.9, 1.0, w * .86, CONC, yaw, True)
        elif ym > .6: c.box(mx, (ym - th) / 2 if ym > th else ym / 2, mz, L, max(.1, ym), w * .96, CONC2, math.atan2(-uz, ux), False)

# 建築外牆
log('高架', len(decks))
redg = [r for r in ground if r['c'] not in ('service', 'pedestrian', 'busway')]; roadEdge = STRtree([LineString(r['p']) for r in redg])
walls, extras, lamps, trees, BAD = [], [], [], [], [0]
def style(b):
    u = hsh('s', b['id']); h = b['h'] - b['base']; k = b['kind']
    if k == 'hotel' or '酒店' in b['name'] or '飯店' in b['name']: return P_HOTEL if hsh('ht', b['id']) < .5 else P_CREAM if hsh('ht', b['id']) < .8 else P_STONE
    office = k in ('office', 'commercial', 'retail', 'transportation', 'hospital', 'school', 'industrial')
    if office or (b['d'] < 25 and h > 21 and u < .38): v = hsh('st', b['id']); return P_GREY if v < .15 else P_TEAL if v < .28 else P_MUST if v < .38 else P_STONE if v < .50 else P_GLASS if v < .66 else P_CREAM if v < .82 else P_STRIP if v < .91 else P_HOTEL
    if h < 24: return P_PINK if u < .34 else P_CONC if u < .62 else P_BRICK if u < .80 else P_GREY if u < .90 else P_HOTEL
    return P_CREAM if u < .26 else P_STONE if u < .48 else P_HOTEL if u < .68 else P_STRIP if u < .78 else P_BRICK if u < .90 else P_GREY
SHED = [lin(c, .2) for c in ('#4f8f6a', '#3f7fa3', '#9a4b3c', '#a9adaa', '#6fa08a', '#c7ccc8')]
LCOL = [lin('#9fa09b'), lin('#a3937f'), lin('#8fa08c'), lin('#b0aca4')]
def tile_of(x, z): return int(math.floor(x / TILE)), int(math.floor(z / TILE))
def lod_b(b, mat, tc, sinks, e0):
    """遠景版：簡化輪廓 + 一片屋頂"""
    p = clean(b['p'].simplify(1.6)); h, base = b['h'] + e0, b['base'] + (e0 - 4 if e0 else 0)
    if p is None or p.area < 8: return
    q = list(p.exterior.coords)[:-1]
    if not p.exterior.is_ccw: q = q[::-1]
    for a, c in zip(q, q[1:] + q[:1]):
        L = math.dist(a, c)
        if L < 1: continue
        nb, nf, bw, fh = FAC[mat]; fl, bays = max(1, round((h - base) / fh)), max(1, round(L / bw))
        for m in sinks: m.quad([(c[0], base, c[1]), (a[0], base, a[1]), (a[0], h, a[1]), (c[0], h, c[1])], [(0, fl / nf), (bays / nb, fl / nf), (bays / nb, 0), (0, 0)], (c[1] - a[1], 0, a[0] - c[0]), tc)
    v, T = tri(Polygon(q)); idx = []
    for a, d, c in T:
        k = (v[d][0] - v[a][0]) * (v[c][1] - v[a][1]) - (v[d][1] - v[a][1]) * (v[c][0] - v[a][0]); idx += [int(a), int(c), int(d)] if k > 0 else [int(a), int(d), int(c)]
    rc = LCOL[int(hsh('r', b['id']) * 4)]
    for m in [ML(GROUND, *b['c'])] + ([M(GROUND, *b['c'])] if len(sinks) > 1 else []): m.poly([(x, h, z) for x, z in v], [(x / 4, z / 4) for x, z in v], (0, 1, 0), (rc[0], rc[1], rc[2], .05), idx, (1, 0, 0))
STEEL = [lin(c, .3) for c in ('#b9bdbb', '#8b8f8a', '#dadcd6', '#6c5f52')]
TIN = [lin(c, .2) for c in ('#4f9a78', '#5aa58a', '#9fb0ad', '#3f86a0', '#b06a4c')]
def fitout(a, c, o, L, y0, fh, fl, i, wc):
    """老公寓臨街面的立體配件：外凸鐵窗、冷氣室外機、雨棚、落水管（只在靠近時顯示）"""
    ux, uz = (c[0] - a[0]) / L, (c[1] - a[1]) / L; yaw = math.atan2(-uz, ux); v = M(VCOL, (a[0] + c[0]) / 2, (a[1] + c[1]) / 2, True); n = int(L // 3.2)
    def P(s, d): return a[0] + ux * s + o[0] * d, a[1] + uz * s + o[1] * d
    def plate(s0, s1, d, ya_, yb_, col, d0=0, under=False):      # 只畫看得到的正面（與底面），省頂點
        q = [P(s1, d), P(s0, d)]; v.quad([(q[0][0], ya_, q[0][1]), (q[1][0], ya_, q[1][1]), (q[1][0], yb_, q[1][1]), (q[0][0], yb_, q[0][1])], [(0, 0)] * 4, (o[0], 0, o[1]), col)
        if under: w = [P(s0, d0), P(s1, d0)]; v.quad([(w[1][0], ya_, w[1][1]), (w[0][0], ya_, w[0][1]), (q[1][0], ya_, q[1][1]), (q[0][0], ya_, q[0][1])], [(0, 0)] * 4, (0, -1, 0), mul(col, .7))
    for f in range(min(fl, 5)):
        y = y0 + f * fh
        for k in range(n):
            u = hsh('fit', i, f, k); s = (k + .5) * L / n
            if u < .16:      # 外凸鐵窗
                st = STEEL[int(hsh('sc', i, k) * 4)]; x, z = P(s, .3); v.box(x, y + .72, z, 2.3, .06, .6, st, yaw); x, z = P(s, .38); v.box(x, y + 2.42, z, 2.5, .05, .8, TIN[int(hsh('tn', i, f) * 5)], yaw)
                for q in range(5): x, z = P(s - 1.12 + q * .56, .58); v.quad([(x + ux * .02, y + .75, z + uz * .02), (x - ux * .02, y + .75, z - uz * .02), (x - ux * .02, y + 2.4, z - uz * .02), (x + ux * .02, y + 2.4, z + uz * .02)], [(0, 0)] * 4, (o[0], 0, o[1]), st)
                for h_ in (1.25, 1.85): x, z = P(s, .585); v.quad([(x + ux * 1.14, y + h_, z + uz * 1.14), (x - ux * 1.14, y + h_, z - uz * 1.14), (x - ux * 1.14, y + h_ + .04, z - uz * 1.14), (x + ux * 1.14, y + h_ + .04, z + uz * 1.14)], [(0, 0)] * 4, (o[0], 0, o[1]), st)
            elif u < .36:    # 分離式冷氣
                x, z = P(s + (1.0 if u < .26 else -1.0), .24); v.box(x, y + .62, z, .82, .58, .32, lin('#d9dad5', .15), yaw); x, z = P(s + (1.0 if u < .26 else -1.0) - .12, .41); R_ = .2
                K = [(x + ux * R_ * math.cos(t), y + .62 + R_ * math.sin(t), z + uz * R_ * math.cos(t)) for t in [q * math.pi / 4 for q in range(8)]][::-1]; v.poly(K, [(0, 0)] * 8, (o[0], 0, o[1]), lin('#55585a', .1), [w_ for q in range(1, 7) for w_ in (0, q, q + 1)], (ux, 0, uz))
            elif u < .44: x, z = P(s, .42); v.box(x, y + 2.5, z, 2.2, .05, .84, TIN[int(u * 1000) % 5], yaw)      # 遮雨棚
            elif u < .64 and y0 + f * fh > 3:      # 外推陽台：樓板、女兒牆，有的晒衣服、有的種花
                pc = wc if hsh('bc', i) < .55 else [lin('#c9b9a4'), lin('#8f7f72'), lin('#dad8d0'), lin('#a9bcb4')][int(hsh('bd', i) * 4)]
                plate(s - 1.35, s + 1.35, .73, y - .02, y + 1.02, pc, 0, True); x, z = P(s, .69); v.box(x, y + 1.04, z, 2.76, .07, .16, mul(pc, .7), yaw)
                for g_ in (-1, 1):
                    A, B = P(s + g_ * 1.35, 0), P(s + g_ * 1.35, .73); A, B = (B, A) if g_ > 0 else (A, B); v.quad([(B[0], y - .02, B[1]), (A[0], y - .02, A[1]), (A[0], y + 1.02, A[1]), (B[0], y + 1.02, B[1])], [(0, 0)] * 4, (ux * g_, 0, uz * g_), pc)
                if u < .52:
                    x, z = P(s, .5); v.box(x, y + 2.32, z, 2.4, .03, .03, STEEL[0], yaw)
                    for g_ in range(5):
                        if hsh('cl', i, f, k, g_) < .75: hh = .5 + .4 * hsh('ch', i, f, k, g_); plate(s - 1.2 + g_ * .48, s - .8 + g_ * .48, .5, y + 2.3 - hh, y + 2.3, [lin('#d9d9d6'), lin('#39506f'), lin('#8b3f45'), lin('#2c2d31'), lin('#b9a77a'), lin('#6f8f9c')][int(hsh('cq', i, f, k, g_) * 6)])
                elif u < .58:
                    for g_ in range(4): x, z = P(s - 1.0 + g_ * .66, .7); v.box(x, y + 1.18, z, .5, .3 + .2 * hsh('pl', i, f, k, g_), .3, lin(('#33512a', '#3f6330', '#2a4526')[g_ % 3]), yaw + g_)
    if L > 5 and hsh('sl', i) < .7:      # 樓板線
        for f in range(min(fl, 6)): plate(0, L, .15, y0 + f * fh - .07, y0 + f * fh + .1, mul(wc, .78), 0, True)
    if hsh('pipe', i) < .7 and L > 5: x, z = P(.35, .07); v.box(x, y0 + fl * fh / 2, z, .1, fl * fh, .1, lin('#b9bbb4'), yaw, False)
FINC = {P_MUST: lin('#7d6a33'), P_STRIP: lin('#8f8b82'), P_GREY: lin('#6f675f'), P_HOTEL: lin('#b48f79')}
def relief(a, c, o, L, y0, y1, fl, bays, mt, tc):
    """大樓外牆的立體直柱（芥黃、直條）與每層窗檐（灰磚、旅館）"""
    ux, uz = (c[0] - a[0]) / L, (c[1] - a[1]) / L; yaw = math.atan2(-uz, ux); m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2); col = tuple(FINC[mt][j] * tc[j] for j in range(3)) + (0,)
    if mt in (P_MUST, P_STRIP):
        v = M(VCOL, *m); w, d = (.95, .4) if mt == P_MUST else (.5, .5)
        for k in range(bays + 1): s = min(L - w / 2, max(w / 2, L * k / bays)); v.box(a[0] + ux * s + o[0] * d / 2, (y0 + y1) / 2, a[1] + uz * s + o[1] * d / 2, w, y1 - y0, d, col, yaw, False)
    else:
        v = M(VCOL, *m, True)
        for k in range(1, min(fl, 14) + 1): v.box(m[0] + o[0] * .16, y0 + (y1 - y0) * k / fl - .02, m[1] + o[1] * .16, L, .16, .32, col, yaw)
def build_b(b):
    st = b['st'] = style(b); p, q, h, base = b['p'], b['q'], b['h'], b['base']; i = b['id']; e0 = b['e']
    pal = TILES; tc = pal[int(hsh('c', i) * len(pal))]
    if st in FAC and st >= P_MUST: tc = mul(tc, 1.0); k_ = .62 if st in OLD else .25; tc = tuple(1 - (1 - v) * k_ for v in tc[:3]) + (0,)
    if st in OLD or st == P_SIDE: g_ = .66 + .26 * hsh('age', b['id']); tc = mul(tc, g_)          # 老公寓外牆日曬雨淋，深淺不一
    if b['kind'] == 'temple': tc = lin('#c9503a')
    seed = hsh('seed', i); tc = (tc[0], tc[1], tc[2], seed)
    lodm = st; sinks = [ML(lodm, *b['c'])] + ([M(lodm, *b['c'])] if not b['det'] and tile_of(*b['c']) in DET else [])
    if h - base > 3: lod_b(b, lodm, tc, sinks, e0)
    if not b['det']: return
    shop0 = base == 0 and b['kind'] not in ('temple', 'school', 'church') and h > 7.5
    n = len(q)
    arc = b.get('arc')
    for qk, (a, c) in enumerate(zip(q, q[1:] + q[:1])):
        L = math.dist(a, c)
        if L < .15: continue
        N = (c[1] - a[1], 0, -(c[0] - a[0])); nl = L; ox, oz = N[0] / nl, N[2] / nl
        m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2)
        if p.contains(Point(m[0] + ox * .05, m[1] + oz * .05)): BAD[0] += 1; continue
        probe = Point(m[0] + ox * 1.2, m[1] + oz * 1.2); nb = [blds[j] for j in btree.query(probe) if blds[j] is not b and blds[j]['p'].contains(probe) and blds[j]['base'] <= base and abs(blds[j]['e'] - e0) < 1.5]
        hid = max([o['h'] for o in nb], default=0)
        if hid >= h - .2: continue                       # 被鄰棟完全擋住的牆不畫
        y0 = max(base, hid - .5) if hid else base
        ri = roadEdge.nearest(probe); rd = redg[ri]; dist = probe.distance(roadEdge.geometries[ri]) - rd['w'] / 2
        face = dist < 11 and not hid
        gf = 4.0 if (face and shop0 and L > 2.6) else 0.0
        mt = st if not hid or (st not in OLD and hsh('hs', i) < .55) else P_SIDE if L > 4 else F_BLANK
        if mt in OLD and not face and dist > 14 and L > 5 and hsh('bk', i, round(L)) < .5: mt = P_SIDE
        if L < 2.4 and st in OLD: mt = F_BLANK
        if b['kind'] == 'temple': mt = F_BLANK
        def wall(mat, ya, yb, u0, u1, va, vb, col):
            M(mat, *m).quad([(c[0], ya + e0 - (4 if ya == 0 and e0 else 0), c[1]), (a[0], ya + e0 - (4 if ya == 0 and e0 else 0), a[1]), (a[0], yb + e0, a[1]), (c[0], yb + e0, c[1])], [(u0, va), (u1, va), (u1, vb), (u0, vb)], N, col)
        if gf and arc and qk in arc[0]: wall(F_BLANK, ARC_H, gf, 0, L / 12, .08, 0, tc)
        elif gf: wall(F_SHOP, 0, gf, 0, max(1, round(L / 4.0)) / 4, 1, 0, (tc[0] * .9, tc[1] * .9, tc[2] * .9, tc[3]))
        ya = max(y0, gf)
        if mt == F_BLANK: wall(F_BLANK, ya, h, 0, L / 12, (h - ya) / 12, 0, tc)
        else:
            nb, nf, bw, fh = FAC[mt]; fl = max(1, round((h - ya) / fh)); bays = max(1, round(L / bw)); off = int(hsh('o', i) * nb) / nb
            wall(mt, ya, h, off, off + bays / nb, fl / nf, 0, tc)
            if face and L > 3 and base == 0 and st in OLD: fitout(a, c, (ox, oz), L, ya + e0, (h - ya) / fl, fl, i, mul(tc[:3] + (0,), .55))
            elif L > 6 and not hid and mt in (P_MUST, P_STRIP, P_GREY, P_HOTEL): relief(a, c, (ox, oz), L, ya + e0, h + e0, fl, bays, mt, tc)
        # 女兒牆與樓層線腳
        if L > 1.2: M(VCOL, *m).quad([(a[0], h + e0, a[1]), (c[0], h + e0, c[1]), (c[0], h + e0 + .9, c[1]), (a[0], h + e0 + .9, a[1])], [(0, 0)] * 4, (-N[0], 0, -N[2]), mul(tc[:3] + (0,), .8))
        if L > 1.2: wall(F_BLANK, h, h + .9, 0, L / 12, .08, 0, tc)
        if face and L > 2.6 and dist < 9 and base == 0: walls.append((i, a, c, (ox, oz), L, dist, rd['name'], h, e0, bool(gf), b['kind']))
    if arc: build_arc(b, tc)
    # 屋頂
    rc = mul([lin('#9fa09b'), lin('#a3937f'), lin('#8fa08c'), lin('#b0aca4')][int(hsh('r', i) * 4)], 1); flat(GROUND, p, h + e0 + .02, (rc[0], rc[1], rc[2], .05))
    ar = p.area; rp = p.representative_point()
    if b['kind'] in ('temple',): return
    mr = p.minimum_rotated_rectangle; e = list(mr.exterior.coords) if isinstance(mr, Polygon) else None
    yaw = math.atan2(-(e[1][1] - e[0][1]), e[1][0] - e[0][0]) if e else 0
    inner = p.buffer(-2.2)
    if ar > 60 and inner.area > 12 and h < 90:
        pts_ = []
        for s in range(14):
            bx = inner.bounds; x = bx[0] + (bx[2] - bx[0]) * hsh('px', i, s); z = bx[1] + (bx[3] - bx[1]) * hsh('pz', i, s)
            if inner.contains(Point(x, z)) and all(math.dist((x, z), o) > 3.4 for o in pts_): pts_.append((x, z))
        v = M(VCOL, rp.x, rp.y, True)
        # 頂樓加蓋鐵皮屋：有碰撞，所以當成建築
        if pts_ and h < 30 and ar > 90 and hsh('shed', i) < .5 and st in OLD:
            x, z = pts_.pop(0); W = min(9, math.sqrt(inner.area) * .7); D_ = W * .7; r_ = affinity.rotate(box(x - W / 2, z - D_ / 2, x + W / 2, z + D_ / 2), -math.degrees(yaw), origin=(x, z))
            if p.buffer(-.4).contains(r_): extras.append((r_, h + e0, h + e0 + 2.7, SHED[int(hsh('sc', i) * 6)], yaw, x, z, W, D_)); pts_ = [o for o in pts_ if not r_.buffer(1.3).contains(Point(o))]
        elif pts_ and h > 20:
            x, z = pts_.pop(0); W = min(6, math.sqrt(inner.area) * .5); r_ = affinity.rotate(box(x - W / 2, z - W / 2, x + W / 2, z + W / 2), -math.degrees(yaw), origin=(x, z))
            if p.buffer(-.4).contains(r_): extras.append((r_, h + e0, h + e0 + 3.4, mul(tc[:3] + (0,), .9), yaw, x, z, W, W)); pts_ = [o for o in pts_ if not r_.buffer(1.3).contains(Point(o))]
        for x, z in pts_[:1 + int(ar / 160)][:4]:   # 不鏽鋼水塔
            if any(math.dist((x, z), q) < 16 for q in ((910, -278), (-557, 362), (3001, -2934), (-495, 485))): continue      # 關卡起點附近留空，才不會擋住鏡頭
            y_ = h + e0; v.box(x, y_ + .45, z, 1.3, .9, 1.3, CONC2, yaw, False); v.cyl(x, y_ + .9, z, .85, 1.7, lin('#b4babd', GLOSS), 12, None, False); v.cyl(x, y_ + 2.6, z, .85, .3, lin('#a8afb3', GLOSS), 12, .1, False)
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'arcade.py')).read())
def work(k):
    global meshes, LOD
    meshes, LOD = {}, {}
    for b in blds[k::4]: build_b(b)
    return {k: m.np() for k, m in meshes.items()}, {k: m.np() for k, m in LOD.items()}, walls, extras, BAD[0]
PARTS, LPARTS = [], []
with get_context('fork').Pool(4) as pool:
    for a, l, w_, x_, bd in pool.map(work, range(4)): PARTS.append(a); LPARTS.append(l); walls += w_; extras += x_; BAD[0] += bd
log('外牆', len(walls))
for r_, y0, y1, col, yaw, x, z, W, D_ in extras:
    v = M(VCOL, x, z); v.box(x, (y0 + y1) / 2, z, W, y1 - y0, D_, mul(col, .9), yaw, False); v.box(x, y1 + .06, z, W + .5, .14, D_ + .5, col, yaw)
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'signs.py')).read())

# 路燈與行道樹（大馬路兩側）
def along(r, step, o):
    D = densify(r['p'], r['y'], min(2.0, step * .5)); s = 0
    for a, b in zip(D, D[1:]):
        s += math.dist(a[:2], b[:2])
        if s >= step: s = 0; yield (*offs(a[:2], b[:2], o)[0], math.atan2(-(b[1] - a[1]), b[0] - a[0]))
taken = {}
roadP, waterP, deckP = prep(roadU), prep(water), prep(deckU.buffer(1.5))
def spot(x, z, m):
    if not inside(x, z, -5) or not free(x, z, .9) or roadP.intersects(Point(x, z).buffer(.5)) or deckP.contains(Point(x, z)) or waterP.contains(Point(x, z)): return False
    ci, cj = int(x // 10), int(z // 10)
    if any(abs(x - a) < m and abs(z - b) < m for i in (-1, 0, 1) for j in (-1, 0, 1) for a, b in taken.get((ci + i, cj + j), ())): return False
    taken.setdefault((ci, cj), []).append((x, z)); return True
for r in [r for r in big if areaP.intersects(LineString(r['p']))]:
    for o in ((r['w'] / 2 + 1.0), -(r['w'] / 2 + 1.0)):
        for x, z, a in along(r, 34, o):
            if spot(x, z, 9): lamps.append((x, z, a + (math.pi if o > 0 else 0)))
    for e in (1.0, 1.9):
        for o in (r['w'] / 2 + e, -r['w'] / 2 - e):
            for x, z, a in along(r, 3, o):
                if r['name'].endswith('街') and hsh('ts', round(x / 9), round(z / 9)) < .6: continue
                if spot(x, z, 7): trees.append((x, z, (.8 if free(x, z, 2.6) else .62) + hsh('t', round(x), round(z)) * .35))      # 靠牆的樹種小一點，樹冠才不會插進房子
for geo, den in ((parks.intersection(area), 170), (wood.intersection(area), 170)):
    for g in getattr(geo, 'geoms', [geo]):
        if g.area < 40: continue
        gp = prep(g); bx = g.bounds
        for s_ in range(int((bx[2] - bx[0]) * (bx[3] - bx[1]) / den) + 1):
            x = bx[0] + (bx[2] - bx[0]) * rng.random(); z = bx[1] + (bx[3] - bx[1]) * rng.random()
            if gp.contains(Point(x, z)) and spot(x, z, 4.5): trees.append((x, z, .8 + rng.random() * .7))
log('樹', len(trees), '燈', len(lamps))
for x, z, a in lamps:
    if terr(x, z) > 0: continue
    v = M(VCOL, x, z, True); v.cyl(x, 0, z, .11, 8.2, lin('#6d7a78', .3), 6, .07, False); dx, dz = math.cos(a + math.pi / 2), -math.sin(a + math.pi / 2)
    v.box(x + dx * 1.0, 8.2, z + dz * 1.0, .1, .1, 2.2, lin('#6d7a78', .3), a); v.box(x + dx * 2.0, 8.12, z + dz * 2.0, .32, .1, .8, lin('#fff0c8', GLOW), a)

SCT = {}
# 機車：路邊停車，加上一台給遊戲移動用的原型
def scooter(v, x, z, a, col, rider=False):
    if not rider and not (x == 0 and z == 0):
        if col not in SCT: SCT[col] = Mesh(); scooter(SCT[col], 0, 0, 0, col)
        v.append(SCT[col], x, 0, z, a); return
    c_, s_ = math.cos(a), math.sin(a); K = lin('#1c1d20', .3)
    if not rider:      # 台灣常見的 125 速克達；座標 (前後, 高, 側)
        T_ = lambda p, q, w: (x + p * c_ + w * s_, q, z - p * s_ + w * c_); D_ = lambda p, q, w: (p * c_ + w * s_, q, -p * s_ + w * c_); U4 = [(0, 0)] * 4
        def loft(S, c, side=0.0, cx=(.55, 1, .72), caps=(1, 1)):      # S = [(前後, 底高, 頂高, 半寬)]，截面是六角形
            R = [[(f, y0, side + w * cx[0]), (f, y0 + (y1 - y0) * .5, side + w * cx[1]), (f, y1, side + w * cx[2]), (f, y1, side - w * cx[2]), (f, y0 + (y1 - y0) * .5, side - w * cx[1]), (f, y0, side - w * cx[0])] for f, y0, y1, w in S]
            b0 = v.n
            for f, y0, y1, w in S:      # 共用頂點、圓滑法線，省資料也比較不像積木
                for dy, dw, q in ((-.7, .5, (y0, w * cx[0])), (.1, 1, ((y0 + y1) / 2, w * cx[1])), (.9, .5, (y1, w * cx[2])), (.9, -.5, (y1, -w * cx[2])), (.1, -1, ((y0 + y1) / 2, -w * cx[1])), (-.7, -.5, (y0, -w * cx[0]))):
                    e_ = .8 * ((f - S[0][0]) / (S[-1][0] - S[0][0]) * 2 - 1); v.poly([T_(f, q[0], side + q[1])], [(0, 0)], D_(e_, dy, dw), c, [], D_(0, .1, 1) if abs(dy) > .5 else D_(1, 0, 0))
            for h in range(len(S) - 1):
                for i in range(6): a0, a1 = b0 + h * 6 + i, b0 + h * 6 + (i + 1) % 6; v.i += [a0, a0 + 6, a1, a1, a0 + 6, a1 + 6]
            for A, sg, on in ((R[0], -1, caps[0]), (R[-1], 1, caps[1])):
                if on: A = A if sg > 0 else A[::-1]; v.poly([T_(*q) for q in A], [(0, 0)] * 6, D_(sg, .1, 0), c, [0, 1, 2, 0, 2, 3, 0, 3, 4, 0, 4, 5], D_(0, 0, 1))
        def wheel(f, r, w, c, n=8):
            P = [(f + r * math.cos(t), .255 + r * math.sin(t)) for t in [k_ * 2 * math.pi / n for k_ in range(n)]]
            for t in (1, -1): v.poly([T_(*p, w * t) for p in (P if t > 0 else P[::-1])], [(0, 0)] * n, D_(0, 0, t), c, [k_ for i in range(1, n - 1) for k_ in (0, i, i + 1)], D_(1, 0, 0))
            if c is K:
                for p, q in zip(P, P[1:] + P[:1]): v.quad([T_(*p, -w), T_(*p, w), T_(*q, w), T_(*q, -w)], U4, D_((p[0] + q[0]) / 2 - f, (p[1] + q[1]) / 2 - .255, 0), c)
        SV, DK = lin('#9ea2a5', .6), lin('#2a2b2e', .25); dark = mul(col, .55)
        for f in (-.6, .64): wheel(f, .255, .055, K); wheel(f, .14, .062, SV, 6)
        loft([(-.92, .6, .72, .07), (-.72, .46, .76, .14), (-.35, .34, .74, .165), (-.1, .28, .68, .15)], col, caps=(0, 1))                 # 後車殼
        loft([(-.9, .74, .8, .09), (-.6, .74, .84, .145), (-.3, .71, .79, .15), (-.02, .67, .75, .1)], DK, caps=(1, 0))                     # 座墊
        loft([(-.14, .24, .33, .15), (.4, .24, .33, .15)], DK, 0, (.9, 1, 1), (0, 0))                                         # 腳踏板
        loft([(.34, .3, .34, .17), (.44, .32, .98, .2), (.53, .4, .95, .17), (.6, .52, .8, .09)], col, caps=(0, 1))                       # 前面板
        loft([(.42, .46, .52, .05), (.62, .5, .55, .08), (.86, .38, .44, .05)], dark, caps=(0, 0))                                          # 前土除
        loft([(.3, .96, 1.04, .09), (.42, .96, 1.07, .15), (.52, .93, 1.0, .07)], col, caps=(1, 0)); loft([(.33, 1.0, 1.04, .34), (.38, 1.0, 1.04, .34)], K, 0, (1, 1, 1), (0, 0))      # 龍頭與把手
        loft([(.52, .86, .96, .08), (.585, .87, .94, .05)], lin('#f0f1ec', .6), 0, (1, 1, 1), (0, 1)); loft([(-.96, .62, .7, .08), (-.9, .61, .72, .1)], lin('#a81a16', .5), 0, (1, 1, 1), (1, 0))
        for sd in (-1, 1): loft([(.33, 1.18, 1.27, .055), (.36, 1.18, 1.27, .055)], K, .3 * sd, caps=(1, 0)); loft([(.34, 1.03, 1.2, .01), (.355, 1.03, 1.2, .01)], K, .28 * sd, (1, 1, 1), (0, 0))      # 後照鏡
        loft([(-.95, .3, .41, .055), (-.5, .24, .34, .045)], SV, -.16); loft([(-.97, .4, .56, .1), (-.955, .4, .56, .1)], lin('#eceeea', .2), 0, (1, 1, 1)); return
    scooter(v, x, z, a, col)
    def cap(p, q, r0, r1, c, n=8, kx=1.0):      # 兩點之間的圓滑肢體；座標 (前, 高, 側)
        p, q = np.array(p, float), np.array(q, float); w = q - p; L = np.linalg.norm(w); w /= L; u = np.cross(w, (0, 0, 1) if abs(w[2]) < .9 else (0, 1, 0)); u /= np.linalg.norm(u); k = np.cross(w, u)
        T = lambda P: (x + P[0] * c_ + P[2] * s_, P[1], z - P[0] * s_ + P[2] * c_); D = lambda N: (N[0] * c_ + N[2] * s_, N[1], -N[0] * s_ + N[2] * c_)
        R = [(-r0 * .8, r0 * .55), (0, r0), (L, r1), (L + r1 * .8, r1 * .55)]; ring = lambda h, r: [p + w * h + (u * math.cos(t) + k * math.sin(t) * kx) * r for t in [i * 2 * math.pi / n for i in range(n)]]
        G_ = [ring(*r) for r in R]
        for g, e in zip(G_, G_[1:]):
            for i in range(n):
                j = (i + 1) % n; m_ = (i + .5) * 2 * math.pi / n; N = u * math.cos(m_) + k * math.sin(m_); Q = [g[i], g[j], e[j], e[i]]
                if np.dot(np.cross(Q[1] - Q[0], Q[3] - Q[0]), N) < 0: Q = [Q[1], Q[0], Q[3], Q[2]]
                v.quad([T(t) for t in Q], [(0, 0)] * 4, D(N), c)
        for g, sg in ((G_[0], -1), (G_[-1], 1)):
            g = g if np.dot(np.cross(g[1] - g[0], g[2] - g[0]), w) * sg > 0 else g[::-1]; v.poly([T(t) for t in g], [(0, 0)] * n, D(w * sg), c, [q for i in range(1, n - 1) for q in (0, i, i + 1)], D(u))
    JK, PT_, SK, HM = lin('#3a4a5e'), lin('#23262c'), lin('#c99b7c'), lin('#e9e9e6', .5)
    cap((-.34, .92, 0), (-.2, 1.34, 0), .17, .19, JK, 8, 1.15); cap((-.19, 1.42, 0), (-.17, 1.5, 0), .07, .07, SK, 6)
    for sd in (-1, 1):
        cap((-.3, .88, .1 * sd), (.14, .84, .15 * sd), .105, .08, PT_); cap((.14, .84, .15 * sd), (.2, .42, .13 * sd), .078, .055, PT_); cap((.18, .38, .13 * sd), (.34, .37, .13 * sd), .05, .045, K, 6)
        cap((-.2, 1.34, .2 * sd), (.06, 1.1, .27 * sd), .075, .06, JK, 6); cap((.06, 1.1, .27 * sd), (.38, 1.08, .25 * sd), .055, .045, JK, 6); cap((.38, 1.08, .25 * sd), (.44, 1.08, .25 * sd), .045, .04, K, 6)
    cap((-.16, 1.58, 0), (-.16, 1.66, 0), .145, .13, HM, 10); cap((-.1, 1.56, 0), (-.06, 1.57, 0), .11, .1, lin('#15181c', .5), 8)
SC = [lin(c, .6) for c in ('#e9e9e7', '#e4e4e2', '#dcdddb', '#232427', '#1b1c1e', '#2b2c30', '#33353a', '#55585c', '#85898d', '#a9adb0', '#22324d', '#6e1e1d', '#8fb0ab', '#cfc4ab', '#3a3d41', '#ececea')]
parked = 0
for r in near_:
    if r['c'] not in ('residential', 'tertiary', 'secondary') or hilly(*LineString(r['p']).buffer(1).bounds): continue
    for sd in (-1, 1):
        o = sd * (r['w'] / 2 + (1.3 if r['c'] != 'residential' else -.9)); k = 0
        for x, z, a in along(r, .78, o):
            k += 1; g_ = k // 13
            if hsh('pk', r['id'], sd, g_) > (.062 if r['c'] != 'residential' else .05) or k % 13 > 10 or not inside(x, z, -5) or jd(x, z) < r['w'] * .5 + 7 or not free(x, z, 1.0): continue
            t_ = a + math.pi / 2 * sd + .12; f_ = (math.cos(t_), -math.sin(t_)); l_ = (x + math.cos(a) * .39, z - math.sin(a) * .39); strip((l_[0] - f_[0], l_[1] - f_[1]), (l_[0] + f_[0], l_[1] + f_[1]), .07, .036 if r['c'] == 'residential' else .05, WHITE)
            if hsh('pe', round(x, 1), round(z, 1)) < .12: continue      # 偶爾空一格
            j_ = hsh('pj', round(x, 1), round(z, 1)) - .5; scooter(M(VCOL, x, z, True), x + f_[0] * j_ * .24, z + f_[1] * j_ * .24, t_ + j_ * .2, SC[int(hsh('pc', round(x, 1), round(z, 1)) * len(SC))]); parked += 1
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'streets.py')).read())
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'landmarks_street.py')).read())
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'life.py')).read())
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'paint.py')).read())
exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'special.py')).read())
proto = Mesh(); scooter(proto, 0, 0, -math.pi / 2, lin('#e8e8e6', .5), True); log('機車', parked, '每台頂點', SCT[SC[0]].n)

# 廟宇：橘瓦燕尾屋頂
def temple(p, name):
    mr = p.minimum_rotated_rectangle; e = [np.array(c) for c in list(mr.exterior.coords)[:4]]
    if np.linalg.norm(e[1] - e[0]) < np.linalg.norm(e[2] - e[1]): e = e[1:] + e[:1]
    c = sum(e) / 4; ux = e[1] - e[0]; W = np.linalg.norm(ux); ux /= W; uz = e[2] - e[1]; D = np.linalg.norm(uz); uz /= D
    big_ = name == '行天宮'; layers = [(W * .5 + 1.2, D * .5 + 1.2, 5.2, 3.4)] + ([(W * .28, D * .28, 9.6, 3.2)] if W > 14 else [])
    v = M(VCOL, *c); OR, OR2, RED, GOLD = lin('#d9742c', .25), lin('#b85a22', .25), lin('#a8281f', .2), lin('#e8b23a', .4)
    def P(a, y, b): q = c + ux * a + uz * b; return (q[0], y, q[1])
    for li, (hw, hd, y, rh) in enumerate(layers):
        if li: 
            for s1, s2, n in ((1, 0, ux), (-1, 0, -ux), (0, 1, uz), (0, -1, -uz)):
                t = np.array([n[1], -n[0]]); a0 = c + n * (hw - 1.5 if s1 else hd - 1.5); l = (hd if s1 else hw) - 1.5
                A, B = a0 - t * -l, a0 + t * -l
                v.quad([(B[0], 5, B[1]), (A[0], 5, A[1]), (A[0], y + .4, A[1]), (B[0], y + .4, B[1])][::1], [(0, 0)] * 4, (n[0], 0, n[1]), RED)
                v.quad([(A[0], 5, A[1]), (B[0], 5, B[1]), (B[0], y + .4, B[1]), (A[0], y + .4, A[1])], [(0, 0)] * 4, (n[0], 0, n[1]), RED)
        K = 14
        def prof(f): return y + rh * (f ** 1.45)                      # 凹曲屋面
        def lift(a): return 1.3 * abs(a) ** 4                          # 翹角
        for s in (1, -1):
            for i in range(K):
                a0, a1 = -1 + 2 * i / K, -1 + 2 * (i + 1) / K
                for j in range(4):
                    f0, f1 = j / 4, (j + 1) / 4
                    q = [P(a0 * hw * (1 - .18 * f0), prof(f0) + lift(a0), s * hd * (1 - f0)), P(a1 * hw * (1 - .18 * f0), prof(f0) + lift(a1), s * hd * (1 - f0)),
                         P(a1 * hw * (1 - .18 * f1), prof(f1) + lift(a1), s * hd * (1 - f1)), P(a0 * hw * (1 - .18 * f1), prof(f1) + lift(a0), s * hd * (1 - f1))]
                    nn = np.cross(np.array(q[1]) - np.array(q[0]), np.array(q[3]) - np.array(q[0]))
                    if nn[1] < 0: q = q[::-1]; nn = -nn
                    v.quad(q, [(0, 0)] * 4, nn, OR if (i + j) % 2 else OR2)
        for i in range(K):
            a0, a1 = -1 + 2 * i / K, -1 + 2 * (i + 1) / K; A, B = P(a0 * hw * .86, y + rh + lift(a0) * 1.5, 0), P(a1 * hw * .86, y + rh + lift(a1) * 1.5, 0)
            mx = [(A[k] + B[k]) / 2 for k in range(3)]; v.box(mx[0], mx[1] + .2, mx[2], math.dist(A, B) + .1, .55, .5, GOLD if i in (0, K - 1) else RED, math.atan2(-ux[1], ux[0]))
        for s in (1, -1):
            q = [P(s * hw * .82, y + .5, -hd * .8), P(s * hw * .82, y + .5, hd * .8), P(s * hw * .82, y + rh, 0)]
            for o in (q, q[::-1]): v.poly(o, [(0, 0)] * 3, np.cross(np.array(o[1]) - o[0], np.array(o[2]) - o[0]), RED, [0, 1, 2])
for p, n in temples:
    if areaP.contains(p.centroid) and not hilly(*p.bounds): temple(p, n)
log('機車', parked, '廟', len(temples))
# 林森公園鳥居
lp = next((p for i, p, t in raw if t.get('name') == '林森公園'), None)
if lp is not None:
    c = lp.representative_point()
    for k, sc in ((0, 1.0), (1, .8)):
        x, z = c.x + k * 9, c.y + 4; v = M(VCOL, x, z); G = lin('#b9b4a8', .05)
        for s in (-1, 1): v.cyl(x + s * 2.6 * sc, 0, z, .28 * sc, 5.2 * sc, G, 10)
        v.box(x, 5.3 * sc, z, 7.6 * sc, .45, .5, G); v.box(x, 4.2 * sc, z, 6.0 * sc, .32, .3, G)

# ---------------------------------------------------------------- 遠景（方向真實、距離壓近）
far = Mesh(); plane = Mesh(); G1 = lin('#4f6b45', 0)
plane.quad([(-9000, -3, 9000), (9000, -3, 9000), (9000, -3, -9000), (-9000, -3, -9000)], [(0, 0)] * 4, (0, 1, 0), lin('#7d7c76', 0))
def hill(f0, f1, R, H, seed, col):      # 山稜有大小起伏，樹林深淺柔和漸變
    n, m = 220, 12
    def pt(a, k):
        t = f0 + (f1 - f0) * a / n; e = max(0, math.sin(math.pi * a / n)) ** .6; q = k / m; s_ = a * 60 / n
        hh = H * e * (.60 + .22 * math.sin(s_ * .5 + seed) + .12 * math.sin(s_ * 1.3 + seed * 2) + .05 * math.sin(s_ * 3.1 + seed + q * 2) + .025 * math.sin(s_ * 7.3 + q * 5))
        r = R + q * 420 + 26 * math.sin(s_ * 2.3 + q * 4) * (1 - q); return (math.sin(t) * r, hh * math.sin(q * math.pi / 2) ** .9 - .5, -math.cos(t) * r)
    G_ = [[pt(i, j) for j in range(m + 1)] for i in range(n + 1)]
    for i in range(n):
        for j in range(m):
            q = [G_[i][j], G_[i + 1][j], G_[i + 1][j + 1], G_[i][j + 1]]; nn = np.cross(np.array(q[1]) - q[0], np.array(q[3]) - q[0])
            if nn[1] < 0: q = q[::-1]; nn = -nn
            far.quad(q, [(0, 0)] * 4, (nn[0], nn[1] + .6 * np.linalg.norm(nn), nn[2]), mul(col, .92 + .10 * math.sin(i * .21 + seed) * math.sin(j * .9 + i * .05) + .10 * hsh(i, j, seed)))
hill(-1.35, 1.15, 2700, 330, 1, lin('#4a6350', 0)); hill(1.9, 2.9, 2900, 210, 5, lin('#4d6652', 0))
def grand(x, y, z, s):   # 圓山大飯店
    R, G, W = lin('#b3261c', .15), lin('#d98a2b', .2), lin('#efe2c8', 0)
    far.box(x, y + 6 * s, z, 124 * s, 14 * s, 44 * s, W); far.box(x, y + 36 * s, z, 104 * s, 48 * s, 32 * s, R)
    for k in range(14): far.box(x + (k - 6.5) * 7.6 * s, y + 36 * s, z + 16.6 * s, 1.5 * s, 48 * s, 1.6 * s, lin('#d8402e', .1))
    for k in range(8): far.box(x, y + (15 + k * 6) * s, z + 16.3 * s, 104 * s, .9 * s, 1.4 * s, lin('#f0c060', .5))
    for hw, hd, yy, rh in ((60, 24, 60, 8), (44, 17, 70, 15)):
        for sg in (1, -1):
            for i in range(10):
                a0, a1 = -1 + i / 5, -1 + (i + 1) / 5
                for f0, f1 in ((0, .35), (.35, .7), (.7, 1)):
                    P = lambda a, f: (x + a * hw * s * (1 - .25 * f), y + (yy + rh * f ** 1.5 + 2.2 * abs(a) ** 4) * s, z + sg * hd * s * (1 - f))
                    q = [P(a0, f0), P(a1, f0), P(a1, f1), P(a0, f1)]; nn = np.cross(np.array(q[1]) - q[0], np.array(q[3]) - q[0])
                    if nn[1] < 0: q = q[::-1]; nn = -nn
                    far.quad(q, [(0, 0)] * 4, nn, G)
        if yy == 60: far.box(x, y + 67 * s, z, 78 * s, 8 * s, 24 * s, R)
far_ = far; far = Mesh(); grand(0, 0, 0, 1.05)
hx, hz, hy_ = -225.0, -2410.0, math.atan2(-.373, .928); he = terr(hx, hz); hm = M(VCOL, hx, hz); hm.append(far, hx, he - .2, hz, hy_); ML(VCOL, hx, hz).append(far, hx, he - .2, hz, hy_)
def hbox(w, d, y0, y1):
    c, n = math.cos(hy_), math.sin(hy_); return ([(hx + a * c + e * n, hz - a * n + e * c) for a, e in ((-w / 2, d / 2), (w / 2, d / 2), (w / 2, -d / 2), (-w / 2, -d / 2))], he + y0, he + y1, '圓山大飯店')
HOTEL = [hbox(130, 46, 0, 13.6), hbox(109, 34, 13.6, 63), hbox(82, 25, 63, 74.5)]
far = Mesh()
def t101(x, z, s):       # 台北 101
    C, C2, E = lin('#5f8f8c', .5), lin('#7fb0aa', .5), lin('#bfe6d8', GLOW)
    def frus(y0, y1, a, b, col):
        for dx, dz in ((0, 1), (1, 0), (0, -1), (-1, 0)):
            t = (dz, -dx); q = [(x + (dx * a + t[0] * -a) * s, y0 * s, z + (dz * a + t[1] * -a) * s), (x + (dx * a + t[0] * a) * s, y0 * s, z + (dz * a + t[1] * a) * s), (x + (dx * b + t[0] * b) * s, y1 * s, z + (dz * b + t[1] * b) * s), (x + (dx * b + t[0] * -b) * s, y1 * s, z + (dz * b + t[1] * -b) * s)]
            nn = np.cross(np.array(q[1]) - q[0], np.array(q[3]) - q[0])
            if nn[0] * dx + nn[2] * dz < 0: q = q[::-1]; nn = -nn
            far.quad(q, [(0, 0)] * 4, nn, col)
    frus(0, 110, 31, 22, C)
    for k in range(8): y = 110 + k * 34; frus(y, y + 33, 20.5, 26, C if k % 2 else C2); frus(y + 32.6, y + 33.8, 26.4, 26.4, E)
    frus(382, 410, 17, 15, C2); frus(410, 440, 11, 9, C); frus(440, 508, 2.4, .8, lin('#d9e2e0', .5))
t101(0, 0, 1.0); T101 = far; far = Mesh()
def wheel(x, y, z, s):   # 美麗華摩天輪
    w = lin('#e9eef2', .3); n = 32
    for i in range(n):
        a = (i + .5) / n * 2 * math.pi; L = 2 * math.pi * 35 / n * 1.05
        cx, cy = math.cos(a) * 35 * s, math.sin(a) * 35 * s; c_, s_ = math.cos(a + math.pi / 2), math.sin(a + math.pi / 2)
        q = [(x + cx + (-L / 2 * c_ + s_ * t) * s, y + cy + (-L / 2 * s_ - c_ * t) * s, z) for t in (-.8, .8)] + [(x + cx + (L / 2 * c_ + s_ * t) * s, y + cy + (L / 2 * s_ - c_ * t) * s, z) for t in (.8, -.8)]
        for o, N in ((q, (0, 0, 1)), (q[::-1], (0, 0, -1))):
            if (np.cross(np.array(o[1]) - o[0], np.array(o[2]) - o[0])[2] > 0) != (N[2] > 0): o = o[::-1]
            far.quad(o, [(0, 0)] * 4, N, lin('#ff8fb4', GLOW) if i % 2 else lin('#9fd8ff', GLOW))
        far.box(x + math.cos(a) * 37.5 * s, y + math.sin(a) * 37.5 * s, z, 3 * s, 3.4 * s, 3 * s, lin(['#e14b4b', '#f2b632', '#3fa36b', '#3b78c9'][i % 4], .3))
    for sg in (-1, 1): far.box(x + sg * 9 * s, y - 18 * s, z, 2 * s, 42 * s, 2 * s, w)
wn = next(nodes[k] for k, t in ntags.items() if t.get('attraction') == 'big_wheel' and '美麗華' in t.get('name', ''))
wheel(0, 0, 0, 1.0); W_ = far; far = far_
for m in (M(VCOL, *wn), ML(VCOL, *wn)): m.append(W_, wn[0], 62, wn[1], 0)
log('地標', wn)

# ---------------------------------------------------------------- 輸出網格
# 每個網格：>BB 材質 種類, 2h 區塊, 6f 範圍, 4f UV 範圍, 2I 頂點數 索引數，接著各欄位分開存差值（壓縮後小很多）
def planes(a, n):
    """整數欄位 → 差值 → 依位元組拆成平面"""
    d = np.diff(a.astype(np.int64), prepend=0) & ((1 << (8 * n)) - 1)
    return b''.join(((d >> (8 * k)) & 255).astype(np.uint8).tobytes() for k in range(n))
stat = {}
def enc(mat, kind, ti, tj, ms):
    if not isinstance(ms, list): ms = [ms]
    V, I, o = [], [], 0
    for m in ms:
        v, i_ = m if isinstance(m, tuple) else m.np()
        if len(i_): V.append(v); I.append(i_.astype(np.int64) + o); o += len(v)
    if not V: return b''
    v, i_ = np.vstack(V), np.concatenate(I)
    if mat != SIGN: v[:, 7:9] -= np.floor(v[:, 7:9].min(0))
    lo, hi = v[:, :3].min(0), v[:, :3].max(0); ul, uh = v[:, 7:9].min(0), v[:, 7:9].max(0)
    out = [struct.pack('>BBhh6f4fII', mat, kind, ti, tj, *lo, *hi, *ul, *uh, len(v), len(i_))]
    for c, (l, h) in zip((0, 1, 2, 7, 8), (*zip(lo, hi), *zip(ul, uh))): out.append(planes(np.round((v[:, c] - l) / max(h - l, 1e-9) * 65535), 2))
    for c in range(3, 7): out.append(planes(v[:, c], 2))
    for c in range(9, 13): out.append(planes(v[:, c], 1))
    out.append(planes(i_, 4))
    s_ = stat.setdefault((mat, kind), [0, 0, 0]); s_[0] += 1; s_[1] += len(i_) // 3; s_[2] += len(v) * 32 + len(i_) * 4
    return b''.join(out)
def gather(own, parts):
    g = {k: [m] for k, m in own.items()}
    for p_ in parts:
        for k, m in p_.items(): g.setdefault(k, []).append(m)
    return g
for f in os.listdir(OUT):
    if re.fullmatch(r'(t_-?\d+_-?\d+|lod|world|city)\.bin', f): os.remove(OUT + '/' + f)
tf = {}
for (mat, i, j, near), ms in sorted(gather(meshes, PARTS).items()):
    b_ = enc(mat, int(near), i // 2, j // 2, ms)
    if b_: tf.setdefault((i // 2, j // 2), []).append(b_)
for (i, j), bs in tf.items(): open(OUT + f'/t_{i}_{j}.bin', 'wb').write(struct.pack('>I', len(bs)) + b''.join(bs))
bs = [enc(mat, 6, i, j, ms) for (mat, i, j), ms in sorted(gather(LOD, LPARTS).items())] + [enc(VCOL, 2, 0, 0, plane), enc(VCOL, 3, 0, 0, far), enc(VCOL, 5, 0, 0, T101), enc(VCOL, 4, 0, 0, proto)]
bs = [b_ for b_ in bs if b_]; open(OUT + '/lod.bin', 'wb').write(struct.pack('>I', len(bs)) + b''.join(bs))

# ---------------------------------------------------------------- 輸出邏輯
names = ['']; nmi = {'': 0}
def nm(s):
    if s not in nmi: nmi[s] = len(names); names.append(s)
    return nmi[s]
W = []
def w(f, *a): W.append(struct.pack('>' + f, *a))
sol = [(b['arc'][3], 0.0, ARC_H, nm(b['name'])) for b in blds if 'arc' in b] + FENCES + BOXES + [(b['q'], ARC_H, b['h'], nm(b['name'])) for b in blds if 'arc' in b] + [(b['q'], b['base'] + b['e'] - (4 if b['e'] and not b['base'] else 0), b['h'] + b['e'], nm(b['name'])) for b in blds if b['det'] and 'arc' not in b] + [(list(r.exterior.coords)[:-1], y0, y1, 0) for r, y0, y1, *_ in extras] + [(q, y0, y1, nm(k)) for q, y0, y1, k in decks] + [(q, y0, y1, nm(k)) for q, y0, y1, k in HOTEL]
w('I', len(sol))
for q, y0, y1, k in sol:
    a = sum(q[i][0] * q[(i + 1) % len(q)][1] - q[(i + 1) % len(q)][0] * q[i][1] for i in range(len(q)))
    if a < 0: q = q[::-1]
    w('ffHH', y0, y1, k, len(q)); [w('ff', *p) for p in q]
# 車道網
E, NI = [], {}
def ni(n, y):
    k = (n, round(y)); return NI.setdefault(k, (len(NI), nodes[n][0], nodes[n][1], y + terr(*nodes[n])))[0]
for r in roads:
    if r['c'] in ('service', 'pedestrian', 'busway', 'rail'): continue
    for (n0, y0), (n1, y1) in zip(zip(r['n'], r['y']), zip(r['n'][1:], r['y'][1:])):
        if inside(*nodes[n0], 20) and inside(*nodes[n1], 20) and math.dist(nodes[n0], nodes[n1]) > .3:
            E.append((ni(n0, y0), ni(n1, y1), r['w'], {'primary': 3, 'secondary': 3, 'primary_link': 2, 'secondary_link': 2, 'tertiary': 2, 'trunk': 4, 'trunk_link': 4, 'motorway': 4, 'motorway_link': 4}.get(r['c'], 1), r['one'], nm(r['name'])))
w('I', len(NI)); [w('fff', *v[1:]) for v in NI.values()]
w('I', len(E)); [w('IIfBBH', *e) for e in E]
# 行人路徑
walks = []; roadWalk = prep(unary_union([roadU.buffer(-.1)] + [LineString([a, b]).buffer(r['w'] / 2) for r in roads for a, b, ya, yb in zip(r['p'], r['p'][1:], r['y'], r['y'][1:]) if min(ya, yb) < 2.5 and max(ya, yb) > 0 and math.dist(a, b) > .01]))      # 行人路線碰到任何車道就切斷
for r in ground:
    if r['c'] in ('service', 'busway') or r['c'] in HW or not areaP.intersects(LineString(r['p'])): continue
    o = r['w'] / 2 + (1.9 if r['c'] in ('primary', 'secondary', 'tertiary') else .2)
    for s in (-1, 1):
        D = densify(r['p'], r['y'], 3.0); run = []; roads_ = roadWalk
        for a, b in zip(D, D[1:]):
            q = offs(a[:2], b[:2], s * o)[0]
            ok = inside(*q, -12) and not roads_.contains(Point(q)) and not waterP.contains(Point(q)) and free(*q, .35) and (not run or math.dist(run[-1], q) < 6)
            if ok: run.append(q)
            if not ok or b is D[-1]:
                if len(run) > 4: walks += [(run[i], run[min(len(run) - 1, i + 8)]) for i in range(0, len(run) - 4, 8)]
                run = []
walks = [x for x in walks if LineString(x).length > 8 and not roadWalk.intersects(LineString(x)) and not any(LineString(x).distance(Point(p)) < 1.7 for q, *_ in BOXES for p in q if abs(p[0] - x[0][0]) < 40 and abs(p[1] - x[0][1]) < 40) and not any(blds[j]['p'].intersects(LineString(x)) for j in btree.query(LineString(x)))]
w('I', len(walks)); [w('ffff', *a, *b) for a, b in walks]
w('I', len(trees)); [w('fff', *t) for t in trees]
# 光環：大馬路上空
ring, rc_ = [], {}
for r in big:
    for x, z, a in along(r, 60, 0):
        k = (int(x // 70), int(z // 70))
        if inside(x, z, -130) and all(math.dist((x, z), q[:2]) > 70 for i in (-1, 0, 1) for j in (-1, 0, 1) for q in rc_.get((k[0] + i, k[1] + j), ())): rc_.setdefault(k, []).append((x, z)); ring.append((x, z, a))
w('I', len(ring)); [w('fff', *q) for q in ring]
w('I', len(names))
for s in names: b = s.encode(); w('H', len(b)); W.append(b)
# 地形高度（公寸）與活動範圍：0 界外 1 界內 2 水面
w('ffIIf', GX0, GZ0, GNX, GNZ, GS); W.append(np.round(TER * 10).astype('>i2').tobytes())
from shapely import contains_xy
x0, z0, x1, z1 = PLAY.bounds; MS = 4.0; x0 -= 16; z0 -= 16; nx, nz = int((x1 - x0) // MS) + 3, int((z1 - z0) // MS) + 3
X, Z = np.meshgrid(x0 + (np.arange(nx) + .5) * MS, z0 + (np.arange(nz) + .5) * MS)
mk = contains_xy(PLAY, X, Z).astype(np.uint8); mk[contains_xy(water, X, Z) & (mk > 0)] = 2
w('ffIIf', x0, z0, nx, nz, MS); W.append(mk.tobytes())
open(OUT + '/world.bin', 'wb').write(b''.join(W))
log('壞邊', BAD[0], '碰撞體', len(sol), '加蓋', len(extras), '高架段', len(decks), '路段', len(E), '步道', len(walks), '光環', len(ring))
for k, v in sorted(stat.items()): print(k, v[0], '個', v[1], '三角形', v[2] >> 10, 'KB')
sz = {f: os.path.getsize(OUT + '/' + f) for f in os.listdir(OUT)}; print(len(sz), '檔', sum(sz.values()) >> 20, 'MB', '壓縮後', sum(len(zlib.compress(open(OUT + '/' + f, 'rb').read(), 6)) for f in sz) >> 20, 'MB; 最大', sorted(((v >> 10, k) for k, v in sz.items()), reverse=True)[:5])
