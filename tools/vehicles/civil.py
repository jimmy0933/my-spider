"""把賽車模型改成台北街上的普通車，並產生市區公車。
用法: python3 civil.py <原始 car_*.glb 資料夾（git show v8.2.0 取得）> <輸出資料夾>"""
import io, json, math, struct, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFont
SRC, OUT = sys.argv[1:3]
FT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
TY = {5121: 'u1', 5123: 'u2', 5125: 'u4', 5126: 'f4'}; NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}
def load(f): b = open(f, 'rb').read(); n = struct.unpack('<I', b[12:16])[0]; return json.loads(b[20:20 + n]), bytearray(b[28 + n:])
def save(f, j, B):
    while len(B) % 4: B.append(0)
    j['buffers'] = [{'byteLength': len(B)}]; s = json.dumps(j, ensure_ascii=False, separators=(',', ':')).encode(); s += b' ' * (-len(s) % 4)
    open(f, 'wb').write(struct.pack('<4sII', b'glTF', 2, 28 + len(s) + len(B)) + struct.pack('<I4s', len(s), b'JSON') + s + struct.pack('<I4s', len(B), b'BIN\0') + B)
def acc(j, B, i):
    a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]; t = np.dtype(TY[a['componentType']]); n = NC[a['type']]; st = v.get('byteStride', n * t.itemsize)
    return np.ndarray((a['count'], n), t, bytes(B), v.get('byteOffset', 0) + a.get('byteOffset', 0), (st, t.itemsize)).copy()
def add(j, B, data, target=None):
    while len(B) % 4: B.append(0)
    j['bufferViews'].append({'buffer': 0, 'byteOffset': len(B), 'byteLength': len(data), **({'target': target} if target else {})}); B += data; return len(j['bufferViews']) - 1
def comps(P, I):
    u = np.unique(np.round(P, 3), axis=0, return_inverse=True)[1].ravel(); par = list(range(u.max() + 1))
    def f(x):
        while par[x] != x: par[x] = par[par[x]]; x = par[x]
        return x
    for a, b, c in u[I]: par[f(a)] = f(b); par[f(b)] = f(c)
    r = np.array([f(u[t[0]]) for t in I]); return [np.where(r == k)[0] for k in np.unique(r)]
def race(node, mat, n, lo, hi):   # 是不是賽車配件
    if node.startswith('Door'): return False
    if mat in ('Lamp', 'Secondary'): return True
    if node == 'Hood_mesh' and n in (12, 28): return True                       # 引擎蓋霧燈與進氣口
    if node == 'Tailgate_mesh' and n == 12: return True                         # 尾翼
    if node == 'Body' and mat == 'Paint' and hi[0] - lo[0] < .4: return True    # 車頂進氣斗
    if node == 'Body' and mat == 'Black' and n == 12: return hi[0] - lo[0] < .3 and not .6 < hi[1] < .9 and lo[1] < 1.6   # 尾翼支架、擾流片、天線
    return node == 'Interior' and mat == 'Chrome' and n == 8                    # 防滾籠
def strip(j, B):
    for q in j['nodes']:
        if 'mesh' not in q: continue
        o = np.array(next((p.get('translation', [0, 0, 0]) for p in j['nodes'] if j['nodes'].index(q) in p.get('children', []) and p.get('name') != 'VehicleRoot'), [0, 0, 0])) + np.array(q.get('translation', [0, 0, 0])); keep = []
        for p in j['meshes'][q['mesh']]['primitives']:
            m = j['materials'][p['material']]['name']
            if 'indices' not in p or m not in ('Lamp', 'Secondary', 'Housing', 'Black', 'Paint', 'Chrome'): keep.append(p); continue
            P = acc(j, B, p['attributes']['POSITION']); I = acc(j, B, p['indices']).reshape(-1, 3); ok = np.ones(len(I), bool)
            for c in comps(P, I):
                v = P[I[c].ravel()] + o
                if race(q['name'], m, len(c), v.min(0), v.max(0)): ok[c] = False
            if not ok.any(): continue
            if not ok.all():
                a = dict(j['accessors'][p['indices']]); I = I[ok]; a.update(bufferView=add(j, B, I.tobytes(), 34963), byteOffset=0, count=I.size); a.pop('min', 0); a.pop('max', 0); j['accessors'].append(a); p['indices'] = len(j['accessors']) - 1
            keep.append(p)
        j['meshes'][q['mesh']]['primitives'] = keep
def image(j, B, k): v = j['bufferViews'][j['images'][k]['bufferView']]; o = v.get('byteOffset', 0); return Image.open(io.BytesIO(bytes(B[o:o + v['byteLength']]))).convert('RGBA')
def setimg(j, B, k, im): b = io.BytesIO(); im.save(b, 'PNG'); j['images'][k]['bufferView'] = add(j, B, b.getvalue()); j['images'][k]['mimeType'] = 'image/png'
def repaint(im, new, band=None, keep_roof=False):
    a = np.asarray(im).astype(int)[..., :3]; base = a[20, 4].copy(); o = a.copy(); new = np.array(new)
    o[np.abs(a - base).sum(2) < 60] = new; dark = a.sum(2) < 200
    roof = o[64:134]; roof[~dark[64:134] if keep_roof else np.ones_like(dark[64:134])] = new
    for r0, r1, h0, h1 in ((136, 184, 155, 166), (192, 248, 218, 229)):
        ref = a[r0 + 5]; line = np.abs(ref - base).sum(1) > 40; o[r0:r1] = np.where(line[:, None], (new * .32).astype(int), new)[None]
        if band: o[r1 - 20:r1 - 11] = band; o[r1 - 20:r1 - 11][:, line] = (20, 30, 60)
        for y in range(h0, h1):      # 門把
            g = dark[y] & ~line; n = 0
            for x in np.where(g)[0]:
                if g[max(0, x - 9):x + 10].sum() <= 9 and y < h1 - 4: o[y, x] = (40, 42, 46)
    return Image.fromarray(np.clip(o, 0, 255).astype('u1'))
WHITE = (236, 237, 238)
for name, col, band in (('sedan', WHITE, None), ('suv', WHITE, None), ('taxi', (248, 186, 16), None), ('police', (240, 242, 244), (24, 70, 160)), ('truck', (44, 98, 168), None)):
    j, B = load(f'{SRC}/car_{name}.glb'); strip(j, B)
    for k, im in enumerate(j['images']):
        if im['name'].endswith('_body'): setimg(j, B, k, repaint(image(j, B, k), col, band, name == 'truck'))
        if im['name'].endswith('_wheel'):
            w = image(j, B, k); g = np.asarray(w).astype(float); l = g[..., :3].mean(2, keepdims=True); g[..., :3] = l * .92; setimg(j, B, k, Image.fromarray(g.astype('u1'), 'RGBA'))
    for m in j['materials']:
        p = m.setdefault('pbrMetallicRoughness', {})
        if m['name'] == 'Paint' and name not in ('truck',): p['baseColorFactor'] = [*[(c / 255) ** 2.2 for c in col], 1]
        if m['name'] in ('Body', 'Paint'): p['roughnessFactor'] = .34; p['metallicFactor'] = .0
        if m['name'] == 'TaxiSign': p['baseColorFactor'] = [1, .86, .35, 1]
    used = sorted({*(a['bufferView'] for a in j['accessors'] if 'bufferView' in a), *(i['bufferView'] for i in j['images'])}); nb = bytearray(); mp = {}; nv = []   # 丟掉不用的資料
    for u in used:
        v = dict(j['bufferViews'][u]); o = v.get('byteOffset', 0); d = B[o:o + v['byteLength']]
        while len(nb) % 4: nb.append(0)
        v['byteOffset'] = len(nb); nb += d; mp[u] = len(nv); nv.append(v)
    for a in [*j['accessors'], *j['images']]:
        if 'bufferView' in a: a['bufferView'] = mp[a['bufferView']]
    j['bufferViews'] = nv; save(f'{OUT}/car_{name}.glb', j, nb)

# ------------------------------------------------------------ 市區公車（低地板、車門在右側）
L, WD, H, Y0, R = 10.6, 2.5, 3.12, .32, .48; ZF, ZR = 3.35, -2.75
S = 1024; T = Image.new('RGB', (S, S), (240, 242, 243)); d = ImageDraw.Draw(T); G, DK = (34, 44, 52), (22, 26, 30)
def px(z): return (L / 2 - z) / L * S      # 左側：車頭在左；右側相反
def side(y, right):
    k = 300 / (H - Y0); sy = lambda m: y + (H - m) * k; X = (lambda z: S - px(z)) if right else px
    def R_(z0, m0, z1, m1, c): a, b = sorted((X(z0), X(z1))); d.rectangle((a, sy(max(m0, m1)), b, sy(min(m0, m1))), fill=c)
    d.rectangle((0, y, S, y + 300), fill=(240, 242, 243)); R_(L / 2, Y0, -L / 2, 1.02, (38, 128, 92)); R_(L / 2, 1.02, -L / 2, 1.08, (232, 190, 60)); R_(L / 2, 1.42, -L / 2, 2.62, DK)
    zs = [4.5, 3.1, 1.75, .4, -.95, -2.3, -3.65, -4.95]
    for a, b in zip(zs, zs[1:]):
        R_(a - .04, 1.46, b + .04, 2.58, G); R_(a - .04, 2.2, b + .04, 2.22, DK); q = [(X(a - .5), sy(2.58)), (X(a - .8), sy(2.58)), (X(a - 1.1), sy(1.46)), (X(a - .8), sy(1.46))]; d.polygon(q, fill=(58, 72, 82))
        for s in (.35, .95): R_(a - s, 1.46, a - s - .36, 1.86, (48, 74, 110))
    if right:
        for z in (4.75, .9):
            R_(z, Y0 + .02, z - 1.25, 2.62, DK)
            for s in (0, .62): R_(z - s - .05, Y0 + .1, z - s - .57, 2.5, (52, 66, 76)); R_(z - s - .5, 1.0, z - s - .54, 1.9, (220, 190, 70))
    for z in (ZF, ZR): a, b, c = X(z), sy(.5), .62 * k; d.ellipse((a - .62 * S / L, b - c, a + .62 * S / L, b + c), fill=(14, 15, 16))
    R_(-4.2, 2.72, -5.0, 2.98, (210, 214, 216)); R_(4.0, 2.7, 2.2, 2.96, DK); d.text(((X(4.0) + X(2.2)) / 2, sy(2.83)), '307', font=ImageFont.truetype(FT, 24), fill=(255, 170, 40), anchor='mm')
side(0, True); d.rectangle((0, 300, S, 309), fill=(38, 128, 92)); side(310, False); d.rectangle((0, 609, S, S), fill=(240, 242, 243))
def face(x, back):
    w, h = 250, 300; d.rectangle((x, 610, x + w, 900), fill=(240, 242, 243)); d.rectangle((x, 826, x + w, 900), fill=(38, 128, 92)); d.rectangle((x, 820, x + w, 826), fill=(232, 190, 60))
    if back:
        d.rectangle((x + 30, 650, x + w - 30, 745), fill=G); d.rectangle((x + 60, 765, x + w - 60, 812), fill=(70, 74, 78))
        for a in (x + 10, x + w - 34): d.rectangle((a, 760, a + 24, 812), fill=(190, 24, 20)); d.rectangle((a, 742, a + 24, 758), fill=(240, 150, 30))
    else:
        d.rectangle((x + 8, 650, x + w - 8, 790), fill=G); d.polygon([(x + 60, 650), (x + 110, 650), (x + 60, 790), (x + 20, 790)], fill=(60, 74, 84)); d.rectangle((x + w // 2 - 1, 650, x + w // 2 + 1, 790), fill=DK)
        d.rectangle((x + 30, 614, x + w - 30, 646), fill=(12, 12, 14)); d.text((x + w / 2, 629), '307 撫遠街', font=ImageFont.truetype(FT, 26), fill=(255, 176, 40), anchor='mm')
        for a in (x + 12, x + w - 52): d.rounded_rectangle((a, 836, a + 40, 858), 8, fill=(250, 250, 240))
    d.rectangle((x + w / 2 - 28, 868, x + w / 2 + 28, 884), fill=(244, 244, 240))
face(0, False); face(260, True); d.rectangle((530, 610, 630, 710), fill=(226, 230, 232))
cx, cy = 720, 700; d.ellipse((cx - 70, cy - 70, cx + 70, cy + 70), fill=(24, 24, 26)); d.ellipse((cx - 44, cy - 44, cx + 44, cy + 44), fill=(176, 180, 184)); d.ellipse((cx - 18, cy - 18, cx + 18, cy + 18), fill=(110, 114, 118))
for k in range(8): a = k * math.pi / 4; d.ellipse((cx + 31 * math.cos(a) - 5, cy + 31 * math.sin(a) - 5, cx + 31 * math.cos(a) + 5, cy + 31 * math.sin(a) + 5), fill=(50, 52, 54))
d.rectangle((820, 610, 900, 690), fill=(26, 26, 28))
class Me:
    def __init__(s): s.p, s.n, s.u, s.i = [], [], [], []
    def q(s, P, N, U):
        k = len(s.p); P = [np.array(p, float) for p in P]
        if np.dot(np.cross(P[1] - P[0], P[2] - P[0]), N[0]) < 0: o = [0, 2, 1, 0, 3, 2]
        else: o = [0, 1, 2, 0, 2, 3]
        s.p += P; s.n += [np.array(n, float) / np.linalg.norm(n) for n in N]; s.u += [(a / S, b / S) for a, b in U]; s.i += [k + t for t in o[:3 if len(P) == 3 else 6]]
b = Me(); prof = [(WD / 2, Y0), (WD / 2, 2.72)] + [(WD / 2 - .28 + .28 * math.cos(t), 2.84 + .28 * math.sin(t)) for t in (0, .5, 1.0, math.pi / 2)]; NP = [(1, 0)] * 2 + [(math.cos(t), math.sin(t)) for t in (0, .5, 1.0, math.pi / 2)]
for sd in (1, -1):   # 車頭朝 +z；右側 = -x
    yy = 310 if sd == 1 else 0; X = px if sd == 1 else (lambda z: S - px(z)); V = lambda y: yy + 2 + (H - y) / (H - Y0) * 296
    for k in range(len(prof) - 1):
        (x0, y0), (x1, y1) = prof[k], prof[k + 1]; n0, n1 = (sd * NP[k][0], NP[k][1], 0), (sd * NP[k + 1][0], NP[k + 1][1], 0)
        b.q([(sd * x0, y0, L / 2), (sd * x0, y0, -L / 2), (sd * x1, y1, -L / 2), (sd * x1, y1, L / 2)], [n0, n0, n1, n1], [(X(L / 2), V(y0)), (X(-L / 2), V(y0)), (X(-L / 2), V(y1)), (X(L / 2), V(y1))])
hx = WD / 2 - .28; rf = [(560, 660)] * 4; b.q([(-hx, H, L / 2), (hx, H, L / 2), (hx, H, -L / 2), (-hx, H, -L / 2)], [(0, 1, 0)] * 4, rf)
for z0, l, h in ((-2.9, 2.6, .24), (1.2, 2.2, .2)):   # 車頂冷氣
    for P, N in (([(-.8, H + h, z0), (.8, H + h, z0), (.8, H + h, z0 + l), (-.8, H + h, z0 + l)], (0, 1, 0)), ([(-.8, H, z0), (-.8, H, z0 + l), (-.8, H + h, z0 + l), (-.8, H + h, z0)], (-1, 0, 0)), ([(.8, H, z0), (.8, H, z0 + l), (.8, H + h, z0 + l), (.8, H + h, z0)], (1, 0, 0)), ([(-.8, H, z0), (.8, H, z0), (.8, H + h, z0), (-.8, H + h, z0)], (0, 0, -1)), ([(-.8, H, z0 + l), (.8, H, z0 + l), (.8, H + h, z0 + l), (-.8, H + h, z0 + l)], (0, 0, 1))): b.q(P, [N] * 4, rf)
out = [(x, y) for x, y in prof] + [(-x, y) for x, y in prof[::-1]]
for z, x0, s in ((L / 2, 0, 1), (-L / 2, 260, -1)):
    U = lambda x, y: (x0 + 3 + (.5 + s * x / WD) * 244, 612 + (H - y) / (H - Y0) * 286); c = (0, 1.7)
    for p, q in zip(out, out[1:] + out[:1]): b.q([(c[0], c[1], z), (*p, z), (*q, z)], [(0, 0, s)] * 3, [U(*c), U(*p), U(*q)])
for sx in (1, -1):   # 後照鏡
    x = sx * 1.42
    for N in ((0, 0, 1), (0, 0, -1), (1, 0, 0), (-1, 0, 0)):
        t = np.array(N); w = np.cross(t, (0, 1, 0)) * np.array([.1, 0, .05]); c_ = np.array([x, 2.2, L / 2 - .05]) + t * np.array([.1, 0, .05]); b.q([c_ - w - (0, .22, 0), c_ + w - (0, .22, 0), c_ + w + (0, .22, 0), c_ - w + (0, .22, 0)], [N] * 4, [(850, 650)] * 4)
wh = Me(); K = 18
for s in (1, -1):
    for k in range(K):
        a, c = k * 2 * math.pi / K, (k + 1) * 2 * math.pi / K; p = lambda t, r=R: (s * .15, r * math.sin(t), r * math.cos(t)); uv = lambda t: (cx + 69 * math.cos(t), cy + 69 * math.sin(t))
        wh.q([(s * .15, 0, 0), p(a), p(c)], [(s, 0, 0)] * 3, [(cx, cy), uv(a), uv(c)])
        if s == 1: wh.q([(-.15, R * math.sin(a), R * math.cos(a)), (.15, R * math.sin(a), R * math.cos(a)), (.15, R * math.sin(c), R * math.cos(c)), (-.15, R * math.sin(c), R * math.cos(c))], [(0, math.sin(a), math.cos(a))] * 2 + [(0, math.sin(c), math.cos(c))] * 2, [(850, 650)] * 4)
j = {'asset': {'version': '2.0'}, 'scene': 0, 'scenes': [{'nodes': [0]}], 'bufferViews': [], 'accessors': [], 'meshes': [], 'samplers': [{}], 'textures': [{'source': 0, 'sampler': 0}],
     'materials': [{'name': 'Bus', 'pbrMetallicRoughness': {'baseColorTexture': {'index': 0}, 'roughnessFactor': .32, 'metallicFactor': 0}}]}; B = bytearray()
def put(m):
    P, N_, U_, I = (np.array(v, t) for v, t in ((m.p, 'f4'), (m.n, 'f4'), (m.u, 'f4'), (m.i, 'u2'))); a = []
    for v, t, c in ((P, 'VEC3', 5126), (N_, 'VEC3', 5126), (U_, 'VEC2', 5126), (I, 'SCALAR', 5123)):
        j['accessors'].append({'bufferView': add(j, B, v.tobytes(), 34963 if t == 'SCALAR' else 34962), 'componentType': c, 'count': len(v), 'type': t, **({'min': P.min(0).tolist(), 'max': P.max(0).tolist()} if v is P else {})}); a.append(len(j['accessors']) - 1)
    j['meshes'].append({'primitives': [{'attributes': {'POSITION': a[0], 'NORMAL': a[1], 'TEXCOORD_0': a[2]}, 'indices': a[3], 'material': 0}]}); return len(j['meshes']) - 1
mb, mw = put(b), put(wh); j['nodes'] = [{'name': 'VehicleRoot', 'children': [1, 2, 3, 4, 5]}, {'name': 'Body', 'mesh': mb}] + [{'name': n, 'mesh': mw, 'translation': [x, R, z]} for n, x, z in (('Wheel_FL', 1.12, ZF), ('Wheel_FR', -1.12, ZF), ('Wheel_RL', 1.12, ZR), ('Wheel_RR', -1.12, ZR))]
t = io.BytesIO(); T.save(t, 'JPEG', quality=90); j['images'] = [{'bufferView': add(j, B, t.getvalue()), 'mimeType': 'image/jpeg', 'name': 'bus'}]; save(f'{OUT}/car_bus.glb', j, B)
print('公車三角形', (len(b.i) + 4 * len(wh.i)) // 3)
