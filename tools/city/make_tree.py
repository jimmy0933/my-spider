#!/usr/bin/env python3
"""行道樹：用實拍葉片拼成枝葉叢，再長成一棵樹（tree.glb），另存綠籬用的密葉圖。
用法：python3 tools/city/make_tree.py app/src/main/assets/models/tree.glb"""
import cv2, io, json, math, os, random, struct, sys
import numpy as np
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'src/photo'); R = random.Random(7); N = 512

def leaves():
    out = []
    for f, mul in (('leafset005', (.72, .74, .74)), ('leafset023', (.50, .46, .44))):      # 第二種調暗，貼近樟樹與榕樹的深綠
        im = cv2.imread(f'{D}/{f}.png', cv2.IMREAD_UNCHANGED); n, lab, st, _ = cv2.connectedComponentsWithStats((im[..., 3] > 128).astype('u1'))
        for k in range(1, n):
            x, y, w, h, a = st[k]
            if a < 2500: continue
            c = im[y:y + h, x:x + w].astype('f4'); c[..., 3] *= cv2.dilate((lab[y:y + h, x:x + w] == k).astype('u1'), np.ones((3, 3))); c[..., :3] *= mul
            s = max(w, h); q = np.zeros((s, s, 4), 'f4'); q[(s - h) // 2:(s - h) // 2 + h, (s - w) // 2:(s - w) // 2 + w] = c; out.append(q)
    return out
L = leaves()
def put(dst, x, y, size, light, wrap):
    l = R.choice(L); M = cv2.getRotationMatrix2D((l.shape[1] / 2, l.shape[0] / 2), R.uniform(0, 360), size / l.shape[0]); M[:, 2] += size * .75 - l.shape[0] / 2; n = int(size * 1.5)
    q = l.copy(); q[..., :3] *= q[..., 3:] / 255; q = cv2.warpAffine(q, M, (n, n), flags=cv2.INTER_AREA); a = q[..., 3:] / 255
    col = q[..., :3] * light * np.array([R.uniform(.85, 1.1), 1, R.uniform(.9, 1.15)], 'f4'); Y = np.arange(n) + int(y) - n // 2; X = np.arange(n) + int(x) - n // 2
    if wrap: Y %= N; X %= N
    elif Y[0] < 2 or X[0] < 2 or Y[-1] > N - 3 or X[-1] > N - 3: return
    t = dst[np.ix_(Y, X)]; dst[np.ix_(Y, X)] = np.dstack([col + t[..., :3] * (1 - a), 255 * (a + t[..., 3:] / 255 * (1 - a))])
# 枝葉叢：由後往前、由暗到亮
spray = np.zeros((N, N, 4), 'f4')
for k in range(215):
    t = k / 215; a = R.uniform(0, 2 * math.pi); r = math.sqrt(R.random()) * (238 - 50 * R.random()) * (.85 + .15 * math.sin(a * 5 + 1)); put(spray, 256 + math.cos(a) * r, 256 + math.sin(a) * r, R.uniform(46, 66), .5 + .6 * t, False)
hedge = np.zeros((N, N, 4), 'f4'); hedge[:] = (8, 20, 12, 255)
for k in range(900): put(hedge, R.randrange(N), R.randrange(N), R.uniform(34, 52), .35 + .75 * k / 900, True)
cv2.imwrite(f'{D}/hedge.png', np.clip(hedge[..., :3], 0, 255).astype('u1'))
a = spray[..., 3:] / 255; c = np.where(a > .01, spray[..., :3] / np.maximum(a, .01), 0); acc, w = spray[..., :3].copy(), a[..., 0].copy()
k = cv2.GaussianBlur(w, (0, 0), 25); fill = cv2.GaussianBlur(acc, (0, 0), 25) / np.maximum(k, 1e-3)[..., None]; c = np.where(a > .5, c, np.where(k[..., None] > .01, fill, c[a[..., 0] > .5].mean(0)))

P, NR, UV, I = [], [], [], []
def tube(p0, p1, r0, r1, seg, v0):
    p0, p1 = np.array(p0, 'f8'), np.array(p1, 'f8'); d = p1 - p0; l = np.linalg.norm(d); d /= l; s = np.cross(d, [0, 0, 1.0] if abs(d[2]) < .8 else [1.0, 0, 0]); s /= np.linalg.norm(s); t = np.cross(s, d); b = len(P)
    for e, (c_, r) in enumerate(((p0, r0), (p1, r1))):
        for i in range(seg + 1):
            an = 2 * math.pi * i / seg; n = s * math.cos(an) + t * math.sin(an); P.append(c_ + n * r); NR.append(n); UV.append((i / seg * 1.0, v0 + e * l / 1.4))
    for i in range(seg):
        for q in ((0, 1, seg + 1), (1, seg + 2, seg + 1)):
            f = [b + i + j for j in q]; A, B, C = (P[j] for j in f); I.extend(f if np.dot(np.cross(B - A, C - A), NR[f[0]]) > 0 else f[::-1])
tube((0, -.1, 0), (.04, 1.4, .02), .21, .155, 9, 0); tube((.04, 1.36, .02), (-.03, 2.7, .03), .157, .13, 9, 1.07)
BL = [(-1.5, 4.7, .5, 1.45), (1.55, 4.8, .3, 1.5), (.2, 4.6, -1.5, 1.4), (-.1, 4.5, 1.6, 1.35), (-.7, 6.0, -.3, 1.6), (.85, 6.2, .1, 1.5), (0, 7.0, .1, 1.25)]
for x, y, z, r in BL[:6]: m = (x * .38, 2.7 + (y - 2.7) * .5, z * .38); tube((-.03, 2.62, .03), m, .085, .06, 5, 0); tube(m, (x * .8, y + .2, z * .8), .06, .025, 5, 0)
bark = tuple(np.array(v, 'f4') for v in (P, NR, UV)) + (np.array(I, 'u2'), None)
P, NR, UV, I, CO = [], [], [], [], []
for x, y, z, r in BL:
    for k in range(27):
        h = 1 - 2 * (k + .5) / 27; an = k * 2.39996 + x * 3; s = math.sqrt(1 - h * h); n = np.array([math.cos(an) * s, h, math.sin(an) * s]); c_ = np.array([x, y, z]) + n * np.array([1, .8, 1]) * r * R.uniform(.62, .95)
        if any((np.linalg.norm((c_ - np.array(b[:3])) / (1, .8, 1)) < b[3] * .5) for b in BL if b[0] != x): continue
        f = n + np.array([R.uniform(-.6, .6), R.uniform(-.4, .4), R.uniform(-.6, .6)]); f /= np.linalg.norm(f); u = np.cross([0, 1, 0], f); u /= np.linalg.norm(u) + 1e-6; v = np.cross(f, u); ro = R.uniform(0, 6.28); u, v = u * math.cos(ro) + v * math.sin(ro), v * math.cos(ro) - u * math.sin(ro); q = R.uniform(.62, .85); b = len(P)
        for (i, j) in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
            p = c_ + (u * i + v * j) * q; nn = (p - np.array([0, 4.6, 0])) / 2.5 * .7 + n * .5 + np.array([0, .35, 0]); nn /= np.linalg.norm(nn); ao = np.clip(.42 + .20 * np.linalg.norm((p - np.array([0, 5.0, 0])) / (3, 2.6, 3)) ** 2 + .11 * (p[1] - 3.4), .35, 1)
            P.append(p); NR.append(nn); UV.append(((i + 1) / 2, (1 - j) / 2)); CO.append((ao, ao, ao, 1))
        I += [b, b + 1, b + 2, b, b + 2, b + 3]
leaf = tuple(np.array(v, 'f4') for v in (P, NR, UV)) + (np.array(I, 'u2'), np.array(CO, 'f4'))
blob, views, acc_ = b'', [], []
def add(b, t=None):
    global blob
    blob += b'\0' * (-len(blob) % 4); views.append({'buffer': 0, 'byteOffset': len(blob), 'byteLength': len(b), **({'target': t} if t else {})}); blob += b; return len(views) - 1
enc = lambda e, im, *o: cv2.imencode(e, np.clip(im, 0, 255).astype('u1'), *o)[1].tobytes()
im = cv2.resize(np.dstack([c, a * 255]), (512, 512), interpolation=cv2.INTER_AREA); B = cv2.imread(D + '/bark007.jpg') * .62
for b in (enc('.jpg', B, [1, 88]), open(D + '/bark007_nrm.jpg', 'rb').read(), enc('.png', im)): add(b)
prims = []
for m, (p, n, u, i, co) in enumerate((bark, leaf)):
    at = {}
    for nm, v, t in (('POSITION', p, 'VEC3'), ('NORMAL', n, 'VEC3'), ('TEXCOORD_0', u, 'VEC2')) + ((('COLOR_0', co, 'VEC4'),) if co is not None else ()):
        acc_.append({'bufferView': add(v.astype('<f4').tobytes(), 34962), 'componentType': 5126, 'count': len(v), 'type': t, **({'min': v.min(0).tolist(), 'max': v.max(0).tolist()} if nm == 'POSITION' else {})}); at[nm] = len(acc_) - 1
    acc_.append({'bufferView': add(i.astype('<u2').tobytes(), 34963), 'componentType': 5123, 'count': len(i), 'type': 'SCALAR'}); prims.append({'attributes': at, 'indices': len(acc_) - 1, 'material': m})
j = {'asset': {'version': '2.0'}, 'scene': 0, 'scenes': [{'nodes': [0]}], 'nodes': [{'name': 'Tree', 'mesh': 0}], 'samplers': [{'magFilter': 9729, 'minFilter': 9987, 'wrapS': 10497, 'wrapT': 10497}],
     'images': [{'bufferView': 0, 'mimeType': 'image/jpeg'}, {'bufferView': 1, 'mimeType': 'image/jpeg'}, {'bufferView': 2, 'mimeType': 'image/png'}], 'textures': [{'sampler': 0, 'source': k} for k in range(3)],
     'materials': [{'name': 'Bark', 'pbrMetallicRoughness': {'baseColorTexture': {'index': 0}, 'metallicFactor': 0, 'roughnessFactor': .9}, 'normalTexture': {'index': 1}},
                   {'name': 'Foliage', 'alphaMode': 'MASK', 'alphaCutoff': .35, 'doubleSided': True, 'pbrMetallicRoughness': {'baseColorTexture': {'index': 2}, 'metallicFactor': 0, 'roughnessFactor': .8}}],
     'meshes': [{'name': 'TreeMesh', 'primitives': prims}], 'accessors': acc_, 'bufferViews': views, 'buffers': [{'byteLength': len(blob) + (-len(blob) % 4)}]}
J = json.dumps(j, separators=(',', ':')).encode(); J += b' ' * (-len(J) % 4); blob += b'\0' * (-len(blob) % 4)
open(sys.argv[1], 'wb').write(struct.pack('<III', 0x46546C67, 2, 28 + len(J) + len(blob)) + struct.pack('<II', len(J), 0x4E4F534A) + J + struct.pack('<II', len(blob), 0x004E4942) + blob)
print('三角形', sum(len(q[3]) // 3 for q in (bark, leaf)), '檔案', os.path.getsize(sys.argv[1]))
