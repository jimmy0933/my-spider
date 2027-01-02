# 由 build_city.py 以 exec 執行：把真實店家放到最近的街邊牆面，招牌文字用字型圖集逐字拼出來。
import pyarrow.parquet as pq
from PIL import Image, ImageDraw, ImageFont
from fontTools.ttLib import TTCollection
FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
CMAP = TTCollection(FONT).fonts[0].getBestCmap(); EM, CELL = 48, 54
fnt = ImageFont.truetype(FONT, EM)
CJK = re.compile(r'[\u3400-\u9fff\u3040-\u30ff\uac00-\ud7af]')
# 給小朋友玩的，這些不放
BAN = re.compile(r'酒(?!店|家)|酒吧|酒館|酒店小姐|按摩|舒壓|紓壓|養生|護膚|情趣|夜總會|制服|俱樂部|菸|煙|雪茄|電子煙|當舖|當鋪|刺青|紋身|賭|麻將|棋牌|成人|性感|檳榔|葬|殯|殮|禮儀公司|征信|徵信|外遇|借錢|借款|黨|競選|服務處|議員|立委|鋼琴|卡拉|ＫＴＶ|會館|私人|招待所|'
                 r'(?i:\bbar\b|\bpub\b|club|lounge|massage|\bspa\b|tattoo|vape|cigar|whisky|whiskey|\bbeer\b|sake|izakaya|ktv|adult|casino|cannabis|sexy|\bgay\b|snack)')
OKCAT = ('restaurant', 'eatery', 'cafe', 'coffee', 'store', 'shop', 'beverage_venue', 'bakery', 'dessert', 'hotel', 'lodging', 'bank', 'pharmacy', 'clinic', 'hospital', 'gym', 'market', 'dental',
         'automotive', 'travel', 'real_estate', 'education', 'school', 'museum', 'cinema', 'theat', 'library', 'post_office', 'gas_station', 'beauty', 'sport', 'food')
CUT = re.compile(r'\s*[|｜/／(（\[【「『《〈,，、:：;；~～•·★☆♥❤➤_]+.*$|\s+[-–—─－]+.*$|[-–—─－]{2,}.*$')
def clean_name(n):
    n = (n or '').strip()
    if BAN.search(n): return None
    a = CUT.sub('', n).strip() or n
    a = re.sub(r'(股份)?有限公司|企業社|商行$|粉絲(專頁|團|俱樂部)|官方(網站|粉絲)?|台北市?中山區|臺北市?中山區|\s*-\s*Taipei$', '', a).strip(' -.–—')
    if CJK.search(a):                                 # 中英混雜時，中文夠長就只留中文
        z = ''.join(re.findall(r'[\u3400-\u9fff\u3040-\u30ff0-9]+', a))
        if len(re.sub(r'[0-9]', '', z)) >= 3 and re.search(r'[A-Za-z]{4}', a): a = z
        if len(a) > 11: a = a.split()[0]
        if not 2 <= len(a) <= 11: return None
    elif a.lower() in ('the', 'taipei', 'taiwan') or not 3 <= len(a) <= 20 or not re.search(r'[A-Za-z]{2}', a): return None
    a = a.replace('　', ' ')
    return a if all(ord(c) in CMAP for c in a) else None
NUM = {c: i for i, c in enumerate('零一二三四五六七八九十')}
def floor_of(ad):
    if re.search(r'地下|B\d|b\d', ad): return -1
    m = re.search(r'([0-9]+|[一二三四五六七八九十]+)\s*(?:樓|[Ff](?![a-z]))', ad)
    if not m: return 0
    k = m.group(1); return int(k) if k.isdigit() else NUM.get(k[-1], 2)
ENG = {'Zhongshan N': '中山北路', 'Nanjing E': '南京東路', 'Nanjing W': '南京西路', 'Minsheng E': '民生東路', 'Minsheng W': '民生西路', 'Minquan E': '民權東路', 'Minquan W': '民權西路', 'Minzu E': '民族東路',
       'Songjiang': '松江路', 'Linsen N': '林森北路', 'Xinsheng N': '新生北路', 'Jianguo N': '建國北路', 'Jilin': '吉林路', 'Changchun': '長春路', "Chang'an E": '長安東路', "Chang'an W": '長安西路', 'Fuxing N': '復興北路',
       'Longjiang': '龍江路', 'Jinzhou': '錦州街', "Nong'an": '農安街', 'Dehui': '德惠街', 'Shuangcheng': '雙城街', "Bei'an": '北安路', 'Lequn': '樂群', 'Jingye': '敬業', 'Mingshui': '明水路', 'Dazhi': '大直街', 'Binjiang': '濱江街',
       'Hejiang': '合江街', 'Liaoning': '遼寧街', 'Yitong': '伊通街', 'Siping': '四平街', 'Tianjin': '天津街', 'Chifeng': '赤峰街', 'Xinxing': '新生', 'Chengde': '承德路', 'Zhulun': '朱崙街'}
SEC = {'1': '一', '2': '二', '3': '三', '4': '四', '5': '五', '6': '六', '7': '七'}
def road_of(ad):
    m = re.search(r'([\u4e00-\u9fff]{1,4}(?:路|街|大道)(?:[一二三四五六七八九十]段)?)', re.sub(r'^.*?區', '', ad))
    if m: return m.group(1)
    for k, v in ENG.items():
        if k in ad:
            q = re.search(r'(?:Section|Sec\.?) (\d)', ad); return v + (SEC.get(q.group(1), '') + '段' if q else '')
    return ''
t_ = pq.read_table(SRC + '/places.parquet', columns=['name', 'common', 'cat', 'brand', 'confidence', 'addr', 'operating_status', 'lon', 'lat']).to_pylist()
pois = []
for o in t_:
    if o['confidence'] < .6 or o['operating_status'] in ('permanently_closed', 'temporarily_closed'): continue
    cat = o['cat'] or ''
    if not any(k in cat for k in OKCAT) or 'bar' == cat or 'night' in cat: continue
    x, z = (o['lon'] - LON0) * KX, -(o['lat'] - LAT0) * KZ
    if not areaP.contains(Point(x, z)): continue
    com = dict(o['common'] or []); nm_ = next((com[k] for k in ('zh-Hant', 'zh-TW', 'zh') if com.get(k)), None) or o['name']
    if BAN.search(o['name'] or ''): continue
    nm_ = clean_name(nm_)
    if not nm_: continue
    ad = o['addr'] or ''; fl = floor_of(ad)
    sc = o['confidence'] + (.35 if CJK.search(nm_) else 0) + (.3 if fl in (0, 1) else 0) + (.25 if o['brand'] else 0) + (.2 if 'convenience' in cat else 0) - (.25 if 'beauty' in cat else 0) + (.1 if ad else 0)
    pois.append((sc, nm_, cat, fl, road_of(ad), x, z))
pois.sort(key=lambda q: (-q[0], q[1])); log('店家候選', len(t_), '→', len(pois))

# ---- 字型圖集
glyph = {}
def G(ch):
    if ch not in glyph: glyph[ch] = (len(glyph) + 1, min(1.0, fnt.getlength(ch) / EM))
    return glyph[ch]
AW = 4096; PER = AW // CELL
PAL = {'food': [('#c41c20', 0), ('#f6efdd', 2), ('#f2b81f', 2), ('#7a1d17', 1), ('#1f1f22', 1), ('#e26a1c', 0)], 'cafe': [('#3a2a20', 0), ('#f4f0e6', 3), ('#2f5a46', 0), ('#1f1f22', 0)],
       'health': [('#1f8a5b', 0), ('#f4f7f5', 3), ('#1d62ae', 0)], 'store': [('#1b56a3', 0), ('#f5f5f0', 3), ('#1f1f22', 0), ('#b5202a', 0), ('#f2c21f', 3), ('#5a2d78', 0)],
       'office': [('#20324f', 0), ('#f2f2ee', 3), ('#1d6a6a', 0), ('#3a3d42', 0)], 'beauty': [('#f3dfe2', 3), ('#2a2326', 0), ('#8a4a66', 0), ('#f5f1ea', 3)]}
CHAIN = {'7-ELEVEN': ('#f5f5f0', 2), '7-Eleven': ('#f5f5f0', 2), '統一超商': ('#f5f5f0', 2), '全家': ('#1a8fce', 0), 'FamilyMart': ('#1a8fce', 0), '萊爾富': ('#d3202c', 0), 'OK': ('#e0301e', 0), '麥當勞': ('#b5161c', 1), '星巴克': ('#0f5c3e', 0), 'Starbucks': ('#0f5c3e', 0),
         '摩斯': ('#1d7a43', 0), '肯德基': ('#b9151c', 0), '路易莎': ('#3b2a20', 0), '85度C': ('#6a2020', 0), '50嵐': ('#f4cf1f', 3), '清心': ('#2f8f4a', 0), '全聯': ('#1d56a8', 0), '屈臣氏': ('#1a8a8f', 0), '康是美': ('#e2721c', 0), '美廉社': ('#d3262e', 0), '家樂福': ('#1c56a5', 0), '台灣銀行': ('#1f4f86', 0), '中國信託': ('#14705a', 0), '國泰世華': ('#1b7a45', 0), '玉山': ('#15857c', 0)}
def colors(n, cat):
    for k, v in CHAIN.items():
        if n.startswith(k): return v
    g = 'food' if any(k in cat for k in ('restaurant', 'eatery', 'food', 'bakery', 'dessert')) else 'cafe' if any(k in cat for k in ('cafe', 'coffee', 'beverage')) else 'health' if any(k in cat for k in ('clinic', 'pharm', 'hospital', 'dental')) \
        else 'beauty' if 'beauty' in cat else 'store' if any(k in cat for k in ('store', 'shop', 'market')) else 'office'
    return PAL[g][int(hsh('pal', n) * len(PAL[g]))]
TXT = (0, 1 / 3, 2 / 3, 1)            # 頂點 alpha：白、黃、紅、深藍
def sign(x, y, z, r, n, w, h, text, bg, tc, mode, depth=.16):
    """招牌面：中心 (x,y,z)，r=觀看者的右方，n=面向觀看者。mode: h 橫寫 / v 直寫 / rot 英文轉 90 度"""
    m = M(SIGN, x, z, True); c = lin(bg, TXT[tc]); E0 = (.5 * CELL / AW, .5 * CELL / AH)
    def quad(a0, b0, a1, b1, d, uv, turn=False):   # a: 右、b: 上（公尺，相對中心）
        P = [(x + r[0] * a + n[0] * d, y + b, z + r[1] * a + n[1] * d) for a, b in ((a0, b0), (a1, b0), (a1, b1), (a0, b1))]
        u0, v0, u1, v1 = uv; q = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
        if turn: q = [(u1, v1), (u1, v0), (u0, v0), (u0, v1)]        # 文字由上往下讀
        m.quad(P, q, (n[0], 0, n[1]), c, (r[0], 0, r[1]))
    quad(-w / 2, -h / 2, w / 2, h / 2, 0, (*E0, *E0))
    def uv(ch):
        k, ad = G(ch); X, Y = (k % PER) * CELL + 3, (k // PER) * CELL + 3
        return X / AW, Y / AH, (X + ad * EM) / AW, (Y + EM) / AH
    if mode == 'v':
        t = text.replace(' ', ''); st = (h - .2) / len(t); g = min(w * .84, st * .98)
        for i, ch in enumerate(t):
            cy = h / 2 - .1 - st * (i + .5); ad = G(ch)[1] * g; quad(-ad / 2, cy - g / 2, ad / 2, cy + g / 2, .03, uv(ch))
    else:
        L, H = (w, h) if mode == 'h' else (h, w); tot = sum(G(ch)[1] for ch in text); g = min(H * .78, (L * .93) / tot * 1.45); k = min(1.0, L * .93 / (tot * g)); p = -tot * g * k / 2
        for ch in text:
            a = G(ch)[1] * g * k
            if ch != ' ':
                if mode == 'h': quad(p, -g / 2, p + a, g / 2, .03, uv(ch))
                else: quad(-g / 2, -p - a, g / 2, -p, .03, uv(ch), True)
            p += a
AH = 2160
def backing(x, y, z, r, w, h, d, col): M(VCOL, x, z, True).box(x, y, z, w, h, d, lin(col, .2), math.atan2(-r[1], r[0]))

WT = STRtree([LineString([w[1], w[2]]) for w in walls]); hslot, vslot, used = {}, {}, {}
byb = {}
for k, w in enumerate(walls): byb.setdefault(w[0], []).append(k)
def seg(w): a, c = w[1], w[2]; return a, c
cntH = cntV = 0
for sc, n, cat, fl, road, x, z in pois:
    if any(math.dist((x, z), q) < 70 for q in used.get(n, ())): continue
    P = Point(x, z); cand = []
    for k in WT.query(P.buffer(38)):
        w = walls[k]; d = WT.geometries[k].distance(P)
        if d > 38: continue
        rn = w[6]; miss = 0
        if road: miss = 0 if rn.startswith(road) else 9 if rn and rn[:2] == road[:2] else 26
        cand.append((d + miss + (6 if w[5] > 7 else 0), k))
    cand.sort(); done = False; up = fl >= 2 or fl < 0
    for _, k in cand[:10]:
        i, a, c, (ox, oz), L, dist, rn, h, e0, shop, kind = walls[k]; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L)      # 從外面看，左邊是 c
        bg, tc = colors(n, cat); f0 = ((x - c[0]) * r[0] + (z - c[1]) * r[1]) / L; f0 = min(.999, max(0, f0))
        if not up and shop and L > 2.8:
            m_ = max(1, int(L / 4.4)); S_ = hslot.setdefault(k, {}); o = sorted((abs((q + .5) / m_ - f0), q) for q in range(m_) if q not in S_)
            if o and o[0][0] * L < 16:
                q = o[0][1]; S_[q] = 1; f = (q + .5) / m_; w_ = min(L / m_ - .25, 5.2); X, Z = c[0] + r[0] * L * f, c[1] + r[1] * L * f
                sign(X + ox * .36, 3.52 + e0, Z + oz * .36, r, (ox, oz), w_, .98, n, bg, tc, 'h'); backing(X + ox * .14, 3.52 + e0, Z + oz * .14, r, w_ + .04, 1.02, .28, '#3c3e42'); cntH += 1; done = True
        if not done and h > 7.5 and L > 2.2 and dist > .9:
            m_ = max(1, int(L / 3.3)); S_ = vslot.setdefault(k, {}); o = sorted((abs(q / m_ - f0), q) for q in range(m_ + 1) if S_.get(q, 4.35) + 2.2 < min(h - .4, 15))
            if o and o[0][0] * L < 14:
                q = o[0][1]; f = min(.97, max(.03, q / m_)); y0 = S_.get(q, 4.35); cj = CJK.search(n); ln = len(n.replace(' ', '')) if cj else sum(G(ch)[1] for ch in n)
                H_ = min(max(2.1, ln * (.72 if cj else .62) + .3), 5.4, min(h - .4, 15) - y0); W_ = .92 if cj else .8; S_[q] = y0 + H_ + .25
                X, Z = c[0] + r[0] * L * f + ox * (.3 + W_ / 2), c[1] + r[1] * L * f + oz * (.3 + W_ / 2); Y = y0 + H_ / 2 + e0; md = 'v' if cj else 'rot'
                for sg in (1, -1):     # 招牌垂直於牆，兩面都看得到；r2 是觀看者的右方 = 上 x 法線
                    nn = (r[0] * sg, r[1] * sg); r2 = (nn[1], -nn[0]); sign(X + nn[0] * .16, Y, Z + nn[1] * .16, r2, nn, W_, H_, n, bg, tc, md)
                backing(X, Y, Z, (ox, oz), W_ + .05, H_ + .05, .16, '#3c3e42'); cntV += 1; done = True
        if done: break
    if done: used.setdefault(n, []).append((x, z))
# 沒有店家資料的店面：只放遮雨棚，不編造店名
aw = 0
for k, (i, a, c, (ox, oz), L, dist, rn, h, e0, shop, kind) in enumerate(walls):
    if shop and L > 3.5 and not hslot.get(k) and kind not in ('hospital', 'office') and hsh('awn', i, round(a[0])) < .6:
        M(VCOL, a[0], a[1], True).quad([(c[0] + ox * 1.1, 3.35 + e0, c[1] + oz * 1.1), (a[0] + ox * 1.1, 3.35 + e0, a[1] + oz * 1.1), (a[0], 3.95 + e0, a[1]), (c[0], 3.95 + e0, c[1])], [(0, 0)] * 4, (ox, 1.8, oz), lin(['#b6392f', '#2c7a5b', '#33589a', '#d9d4c8', '#e0892b', '#6b6e74'][int(hsh('aw', i, round(a[0])) * 6)], .2)); aw += 1
# 大樓名稱
bn = 0
for i, ks in byb.items():
    b = blds[i]; n = clean_name(b['name'])
    if not n or not CJK.search(n) or b['kind'] in ('apartments', 'residential', 'house') or (b['h'] < 9 and b['kind'] != 'temple'): continue
    w = walls[max(ks, key=lambda k: walls[k][4])]; _, a, c, (ox, oz), L, *_r = w; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L)
    if L < 5: continue
    tp = b['kind'] == 'temple'; H_ = 1.1 if tp else min(2.4, b['h'] * .1, L * .9 / len(n) / .78); y = (4.4 if tp else b['h'] - H_ * .75 - .3) + b['e']; W_ = min(L * .95, len(n) * H_ * .86 + .6); mx, mz = (a[0] + c[0]) / 2, (a[1] + c[1]) / 2
    sign(mx + ox * .3, y, mz + oz * .3, r, (ox, oz), W_, H_, n, '#8e1b16' if tp else '#22304a', 1 if tp else 0, 'h'); backing(mx + ox * .11, y, mz + oz * .11, r, W_ + .05, H_ + .05, .2, '#3c3e42'); bn += 1
for ch in '微笑單車捷運站停場0123456789今日特餐歡迎光臨營業中現做便當手工水餃外帶九折牛肉麵珍珠奶茶午間套新品上市' + ''.join(t.get('name', '') for t in ntags.values() if t.get('railway') in ('station', 'halt')):
    if ord(ch) in CMAP: G(ch)
log('橫式招牌', cntH, '直式招牌', cntV, '遮雨棚', aw, '大樓名', bn, '用字', len(glyph))
assert (len(glyph) + 1) / PER < AH // CELL, '字型圖集放不下'
im = Image.new('L', (AW, AH), 0); d_ = ImageDraw.Draw(im)
for ch, (k, ad) in glyph.items():
    d_.text(((k % PER) * CELL + 3, (k // PER) * CELL + 3 + EM * .87), ch, font=fnt, fill=255, anchor='ls', stroke_width=1, stroke_fill=255)
open(OUT + '/glyphs.bin', 'wb').write(struct.pack('>II', AW, AH) + im.tobytes())
if os.environ.get('SHOW'): im.crop((0, 0, 1400, 600)).save(os.environ['SHOW'])
