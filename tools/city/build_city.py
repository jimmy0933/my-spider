"""把 OpenStreetMap 的台北市中山區轉成遊戲城市。
用法: python3 build_city.py <放 *.xml 的資料夾> <輸出資料夾 assets/city>
座標: x=東, z=南 (公尺), 原點在 LAT0/LON0。輸出:
  world.bin  邏輯資料（建築輪廓、道路網、人行道、名稱、光環點）
  city.bin   已分塊合併好的網格（位置、切線四元數、UV、顏色）
"""
import sys, glob, math, struct, random, zlib
import xml.etree.ElementTree as ET
import numpy as np, mapbox_earcut as earcut
from shapely.geometry import Polygon, MultiPolygon, LineString, Point, box
from shapely.ops import unary_union, linemerge, polygonize
from shapely.strtree import STRtree
from shapely import affinity

SRC, OUT = sys.argv[1], sys.argv[2]
LAT0, LON0, HALF, CHUNK = 25.0568, 121.5285, 720.0, 240.0
KX, KZ = math.cos(math.radians(LAT0)) * 111320.0, 110760.0
rng = random.Random(1040)
def hsh(*a): return (zlib.crc32(repr(a).encode()) % 100000) / 100000.0

# ---------------------------------------------------------------- 讀 OSM
nodes, ntags, ways, rels = {}, {}, {}, {}
for f in sorted(glob.glob(SRC + '/*.xml')):
    for e in ET.parse(f).getroot():
        t = {k.get('k'): k.get('v') for k in e.findall('tag')}
        if e.tag == 'node':
            nodes[e.get('id')] = ((float(e.get('lon')) - LON0) * KX, -(float(e.get('lat')) - LAT0) * KZ)
            if t: ntags[e.get('id')] = t
        elif e.tag == 'way': ways[e.get('id')] = ([n.get('ref') for n in e.findall('nd')], t)
        elif e.tag == 'relation':
            rels[e.get('id')] = ([(m.get('type'), m.get('ref'), m.get('role')) for m in e.findall('member')], t)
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
area = box(-HALF, -HALF, HALF, HALF)

# ---------------------------------------------------------------- 道路
WID = dict(trunk=3.5, trunk_link=3.5, primary=3.4, secondary=3.3, tertiary=3.2, tertiary_link=3.2, residential=3.0, unclassified=3.0,
           living_street=3.0, service=2.2, busway=3.4, pedestrian=4.0)
LANES = dict(trunk=2, trunk_link=1, primary=4, secondary=3, tertiary=2, tertiary_link=1, residential=2, unclassified=2, living_street=1, service=2, busway=1, pedestrian=1)
roads = []
for w, (n, t) in ways.items():
    c = t.get('highway')
    if c not in WID or t.get('tunnel') or t.get('area') == 'yes' or num(t.get('layer')) < 0: continue
    q = [x for x in n if x in nodes]
    if len(q) < 2: continue
    ln = int(num(t.get('lanes'))) or LANES[c]
    one = t.get('oneway') in ('yes', '1', 'true') or c in ('trunk', 'trunk_link')
    if t.get('oneway') == '-1': q = q[::-1]; one = True
    if c == 'residential' and not t.get('lanes') and not one: ln = 2
    roads.append(dict(id=w, n=q, c=c, w=max(3.6 if c == 'service' else 5.0, ln * WID[c] + (1.2 if c in ('primary', 'secondary') else 0.4)),
                      ln=ln, one=one, br=bool(t.get('bridge')) and c in ('trunk', 'trunk_link'), name=t.get('name', '')))
DECK = 8.4
touch = {}
for r in roads:
    for i, n in enumerate(r['n']): touch.setdefault(n, []).append(r)
def elev(r):  # 高架路每個節點的高度；與平面道路相接處降到地面
    L = [0.0]; P = [nodes[n] for n in r['n']]
    for a, b in zip(P, P[1:]): L.append(L[-1] + math.dist(a, b))
    if not r['br']: 
        return [0.0] * len(P)
    def end(n): return 0.0 if any(not x['br'] for x in touch[n]) else DECK
    a, b = end(r['n'][0]), end(r['n'][-1])
    if a == b == DECK or a == b: return [DECK if a == DECK else min(DECK, 0.09 * min(s, L[-1] - s)) for s in L]
    return [min(DECK, (s if a == 0 else L[-1] - s) * DECK / max(40.0, min(L[-1], 120.0))) for s in L]
def densify(P, Y, step):
    out = [(P[0][0], P[0][1], Y[0])]
    for (a, ya), (b, yb) in zip(zip(P, Y), zip(P[1:], Y[1:])):
        k = max(1, int(math.dist(a, b) / step))
        for i in range(1, k + 1): f = i / k; out.append((a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, ya + (yb - ya) * f))
    return out
for r in roads: r['p'] = [nodes[n] for n in r['n']]; r['y'] = elev(r)
ground = [r for r in roads if not r['br']]
big = [r for r in ground if r['c'] in ('primary', 'secondary', 'tertiary')]
def cls(c): return LineString(c)
roadU = unary_union([LineString(r['p']).buffer(r['w'] / 2, cap_style=1, join_style=1, quad_segs=3) for r in ground if r['c'] not in ('service', 'pedestrian')]).intersection(area.buffer(30))
laneU = unary_union([LineString(r['p']).buffer(r['w'] / 2, cap_style=2, quad_segs=2) for r in ground if r['c'] == 'service']).intersection(area.buffer(30)).difference(roadU)
bigU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + 4.2, quad_segs=3) for r in big])
midU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + 1.5, quad_segs=3) for r in ground if r['c'] in ('residential', 'unclassified')])
walkU = unary_union([bigU, midU]).intersection(area.buffer(30)).difference(roadU)

# ---------------------------------------------------------------- 建築
raw = [(i, p, t) for i, p, t in polys() if p is not None]
parts = [(p, t) for i, p, t in raw if 'building:part' in t]
ptree = STRtree([p for p, t in parts])
OVERRIDE = {'台北晶華酒店': 76, '台北捷運行政大樓': 62, '國際聯合大樓': 48, '長榮海運': 50, '行天宮': 11, '台北新福宮': 12}
mainl = STRtree([LineString(r['p']) for r in big])
def near_big(p): return p.distance(mainl.geometries[mainl.nearest(p)])
blds = []
def add_b(p, h, base, kind, name):
    p = clean(p.simplify(0.35))
    if p is None or p.area < 14 or h - base < 2.2: return
    p = Polygon(p.exterior.coords)
    c = p.representative_point()
    if abs(c.x) > HALF - 6 or abs(c.y) > HALF - 6: return
    q = list(p.exterior.coords)[:-1]
    if not Polygon(q).exterior.is_ccw: q = q[::-1]   # 統一方向，使外側法線 = (dz, -dx)
    blds.append(dict(p=Polygon(q), q=q, h=float(h), base=float(base), kind=kind, name=name, id=len(blds), d=near_big(p)))
def est(p, t, d):
    k = t.get('building', 'yes'); n = t.get('name', '')
    for key, v in OVERRIDE.items():
        if n == key: return v
    h = num(t.get('height')); lv = num(t.get('building:levels'))
    if h: return h
    if lv: return lv * 3.35 + 0.8
    a = p.area; u = hsh('h', round(p.centroid.x), round(p.centroid.y))
    if k in ('temple', 'church'): return 9 + 4 * u
    if k in ('school',): return 14.5
    if k in ('shed', 'outbuilding', 'service', 'parking'): return 4.5
    if k == 'house': return 3.35 * (2 + int(u * 3)) + .8
    if k in ('office', 'commercial', 'hotel') : return 3.5 * (7 + int(u * 8)) if d < 30 else 3.5 * (5 + int(u * 5))
    if d < 26 and a > 260: return 3.35 * (8 + int(u * 7)) + .8
    if d < 26: return 3.35 * (5 + int(u * 5)) + .8
    return 3.35 * (4 + int(u * 2)) + .8 if a < 700 else 3.35 * (6 + int(u * 6)) + .8
temples = []
for i, p, t in raw:
    k = t.get('building')
    if not k or k in ('roof', 'construction', 'no') or num(t.get('layer')) < 0 or t.get('location') == 'underground': continue
    if not p.centroid.within(area): continue
    n = t.get('name', '')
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
# 建築不可擋在高架路上
deckU = unary_union([LineString(r['p']).buffer(r['w'] / 2 + .6) for r in roads if r['br']])
blds = [b for b in blds if b['p'].intersection(deckU).area < 6 or b['h'] < DECK - 2]
for i, b in enumerate(blds): b['id'] = i
btree = STRtree([b['p'] for b in blds])
def free(x, z, r=0.0):
    g = Point(x, z).buffer(r) if r else Point(x, z)
    return not any(blds[j]['p'].intersects(g) for j in btree.query(g))

# ---------------------------------------------------------------- 網格
class Mesh:
    def __init__(s): s.v = []; s.i = []; s.n = 0
    def quad(s, P, UV, N, col, T=None):  # P 由外面看逆時針
        s.poly(P, UV, N, col, [0, 1, 2, 0, 2, 3], T)
    def poly(s, P, UV, N, col, idx, T=None):
        N = np.array(N, float); N /= np.linalg.norm(N) or 1
        if T is None:
            a, b, c = (np.array(P[k], float) for k in (0, 1, 2)); T = b - a
        T = np.array(T, float); T -= N * T.dot(N); L = np.linalg.norm(T); T = T / L if L > 1e-6 else np.array([1., 0, 0])
        q = tangent_quat(T, N)
        c = tuple(int(max(0, min(255, round(x * 255)))) for x in col)
        for p, uv in zip(P, UV): s.v.append((*p, *q, *uv, *c))
        s.i += [s.n + k for k in idx]; s.n += len(P)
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
def tangent_quat(T, N):
    """與 filament::math::packTangentFrame 相同的編碼 (w 恆正或以符號表示手性，這裡都是右手系)。"""
    B = np.cross(N, T); M = np.array([T, B, N]).T; tr = M.trace()
    if tr > 0: S = math.sqrt(tr + 1) * 2; q = [(M[2, 1] - M[1, 2]) / S, (M[0, 2] - M[2, 0]) / S, (M[1, 0] - M[0, 1]) / S, S / 4]
    elif M[0, 0] > M[1, 1] and M[0, 0] > M[2, 2]: S = math.sqrt(1 + M[0, 0] - M[1, 1] - M[2, 2]) * 2; q = [S / 4, (M[0, 1] + M[1, 0]) / S, (M[0, 2] + M[2, 0]) / S, (M[2, 1] - M[1, 2]) / S]
    elif M[1, 1] > M[2, 2]: S = math.sqrt(1 + M[1, 1] - M[0, 0] - M[2, 2]) * 2; q = [(M[0, 1] + M[1, 0]) / S, S / 4, (M[1, 2] + M[2, 1]) / S, (M[0, 2] - M[2, 0]) / S]
    else: S = math.sqrt(1 + M[2, 2] - M[0, 0] - M[1, 1]) * 2; q = [(M[0, 2] + M[2, 0]) / S, (M[1, 2] + M[2, 1]) / S, S / 4, (M[1, 0] - M[0, 1]) / S]
    q = np.array(q) / np.linalg.norm(q)
    if q[3] < 0: q = -q
    if q[3] < 1 / 32767: q[3] = 1 / 32767; q[:3] *= math.sqrt(1 - q[3] ** 2)
    return tuple(int(round(v * 32767)) for v in q)
meshes = {}
def M(mat, x=0, z=0, near=False):  # near=True 只在靠近時顯示的細節
    k = (mat, int(math.floor(x / CHUNK)), int(math.floor(z / CHUNK)), near); return meshes.setdefault(k, Mesh())
def lin(h, a=0.0):
    h = h.lstrip('#'); return tuple((int(h[i:i + 2], 16) / 255) ** 2.2 for i in (0, 2, 4)) + (a,)
def mul(c, k): return (c[0] * k, c[1] * k, c[2] * k, c[3])

# 材質代號（與 CityAssets.java 一致）
F_APT, F_BALC, F_TOWER, F_OFFICE, F_GLASS, F_HOTEL, F_SHOP, F_BLANK, VCOL, GROUND, SIGN = range(11)
MATTE, GLOSS, GLOW = 0.0, 0.5, 1.0     # 頂點 alpha 的意義
TILES = [lin(c, 0) for c in ('#f3ead8', '#e6dccb', '#efe6dd', '#d9cfc2', '#e9d8c8', '#dfe3e0', '#cfc6b8', '#ead9d0', '#c9b8a6', '#dcd3c0')]
DARKT = [lin(c, 0) for c in ('#b98d72', '#a9826b', '#c7a98c', '#9c8878', '#d3bfa6', '#b5a697', '#e0d3bf', '#c2947c')]
def tri(p):
    R = [np.array(r.coords)[:-1] for r in [p.exterior, *p.interiors]]; v = np.vstack(R); ends = np.cumsum([len(r) for r in R]).astype(np.uint32)
    return v, earcut.triangulate_float64(v, ends).reshape(-1, 3)
def flat(mat, p, y, col, near=False, uv=1 / 4.0):
    for g in getattr(p, 'geoms', [p]):
        if not isinstance(g, Polygon) or g.area < .05: continue
        v, T = tri(g); idx = []
        for a, b, c in T:  # 朝上
            s = (v[b][0] - v[a][0]) * (v[c][1] - v[a][1]) - (v[b][1] - v[a][1]) * (v[c][0] - v[a][0])
            idx += [int(a), int(c), int(b)] if s > 0 else [int(a), int(b), int(c)]
        c = g.centroid
        M(mat, c.x, c.y, near).poly([(x, y, z) for x, z in v], [(x * uv, z * uv) for x, z in v], (0, 1, 0), col, idx, (1, 0, 0))
def chunked(mat, geom, y, col):
    n = int(math.ceil((HALF + 30) / CHUNK))
    for i in range(-n, n):
        for j in range(-n, n):
            g = geom.intersection(box(i * CHUNK, j * CHUNK, (i + 1) * CHUNK, (j + 1) * CHUNK))
            if not g.is_empty: flat(mat, g, y, col)

# 地面
parks = unary_union([p.buffer(0) for i, p, t in raw if t.get('leisure') in ('park', 'garden') or t.get('landuse') == 'grass' or t.get('natural') == 'wood']).intersection(area).difference(roadU)
pitch = unary_union([p.buffer(0) for i, p, t in raw if t.get('leisure') == 'pitch']).intersection(area).difference(roadU)
pitch = pitch.difference(walkU).difference(laneU); parks = parks.difference(unary_union([walkU, laneU, pitch])); walkU = walkU.difference(laneU)
base = box(-HALF - 30, -HALF - 30, HALF + 30, HALF + 30).difference(unary_union([roadU, walkU, laneU, parks, pitch]))
chunked(GROUND, base, 0, lin('#8d8a84', .1)); chunked(GROUND, laneU, 0, lin('#5f6063', .2)); chunked(GROUND, parks, 0, lin('#56703c', 0)); chunked(GROUND, pitch, 0, lin('#a5533c', .1))
chunked(GROUND, walkU, 0, lin('#b4aba0', .15)); chunked(GROUND, roadU, 0, lin('#46484c', .3))
WHITE, YEL = lin('#f2f2ec', .25), lin('#f4bd2a', .25)
def strip(a, b, w, y, col, mat=GROUND):
    dx, dz = b[0] - a[0], b[1] - a[1]; L = math.hypot(dx, dz)
    if L < .05: return
    nx, nz = -dz / L * w / 2, dx / L * w / 2
    ya, yb = (y if isinstance(y, tuple) else (y, y))
    M(mat, a[0], a[1], not isinstance(y, tuple)).quad([(a[0] + nx, ya, a[1] + nz), (b[0] + nx, yb, b[1] + nz), (b[0] - nx, yb, b[1] - nz), (a[0] - nx, ya, a[1] - nz)], [(0, 0), (L / 4, 0), (L / 4, w / 4), (0, w / 4)], (0, 1, 0), col)
def inside(x, z, m=0): return abs(x) < HALF + m and abs(z) < HALF + m
deg = {}
for r in ground:
    if r['c'] in ('service', 'pedestrian'): continue
    for k, n in enumerate(r['n']): deg[n] = deg.get(n, 0) + (1 if k in (0, len(r['n']) - 1) else 2)
junc = [Point(nodes[n]) for n, d in deg.items() if d > 2]; jt = STRtree(junc)
def jd(x, z): return Point(x, z).distance(junc[jt.nearest(Point(x, z))])
def offs(a, b, o): L = math.dist(a, b) or 1; nx, nz = -(b[1] - a[1]) / L * o, (b[0] - a[0]) / L * o; return (a[0] + nx, a[1] + nz), (b[0] + nx, b[1] + nz)
for r in ground:
    if r['c'] not in ('primary', 'secondary', 'tertiary', 'residential') or (r['c'] == 'residential' and (r['one'] or r['w'] < 6)): continue
    D = densify(r['p'], r['y'], 7.0); clear = r['w'] * .5 + 5
    for k, (a, b) in enumerate(zip(D, D[1:])):
        a, b = a[:2], b[:2]; mx, mz = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        if not inside(mx, mz) or jd(mx, mz) < clear: continue
        if not r['one']:
            if r['c'] == 'residential':
                if k % 2 == 0: strip(a, b, .13, .035, YEL)
            else:
                for o in (-.14, .14): strip(*offs(a, b, o), .11, .035, YEL)
        lanes = max(1, round((r['w'] - .8) / 3.2))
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
for g in getattr(base, 'geoms', [base]):
    lot = g.difference(unary_union([b['p'] for b in [blds[j] for j in btree.query(g)]]).buffer(1.2)).buffer(-2.0) if len(btree.query(g)) else g.buffer(-2.0)
    for q in getattr(lot, 'geoms', [lot]):
        if not isinstance(q, Polygon) or q.area < 330: continue
        mr = q.minimum_rotated_rectangle; e = [np.array(c) for c in list(mr.exterior.coords)[:4]]
        if np.linalg.norm(e[1] - e[0]) < np.linalg.norm(e[2] - e[1]): e = e[1:] + e[:1]
        u_ = e[1] - e[0]; Lu = np.linalg.norm(u_); u_ /= Lu; v_ = e[2] - e[1]; Lv = np.linalg.norm(v_); v_ /= Lv
        for iv in range(int(Lv // 16)):
            for iu in range(int(Lu // 2.6)):
                for o in (0, 5.2):
                    A_ = e[0] + u_ * (iu * 2.6 + .6) + v_ * (iv * 16 + 2 + o); B_ = A_ + v_ * 4.8
                    if q.contains(LineString([A_, B_])) and inside(*A_): strip(A_, B_, .1, .035, WHITE)

# 高架道路
CONC, CONC2 = lin('#a9a7a1', 0), lin('#8c8a85', 0); decks = []
for r in roads:
    if not r['br']: continue
    D = densify(r['p'], r['y'], 14.0); w = r['w'] + 1.0; run = 0
    for (x0, z0, y0), (x1, z1, y1) in zip(D, D[1:]):
        mx, mz = (x0 + x1) / 2, (z0 + z1) / 2; L = math.dist((x0, z0), (x1, z1))
        if not inside(mx, mz, 20) or L < .1: continue
        ux, uz = (x1 - x0) / L, (z1 - z0) / L; x0, z0, x1, z1 = x0 - ux * .15, z0 - uz * .15, x1 + ux * .15, z1 + uz * .15
        nx, nz = -uz * w / 2, ux * w / 2; c = M(VCOL, mx, mz); th = 1.3
        A, B, C_, E = (x0 + nx, z0 + nz), (x1 + nx, z1 + nz), (x1 - nx, z1 - nz), (x0 - nx, z0 - nz)
        strip((x0, z0), (x1, z1), w, (y0 + .02, y1 + .02), lin('#55575b', .25))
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
            decks.append(([A, B, C_, E], ym - th, ym))
            if run > 27:
                run = 0
                if 1:
                    yaw = math.atan2(-uz, ux)
                    c.box(mx, (ym - th) / 2, mz, 1.5, ym - th, min(2.4, w * .4), CONC2, yaw, False); c.box(mx, ym - th - .5, mz, 1.9, 1.0, w * .86, CONC, yaw, True)
        elif ym > .6: c.box(mx, (ym - th) / 2 if ym > th else ym / 2, mz, L, max(.1, ym), w * .96, CONC2, math.atan2(-uz, ux), False)

# 建築外牆
roadEdge = STRtree([LineString(r['p']) for r in ground if r['c'] != 'service']); redg = [r for r in ground if r['c'] != 'service']
signs, extras, lamps, trees, BAD = [], [], [], [], [0]
def style(b):
    u = hsh('s', b['id']); h = b['h'] - b['base']; k = b['kind']
    if k == 'hotel' or '酒店' in b['name'] or '飯店' in b['name']: return F_HOTEL
    if k in ('office',): return F_GLASS if u < .45 else F_OFFICE
    if k in ('commercial', 'retail', 'transportation', 'hospital', 'school', 'industrial'): return F_OFFICE if h < 24 or u < .6 else F_GLASS
    if h < 12: return F_APT
    if h < 24: return F_APT if u < .55 else F_BALC
    if b['d'] < 25 and u < .30: return F_OFFICE if u < .2 else F_GLASS
    return F_TOWER if u < .72 else F_BALC
FH = {F_APT: 3.35, F_BALC: 3.35, F_TOWER: 3.35, F_OFFICE: 3.7, F_GLASS: 3.9, F_HOTEL: 3.5}
SHED = [lin(c, .2) for c in ('#4f8f6a', '#3f7fa3', '#9a4b3c', '#a9adaa', '#6fa08a', '#c7ccc8')]
for b in blds:
    st = b['st'] = style(b); p, q, h, base = b['p'], b['q'], b['h'], b['base']; i = b['id']
    pal = DARKT if st == F_TOWER else TILES; tc = pal[int(hsh('c', i) * len(pal))]
    if st == F_GLASS: tc = [lin('#ffffff'), lin('#dfeef2'), lin('#e9e3d6'), lin('#cfdde6')][int(hsh('c', i) * 4)]
    if b['kind'] == 'temple': tc = lin('#c9503a')
    seed = hsh('seed', i); tc = (tc[0], tc[1], tc[2], seed)
    shop0 = base == 0 and b['kind'] not in ('temple', 'school', 'church') and h > 7.5
    n = len(q)
    for a, c in zip(q, q[1:] + q[:1]):
        L = math.dist(a, c)
        if L < .15: continue
        N = (c[1] - a[1], 0, -(c[0] - a[0])); nl = L; ox, oz = N[0] / nl, N[2] / nl
        m = ((a[0] + c[0]) / 2, (a[1] + c[1]) / 2)
        if p.contains(Point(m[0] + ox * .05, m[1] + oz * .05)): BAD[0] += 1; continue
        probe = Point(m[0] + ox * 1.2, m[1] + oz * 1.2); nb = [blds[j] for j in btree.query(probe) if blds[j] is not b and blds[j]['p'].contains(probe) and blds[j]['base'] <= base]
        hid = max([o['h'] for o in nb], default=0)
        if hid >= h - .2: continue                       # 被鄰棟完全擋住的牆不畫
        y0 = max(base, hid - .5) if hid else base
        ri = roadEdge.nearest(probe); rd = redg[ri]; dist = probe.distance(roadEdge.geometries[ri]) - rd['w'] / 2
        face = dist < 11 and not hid
        gf = 4.0 if (face and shop0 and L > 2.6) else 0.0
        mt = st if not hid else F_BLANK
        if L < 2.4 and st in (F_APT, F_BALC, F_TOWER, F_HOTEL): mt = F_BLANK
        if b['kind'] == 'temple': mt = F_BLANK
        def wall(mat, ya, yb, u0, u1, va, vb, col):
            M(mat, *m).quad([(c[0], ya, c[1]), (a[0], ya, a[1]), (a[0], yb, a[1]), (c[0], yb, c[1])], [(u0, va), (u1, va), (u1, vb), (u0, vb)], N, col)
        if gf: wall(F_SHOP, 0, gf, 0, max(1, round(L / 4.0)) / 4, 1, 0, tc)
        ya = max(y0, gf)
        if mt == F_BLANK: wall(F_BLANK, ya, h, 0, L / 12, (h - ya) / 12, 0, tc)
        else:
            fl = max(1, round((h - ya) / FH[st])); bays = max(1, round(L / 3.2)); off = int(hsh('o', i) * 4) / 4
            wall(mt, ya, h, off, off + bays / 4, fl / 4, 0, tc)
        # 女兒牆與樓層線腳
        if L > 1.2: M(VCOL, *m).quad([(a[0], h, a[1]), (c[0], h, c[1]), (c[0], h + .9, c[1]), (a[0], h + .9, a[1])], [(0, 0)] * 4, (-N[0], 0, -N[2]), mul(tc[:3] + (0,), .8))
        if L > 1.2: wall(F_BLANK, h, h + .9, 0, L / 12, .08, 0, tc)
        # 招牌、冷氣、陽台
        if gf and L > 3.5 and dist < 9 and b['kind'] not in ('hospital',):
            M(VCOL, *m, True).quad([(c[0] + ox * 1.1, 3.35, c[1] + oz * 1.1), (a[0] + ox * 1.1, 3.35, a[1] + oz * 1.1), (a[0], 3.95, a[1]), (c[0], 3.95, c[1])], [(0, 0)] * 4, (ox, 1.8, oz), lin(['#b6392f', '#2c7a5b', '#33589a', '#d9d4c8', '#e0892b', '#6b6e74'][int(hsh('aw', i, round(m[0])) * 6)], .2))
            k = int(L / 5.5) + 1
            for s in range(k):
                hs = hsh('sg', i, s, round(m[0]))
                if hs > .62: continue
                f = (s + .5) / k; x, z = a[0] + (c[0] - a[0]) * f, a[1] + (c[1] - a[1]) * f
                top = min(h - .5, 5.2 + hs * 14); sh = min(4.6, top - 4.2)
                if sh > 1.6: signs.append((x, z, ox, oz, top - sh / 2, sh, int(hsh('sk', i, s, round(z)) * 24)))
    # 屋頂
    rc = mul([lin('#9fa09b'), lin('#a3937f'), lin('#8fa08c'), lin('#b0aca4')][int(hsh('r', i) * 4)], 1); flat(GROUND, p, h + .02, (rc[0], rc[1], rc[2], .05))
    ar = p.area; rp = p.representative_point()
    if b['kind'] in ('temple',): continue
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
        if pts_ and h < 30 and ar > 90 and hsh('shed', i) < .5 and st in (F_APT, F_BALC):
            x, z = pts_.pop(0); W = min(9, math.sqrt(inner.area) * .7); D_ = W * .7; r_ = affinity.rotate(box(x - W / 2, z - D_ / 2, x + W / 2, z + D_ / 2), -math.degrees(yaw), origin=(x, z))
            if p.buffer(-.4).contains(r_): extras.append((r_, h, h + 2.7, SHED[int(hsh('sc', i) * 6)], yaw, x, z, W, D_)); pts_ = [o for o in pts_ if not r_.buffer(1.3).contains(Point(o))]
        elif pts_ and h > 20:
            x, z = pts_.pop(0); W = min(6, math.sqrt(inner.area) * .5); r_ = affinity.rotate(box(x - W / 2, z - W / 2, x + W / 2, z + W / 2), -math.degrees(yaw), origin=(x, z))
            if p.buffer(-.4).contains(r_): extras.append((r_, h, h + 3.4, mul(tc[:3] + (0,), .9), yaw, x, z, W, W)); pts_ = [o for o in pts_ if not r_.buffer(1.3).contains(Point(o))]
        for x, z in pts_[:1 + int(ar / 160)][:4]:   # 不鏽鋼水塔
            v.box(x, h + .45, z, 1.3, .9, 1.3, CONC2, yaw, False); v.cyl(x, h + .9, z, .85, 1.7, lin('#d5dade', GLOSS), 9); v.cyl(x, h + 2.6, z, .85, .3, lin('#c5cbd0', GLOSS), 9, .2, False)
for r_, y0, y1, col, yaw, x, z, W, D_ in extras:
    v = M(VCOL, x, z); v.box(x, (y0 + y1) / 2, z, W, y1 - y0, D_, mul(col, .9), yaw, False); v.box(x, y1 + .06, z, W + .5, .14, D_ + .5, col, yaw)
# 直式招牌（雙面）
for x, z, ox, oz, y, sh, k in signs:
    w = min(1.25, sh * .32); s = M(SIGN, x, z, True); u0, v0 = (k % 8) / 8, (k // 8) / 3; U = [(u0, v0 + 1 / 3), (u0 + 1 / 8, v0 + 1 / 3), (u0 + 1 / 8, v0), (u0, v0)]
    a, b = (x + ox * .35, z + oz * .35), (x + ox * (.35 + w), z + oz * (.35 + w)); tx, tz = -oz * .13, ox * .13; C1 = (1, 1, 1, 1)
    for sg in (1, -1):
        p0, p1 = (a, b) if sg == 1 else (b, a); d = (tx * sg, tz * sg)
        N = np.cross(np.array([p1[0] - p0[0], 0, p1[1] - p0[1]]), [0, 1, 0]); 
        if N[0] * d[0] + N[2] * d[1] < 0: d = (-d[0], -d[1])
        s.quad([(p0[0] + d[0], y - sh / 2, p0[1] + d[1]), (p1[0] + d[0], y - sh / 2, p1[1] + d[1]), (p1[0] + d[0], y + sh / 2, p1[1] + d[1]), (p0[0] + d[0], y + sh / 2, p0[1] + d[1])], U, N, C1)
    M(VCOL, x, z, True).box(x + ox * (.3 + w / 2), y, z + oz * (.3 + w / 2), w + .05, sh + .06, .24, lin('#4a4d52', .3), math.atan2(-oz, ox))

# 路燈與行道樹（大馬路兩側）
def along(r, step, o):
    D = densify(r['p'], r['y'], 2.0); s = 0
    for a, b in zip(D, D[1:]):
        s += math.dist(a[:2], b[:2])
        if s >= step: s = 0; yield (*offs(a[:2], b[:2], o)[0], math.atan2(-(b[1] - a[1]), b[0] - a[0]))
taken = []
def spot(x, z, m):
    if not inside(x, z, -5) or not free(x, z, .9) or Point(x, z).buffer(.5).intersects(roadU) or deckU.distance(Point(x, z)) < 1.5: return False
    if any(abs(x - a) < m and abs(z - b) < m for a, b in taken): return False
    taken.append((x, z)); return True
for r in big:
    for o in ((r['w'] / 2 + 1.0), -(r['w'] / 2 + 1.0)):
        for x, z, a in along(r, 34, o):
            if spot(x, z, 9): lamps.append((x, z, a + (math.pi if o > 0 else 0)))
        for x, z, a in along(r, 11, o):
            if spot(x, z, 6): trees.append((x, z, .75 + hsh('t', round(x), round(z)) * .5))
for g in getattr(parks, 'geoms', [parks]):
    for s in range(int(g.area / 90)):
        bx = g.bounds; x = bx[0] + (bx[2] - bx[0]) * rng.random(); z = bx[1] + (bx[3] - bx[1]) * rng.random()
        if g.contains(Point(x, z)) and spot(x, z, 4.5): trees.append((x, z, .8 + rng.random() * .7))
for x, z, a in lamps:
    v = M(VCOL, x, z, True); v.cyl(x, 0, z, .11, 8.2, lin('#6d7a78', .3), 6, .07, False); dx, dz = math.cos(a + math.pi / 2), -math.sin(a + math.pi / 2)
    v.box(x + dx * 1.0, 8.2, z + dz * 1.0, .1, .1, 2.2, lin('#6d7a78', .3), a); v.box(x + dx * 2.0, 8.12, z + dz * 2.0, .32, .1, .8, lin('#fff0c8', GLOW), a)

# 機車：路邊停車，加上一台給遊戲移動用的原型
def scooter(v, x, z, a, col, rider=False):
    c_, s_ = math.cos(a), math.sin(a); K = lin('#1c1d20', .3)
    def B(f, y, w, h, l, c, sd=0): v.box(x + f * c_ + sd * s_, y, z - f * s_ + sd * c_, l, h, w, c, a)
    for f in (-.62, .62): B(f, .24, .12, .46, .44, K)
    B(-.38, .52, .34, .34, .85, col); B(.12, .28, .34, .1, .6, K); B(.5, .62, .36, .62, .14, col); B(-.35, .74, .28, .1, .72, K)
    B(.56, 1.0, .62, .06, .08, K); B(.6, .92, .2, .16, .12, lin('#fff6d8', GLOW)); B(-.84, .6, .2, .1, .05, lin('#ff3020', GLOW))
    if rider:
        B(-.28, 1.08, .42, .58, .26, lin('#3a5f8a')); B(-.02, .8, .36, .16, .5, lin('#33373f')); B(.2, .52, .36, .5, .14, lin('#33373f'))
        for sd in (-.24, .24): B(.14, 1.12, .1, .1, .62, lin('#3a5f8a'), sd)
        v.cyl(x - .24 * c_, 1.4, z + .24 * s_, .15, .2, lin('#f2f2f2', .5), 10); v.cyl(x - .24 * c_, 1.6, z + .24 * s_, .15, .09, lin('#f2f2f2', .5), 10, .08)
SC = [lin(c, .5) for c in ('#e8e8e6', '#2b2d31', '#b8322c', '#2f5f96', '#5f8f7a', '#d8b23c', '#8d9196')]
parked = 0
for r in ground:
    if r['c'] not in ('residential', 'tertiary', 'secondary'): continue
    for sd in (-1, 1):
        o = sd * (r['w'] / 2 + (1.3 if r['c'] != 'residential' else -.9)); k = 0
        for x, z, a in along(r, 1.0, o):
            k += 1
            if hsh('pk', r['id'], sd, k // 9) > .1 or k % 9 > 5 or not inside(x, z, -5) or jd(x, z) < r['w'] * .5 + 7 or not free(x, z, 1.0): continue
            scooter(M(VCOL, x, z, True), x, z, a + math.pi / 2 * sd + .12, SC[int(hsh('pc', round(x, 1), round(z, 1)) * 7)]); parked += 1
proto = Mesh(); scooter(proto, 0, 0, math.pi / 2, lin('#e8e8e6', .5), True)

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
for p, n in temples: temple(p, n)
# 林森公園鳥居
lp = next((p for i, p, t in raw if t.get('name') == '林森公園'), None)
if lp is not None:
    c = lp.representative_point()
    for k, sc in ((0, 1.0), (1, .8)):
        x, z = c.x + k * 9, c.y + 4; v = M(VCOL, x, z); G = lin('#b9b4a8', .05)
        for s in (-1, 1): v.cyl(x + s * 2.6 * sc, 0, z, .28 * sc, 5.2 * sc, G, 10)
        v.box(x, 5.3 * sc, z, 7.6 * sc, .45, .5, G); v.box(x, 4.2 * sc, z, 6.0 * sc, .32, .3, G)

# ---------------------------------------------------------------- 遠景（方向真實、距離壓近）
bg = Mesh(); bgf = {k: Mesh() for k in (F_APT, F_TOWER, F_OFFICE, F_GLASS)}
for gx in range(-34, 35):
    for gz in range(-34, 35):
        x, z = gx * 46 + hsh('bx', gx, gz) * 14, gz * 46 + hsh('bz', gx, gz) * 14; R = max(abs(x), abs(z)); u = hsh('bu', gx, gz)
        if R < HALF + 34 or math.hypot(x, z) > 1500 or (z < -1080 and u < .9) or u < .12: continue
        h = 14 + 16 * u + (50 * (hsh('bt', gx, gz) ** 6)) + (18 if gx % 6 == 0 or gz % 6 == 0 else 0); w, d = 22 + 14 * hsh('bw', gx, gz), 20 + 14 * hsh('bd', gx, gz)
        st = F_APT if h < 24 else [F_TOWER, F_OFFICE, F_GLASS][int(u * 17) % 3]; m = bgf[st]; tc = (TILES if st != F_TOWER else DARKT)[int(u * 97) % 8]; tc = (tc[0], tc[1], tc[2], u); fl = round(h / 3.4) / 4
        for a, c, N in (((-w, d), (w, d), (0, 0, 1)), ((w, d), (w, -d), (1, 0, 0)), ((w, -d), (-w, -d), (0, 0, -1)), ((-w, -d), (-w, d), (-1, 0, 0))):
            L = math.dist(a, c) / 2; A, C = (x + a[0] / 2, z + a[1] / 2), (x + c[0] / 2, z + c[1] / 2)
            m.quad([(A[0], 0, A[1]), (C[0], 0, C[1]), (C[0], h, C[1]), (A[0], h, A[1])], [(0, fl), (round(L / 3.2) / 4, fl), (round(L / 3.2) / 4, 0), (0, 0)], N, tc)
        bg.quad([(x - w / 2, h, z + d / 2), (x + w / 2, h, z + d / 2), (x + w / 2, h, z - d / 2), (x - w / 2, h, z - d / 2)], [(0, 0)] * 4, (0, 1, 0), mul(lin('#9d9b95', 0), .7 + .4 * u))
far = Mesh(); G1 = lin('#4f6b45', 0)
far.quad([(-3200, -.4, 3200), (3200, -.4, 3200), (3200, -.4, -3200), (-3200, -.4, -3200)], [(0, 0)] * 4, (0, 1, 0), lin('#7d7c76', 0))
def hill(f0, f1, R, H, seed, col):
    n = 60
    for i in range(n):
        for j in range(4):
            def pt(a, k):
                t = f0 + (f1 - f0) * a / n; e = math.sin(math.pi * a / n) ** .6; hh = H * e * (.62 + .25 * math.sin(a * .5 + seed) + .13 * math.sin(a * 1.3 + seed * 2)); q = k / 4
                r = R + q * 420; return (math.sin(t) * r, hh * math.sin(q * math.pi / 2) - .5, -math.cos(t) * r)
            q = [pt(i, j), pt(i + 1, j), pt(i + 1, j + 1), pt(i, j + 1)]; nn = np.cross(np.array(q[1]) - q[0], np.array(q[3]) - q[0])
            if nn[1] < 0: q = q[::-1]; nn = -nn
            far.quad(q, [(0, 0)] * 4, nn, mul(col, .8 + .4 * hsh(i, j, seed)))
hill(-1.5, 1.2, 1750, 300, 1, lin('#50704c', 0)); hill(-.55, .30, 1420, 62, 3, lin('#47683f', 0)); hill(1.7, 2.7, 2100, 190, 5, lin('#567452', 0))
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
grand(-150, 52, -1480, 1.25)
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
t101(1720, 1215, .66)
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
wheel(1180, 92, -1180, 1.35); far.box(1180, 20, -1180, 130, 44, 60, lin('#cbb9a0', 0))

# ---------------------------------------------------------------- 輸出網格
out = [struct.pack('>I', 0)]; cnt = 0; stat = {}
def emit(mat, near, m):
    global cnt
    if not m.i: return
    v = np.array([x[:3] for x in m.v], '<f4'); lo, hi = v.min(0), v.max(0)
    dt = np.dtype([('p', '<f4', 3), ('q', '<i2', 4), ('u', '<f4', 2), ('c', 'u1', 4)]); a = np.empty(len(m.v), dt)
    a['p'] = v; a['q'] = [x[3:7] for x in m.v]; a['u'] = [x[7:9] for x in m.v]; a['c'] = [x[9:13] for x in m.v]
    out.append(struct.pack('>BB6fII', mat, int(near), *lo, *hi, len(a), len(m.i)) + a.tobytes() + np.array(m.i, '<u4').tobytes()); cnt += 1
    s = stat.setdefault((mat, near), [0, 0]); s[0] += 1; s[1] += len(m.i) // 3
for (mat, i, j, near), m in sorted(meshes.items()): emit(mat, near, m)
for k, m in bgf.items(): emit(k, 2, m)
emit(VCOL, 2, bg); emit(VCOL, 3, far); emit(VCOL, 4, proto)
out[0] = struct.pack('>I', cnt); open(OUT + '/city.bin', 'wb').write(b''.join(out))

# ---------------------------------------------------------------- 輸出邏輯
names = ['']; 
def nm(s):
    if s not in names: names.append(s)
    return names.index(s)
W = []
def w(f, *a): W.append(struct.pack('>' + f, *a))
sol = [(b['q'], b['base'], b['h'], nm(b['name'])) for b in blds] + [(list(r.exterior.coords)[:-1], y0, y1, 0) for r, y0, y1, *_ in extras] + [(q, y0, y1, nm('新生高架道路')) for q, y0, y1 in decks]
w('I', len(sol))
for q, y0, y1, k in sol:
    a = sum(q[i][0] * q[(i + 1) % len(q)][1] - q[(i + 1) % len(q)][0] * q[i][1] for i in range(len(q)))
    if a < 0: q = q[::-1]
    w('ffHH', y0, y1, k, len(q)); [w('ff', *p) for p in q]
# 車道網
E, NI = [], {}
def ni(n, y):
    k = (n, round(y)); return NI.setdefault(k, (len(NI), nodes[n][0], nodes[n][1], y))[0]
for r in roads:
    if r['c'] in ('service', 'pedestrian', 'busway'): continue
    for (n0, y0), (n1, y1) in zip(zip(r['n'], r['y']), zip(r['n'][1:], r['y'][1:])):
        if inside(*nodes[n0], 20) and inside(*nodes[n1], 20) and math.dist(nodes[n0], nodes[n1]) > .3:
            E.append((ni(n0, y0), ni(n1, y1), r['w'], {'primary': 3, 'secondary': 3, 'tertiary': 2, 'trunk': 4, 'trunk_link': 4}.get(r['c'], 1), r['one'], nm(r['name'])))
w('I', len(NI)); [w('fff', *v[1:]) for v in NI.values()]
w('I', len(E)); [w('IIfBBH', *e) for e in E]
# 行人路徑
walks = []
for r in ground:
    if r['c'] in ('service', 'trunk', 'trunk_link', 'busway'): continue
    o = r['w'] / 2 + (1.9 if r['c'] in ('primary', 'secondary', 'tertiary') else .2)
    for s in (-1, 1):
        D = densify(r['p'], r['y'], 3.0); run = []
        for a, b in zip(D, D[1:]):
            q = offs(a[:2], b[:2], s * o)[0]
            ok = inside(*q, -12) and free(*q, .35) and (not run or math.dist(run[-1], q) < 6)
            if ok: run.append(q)
            if not ok or b is D[-1]:
                if len(run) > 4: walks += [(run[i], run[min(len(run) - 1, i + 8)]) for i in range(0, len(run) - 4, 8)]
                run = []
walks = [x for x in walks if LineString(x).length > 8 and not any(blds[j]['p'].intersects(LineString(x)) for j in btree.query(LineString(x)))]
w('I', len(walks)); [w('ffff', *a, *b) for a, b in walks]
w('I', len(trees)); [w('fff', *t) for t in trees]
# 光環：大馬路上空
ring = []
for r in big:
    for x, z, a in along(r, 60, 0):
        if inside(x, z, -60) and all(math.dist((x, z), q[:2]) > 70 for q in ring): ring.append((x, z, a))
w('I', len(ring)); [w('fff', *q) for q in ring]
w('I', len(names))
for s in names: b = s.encode(); w('H', len(b)); W.append(b)
open(OUT + '/world.bin', 'wb').write(b''.join(W))
print('略過的壞邊', BAD[0], '建築', len(blds), '加蓋', len(extras), '高架段', len(decks), '路段', len(E), '步道', len(walks), '樹', len(trees), '燈', len(lamps), '招牌', len(signs), '機車', parked, '光環', len(ring), '廟', len(temples))
print('網格', cnt, '三角形', sum(s[1] for s in stat.values()), {f'{k[0]}/{int(k[1])}': v for k, v in sorted(stat.items())})
import os; print({f: os.path.getsize(OUT + '/' + f) // 1024 for f in ('city.bin', 'world.bin')}, 'KB; 最高', sorted(((round(b['h']), b['name']) for b in blds), reverse=True)[:8])
