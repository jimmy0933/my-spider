"""找出國土測繪中心正射影像裡被打馬賽克的範圍（機場、管制區），遊戲在那裡改用自己畫的地面。只輸出 32 公尺格的 0/1 遮罩，不含影像。
用法: python3 veil.py <輸出 veil.bin>   格式(大端): ffIIf x0 z0 nx nz step, nx*nz 位元組 (255=可用影像)"""
import sys, math, io, struct, urllib.request as U
from concurrent.futures import ThreadPoolExecutor
import numpy as np
from PIL import Image
from scipy import ndimage
LAT0, LON0 = 25.0568, 121.5285; KX, KZ = math.cos(math.radians(LAT0)) * 111320.0, 110760.0
Z = 17; N = 256 * 2 ** Z; X0, Z0, NX, NZ, ST = -1300., -4250., 184, 184, 32.
def px(x, z):
    la, lo = math.radians(LAT0 - z / KZ), LON0 + x / KX; return (lo + 180) / 360 * N, (1 - math.asinh(math.tan(la)) / math.pi) / 2 * N
(ax, ay), (bx, by) = px(X0, Z0), px(X0 + NX * ST, Z0 + NZ * ST); tx0, ty0, tx1, ty1 = int(ax // 256), int(ay // 256), int(bx // 256), int(by // 256)
def get(a):
    for _ in range(3):
        try: return a, np.asarray(Image.open(io.BytesIO(U.urlopen(U.Request(f'https://wmts.nlsc.gov.tw/wmts/PHOTO2/default/GoogleMapsCompatible/{Z}/{a[1]}/{a[0]}', headers={'User-Agent': 'Mozilla/5.0'}), timeout=20).read())).convert('L'), int)
        except Exception: pass
    return a, None
P = np.zeros(((ty1 - ty0 + 1) * 256, (tx1 - tx0 + 1) * 256), int)
with ThreadPoolExecutor(6) as ex:
    for (x, y), t in ex.map(get, [(x, y) for x in range(tx0, tx1 + 1) for y in range(ty0, ty1 + 1)]):
        if t is not None: P[(y - ty0) * 256:(y - ty0 + 1) * 256, (x - tx0) * 256:(x - tx0 + 1) * 256] = t
d = (np.abs(np.diff(P, axis=1, append=P[:, -1:])) <= 1) & (np.abs(np.diff(P, axis=0, append=P[-1:])) <= 1)
f = d.reshape(P.shape[0] // 16, 16, -1, 16).mean((1, 3)) > .8
k = ndimage.binary_closing(np.pad(f, 6), np.ones((5, 5)))[6:-6, 6:-6]; lab, n = ndimage.label(k); sz = ndimage.sum(k, lab, range(1, n + 1)); k = np.isin(lab, [i + 1 for i, v in enumerate(sz) if v > 24]); k = ndimage.binary_dilation(k, np.ones((3, 3)))
o = np.zeros((NZ, NX), 'u1')
for j in range(NZ):
    for i in range(NX):
        x, y = px(X0 + (i + .5) * ST, Z0 + (j + .5) * ST); o[j, i] = 0 if k[min(k.shape[0] - 1, int((y - ty0 * 256) // 16)), min(k.shape[1] - 1, int((x - tx0 * 256) // 16))] else 255
open(sys.argv[1], 'wb').write(struct.pack('>ffIIf', X0, Z0, NX, NZ, ST) + o.tobytes()); print('遮住', (o == 0).mean())
if len(sys.argv) > 2: Image.fromarray(P.astype('u1')).save(sys.argv[2] + 'z17.png'); Image.fromarray(o).resize((736, 736), 0).save(sys.argv[2] + 'veil.png')
