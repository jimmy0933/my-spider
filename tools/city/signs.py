# 由 build_city.py 以 exec 執行：把真實店家放到最近的街邊牆面，招牌文字用字型圖集逐字拼出來。
import pyarrow.parquet as pq
from PIL import Image, ImageDraw, ImageFont
from fontTools.ttLib import TTCollection
FONT = '/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'
CMAP = TTCollection(FONT).fonts[0].getBestCmap(); EM, CELL = 48, 54
# 台灣招牌常見的字：0 備用、1 粗黑、2 粗明、3 圓體、4 楷書。圓體是 justfont 粉圓（SIL OFL），路徑用 HUNINN 指定
from fontTools.ttLib import TTFont
NOTO = '/usr/share/fonts/opentype/noto/Noto'; FONTS = [(FONT, 0, 1), (NOTO + 'SansCJK-Black.ttc', 3, 0), (NOTO + 'SerifCJK-Black.ttc', 3, 0), (os.environ.get('HUNINN', ''), 0, 1), ('/usr/share/fonts/truetype/cns11643/TW-Kai-98_1.ttf', 0, 1)]
FT = []
for f_, i_, w_ in FONTS:
    if not os.path.exists(f_): log('缺字型', f_); FT.append(None); continue
    FT.append((ImageFont.truetype(f_, EM, index=i_), (TTCollection(f_).fonts[i_] if f_.endswith('ttc') else TTFont(f_)).getBestCmap(), w_))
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
KIND = [('dental', '牙醫診所'), ('pharmacy', '處方箋調劑'), ('clinic', '診所'), ('coffee', '咖啡'), ('cafe', '咖啡輕食'), ('bakery', '烘焙'), ('dessert', '甜點'), ('beverage', '飲料外帶'), ('fast_food', '內用外帶'), ('eatery', '小吃'), ('restaurant', '餐廳'),
        ('fashion', '服飾'), ('beauty', '美髮美容'), ('electronics', '手機電腦'), ('hardware', '五金家居'), ('flowers', '花藝禮品'), ('books', '書籍文具'), ('sporting', '運動用品'), ('real_estate', '不動產'), ('bank', '銀行'), ('hotel', '旅店'), ('gym', '健身'), ('travel', '旅行社'), ('automotive', '汽車保養'), ('food', '食品')]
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
    if BAN.search(o['name'] or '') or '奇異鳥' in (o['name'] or ''): continue      # 奇異鳥另外在 special.py 做
    nm_ = clean_name(nm_)
    if not nm_: continue
    ad = o['addr'] or ''; fl = floor_of(ad)
    sc = o['confidence'] + (.35 if CJK.search(nm_) else 0) + (.3 if fl in (0, 1) else 0) + (.25 if o['brand'] else 0) + (.2 if 'convenience' in cat else 0) - (.25 if 'beauty' in cat else 0) + (.1 if ad else 0)
    sub = ''
    if CJK.search(nm_):      # 副標：店家自己的英文名，沒有就寫行業別
        e_ = max(re.findall(r"[A-Za-z][A-Za-z'&. ]{3,20}[A-Za-z]", o['name'] or ''), key=len, default=''); sub = e_ if 5 <= len(e_) <= 20 and not re.search('taipei|store|shop|branch', e_.lower()) else next((v for k_, v in KIND if k_ in cat), '')
    pois.append((sc, nm_, cat, fl, road_of(ad), x, z, sub))
pois.sort(key=lambda q: (-q[0], q[1])); log('店家候選', len(t_), '→', len(pois))

# ---- 字型圖集
glyph = {}
def G(ch, f=0):
    if f and (FT[f] is None or ord(ch) not in FT[f][1]): f = 0
    if (ch, f) not in glyph: glyph[ch, f] = (len(glyph) + 1, min(1.0, FT[f][0].getlength(ch) / EM))
    return glyph[ch, f]
AW = 4096; PER = AW // CELL
PAL = {'food': [('#c41c20', 0), ('#f6efdd', 2), ('#f2b81f', 2), ('#7a1d17', 1), ('#1f1f22', 1), ('#e26a1c', 0)], 'cafe': [('#3a2a20', 0), ('#f4f0e6', 3), ('#2f5a46', 0), ('#1f1f22', 0)],
       'health': [('#1f8a5b', 0), ('#f4f7f5', 3), ('#1d62ae', 0)], 'store': [('#1b56a3', 0), ('#f5f5f0', 3), ('#1f1f22', 0), ('#b5202a', 0), ('#f2c21f', 3), ('#5a2d78', 0)],
       'office': [('#20324f', 0), ('#f2f2ee', 3), ('#1d6a6a', 0), ('#3a3d42', 0)], 'beauty': [('#f3dfe2', 3), ('#2a2326', 0), ('#8a4a66', 0), ('#f5f1ea', 3)]}
# 連鎖店：底色、字色、字體、色帶（由下往上的比例與顏色）、招牌上的字。只用配色與文字表現，不含商標圖樣
def _c(bg, ink, f=1, bands=(), show=None): return dict(bg=bg, ink=ink, f=f, bands=bands, show=show)
_7 = _c('#f4f4ef', 4, 1, ((.0, .1, '#1b7a45'), (.13, .21, '#d5222b'), (.24, .32, '#ee7a1c')), '7-ELEVEN'); _F = _c('#f5f6f4', 3, 1, ((.78, 1, '#1f9a55'), (0, .22, '#1480c4')), 'FamilyMart 全家')
_H = _c('#f5f5f2', 2, 1, ((0, .2, '#d3202c'), (.82, 1, '#1d4fa0')), '萊爾富 Hi-Life'); _S = _c('#0f5c3e', 0, 1, (), 'STARBUCKS 星巴克'); _W = _c('#138a8e', 0, 1, ((0, .1, '#f4f4f0'),), '屈臣氏 watsons')
CHAIN = {'7-ELEVEN': _7, '7-Eleven': _7, '統一超商': _7, '全家': _F, 'FamilyMart': _F, 'Family Mart': _F, '萊爾富': _H, 'Hi-Life': _H, 'OK超商': _c('#d8281e', 0, 1, ((0, .16, '#f4c21c'),)), 'OK便利': _c('#d8281e', 0, 1, ((0, .16, '#f4c21c'),)), 'OKmart': _c('#d8281e', 0, 1, ((0, .16, '#f4c21c'),)),
  '麥當勞': _c('#26272a', 1, 1, ((0, .1, '#f4b81c'),), "麥當勞 McDonald's"), "McDonald": _c('#26272a', 1, 1, ((0, .1, '#f4b81c'),), "麥當勞 McDonald's"), '星巴克': _S, 'Starbucks': _S, '摩斯': _c('#1d7a43', 0, 1, ((0, .14, '#d5232c'),), 'MOS BURGER 摩斯漢堡'), '肯德基': _c('#c1121f', 0, 1, ((0, .14, '#f4f4f0'),), 'KFC 肯德基'),
  '路易莎': _c('#26211e', 0, 2, (), 'LOUISA COFFEE 路易莎'), 'Louisa': _c('#26211e', 0, 2, (), 'LOUISA COFFEE 路易莎'), 'Cama': _c('#f3c521', 3, 1, (), 'cama café'), 'cama': _c('#f3c521', 3, 1, (), 'cama café'), '伯朗咖啡': _c('#4b2a1c', 1, 2), '丹堤咖啡': _c('#1f4a36', 1, 2), '怡客咖啡': _c('#8e2420', 0, 2), '85度C': _c('#5c1a1a', 0, 1),
  '50嵐': _c('#f5cf1d', 3, 4, ((0, .1, '#1e4f9c'), (.9, 1, '#1e4f9c'))), '清心福全': _c('#f6f6f0', 4, 1, ((0, .16, '#2f8f4a'), (.86, 1, '#f08a1e'))), 'CoCo': _c('#f07d1a', 0, 3), '可不可': _c('#1b2b4a', 1, 2), '迷客夏': _c('#3f7f4b', 0, 3), '天仁茗茶': _c('#1d4f38', 1, 4), '大苑子': _c('#5da83a', 0, 3),
  '全聯': _c('#1b55a8', 0, 1, ((0, .18, '#d8232a'),), '全聯福利中心'), '屈臣氏': _W, 'Watsons': _W, '康是美': _c('#f4f4f0', 5, 1, ((0, .18, '#ea7420'),), '康是美 COSMED'), '寶雅': _c('#d5186c', 0, 3), '美廉社': _c('#d3262e', 1, 1), '家樂福': _c('#f5f5f2', 3, 1, ((0, .14, '#d8232a'), (.86, 1, '#1c56a5'))), '大樹': _c('#4a9a3c', 0, 3), '聖德科斯': _c('#4c7f3a', 0, 3), '義美': _c('#f4efe0', 2, 4, ((0, .12, '#c41c20'),)),
  '八方雲集': _c('#f2c11d', 2, 4, ((0, .12, '#c41c20'), (.88, 1, '#c41c20'))), '三商巧福': _c('#c8191f', 0, 4), '鬍鬚張': _c('#c8191f', 1, 4), '吉野家': _c('#e8731a', 0, 4, ((0, .12, '#26272a'),)), '必勝客': _c('#c6141d', 0, 1), 'Subway': _c('#12633a', 1, 1), '拉亞漢堡': _c('#e35a1c', 0, 3), '麥味登': _c('#f3c11b', 2, 3), '爭鮮': _c('#1d4fa0', 0, 1, ((0, .14, '#d8232a'),)), '永和豆漿': _c('#f6f1e0', 2, 4), '大戶屋': _c('#3a2b22', 0, 4), '老虎醬': _c('#e07b1c', 0, 4), '胖老爹': _c('#d8281e', 1, 3),
  '國泰世華': _c('#16783f', 0, 1, (), '國泰世華銀行'), '國泰人壽': _c('#16783f', 0, 1), '台北富邦': _c('#f4f6f6', 3, 1, ((0, .16, '#1b9ab0'),), '台北富邦銀行'), '富邦': _c('#f4f6f6', 3, 1, ((0, .16, '#1b9ab0'),)), '中國信託': _c('#f5f6f4', 4, 1, ((0, .14, '#12806a'), (.14, .2, '#d8232a')), '中國信託銀行'), '玉山': _c('#10857c', 0, 1, (), '玉山銀行'), '台新': _c('#c2182b', 0, 1), '永豐': _c('#f5f5f2', 2, 1, ((0, .14, '#c41c20'),), '永豐銀行'), '新光': _c('#b5172a', 0, 1), '合作金庫': _c('#1b4f95', 0, 4, ((0, .12, '#c41c20'),), '合作金庫銀行'), '彰化商業': _c('#1f4f86', 0, 4, (), '彰化銀行'), '彰化銀行': _c('#1f4f86', 0, 4), '華南': _c('#b81c24', 0, 4, (), '華南銀行'), '第一': _c('#1c6b46', 0, 4), '台灣銀行': _c('#1f4f86', 1, 4, (), '臺灣銀行'), '臺灣銀行': _c('#1f4f86', 1, 4), '土地銀行': _c('#1f6b3c', 1, 4), '上海商業': _c('#1f3f78', 1, 4, (), '上海商業儲蓄銀行'), '兆豐': _c('#8a6a2c', 0, 4), '南山人壽': _c('#1d4fa0', 0, 1),
  '中華電信': _c('#1379c0', 0, 1), '台灣大哥大': _c('#f0731a', 0, 1), '遠傳': _c('#d2182a', 0, 1), '神腦': _c('#f07f1c', 0, 1), '信義房屋': _c('#1f6b45', 0, 1, ((0, .14, '#e9b11f'),)), '永慶': _c('#f3b81c', 3, 1, ((0, .14, '#1d6a3c'),)), '住商': _c('#d8281e', 0, 1), '中信房屋': _c('#1d4fa0', 0, 1, ((0, .14, '#d8281e'),)), '台灣房屋': _c('#c41c20', 0, 1), '寶島眼鏡': _c('#1c3f94', 0, 1, ((0, .14, '#d8281e'),)), '小林髮廊': _c('#c41c20', 0, 1), '曼都': _c('#26272a', 0, 2), '誠品': _c('#3a352f', 0, 2), 'Nike': _c('#1b1b1d', 0, 1), 'NET': _c('#f4f4f2', 3, 1), 'UNIQLO': _c('#d2122a', 0, 1)}
def chain(n): return next((v for k, v in CHAIN.items() if n.startswith(k)), None)
def colors(n, cat):
    v = chain(n)
    if v: return v['bg'], v['ink']
    g = 'food' if any(k in cat for k in ('restaurant', 'eatery', 'food', 'bakery', 'dessert')) else 'cafe' if any(k in cat for k in ('cafe', 'coffee', 'beverage')) else 'health' if any(k in cat for k in ('clinic', 'pharm', 'hospital', 'dental')) \
        else 'beauty' if 'beauty' in cat else 'store' if any(k in cat for k in ('store', 'shop', 'market')) else 'office'
    return PAL[g][int(hsh('pal', n) * len(PAL[g]))]
TXT = tuple(i / 6 for i in range(7))      # 頂點 alpha：白、黃、紅、深藍、綠、橘、鏤空立體字（字色＝底色）
def sign(x, y, z, r, n, w, h, text, bg, tc, mode, depth=.16, f=1, bands=(), sub='', look=0):
    """招牌面：中心 (x,y,z)，r=觀看者的右方，n=面向觀看者。mode: h 橫寫 / v 直寫 / rot 英文轉 90 度 / cut 沒有底板的立體字
    look: 0 素面、1 外框、2 左側圓形店徽、3 下緣色帶、4 上下雙線"""
    m = M(SIGN, x, z, True); E0 = (.5 * CELL / AW, .5 * CELL / AH); INK = ('#f2f2ee', '#f6c02a', '#b01218', '#14233f', '#157040', '#e46a18')
    def quad(a0, b0, a1, b1, d, uv, turn=False, c=lin(bg, TXT[tc])):   # a: 右、b: 上（公尺，相對中心）
        P = [(x + r[0] * a + n[0] * d, y + b, z + r[1] * a + n[1] * d) for a, b in ((a0, b0), (a1, b0), (a1, b1), (a0, b1))]
        u0, v0, u1, v1 = uv; q = [(u0, v1), (u1, v1), (u1, v0), (u0, v0)]
        if turn: q = [(u1, v1), (u1, v0), (u0, v0), (u0, v1)]        # 文字由上往下讀
        m.quad(P, q, (n[0], 0, n[1]), c, (r[0], 0, r[1]))
    def fill(a0, b0, a1, b1, d, col): quad(a0, b0, a1, b1, d, (*E0, *E0), False, lin(col, 0))
    def uv(ch, f):
        k, ad = G(ch, f); X, Y = (k % PER) * CELL + 3, (k // PER) * CELL + 3
        return X / AW, Y / AH, (X + ad * EM) / AW, (Y + EM) / AH
    def row(t, a0, b0, a1, b1, f, d=.05, c=lin(bg, TXT[tc]), big=1.0):      # 一行字放進長方形，太長就壓窄
        L, H = a1 - a0, b1 - b0; tot = sum(G(ch, f)[1] for ch in t) or 1; g = min(H * big, L / tot * 1.45); k = min(1.0, L / (tot * g)); p = (a0 + a1) / 2 - tot * g * k / 2; cy = (b0 + b1) / 2
        for ch in t:
            a = G(ch, f)[1] * g * k
            if ch != ' ': quad(p, cy - g / 2, p + a, cy + g / 2, d, uv(ch, f), False, c)
            p += a
    if mode == 'cut':
        for d, c in ((0, lin('#1d1f22', 1)), (.06, lin('#1d1f22', 1)), (.12, lin(bg, 1))): row(text, -w / 2, -h / 2, w / 2, h / 2, f, d, c, 1.0)
        return
    if mode == 'cutv':      # 直式立體字：由上往下
        st = h / len(text)
        for i, ch in enumerate(text):
            for d, c in ((0, lin('#1d1f22', 1)), (.06, lin('#1d1f22', 1)), (.12, lin(bg, 1))): row(ch, -w / 2, h / 2 - st * (i + 1), w / 2, h / 2 - st * i, f, d, c, 1.0)
        return
    X, Y = w / 2, h / 2; quad(-X, -Y, X, Y, 0, (*E0, *E0)); ink = INK[tc]
    for b0, b1, col in bands:
        if mode == 'h': fill(-X, -Y + h * b0, X, -Y + h * b1, .025, col)
        else: e = min(.9, h * .16); fill(-X, -Y + e * b0, X, -Y + e * b1, .025, col); fill(-X, Y - e * (1 - b0), X, Y - e * (1 - b1), .025, col) if b0 > .5 else None
    x0, x1, y0, y1 = -X + .05 * w, X - .05 * w, -Y + .1 * h, Y - .1 * h
    if bands: lo = max([b for a, b, c in bands if b < .5] + [0]); hi = min([a for a, b, c in bands if a > .5] + [1]); y0, y1 = (-Y + h * (lo + .05), -Y + h * (hi - .05)) if mode == 'h' else (-Y + min(.9, h * .16) * lo + .08, Y - .1)
    elif look == 1:
        e, t = .05, .035
        for q in ((-X + e, -Y + e, X - e, -Y + e + t), (-X + e, Y - e - t, X - e, Y - e), (-X + e, -Y + e, -X + e + t, Y - e), (X - e - t, -Y + e, X - e, Y - e)): fill(*q, .025, ink)
        if mode == 'v': y0, y1 = -Y + .14, Y - .14
    elif look == 2:      # 圓形店徽：店名第一個字
        R = min(h * .38, w * .2) if mode == 'h' else w * .38; cx, cy = (-X + R + .1, 0) if mode == 'h' else (0, Y - R - .08); ch = text[0]; K = 14
        m.poly([(x + r[0] * (cx + R * math.cos(t)) + n[0] * .025, y + cy + R * math.sin(t), z + r[1] * (cx + R * math.cos(t)) + n[1] * .025) for t in [i * 2 * math.pi / K for i in range(K)]], [E0] * K, (n[0], 0, n[1]), lin(ink, 0), [q for i in range(1, K - 1) for q in (0, i, i + 1)], (r[0], 0, r[1]))
        dk = sum(lin(bg)[:3]) < .9; row(ch, cx - R * .66, cy - R * .66, cx + R * .66, cy + R * .66, f, .05, lin(ink, TXT[3 if sum(lin(ink)[:3]) > .9 else 0]))
        if mode == 'h': x0 = cx + R + .08
        else: y1 = cy - R - .06
    elif look == 3 and mode == 'h': fill(-X, -Y, X, -Y + h * .13, .025, ink); y0 = -Y + h * .17
    elif look == 4:
        for q in (-Y + .05, Y - .085): fill(-X, q, X, q + .035, .025, ink)
    if mode == 'v':
        t = text.replace(' ', ''); nc = 2 if len(t) > 8 else 1; m_ = math.ceil(len(t) / nc); st = (y1 - y0) / m_; g = min(w * .86 / nc, st * .98)      # 店名太長就分兩行，右邊先讀
        for i, ch in enumerate(t): cx_ = 0 if nc == 1 else w * (.225 if i < m_ else -.225); cy = y1 - st * (i % m_ + .5); ad = G(ch, f)[1] * g; quad(cx_ - ad / 2, cy - g / 2, cx_ + ad / 2, cy + g / 2, .05, uv(ch, f))
    elif mode == 'rot':
        L, H = y1 - y0, w; tot = sum(G(ch, f)[1] for ch in text); g = min(H * .78, L / tot * 1.45); k = min(1.0, L / (tot * g)); p = -tot * g * k / 2
        for ch in text:
            a = G(ch, f)[1] * g * k
            if ch != ' ': quad(-g / 2, -p - a, g / 2, -p, .05, uv(ch, f), True)
            p += a
    elif sub and not bands: yc = y0 + (y1 - y0) * .30; row(text, x0, yc, x1, y1, f); row(sub, x0 + (x1 - x0) * .1, y0, x1 - (x1 - x0) * .1, yc - .02, 1, .05, big=.92)
    else: row(text, x0, y0, x1, y1, f)
AH = 4096
def backing(x, y, z, r, w, h, d, col): M(VCOL, x, z, True).box(x, y, z, w, h, d, lin(col, .2), math.atan2(-r[1], r[0]))

WT = STRtree([LineString([w[1], w[2]]) for w in walls]); hslot, vslot, used = {}, {}, {}
byb = {}
for k, w in enumerate(walls): byb.setdefault(w[0], []).append(k)
def seg(w): a, c = w[1], w[2]; return a, c
cntH = cntV = 0
for sc, n, cat, fl, road, x, z, sub in pois:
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
        bg, tc = colors(n, cat); ck = chain(n); u_ = hsh('look', n); g_ = 'kai' if any(q_ in cat for q_ in ('restaurant', 'eatery')) else 'x'; fo = ck['f'] if ck else (1 if u_ < .3 else 4 if u_ < .62 else 3 if u_ < .82 else 2) if g_ == 'kai' else (1 if u_ < .5 else 3 if u_ < .76 else 2 if u_ < .9 else 4); fo = fo if ck or len(glyph) < 3800 else 1; bd = ck['bands'] if ck else (); ttl = (ck and ck['show']) or n; lk = 0 if ck else int(hsh('lk', n) * 5); f0 = ((x - c[0]) * r[0] + (z - c[1]) * r[1]) / L; f0 = min(.999, max(0, f0))
        if not up and shop and L > 2.8:
            m_ = max(1, int(L / 4.4)); S_ = hslot.setdefault(k, {}); o = sorted((abs((q + .5) / m_ - f0), q) for q in range(m_) if q not in S_)
            if o and o[0][0] * L < 16:
                q = o[0][1]; S_[q] = 1; f = (q + .5) / m_; w_ = min(L / m_ - .25, 5.2); X, Z = c[0] + r[0] * L * f, c[1] + r[1] * L * f
                sign(X + ox * .36, 3.52 + e0, Z + oz * .36, r, (ox, oz), w_, 1.06, ttl, bg, tc, 'h', f=fo, bands=bd, sub=sub if hsh('sub', n) < .75 else '', look=lk); backing(X + ox * .14, 3.52 + e0, Z + oz * .14, r, w_ + .04, 1.1, .28, '#3c3e42'); cntH += 1; done = True
        if (not done or ck or hsh('vv', n, round(x)) < .72) and h > 7.5 and L > 2.2 and dist > .9:
            m_ = max(1, int(L / 3.3)); S_ = vslot.setdefault(k, {}); o = sorted((abs(q / m_ - f0), q) for q in range(m_ + 1) if S_.get(q, 4.35) + 2.2 < min(h - .4, 15))
            if o and o[0][0] * L < 14:
                q = o[0][1]; f = min(.97, max(.03, q / m_)); y0 = S_.get(q, 4.35); cj = CJK.search(n); ln = len(n.replace(' ', '')) if cj else sum(G(ch)[1] for ch in n)
                two = cj and ln > 8; ln = math.ceil(ln / 2) if two else ln; H_ = min(max(2.1, ln * (.72 if cj else .62) + .3), 5.4, min(h - .4, 15) - y0); W_ = 1.35 if two else .92 if cj else .8; S_[q] = y0 + H_ + .25
                X, Z = c[0] + r[0] * L * f + ox * (.3 + W_ / 2), c[1] + r[1] * L * f + oz * (.3 + W_ / 2); Y = y0 + H_ / 2 + e0; md = 'v' if cj else 'rot'
                for sg in (1, -1):     # 招牌垂直於牆，兩面都看得到；r2 是觀看者的右方 = 上 x 法線
                    nn = (r[0] * sg, r[1] * sg); r2 = (nn[1], -nn[0]); sign(X + nn[0] * .16, Y, Z + nn[1] * .16, r2, nn, W_, H_, n, bg, tc, md, f=fo, bands=bd, look=lk if md == 'v' else min(lk, 1))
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
    b = blds[i]; n = clean_name('康寧大廈' if '奇異鳥' in b['name'] else b['name'])
    if not n or not CJK.search(n) or b['kind'] == 'house' or '時春詠園' in n or (b['h'] < 9 and b['kind'] != 'temple'): continue
    w = walls[max(ks, key=lambda k: walls[k][4])]; _, a, c, (ox, oz), L, *_r = w; r = ((a[0] - c[0]) / L, (a[1] - c[1]) / L)
    if L < 5: continue
    tp = b['kind'] == 'temple'; H_ = 1.1 if tp else min(2.4, b['h'] * .1, L * .9 / len(n) / .78); y = (4.4 if tp else b['h'] - H_ * .75 - .3) + b['e']; W_ = min(L * .95, len(n) * H_ * .86 + .6); mx, mz = (a[0] + c[0]) / 2, (a[1] + c[1]) / 2
    if tp: sign(mx + ox * .3, y, mz + oz * .3, r, (ox, oz), W_, H_, n, '#8e1b16', 1, 'h', f=4, look=1); backing(mx + ox * .11, y, mz + oz * .11, r, W_ + .05, H_ + .05, .2, '#3c3e42')
    elif b['kind'] in ('apartments', 'residential') or b['h'] < 44 and hsh('bv', i) < .72:      # 住宅與老大樓：樓名直寫在牆角，大門旁再一塊
        col = '#d9b566' if hsh('bm', i) < .5 else '#e3e6e8'; fo = 4 if hsh('bf', i) < .6 else 1; g_ = min(1.5, (b['h'] - 7) * .5 / len(n), L * .2)
        if g_ < .4: continue
        u = L / 2 - g_ * .5 - .35; sg = 1 if hsh('bs', i) < .5 else -1; sign(mx + r[0] * u * sg + ox * .1, b['h'] + b['e'] - .8 - g_ * len(n) * .54, mz + r[1] * u * sg + oz * .1, r, (ox, oz), g_, g_ * len(n) * 1.08, n, col, 6, 'cutv', f=fo)
        q = min(.62, 3.4 / len(n)); u2 = min(u, 3.2) * -sg
        if b['h'] > 11: sign(mx + r[0] * u2 + ox * .3, 4.5 + b['e'] + q * len(n) * .54, mz + r[1] * u2 + oz * .3, r, (ox, oz), q + .3, q * len(n) * 1.08 + .3, n, '#3a322c' if hsh('bp', i) < .6 else '#7c1d1a', 1, 'v', f=fo, look=1); backing(mx + r[0] * u2 + ox * .14, 4.5 + b['e'] + q * len(n) * .54, mz + r[1] * u2 + oz * .14, r, q + .34, q * len(n) * 1.08 + .34, .28, '#3c3e42')
    else:      # 大樓名：沒有底板的立體金屬字，屋頂下緣與大門上方各一組
        sign(mx + ox * .1, y, mz + oz * .1, r, (ox, oz), W_, H_, n, '#e3e6e8' if hsh('bm', i) < .6 else '#d9b566', 6, 'cut', f=1 if hsh('bf', i) < .5 else 4)
        if b['h'] > 14: sign(mx + ox * .1, 4.75 + b['e'], mz + oz * .1, r, (ox, oz), min(L * .6, len(n) * .8), .8, n, '#e3e6e8' if hsh('bm', i) < .6 else '#d9b566', 6, 'cut', f=1 if hsh('bf', i) < .5 else 4)
    bn += 1
for ch in '微笑單車捷運站停場0123456789今日特餐歡迎光臨營業中現做便當手工水餃外帶九折牛肉麵珍珠奶茶午間套新品上市' + ''.join(t.get('name', '') for t in ntags.values() if t.get('railway') in ('station', 'halt')):
    if ord(ch) in CMAP: G(ch, 1)
for ch in "奇異鳥美語Annie's School時春詠園":
    for f_ in (1, 3, 4): G(ch, f_)
log('橫式招牌', cntH, '直式招牌', cntV, '遮雨棚', aw, '大樓名', bn, '用字', len(glyph))
assert (len(glyph) + 1) / PER < AH // CELL, '字型圖集放不下'
im = Image.new('L', (AW, AH), 0); d_ = ImageDraw.Draw(im)
for (ch, f_), (k, ad) in glyph.items():
    d_.text(((k % PER) * CELL + 3, (k // PER) * CELL + 3 + EM * (.87, .85, .85, .87, .80)[f_]), ch, font=FT[f_][0], fill=255, anchor='ls', stroke_width=FT[f_][2], stroke_fill=255)
open(OUT + '/glyphs.bin', 'wb').write(struct.pack('>II', AW, AH) + im.tobytes())
if os.environ.get('SHOW'): im.crop((0, 0, 1400, 600)).save(os.environ['SHOW'])
