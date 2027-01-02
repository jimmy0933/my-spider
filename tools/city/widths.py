# 路寬：地圖上的車道數常常標錯（錦州街被標成 6 線），改用兩側建築的實際距離推算（由 build_city.py 執行）
def widths():
    B = [p for _, p, t in polys() if p is not None and t.get('building') not in (None, 'no', 'roof', 'bridge', 'train_station') and num(t.get('layer')) >= 0 and num(t.get('min_height')) < 3]
    T = STRtree(B); R = [r for r in roads if not r['br'] and r['c'] not in ('service', 'pedestrian')]; O, D, K = [], [], []
    for i, r in enumerate(R):
        ln = LineString([nodes[n] for n in r['n']]); s = min(4, ln.length / 2)
        while s <= ln.length - min(3, ln.length / 2):
            a, b = ln.interpolate(max(0, s - .5)), ln.interpolate(min(ln.length, s + .5)); m = ln.interpolate(s); L = a.distance(b) or 1; u = (b.x - a.x) / L, (b.y - a.y) / L
            for sd in (1, -1): O.append((m.x, m.y)); D.append((-u[1] * sd, u[0] * sd)); K.append(i)
            s += 6
    O, D, K = np.array(O), np.array(D), np.array(K)
    ray = shapely.linestrings(np.stack([O + D * .2, O + D * 45], 1)); q, j = T.query(ray, predicate='intersects'); hit = np.full(len(O), np.nan)
    d = shapely.distance(shapely.points(O[q]), shapely.intersection(ray[q], np.array(B, object)[j])); np.minimum.at(hh := np.full(len(O), 1e9), q, d); hit = np.where((hh < 1e8) & (hh > 1.2), hh, np.nan)
    H = hit.reshape(-1, 2); P = O[::2]; K = K[::2]; U = D[::2]
    key = [(r['name'] or r['id'], r['one']) for r in R]; grp = {}
    for n, i in enumerate(K): grp.setdefault(key[i], []).append(n)
    grp = {k: np.array(v) for k, v in grp.items()}; own = {}
    for n, i in enumerate(K): own.setdefault(i, []).append(n)
    # 有沒有同名的對向車道（中間是分隔島）
    tags = {}
    for i, r in enumerate(R): tags[key[i]] = max(tags.get(key[i], 0), r['tg'])
    mid = lambda v, q: float(np.nanpercentile(v, q)) if (~np.isnan(v)).sum() > 2 else None
    for i, r in enumerate(R):
        if i not in own: continue
        o = np.array(own[i]); c = P[o].mean(0); g = grp[key[i]]; near = g[np.hypot(*(P[g] - c).T) < max(110, LineString([nodes[n] for n in r['n']]).length / 2)]; wide = g[np.hypot(*(P[g] - c).T) < 420]; small = r['c'] in ('residential', 'unclassified', 'living_street'); h = H[near]; twin = 99
        if r['one'] and r['name'] and not small:
            far = near[(U[near] @ U[o[0]]) < -.8]
            if len(far): v = P[far] - c; t = np.abs(v @ U[o[0]]); t = t[(t > 6) & (t < 45)]; twin = float(np.median(t)) if len(t) else 99
        r['w0'] = r['w']
        if twin < 99:          # 有分隔島：靠建築那側扣掉人行道，中間扣掉分隔島
            s = np.nanmin(h, 1); s = s[~np.isnan(s)]
            if len(s) < 3: continue
            side = float(np.percentile(s, 40)); ref = mid(np.nanmin(H[wide], 1), 40); side = min(ref * 1.1, max(ref * .9, side)) if ref else side; r['w'] = round(min(18, max(6.4, min(2 * (side - 4.6), twin - 1.6))), 1); r['row'] = side * 2; continue
        W = h.sum(1); W = W[~np.isnan(W)]
        if len(W) < 3: 
            if not small and not r['one'] and r['w'] > 13.5: r['w'] = 13.5
            continue
        row = float(np.percentile(W, 30)); ref = mid(H[wide].sum(1), 30); row = min(ref * 1.12, max(ref * .88, row)) if ref else row; r['row'] = row
        side = 1.0 if row < 8 else 1.5 if row < 11 else 2.2 if row < 17 else 3.4 if row < 26 else 4.6      # 每側人行道（騎樓算在建築裡）
        w = row - 2 * side; top = {'residential': 8.4, 'unclassified': 8.4, 'living_street': 7}.get(r['c'], 15 if r['one'] else 24 if tags[key[i]] > 4 else 15.5 if tags[key[i]] != 2 else 12)
        if r['name'].rstrip('一二三四五六七八九十段').endswith('街') and not small: top = min(top, 8 if r['one'] else 10.4)      # 「街」比「路」小：來回各一線加路邊停車
        r['w'] = round(min(top, max(3.4 if small else 5.6, w)), 1)
    for r in R: r['ln'] = max(1, round((r['w'] - .4) / 3.2)) if r['one'] else 4 if 19 > r['w'] >= 12.6 else 2 * max(1, round((r['w'] / 2 - .4) / 3.2)) if r['w'] >= 19 else 2
    for r in R: r['bay'] = r['c'] == 'tertiary' and not r['one'] and r['ln'] == 2 and r['w'] >= 9.4      # 路邊停車格
    S_ = {}
    for r in R: S_.setdefault(r['name'], []).append((r.get('w0', r['w']), r['w'], r.get('row', 0), LineString([nodes[n] for n in r['n']]).length))
    for n in '錦州街 農安街 德惠街 吉林路 長春路 林森北路 民生西路 民生東路二段 民生東路三段 松江路 建國北路二段 新生北路二段 南京東路二段 民權東路二段 中山北路二段 復興北路 長安東路二段 合江街 龍江路 遼寧街 四平街 伊通街 天津街 雙城街 赤峰街 一江街 朱崙街 興安街 五常街 錦西街 承德路二段'.split():
        if n in S_: a = np.array(S_[n]); w = a[:, 3]; log('路寬', n, '原', round(float((a[:, 0] * w).sum() / w.sum()), 1), '→', round(float((a[:, 1] * w).sum() / w.sum()), 1), f'({a[:, 1].min()}～{a[:, 1].max()})', '樓距', round(float(np.median(a[:, 2])), 1))
widths()
