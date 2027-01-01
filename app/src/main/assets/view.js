/* 蜘蛛人 3D：Three.js r159 寫實渲染引擎（PBR 摩天大樓、關節骨架蜘蛛人、動態光影與反光、3D 射絲） */
'use strict';

const View = (() => {
  const V3 = THREE.Vector3;
  const PI = Math.PI;
  const cv = $('c');
  const coarse = matchMedia('(pointer:coarse)').matches;

  const rd = new THREE.WebGLRenderer({ canvas: cv, antialias: true, powerPreference: 'high-performance' });
  rd.shadowMap.enabled = true;
  rd.shadowMap.type = THREE.PCFSoftShadowMap;
  rd.toneMapping = THREE.ACESFilmicToneMapping;
  rd.toneMappingExposure = 1.08;
  rd.outputColorSpace = THREE.SRGBColorSpace;

  const ANI = Math.min(8, rd.capabilities.getMaxAnisotropy());
  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(56, 16 / 9, 0.3, 950);
  const pmrem = new THREE.PMREMGenerator(rd);
  const raycaster = new THREE.Raycaster();

  let cssW = 960, cssH = 540;
  let pr = Math.min(window.devicePixelRatio || 1, 2);

  /* ---------- 程式化高解析 PBR 貼圖工具 ---------- */
  function makeTex(w, h, draw, srgb = true, repeatX = 1, repeatY = 1) {
    const c = document.createElement('canvas');
    c.width = w; c.height = h;
    draw(c.getContext('2d'), w, h);
    const t = new THREE.CanvasTexture(c);
    t.wrapS = t.wrapT = THREE.RepeatWrapping;
    t.repeat.set(repeatX, repeatY);
    t.anisotropy = ANI;
    if (srgb) t.colorSpace = THREE.SRGBColorSpace;
    return t;
  }

  // 1. 現代玻璃帷幕大樓貼圖（底色 + 粗糙度 + 夜間發光）
  function makeGlassSet(baseA, baseB, mullionCol, seed) {
    const w = 512, h = 512, cols = 8, rows = 12;
    const cw = w / cols, rh = h / rows;

    const map = makeTex(w, h, (ctx) => {
      ctx.fillStyle = mullionCol;
      ctx.fillRect(0, 0, w, h);
      for (let r = 0; r < rows; r++) {
        // 樓層間金屬橫樑
        ctx.fillStyle = mullionCol;
        ctx.fillRect(0, r * rh, w, 7);
        for (let c = 0; c < cols; c++) {
          const rnd = hash(r * 31.7 + c * 13.3 + seed * 97);
          const x = c * cw + 3, y = r * rh + 7, pw = cw - 6, ph = rh - 10;
          const g = ctx.createLinearGradient(x, y, x, y + ph);
          g.addColorStop(0, rnd > 0.5 ? baseA : baseB);
          g.addColorStop(0.55, baseB);
          g.addColorStop(1, '#0c1522');
          ctx.fillStyle = g;
          ctx.fillRect(x, y, pw, ph);
          // 室內百葉窗與辦公室細節剪影
          if (rnd > 0.32) {
            ctx.fillStyle = `rgba(210, 232, 255, ${0.06 + (rnd - 0.32) * 0.14})`;
            ctx.fillRect(x + 2, y + 2, pw - 4, ph * (0.25 + rnd * 0.45));
          }
          // 玻璃斜向高光條紋
          ctx.fillStyle = 'rgba(255,255,255,0.06)';
          ctx.beginPath();
          ctx.moveTo(x, y); ctx.lineTo(x + pw * 0.55, y); ctx.lineTo(x, y + ph * 0.7);
          ctx.fill();
        }
      }
    }, true);

    const rough = makeTex(w, h, (ctx) => {
      ctx.fillStyle = '#c8c8c8'; // 金屬框架較霧面
      ctx.fillRect(0, 0, w, h);
      ctx.fillStyle = '#242424'; // 玻璃高度鏡面反射
      for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
          ctx.fillRect(c * cw + 3, r * rh + 7, cw - 6, rh - 10);
        }
      }
    }, false);

    const emi = makeTex(w, h, (ctx) => {
      ctx.fillStyle = '#000000';
      ctx.fillRect(0, 0, w, h);
      for (let r = 0; r < rows; r++) {
        // 隨機整排辦公室亮燈
        const floorLit = hash(r * 19.1 + seed * 53) > 0.35;
        for (let c = 0; c < cols; c++) {
          const rnd = hash(r * 41.3 + c * 17.9 + seed * 111);
          if ((floorLit && rnd > 0.38) || rnd > 0.78) {
            const warm = hash(r * 7 + c * 23 + seed) > 0.35;
            ctx.fillStyle = warm ? (rnd > 0.65 ? '#ffdfa0' : '#ffbe6b') : '#cbe6ff';
            ctx.fillRect(c * cw + 4, r * rh + 9, cw - 8, rh - 13);
            // 辦公室天花板日光燈條
            ctx.fillStyle = '#ffffff';
            ctx.fillRect(c * cw + 7, r * rh + 11, cw - 14, 3);
          }
        }
      }
    }, true);

    return { map, rough, emi };
  }

  // 2. 經典石材 / 紅磚 / Art-Deco 建築立面貼圖
  function makeMasonrySet(wallCol, trimCol, darkCol, isBrick, seed) {
    const w = 512, h = 512, cols = 6, rows = 8;
    const cw = w / cols, rh = h / rows;

    const map = makeTex(w, h, (ctx) => {
      ctx.fillStyle = wallCol;
      ctx.fillRect(0, 0, w, h);
      // 磚牆或石塊紋理
      for (let y = 0; y < h; y += isBrick ? 8 : 24) {
        ctx.fillStyle = `rgba(0,0,0,${0.05 + hash(y + seed) * 0.06})`;
        ctx.fillRect(0, y, w, 1.5);
        if (isBrick) {
          const off = (y / 8) % 2 ? 12 : 0;
          for (let x = off; x < w; x += 24) {
            ctx.fillStyle = `rgba(255,255,255,${hash(x * 3 + y) * 0.05})`;
            ctx.fillRect(x, y + 1, 22, 6);
          }
        }
      }
      // 樓層線腳與窗戶
      for (let r = 0; r < rows; r++) {
        ctx.fillStyle = trimCol;
        ctx.fillRect(0, r * rh, w, 5);
        for (let c = 0; c < cols; c++) {
          const wx = c * cw + 14, wy = r * rh + 12, ww = cw - 28, wh = rh - 22;
          // 窗框陰影
          ctx.fillStyle = darkCol;
          ctx.fillRect(wx - 2, wy - 2, ww + 4, wh + 4);
          // 窗玻璃
          const g = ctx.createLinearGradient(wx, wy, wx, wy + wh);
          g.addColorStop(0, '#1e2c3e');
          g.addColorStop(1, '#0c131d');
          ctx.fillStyle = g;
          ctx.fillRect(wx, wy, ww, wh);
          // 窗格十字
          ctx.fillStyle = trimCol;
          ctx.fillRect(wx, wy + wh * 0.48, ww, 2);
          ctx.fillRect(wx + ww * 0.48, wy, 2, wh);
          // 窗台
          ctx.fillStyle = trimCol;
          ctx.fillRect(wx - 4, wy + wh + 1, ww + 8, 5);
        }
      }
    }, true);

    const emi = makeTex(w, h, (ctx) => {
      ctx.fillStyle = '#000';
      ctx.fillRect(0, 0, w, h);
      for (let r = 0; r < rows; r++) {
        for (let c = 0; c < cols; c++) {
          const rnd = hash(r * 29.3 + c * 11.7 + seed * 71);
          if (rnd > 0.56) {
            ctx.fillStyle = rnd > 0.8 ? '#ffe7b3' : '#ffba66';
            ctx.fillRect(c * cw + 15, r * rh + 13, cw - 30, rh - 24);
          }
        }
      }
    }, true);

    return { map, emi };
  }

  // 3. 寫實柏油路面與斑馬線貼圖（每街區 58m x 58m 重複）
  const roadTex = makeTex(512, 512, (ctx, w, h) => {
    // 柏油路底色
    ctx.fillStyle = '#1f2329';
    ctx.fillRect(0, 0, w, h);
    // 細緻柏油顆粒
    for (let i = 0; i < 6000; i++) {
      const x = hash(i * 1.13) * w, y = hash(i * 2.71) * h;
      const v = 26 + Math.floor(hash(i * 3.91) * 26);
      ctx.fillStyle = `rgb(${v},${v + 1},${v + 3})`;
      ctx.fillRect(x, y, 2, 2);
    }
    // 中央街區人行道方塊（58m 中間 40m 是建築基地+人行道，邊緣 9m+9m=18m 是馬路）
    const pad = Math.round(w * (9 / 58)); // ~79px 道路半寬
    const blk = w - pad * 2;
    ctx.fillStyle = '#5d626b';
    ctx.fillRect(pad, pad, blk, blk);
    ctx.strokeStyle = '#7b818c';
    ctx.lineWidth = 4;
    ctx.strokeRect(pad + 2, pad + 2, blk - 4, blk - 4);
    // 人行道地磚格線
    ctx.strokeStyle = 'rgba(0,0,0,0.16)';
    ctx.lineWidth = 1;
    for (let i = pad; i <= w - pad; i += 22) {
      ctx.beginPath(); ctx.moveTo(i, pad); ctx.lineTo(i, h - pad); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(pad, i); ctx.lineTo(w - pad, i); ctx.stroke();
    }
    // 雙黃線（在貼圖四條邊界上 = 馬路中央）
    ctx.fillStyle = '#d4a024';
    ctx.fillRect(0, 2, w, 3); ctx.fillRect(0, h - 5, w, 3);
    ctx.fillRect(2, 0, 3, h); ctx.fillRect(w - 5, 0, 3, h);
    // 白色虛線車道
    ctx.fillStyle = 'rgba(235,240,248,0.65)';
    for (let i = pad + 18; i < w - pad - 18; i += 28) {
      ctx.fillRect(i, Math.round(pad * 0.5), 14, 2.5);
      ctx.fillRect(i, h - Math.round(pad * 0.5), 14, 2.5);
      ctx.fillRect(Math.round(pad * 0.5), i, 2.5, 14);
      ctx.fillRect(w - Math.round(pad * 0.5), i, 2.5, 14);
    }
    // 十字路口白色斑馬線
    ctx.fillStyle = 'rgba(235,240,248,0.75)';
    for (let k = 12; k < pad - 8; k += 10) {
      ctx.fillRect(pad + 6, k, 18, 5);
      ctx.fillRect(w - pad - 24, k, 18, 5);
      ctx.fillRect(pad + 6, h - k - 5, 18, 5);
      ctx.fillRect(w - pad - 24, h - k - 5, 18, 5);
    }
  }, true, GRID_HALF * 2 + 2, GRID_HALF * 2 + 2);

  // 4. 經典寫實蜘蛛人戰衣材質（高解析微編織凹凸 + 放射狀頭罩蛛網 + 經典紅藍分色與前後蜘蛛標誌）
  const suitBump = makeTex(256, 256, (ctx, w, h) => {
    ctx.fillStyle = '#808080';
    ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = '#b8b8b8';
    ctx.lineWidth = 1;
    const s = 8;
    for (let y = 0; y < h + s; y += s) {
      for (let x = 0; x < w + s; x += s) {
        const ox = (Math.floor(y / s) % 2) * (s * 0.5);
        ctx.strokeRect(x + ox, y, s - 2, s - 2);
      }
    }
  }, false, 6, 6);

  // 經典鮮紅蛛網紋（手套、長靴、肩甲、腰帶用）
  const redWebTex = makeTex(512, 512, (ctx, w, h) => {
    const g = ctx.createLinearGradient(0, 0, 0, h);
    g.addColorStop(0, '#e31c25');
    g.addColorStop(0.55, '#cb141d');
    g.addColorStop(1, '#9e0e16');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = '#0b0c10';
    ctx.lineWidth = 3.2;
    const sx = 42.66, sy = 42.66;
    for (let x = 0; x <= w + 1; x += sx) {
      ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
    }
    for (let y = 0; y <= h + 1; y += sy) {
      ctx.beginPath();
      for (let x = 0; x < w; x += sx) {
        ctx.moveTo(x, y);
        ctx.quadraticCurveTo(x + sx * 0.5, y + 8.5, x + sx, y);
      }
      ctx.stroke();
    }
  }, true);

  // 頭罩專屬放射狀蛛網貼圖（SphereGeometry u=0.75 為正臉 -Z 鼻樑中心）
  const maskTex = makeTex(512, 512, (ctx, w, h) => {
    const g = ctx.createRadialGradient(w * 0.75, h * 0.5, 16, w * 0.75, h * 0.5, 320);
    g.addColorStop(0, '#e62229');
    g.addColorStop(0.55, '#c9151e');
    g.addColorStop(1, '#960e15');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, h);

    // 畫兩次（x=0.75w 與 x=-0.25w）以確保球體接縫無斷裂
    ctx.strokeStyle = '#0a0b0e';
    ctx.lineWidth = 3.0;
    for (const cx of [w * 0.75, w * -0.25]) {
      const cy = h * 0.52;
      // 14 條從鼻樑向外放射的蛛網主線
      for (let i = 0; i < 14; i++) {
        const a = (i / 14) * T2;
        ctx.beginPath();
        ctx.moveTo(cx, cy);
        ctx.lineTo(cx + Math.cos(a) * 420, cy + Math.sin(a) * 320);
        ctx.stroke();
      }
      // 8 圈同心弧形橫線
      for (let r = 24; r <= 310; r += 34) {
        ctx.beginPath();
        for (let i = 0; i < 14; i++) {
          const a0 = (i / 14) * T2, a1 = ((i + 1) / 14) * T2, am = (a0 + a1) * 0.5;
          const x0 = cx + Math.cos(a0) * r, y0 = cy + Math.sin(a0) * r * 0.85;
          const x1 = cx + Math.cos(a1) * r, y1 = cy + Math.sin(a1) * r * 0.85;
          const xm = cx + Math.cos(am) * (r * 0.91), ym = cy + Math.sin(am) * (r * 0.91) * 0.85;
          ctx.moveTo(x0, y0);
          ctx.quadraticCurveTo(xm, ym, x1, y1);
        }
        ctx.stroke();
      }
    }
  }, true);

  // 高光澤午夜深藍戰衣（對比強烈、帶寶藍色反光，還原經典視覺）
  const blueSuitTex = makeTex(256, 256, (ctx, w, h) => {
    const g = ctx.createLinearGradient(0, 0, w, h);
    g.addColorStop(0, '#102d66');
    g.addColorStop(0.45, '#091a3d');
    g.addColorStop(0.75, '#153a7a');
    g.addColorStop(1, '#071229');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = 'rgba(120, 175, 255, 0.08)';
    ctx.lineWidth = 1.5;
    for (let i = 0; i < w; i += 24) {
      ctx.beginPath(); ctx.moveTo(i, 0); ctx.lineTo(i, h); ctx.stroke();
    }
  }, true);

  // 軀幹專屬貼圖（Lathe/Cylinder: u=0.5 為正胸 -Z，u=0/1 為後背 +Z，u=0.25/0.75 為藍側腰）
  const chestTex = makeTex(512, 512, (ctx, w, h) => {
    // 1. 全身深藍底色（側腰與腋下）
    ctx.drawImage(blueSuitTex.image, 0, 0, w, h);

    // 繪製紅色蛛網剪裁區域的工具
    const fillRedWebPoly = (pts) => {
      ctx.save();
      ctx.beginPath();
      pts.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
      ctx.closePath();
      ctx.clip();
      ctx.drawImage(redWebTex.image, 0, 0, w, h);
      ctx.restore();
      ctx.strokeStyle = '#07090d';
      ctx.lineWidth = 5;
      ctx.beginPath();
      pts.forEach((p, i) => (i === 0 ? ctx.moveTo(p[0], p[1]) : ctx.lineTo(p[0], p[1])));
      ctx.closePath();
      ctx.stroke();
    };

    // 2. 正面經典 V 型紅胸甲（上寬下窄收尖至腰帶）
    fillRedWebPoly([
      [w * 0.27, 0], [w * 0.73, 0],
      [w * 0.68, h * 0.42], [w * 0.61, h * 0.86],
      [w * 0.50, h], [w * 0.39, h * 0.86],
      [w * 0.32, h * 0.42]
    ]);

    // 3. 背面經典紅背甲（橫跨 u=0 與 u=1 接縫）
    fillRedWebPoly([
      [0, 0], [w * 0.21, 0], [w * 0.17, h * 0.45], [w * 0.12, h], [0, h]
    ]);
    fillRedWebPoly([
      [w, 0], [w * 0.79, 0], [w * 0.83, h * 0.45], [w * 0.88, h], [w, h]
    ]);

    // 4. 胸口經典銳利黑色蜘蛛標誌
    const drawFrontSpider = (cx, cy, sc) => {
      ctx.save();
      ctx.translate(cx, cy);
      ctx.scale(sc, sc);
      ctx.fillStyle = '#07080b';
      ctx.strokeStyle = '#07080b';
      ctx.lineWidth = 6.5;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.beginPath(); ctx.ellipse(0, -14, 9, 12, 0, 0, T2); ctx.fill();
      ctx.beginPath(); ctx.ellipse(0, 12, 12, 19, 0, 0, T2); ctx.fill();
      const legs = [
        [[-7, -12], [-28, -42], [-34, -60]],
        [[-9, -5],  [-36, -18], [-44, -40]],
        [[-9, 3],   [-36, 16],  [-42, 46]],
        [[-7, 12],  [-26, 36],  [-26, 68]]
      ];
      for (const s of [-1, 1]) {
        for (const pts of legs) {
          ctx.beginPath();
          ctx.moveTo(pts[0][0] * s, pts[0][1]);
          ctx.lineTo(pts[1][0] * s, pts[1][1]);
          ctx.lineTo(pts[2][0] * s, pts[2][1]);
          ctx.stroke();
        }
      }
      ctx.restore();
    };
    drawFrontSpider(w * 0.5, h * 0.38, 0.72);

    // 5. 背部經典大紅蜘蛛標誌（橫跨接縫兩側繪製）
    const drawBackSpider = (cx, cy, sc) => {
      ctx.save();
      ctx.translate(cx, cy);
      ctx.scale(sc, sc);
      ctx.fillStyle = '#e62229';
      ctx.strokeStyle = '#07080b';
      ctx.lineWidth = 5;
      ctx.beginPath(); ctx.ellipse(0, -18, 12, 14, 0, 0, T2); ctx.fill(); ctx.stroke();
      ctx.beginPath(); ctx.ellipse(0, 14, 22, 26, 0, 0, T2); ctx.fill(); ctx.stroke();
      ctx.lineWidth = 7;
      for (const s of [-1, 1]) {
        for (const [y0, y1, y2] of [[-14, -36, -50], [-4, -14, -30], [8, 20, 42], [18, 38, 62]]) {
          ctx.beginPath();
          ctx.moveTo(14 * s, y0); ctx.lineTo(38 * s, y1); ctx.lineTo(44 * s, y2);
          ctx.strokeStyle = '#07080b'; ctx.lineWidth = 11; ctx.stroke();
          ctx.strokeStyle = '#e62229'; ctx.lineWidth = 5; ctx.stroke();
        }
      }
      ctx.restore();
    };
    drawBackSpider(0, h * 0.38, 0.82);
    drawBackSpider(w, h * 0.38, 0.82);
  }, true);

  // 上臂專屬貼圖（外側紅色蛛網條紋 + 內側光澤深藍，精準還原參考圖）
  const upperArmTex = makeTex(256, 256, (ctx, w, h) => {
    ctx.drawImage(blueSuitTex.image, 0, 0, w, h);
    ctx.save();
    ctx.beginPath();
    ctx.rect(w * 0.28, 0, w * 0.44, h);
    ctx.clip();
    ctx.drawImage(redWebTex.image, 0, 0, w, h);
    ctx.restore();
    ctx.fillStyle = '#07090d';
    ctx.fillRect(w * 0.28 - 3, 0, 5, h);
    ctx.fillRect(w * 0.72 - 2, 0, 5, h);
  }, true);

  const glowSpriteTex = makeTex(64, 64, (ctx, w) => {
    const g = ctx.createRadialGradient(32, 32, 0, 32, 32, 32);
    g.addColorStop(0, 'rgba(255,255,255,1)');
    g.addColorStop(0.3, 'rgba(255,255,255,0.45)');
    g.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, w, w);
  }, true);

  /* ---------- 共用建築材質庫 ---------- */
  const gBlue = makeGlassSet('#3a6d9c', '#1e3f63', '#232c38', 1);
  const gDark = makeGlassSet('#2a3b4f', '#141e2b', '#181e26', 2);
  const gTeal = makeGlassSet('#2e6c73', '#163c45', '#1d2930', 3);
  const mLime = makeMasonrySet('#b8ad99', '#d2c8b6', '#4a4338', false, 4);
  const mBrick = makeMasonrySet('#7d3c30', '#9e8e7e', '#3a221c', true, 5);
  const mDeco = makeMasonrySet('#9d9b94', '#c9c4b8', '#3c3c3a', false, 6);

  const bldMats = {
    glass_blue: new THREE.MeshStandardMaterial({ map: gBlue.map, roughnessMap: gBlue.rough, emissiveMap: gBlue.emi, emissive: '#ffdfa8', emissiveIntensity: 0.15, roughness: 0.35, metalness: 0.72 }),
    glass_dark: new THREE.MeshStandardMaterial({ map: gDark.map, roughnessMap: gDark.rough, emissiveMap: gDark.emi, emissive: '#d8ecff', emissiveIntensity: 0.15, roughness: 0.32, metalness: 0.78 }),
    glass_teal: new THREE.MeshStandardMaterial({ map: gTeal.map, roughnessMap: gTeal.rough, emissiveMap: gTeal.emi, emissive: '#ffe6b8', emissiveIntensity: 0.15, roughness: 0.35, metalness: 0.70 }),
    limestone:  new THREE.MeshStandardMaterial({ map: mLime.map, emissiveMap: mLime.emi, emissive: '#ffcf86', emissiveIntensity: 0.12, roughness: 0.84, metalness: 0.06 }),
    brick:      new THREE.MeshStandardMaterial({ map: mBrick.map, emissiveMap: mBrick.emi, emissive: '#ffc478', emissiveIntensity: 0.12, roughness: 0.88, metalness: 0.04 }),
    artdeco:    new THREE.MeshStandardMaterial({ map: mDeco.map, emissiveMap: mDeco.emi, emissive: '#ffe3a8', emissiveIntensity: 0.16, roughness: 0.68, metalness: 0.25 })
  };

  const roofMat = new THREE.MeshStandardMaterial({ color: '#3b4048', roughness: 0.9, metalness: 0.08 });
  const parapetMat = new THREE.MeshStandardMaterial({ color: '#58606b', roughness: 0.78, metalness: 0.15 });
  const steelMat = new THREE.MeshStandardMaterial({ color: '#8f9ba8', roughness: 0.32, metalness: 0.85 });
  const woodTowerMat = new THREE.MeshStandardMaterial({ color: '#6e523a', roughness: 0.88, metalness: 0.05 });
  const beaconMat = new THREE.MeshBasicMaterial({ color: '#ff2a2a' });
  const helipadTex = makeTex(256, 256, (ctx, w, h) => {
    ctx.fillStyle = '#363c45'; ctx.fillRect(0, 0, w, h);
    ctx.strokeStyle = '#eab308'; ctx.lineWidth = 12;
    ctx.beginPath(); ctx.arc(128, 128, 96, 0, T2); ctx.stroke();
    ctx.fillStyle = '#f8fafc';
    ctx.fillRect(84, 72, 20, 112); ctx.fillRect(152, 72, 20, 112); ctx.fillRect(84, 118, 88, 20);
  }, true);
  const helipadMat = new THREE.MeshStandardMaterial({ map: helipadTex, roughness: 0.85 });

  /* ---------- 寫實天空盒與三種時段燈光 ---------- */
  const SKY_PRESETS = [
    { // 0: 曼哈頓晨光
      zenith: '#1e5ba8', mid: '#63a4db', horizon: '#cfe6f7',
      fog: '#bcd7eb', fogNear: 120, fogFar: 520,
      sunCol: '#fff7e6', sunInt: 2.8, sunDir: [110, 165, 85],
      hemiSky: '#a8d4ff', hemiGnd: '#47505c', hemiInt: 1.05,
      rimCol: '#99ccff', rimInt: 0.7,
      emi: 0.06, envInt: 1.15, exposure: 1.06, stars: 0, streetGlow: 0.05
    },
    { // 1: 夕陽金輝
      zenith: '#1d2d5c', mid: '#b85042', horizon: '#ffab5e',
      fog: '#d98156', fogNear: 95, fogFar: 460,
      sunCol: '#ff9d4d', sunInt: 3.3, sunDir: [-160, 48, -95],
      hemiSky: '#ff9f73', hemiGnd: '#382a3d', hemiInt: 0.85,
      rimCol: '#ffc278', rimInt: 1.1,
      emi: 0.58, envInt: 0.95, exposure: 1.08, stars: 0.18, streetGlow: 0.65
    },
    { // 2: 霓虹夜城
      zenith: '#050914', mid: '#0d1833', horizon: '#1d2d54',
      fog: '#0f1a33', fogNear: 80, fogFar: 420,
      sunCol: '#7da6ff', sunInt: 1.25, sunDir: [90, 130, -80],
      hemiSky: '#3b5794', hemiGnd: '#181e2e', hemiInt: 0.65,
      rimCol: '#38bdf8', rimInt: 1.15,
      emi: 1.35, envInt: 0.65, exposure: 1.18, stars: 1.0, streetGlow: 1.0
    }
  ];

  // 天空球 Shader
  const skyUniforms = {
    uZenith: { value: new THREE.Color('#1e5ba8') },
    uMid: { value: new THREE.Color('#63a4db') },
    uHorizon: { value: new THREE.Color('#cfe6f7') },
    uSunDir: { value: new V3(0.5, 0.7, 0.4).normalize() },
    uSunCol: { value: new THREE.Color('#fff7e6') }
  };
  const skyDome = new THREE.Mesh(
    new THREE.SphereGeometry(760, 32, 20),
    new THREE.ShaderMaterial({
      side: THREE.BackSide,
      depthWrite: false,
      fog: false,
      uniforms: skyUniforms,
      vertexShader: `
        varying vec3 vDir;
        void main() {
          vDir = normalize(position);
          gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
        }
      `,
      fragmentShader: `
        uniform vec3 uZenith, uMid, uHorizon, uSunDir, uSunCol;
        varying vec3 vDir;
        void main() {
          float h = clamp(vDir.y, 0.0, 1.0);
          vec3 col = mix(uHorizon, uMid, smoothstep(0.0, 0.28, h));
          col = mix(col, uZenith, smoothstep(0.24, 0.85, h));
          float sd = max(dot(normalize(vDir), normalize(uSunDir)), 0.0);
          col += uSunCol * pow(sd, 16.0) * 0.35;
          col += uSunCol * pow(sd, 220.0) * 1.4;
          gl_FragColor = vec4(col, 1.0);
        }
      `
    })
  );
  scene.add(skyDome);

  // 夜景星空
  const starGeo = new THREE.BufferGeometry();
  const starPos = [];
  for (let i = 0; i < 420; i++) {
    const theta = hash(i * 3.1) * T2;
    const phi = Math.acos(0.15 + hash(i * 7.3) * 0.85);
    const r = 680;
    starPos.push(r * Math.sin(phi) * Math.cos(theta), r * Math.cos(phi), r * Math.sin(phi) * Math.sin(theta));
  }
  starGeo.setAttribute('position', new THREE.Float32BufferAttribute(starPos, 3));
  const starMat = new THREE.PointsMaterial({ color: '#e2ecff', size: 2.2, transparent: true, opacity: 0, fog: false, depthWrite: false });
  const starField = new THREE.Points(starGeo, starMat);
  scene.add(starField);

  // 光源
  const sun = new THREE.DirectionalLight('#fff7e6', 2.8);
  sun.castShadow = true;
  sun.shadow.mapSize.set(coarse ? 1024 : 2048, coarse ? 1024 : 2048);
  sun.shadow.bias = -0.0005;
  sun.shadow.normalBias = 0.04;
  Object.assign(sun.shadow.camera, { left: -95, right: 95, top: 95, bottom: -95, near: 10, far: 420 });
  const hemi = new THREE.HemisphereLight('#a8d4ff', '#47505c', 1.0);
  const rim = new THREE.DirectionalLight('#99ccff', 0.7);
  const heroFill = new THREE.PointLight('#ffffff', 0.6, 18, 1.5);
  scene.add(sun, sun.target, hemi, rim, rim.target, heroFill);
  scene.fog = new THREE.Fog('#bcd7eb', 120, 520);

  let currentSkyIdx = -1;
  function applySky(idx) {
    if (currentSkyIdx === idx) return;
    currentSkyIdx = idx;
    const s = SKY_PRESETS[idx] || SKY_PRESETS[0];
    skyUniforms.uZenith.value.set(s.zenith);
    skyUniforms.uMid.value.set(s.mid);
    skyUniforms.uHorizon.value.set(s.horizon);
    skyUniforms.uSunCol.value.set(s.sunCol);
    skyUniforms.uSunDir.value.set(...s.sunDir).normalize();

    scene.fog.color.set(s.fog);
    scene.fog.near = s.fogNear;
    scene.fog.far = s.fogFar;
    sun.color.set(s.sunCol);
    sun.intensity = s.sunInt;
    hemi.color.set(s.hemiSky);
    hemi.groundColor.set(s.hemiGnd);
    hemi.intensity = s.hemiInt;
    rim.color.set(s.rimCol);
    rim.intensity = s.rimInt;
    rd.toneMappingExposure = s.exposure;
    starMat.opacity = s.stars;
    heroFill.intensity = idx === 2 ? 2.4 : 0.4;

    Object.values(bldMats).forEach(m => {
      m.emissiveIntensity = s.emi;
      m.envMapIntensity = s.envInt;
    });

    // 動態生成環境反射貼圖，讓玻璃帷幕與蜘蛛人鏡片呈現真實天空反光
    const envScene = new THREE.Scene();
    const envSky = new THREE.Mesh(new THREE.SphereGeometry(20, 16, 12), skyDome.material);
    envScene.add(envSky);
    if (scene.environment) scene.environment.dispose();
    scene.environment = pmrem.fromScene(envScene, 0.04).texture;
  }

  /* ---------- 城市地面與建築群 ---------- */
  const groundSize = (GRID_HALF * 2 + 2) * BLOCK;
  const ground = new THREE.Mesh(
    new THREE.PlaneGeometry(groundSize, groundSize).rotateX(-PI / 2),
    new THREE.MeshStandardMaterial({ map: roadTex, roughness: 0.82, metalness: 0.08 })
  );
  ground.receiveShadow = true;
  scene.add(ground);

  // 外圍遠景剪影底座
  const outerGround = new THREE.Mesh(
    new THREE.PlaneGeometry(2400, 2400).rotateX(-PI / 2),
    new THREE.MeshStandardMaterial({ color: '#141922', roughness: 0.95 })
  );
  outerGround.position.y = -0.15;
  scene.add(outerGround);

  const cityGroup = new THREE.Group();
  scene.add(cityGroup);
  let pickableMeshes = [];
  let beaconMeshes = [];
  let streetGlows = [];
  let ringMeshes = [];

  function cloneBuildingMat(style, w, h) {
    const base = bldMats[style];
    // 為了保持高效能，直接共用材質，使用頂點 UV 縮放來對齊每棟建築的真實樓層高度！
    return base;
  }

  function makeBoxWithRealUV(w, h, d, tileW = 16, tileH = 24) {
    const g = new THREE.BoxGeometry(w, h, d);
    const uv = g.attributes.uv;
    const norm = g.attributes.normal;
    for (let i = 0; i < uv.count; i++) {
      const nx = Math.abs(norm.getX(i)), ny = Math.abs(norm.getY(i));
      const u = uv.getX(i), v = uv.getY(i);
      if (ny > 0.5) {
        uv.setXY(i, u * (w / tileW), v * (d / tileW));
      } else if (nx > 0.5) {
        uv.setXY(i, u * (d / tileW), v * (h / tileH));
      } else {
        uv.setXY(i, u * (w / tileW), v * (h / tileH));
      }
    }
    return g;
  }

  function rebuildCityMeshes() {
    // 清除舊城市網格
    while (cityGroup.children.length) {
      const ch = cityGroup.children.pop();
      ch.traverse(o => { if (o.isMesh && o.geometry && !o.userData.sharedGeo) o.geometry.dispose(); });
    }
    pickableMeshes = [];
    beaconMeshes = [];
    streetGlows = [];
    ringMeshes = [];

    const sGlowMat = new THREE.SpriteMaterial({ map: glowSpriteTex, color: '#ffcf78', blending: THREE.AdditiveBlending, transparent: true, opacity: 0.6, depthWrite: false });
    const neonCols = ['#38bdf8', '#f43f5e', '#f59e0b', '#22d3ee'];

    for (const b of buildings) {
      const grp = new THREE.Group();
      grp.position.set(b.x, 0, b.z);
      const mat = cloneBuildingMat(b.style, b.w, b.h);
      const mats = [mat, mat, roofMat, roofMat, mat, mat];

      // 主樓體
      const mainMesh = new THREE.Mesh(makeBoxWithRealUV(b.w, b.h, b.d), mats);
      mainMesh.position.y = b.h * 0.5;
      mainMesh.castShadow = true;
      mainMesh.receiveShadow = true;
      mainMesh.userData.building = b;
      grp.add(mainMesh);
      pickableMeshes.push(mainMesh);

      // 屋頂女兒牆（Parapet）增加寫實剪影層次
      const pt = 0.7, ph = 1.2;
      const p1 = new THREE.Mesh(new THREE.BoxGeometry(b.w + 0.3, ph, pt), parapetMat);
      p1.position.set(0, b.h + ph * 0.5, b.d * 0.5 - pt * 0.5);
      const p2 = p1.clone(); p2.position.z = -b.d * 0.5 + pt * 0.5;
      const p3 = new THREE.Mesh(new THREE.BoxGeometry(pt, ph, b.d), parapetMat);
      p3.position.set(b.w * 0.5 - pt * 0.5, b.h + ph * 0.5, 0);
      const p4 = p3.clone(); p4.position.x = -b.w * 0.5 + pt * 0.5;
      grp.add(p1, p2, p3, p4);

      let topY = b.h;
      let topW = b.w, topD = b.d;

      // 退縮上層 (Setback)
      if (b.setback) {
        const sb = b.setback;
        const sbMesh = new THREE.Mesh(makeBoxWithRealUV(sb.w, sb.h, sb.d), mats);
        sbMesh.position.y = b.h + sb.h * 0.5;
        sbMesh.castShadow = true;
        sbMesh.receiveShadow = true;
        sbMesh.userData.building = b;
        grp.add(sbMesh);
        pickableMeshes.push(sbMesh);
        topY = b.topH;
        topW = sb.w; topD = sb.d;
      }

      // 屋頂直升機停機坪
      if (b.helipad) {
        const pad = new THREE.Mesh(new THREE.PlaneGeometry(Math.min(topW, topD) * 0.65, Math.min(topW, topD) * 0.65).rotateX(-PI / 2), helipadMat);
        pad.position.y = topY + 0.08;
        grp.add(pad);
      }

      // 屋頂空調主機（HVAC）
      if (!b.helipad) {
        const hvac = new THREE.Mesh(new THREE.BoxGeometry(topW * 0.28, 2.6, topD * 0.24), parapetMat);
        hvac.position.set(topW * 0.18, topY + 1.3, -topD * 0.15);
        hvac.castShadow = true;
        grp.add(hvac);
      }

      // 紐約經典木製屋頂水塔
      if (b.waterTower) {
        const wt = new THREE.Group();
        const tank = new THREE.Mesh(new THREE.CylinderGeometry(2.1, 2.2, 4.2, 12), woodTowerMat);
        tank.position.y = 4.6; tank.castShadow = true;
        const cone = new THREE.Mesh(new THREE.ConeGeometry(2.4, 1.8, 12), parapetMat);
        cone.position.y = 7.6;
        wt.add(tank, cone);
        for (const sx of [-1.2, 1.2]) for (const sz of [-1.2, 1.2]) {
          const leg = new THREE.Mesh(new THREE.BoxGeometry(0.28, 2.6, 0.28), steelMat);
          leg.position.set(sx, 1.3, sz);
          wt.add(leg);
        }
        wt.position.set(-topW * 0.22, topY, topD * 0.2);
        grp.add(wt);
      }

      // 摩天尖塔天線與紅色航空警示燈
      if (b.spire > 0) {
        const sp = new THREE.Mesh(new THREE.CylinderGeometry(0.14, 0.85, b.spire, 8), steelMat);
        sp.position.y = topY + b.spire * 0.5;
        grp.add(sp);
        const bc = new THREE.Mesh(new THREE.SphereGeometry(0.55, 8, 8), beaconMat);
        bc.position.y = topY + b.spire + 0.3;
        grp.add(bc);
        beaconMeshes.push(bc);
      }

      // 發光霓虹屋頂看板
      if (b.billboard) {
        const nc = neonCols[b.id % neonCols.length];
        const bb = new THREE.Mesh(
          new THREE.BoxGeometry(b.w * 0.55, 5.2, 0.45),
          new THREE.MeshStandardMaterial({ color: nc, emissive: nc, emissiveIntensity: 0.9, roughness: 0.25 })
        );
        bb.position.set(0, Math.min(b.h * 0.65, 36), b.d * 0.5 + 0.35);
        grp.add(bb);
      }

      cityGroup.add(grp);
    }

    // 路燈（每條大道交叉口）
    const poleGeo = new THREE.CylinderGeometry(0.12, 0.18, 7.5, 6);
    for (let gx = -3; gx <= 3; gx++) {
      for (let gz = -3; gz <= 3; gz++) {
        const lx = gx * BLOCK + 21.5, lz = gz * BLOCK + 21.5;
        const pole = new THREE.Mesh(poleGeo, steelMat);
        pole.position.set(lx, 3.75, lz);
        pole.userData.sharedGeo = true;
        cityGroup.add(pole);
        const gl = new THREE.Sprite(sGlowMat);
        gl.position.set(lx, 7.6, lz);
        gl.scale.setScalar(9.5);
        cityGroup.add(gl);
        streetGlows.push(gl);
      }
    }

    // 高空穿梭光環（Holo-Rings）
    const ringGeo = new THREE.TorusGeometry(4.2, 0.28, 12, 32);
    const ringMat = new THREE.MeshStandardMaterial({ color: '#38bdf8', emissive: '#0ea5e9', emissiveIntensity: 1.5, roughness: 0.2, metalness: 0.8 });
    for (const r of rings) {
      const m = new THREE.Mesh(ringGeo, ringMat);
      m.position.set(r.x, r.y, r.z);
      m.rotation.y = r.rotY;
      m.userData.sharedGeo = true;
      m.userData.ring = r;
      cityGroup.add(m);
      ringMeshes.push(m);
    }
  }

  /* ---------- 街道車流（InstancedMesh 高效寫實車群） ---------- */
  const CAR_MAX = 48;
  const carBodyInst = new THREE.InstancedMesh(new THREE.BoxGeometry(2.1, 1.15, 4.4), new THREE.MeshStandardMaterial({ roughness: 0.35, metalness: 0.65 }), CAR_MAX);
  const carHeadInst = new THREE.InstancedMesh(new THREE.BoxGeometry(1.7, 0.25, 0.15), new THREE.MeshBasicMaterial({ color: '#fff8db' }), CAR_MAX);
  const carTailInst = new THREE.InstancedMesh(new THREE.BoxGeometry(1.7, 0.22, 0.15), new THREE.MeshBasicMaterial({ color: '#ff2424' }), CAR_MAX);
  carBodyInst.frustumCulled = carHeadInst.frustumCulled = carTailInst.frustumCulled = false;
  scene.add(carBodyInst, carHeadInst, carTailInst);

  /* ---------- 寫實經典 3D 蜘蛛人角色（精雕肌肉線條、放射狀面罩、經典紅藍分色與吐絲手勢） ---------- */
  const spiderHero = (() => {
    const root = new THREE.Group();
    const hips = new THREE.Group();
    hips.position.y = 0.96;
    root.add(hips);

    const redMat = new THREE.MeshStandardMaterial({ map: redWebTex, bumpMap: suitBump, bumpScale: 0.018, roughness: 0.44, metalness: 0.14 });
    const maskMat = new THREE.MeshStandardMaterial({ map: maskTex, bumpMap: suitBump, bumpScale: 0.015, roughness: 0.42, metalness: 0.12 });
    const chestMat = new THREE.MeshStandardMaterial({ map: chestTex, bumpMap: suitBump, bumpScale: 0.018, roughness: 0.42, metalness: 0.18 });
    const upperArmMat = new THREE.MeshStandardMaterial({ map: upperArmTex, bumpMap: suitBump, bumpScale: 0.016, roughness: 0.36, metalness: 0.24 });
    const blueMat = new THREE.MeshStandardMaterial({ map: blueSuitTex, bumpMap: suitBump, bumpScale: 0.014, roughness: 0.26, metalness: 0.38 });
    const lensMat = new THREE.MeshStandardMaterial({ color: '#ffffff', emissive: '#ffffff', emissiveIntensity: 0.58, roughness: 0.08, metalness: 0.15 });
    const rimMat = new THREE.MeshStandardMaterial({ color: '#050608', roughness: 0.22, metalness: 0.35 });

    const mesh = (g, m, x = 0, y = 0, z = 0) => {
      const o = new THREE.Mesh(g, m);
      o.position.set(x, y, z);
      o.castShadow = true;
      o.receiveShadow = true;
      return o;
    };

    // 骨盆（光澤深藍）+ 經典紅色 V 型尖頭腰帶
    const pelvis = mesh(new THREE.CapsuleGeometry(0.148, 0.13, 8, 16), blueMat, 0, -0.01, 0);
    pelvis.scale.set(1.12, 0.95, 0.84);
    hips.add(pelvis);

    const beltPts = [
      new THREE.Vector2(0.142, -0.045),
      new THREE.Vector2(0.162, 0.01),
      new THREE.Vector2(0.156, 0.068)
    ];
    const belt = mesh(new THREE.LatheGeometry(beltPts, 20), redMat, 0, 0.04, 0);
    belt.scale.z = 0.82;
    hips.add(belt);
    // 經典腰帶正前方 V 型紅尖
    const vPoint = mesh(new THREE.ConeGeometry(0.085, 0.14, 4), redMat, 0, -0.04, -0.105);
    vPoint.rotation.x = PI;
    vPoint.rotation.y = PI * 0.25;
    vPoint.scale.set(1.15, 1.0, 0.45);
    hips.add(vPoint);

    // 精雕 V 型運動員軀幹（Lathe 雕塑胸肌、腹肌與收窄腰線）
    const torso = new THREE.Group();
    torso.position.y = 0.09;
    hips.add(torso);

    const torsoPts = [
      new THREE.Vector2(0.142, 0.0),
      new THREE.Vector2(0.156, 0.12),
      new THREE.Vector2(0.188, 0.27),
      new THREE.Vector2(0.228, 0.42),
      new THREE.Vector2(0.212, 0.50),
      new THREE.Vector2(0.092, 0.54)
    ];
    const torsoGeo = new THREE.LatheGeometry(torsoPts, 24);
    const torsoMesh = mesh(torsoGeo, chestMat, 0, 0, 0);
    torsoMesh.scale.set(1.06, 1.0, 0.72);
    torso.add(torsoMesh);

    // 頸部與精雕頭部（微收下巴線條 + 放射狀蛛網面罩 + 經典大白眼粗黑框）
    const head = new THREE.Group();
    head.position.set(0, 0.54, 0);
    torso.add(head);

    head.add(mesh(new THREE.CylinderGeometry(0.062, 0.078, 0.11, 14), redMat, 0, 0.035, 0));

    // 雕塑真實人頭輪廓（額頭飽滿、下顎與下巴微收）
    const skullGeo = new THREE.SphereGeometry(0.138, 24, 20);
    const sp = skullGeo.attributes.position;
    for (let i = 0; i < sp.count; i++) {
      let x = sp.getX(i), y = sp.getY(i), z = sp.getZ(i);
      if (y < 0) {
        const k = clamp(-y / 0.138, 0, 1);
        x *= 1 - k * 0.24; // 下巴收窄
        z *= 1 - k * 0.10;
        y *= 1.12;         // 下顎微拉長
      } else {
        y *= 1.05;
      }
      sp.setXYZ(i, x * 0.92, y, z * 1.04);
    }
    skullGeo.computeVertexNormals();
    const skull = mesh(skullGeo, maskMat, 0, 0.185, 0);
    head.add(skull);

    // 參考圖經典大面積水滴/杏仁狀白眼 + 粗黑框（面朝 -Z）
    const eyeShape = new THREE.Shape();
    eyeShape.moveTo(0.0, -0.012);
    eyeShape.bezierCurveTo(0.022, 0.038, 0.068, 0.062, 0.094, 0.044);
    eyeShape.bezierCurveTo(0.088, 0.002, 0.046, -0.034, 0.0, -0.012);
    eyeShape.closePath();

    const eyeGeo = new THREE.ExtrudeGeometry(eyeShape, { depth: 0.012, bevelEnabled: false, curveSegments: 14 });
    const rimGeo = new THREE.ExtrudeGeometry(eyeShape, { depth: 0.010, bevelEnabled: true, bevelSize: 0.013, bevelThickness: 0.006, bevelSegments: 2, curveSegments: 14 });

    for (const s of [-1, 1]) {
      const eg = new THREE.Group();
      const rm = new THREE.Mesh(rimGeo, rimMat);
      const ln = new THREE.Mesh(eyeGeo, lensMat);
      ln.position.z = -0.011;
      eg.add(rm, ln);
      eg.scale.x = s;
      eg.position.set(s * 0.013, 0.182, -0.134);
      eg.rotation.y = s * 0.34;
      eg.rotation.z = s * 0.10;
      head.add(eg);
    }

    // 雕塑雙臂（紅色肩甲 + 外紅內藍上臂 + 全紅蛛網手套 + 經典吐絲五指手掌）
    function makeArm(side) {
      const sh = new THREE.Group();
      sh.position.set(side * 0.245, 0.455, 0);
      torso.add(sh);
      // 飽滿紅色三角肌肩甲
      const delt = mesh(new THREE.SphereGeometry(0.088, 14, 12), redMat, 0, 0, 0);
      delt.scale.set(1.02, 1.08, 0.96);
      sh.add(delt);
      // 上臂（外側紅條 + 內側深藍）
      const upper = mesh(new THREE.CapsuleGeometry(0.062, 0.23, 8, 14), upperArmMat, 0, -0.155, 0);
      upper.rotation.y = side > 0 ? -PI * 0.5 : PI * 0.5;
      sh.add(upper);

      const el = new THREE.Group();
      el.position.set(0, -0.30, 0);
      sh.add(el);
      // 前臂（全紅蛛網手套）
      const fore = mesh(new THREE.CylinderGeometry(0.056, 0.044, 0.25, 14), redMat, 0, -0.125, 0);
      el.add(fore);

      // 經典蜘蛛人吐絲五指手掌（食指、小指與拇指伸展，中指與無名指彎曲）
      const hand = new THREE.Group();
      hand.position.set(0, -0.265, 0);
      el.add(hand);
      const palm = mesh(new THREE.BoxGeometry(0.068, 0.075, 0.036), redMat, 0, -0.025, 0);
      hand.add(palm);

      const fGeoLong = new THREE.CapsuleGeometry(0.011, 0.052, 4, 6);
      const fGeoCurl = new THREE.CapsuleGeometry(0.011, 0.032, 4, 6);
      // 拇指（向外張開）
      const thumb = mesh(fGeoLong, redMat, -side * 0.042, -0.03, -0.012);
      thumb.rotation.z = side * 0.72;
      // 食指（伸直）
      const idx = mesh(fGeoLong, redMat, -side * 0.024, -0.088, -0.005);
      idx.rotation.z = side * 0.14;
      // 中指與無名指（彎向掌心按住蛛絲發射器）
      const mid = mesh(fGeoCurl, redMat, -side * 0.006, -0.064, -0.026);
      mid.rotation.x = 1.25;
      const ring = mesh(fGeoCurl, redMat, side * 0.012, -0.062, -0.026);
      ring.rotation.x = 1.25;
      // 小指（伸直微張）
      const pinky = mesh(fGeoLong, redMat, side * 0.028, -0.084, -0.005);
      pinky.rotation.z = -side * 0.22;
      hand.add(thumb, idx, mid, ring, pinky);

      return { sh, el, hand };
    }
    const armL = makeArm(-1), armR = makeArm(1);

    // 雕塑雙腿（光澤深藍肌肉大腿 + 經典高筒紅蛛網戰靴）
    function makeLeg(side) {
      const hip = new THREE.Group();
      hip.position.set(side * 0.112, -0.04, 0);
      hips.add(hip);
      // 肌肉線條大腿
      const thigh = mesh(new THREE.CylinderGeometry(0.086, 0.066, 0.38, 14), blueMat, 0, -0.21, 0);
      thigh.scale.set(1.0, 1.0, 1.08);
      hip.add(thigh);
      hip.add(mesh(new THREE.SphereGeometry(0.068, 12, 10), blueMat, 0, -0.41, -0.01));

      const knee = new THREE.Group();
      knee.position.set(0, -0.42, 0);
      hip.add(knee);
      // 經典紅蛛網長靴小腿
      const calf = mesh(new THREE.CylinderGeometry(0.066, 0.048, 0.38, 14), redMat, 0, -0.21, 0);
      knee.add(calf);
      const foot = mesh(new THREE.CapsuleGeometry(0.046, 0.15, 6, 10), redMat, 0, -0.42, -0.055);
      foot.rotation.x = PI * 0.5;
      foot.scale.set(1.1, 1.0, 0.78);
      knee.add(foot);
      return { hip, knee };
    }
    const legL = makeLeg(-1), legR = makeLeg(1);

    scene.add(root);
    return { root, hips, torso, head, armL, armR, legL, legR, bank: 0, pitch: 0 };
  })();

  /* ---------- 3D 蛛絲線、錨點蛛網、高速風線與粒子 ---------- */
  const webMat = new THREE.MeshStandardMaterial({ color: '#ffffff', emissive: '#e0f2fe', emissiveIntensity: 0.85, roughness: 0.22, metalness: 0.1 });
  const webLine1 = new THREE.Mesh(new THREE.CylinderGeometry(0.055, 0.038, 1, 8, 1, true).translate(0, 0.5, 0), webMat);
  const webLine2 = webLine1.clone();
  webLine1.visible = webLine2.visible = false;
  scene.add(webLine1, webLine2);

  // 建築牆面上的蛛絲錨點星芒
  const splat = new THREE.Mesh(
    new THREE.RingGeometry(0.12, 0.65, 8),
    new THREE.MeshBasicMaterial({ color: '#ffffff', side: THREE.DoubleSide, transparent: true, opacity: 0.85 })
  );
  splat.visible = false;
  scene.add(splat);

  // 高速風線粒子（擺盪高速時在鏡頭周圍掠過）
  const WIND_N = 90;
  const windGeo = new THREE.BufferGeometry();
  const windPos = new Float32Array(WIND_N * 3);
  for (let i = 0; i < WIND_N; i++) {
    windPos[i * 3] = (Math.random() - 0.5) * 32;
    windPos[i * 3 + 1] = (Math.random() - 0.5) * 20;
    windPos[i * 3 + 2] = (Math.random() - 0.5) * 32;
  }
  windGeo.setAttribute('position', new THREE.BufferAttribute(windPos, 3));
  const windMat = new THREE.PointsMaterial({ map: glowSpriteTex, color: '#e2f2ff', size: 0.35, transparent: true, opacity: 0, depthWrite: false, blending: THREE.AdditiveBlending });
  const windPoints = new THREE.Points(windGeo, windMat);
  windPoints.frustumCulled = false;
  scene.add(windPoints);

  // 火花 / 碎片粒子（InstancedMesh）
  const PART_MAX = 140;
  const partInst = new THREE.InstancedMesh(new THREE.OctahedronGeometry(1, 0), new THREE.MeshBasicMaterial({ color: '#ffffff' }), PART_MAX);
  partInst.frustumCulled = false;
  scene.add(partInst);

  /* ---------- 輔助向量 ---------- */
  const upVec = new V3(0, 1, 0);
  const vA = new V3(), vB = new V3(), vD = new V3();
  const camPos = new V3(0, 35, 30), camLook = new V3(0, 20, 0);
  const m4 = new THREE.Matrix4(), qt = new THREE.Quaternion(), eu = new THREE.Euler(), sc = new V3(), colTmp = new THREE.Color();
  let camInit = false;

  function placeWeb(mesh, ax, ay, az, bx, by, bz) {
    vA.set(ax, ay, az); vB.set(bx, by, bz);
    vD.subVectors(vB, vA);
    const len = vD.length();
    if (len < 0.05) { mesh.visible = false; return; }
    mesh.visible = true;
    mesh.position.copy(vA);
    mesh.scale.set(1, len, 1);
    mesh.quaternion.setFromUnitVectors(upVec, vD.normalize());
  }

  /* ---------- 蜘蛛人動作骨架更新 ---------- */
  function poseSpiderMan(isTitle) {
    const H = spiderHero;
    H.root.position.set(P.x, P.y, P.z);
    H.root.rotation.set(0, P.yaw, 0);

    // 重置關節
    H.hips.position.set(0, 0.96, 0);
    H.hips.rotation.set(0, 0, 0);
    H.torso.rotation.set(0, 0, 0);
    H.head.rotation.set(0, 0, 0);

    const hSpd = Math.hypot(P.vx, P.vz);

    if (isTitle) {
      // 標題畫面：精準還原參考圖經典低蹲＋單手側伸吐絲英雄姿態！
      const br = Math.sin(T * 0.045) * 0.015;
      H.hips.position.y = 0.56 + br;
      H.torso.rotation.set(-0.62, -0.18, 0.06);
      H.head.rotation.set(0.52, 0.22, -0.05);
      // 右腿深蹲內收、左腿跨開支撐
      H.legR.hip.rotation.set(1.55, -0.25, 0.48); H.legR.knee.rotation.x = -2.05;
      H.legL.hip.rotation.set(1.25, 0.35, -0.62); H.legL.knee.rotation.x = -1.65;
      // 右手低位前伸吐絲手勢、左手側上方大張射絲
      H.armR.sh.rotation.set(1.05, 0.2, -0.15);   H.armR.el.rotation.x = 0.35;
      H.armL.sh.rotation.set(0.65, -0.3, -1.35);  H.armL.el.rotation.x = 0.22;
      return;
    }

    if (P.zipping) {
      // 雙手射絲飛躍：身體水平流線衝刺
      H.hips.rotation.x = -1.05;
      H.head.rotation.x = 0.75;
      H.armL.sh.rotation.set(2.55, 0, -0.15); H.armL.el.rotation.x = 0.1;
      H.armR.sh.rotation.set(2.55, 0, 0.15);  H.armR.el.rotation.x = 0.1;
      H.legL.hip.rotation.set(-0.3, 0, -0.1); H.legL.knee.rotation.x = -0.9;
      H.legR.hip.rotation.set(0.4, 0, 0.1);   H.legR.knee.rotation.x = -1.2;
    } else if (P.swinging && P.anchor) {
      // 3D 射絲擺盪：單手拉絲指向錨點，身體隨速度與弧線傾斜！
      const leanPitch = clamp(P.vy * 0.028, -0.65, 0.65);
      H.pitch = lerp(H.pitch, leanPitch, 0.15);
      H.hips.rotation.x = -0.35 + H.pitch;
      H.hips.rotation.z = P.webHand * -0.18;
      H.head.rotation.x = 0.25;

      const shootArm = P.webHand > 0 ? H.armR : H.armL;
      const freeArm = P.webHand > 0 ? H.armL : H.armR;
      shootArm.sh.rotation.set(2.85, 0, P.webHand * 0.25);
      shootArm.el.rotation.x = 0.08;
      freeArm.sh.rotation.set(-0.4, 0, -P.webHand * 0.85);
      freeArm.el.rotation.x = 0.75;

      // 雙腿隨擺盪高度動態收腿
      const tuck = P.vy > 0 ? 1.1 : 0.45;
      H.legL.hip.rotation.set(tuck, 0, -0.12); H.legL.knee.rotation.x = -1.35;
      H.legR.hip.rotation.set(tuck * 0.6, 0, 0.12); H.legR.knee.rotation.x = -0.95;
    } else if (P.wallRunning) {
      // 飛簷走壁：貼著大樓玻璃往上狂奔
      const s = Math.sin(P.runCycle);
      H.hips.rotation.x = -1.32;
      H.head.rotation.x = 0.6;
      H.legL.hip.rotation.set(s * 0.95, 0, 0); H.legL.knee.rotation.x = Math.min(0, -s * 1.1 - 0.3);
      H.legR.hip.rotation.set(-s * 0.95, 0, 0); H.legR.knee.rotation.x = Math.min(0, s * 1.1 - 0.3);
      H.armL.sh.rotation.set(-s * 0.85 + 0.4, 0, -0.2); H.armL.el.rotation.x = 0.8;
      H.armR.sh.rotation.set(s * 0.85 + 0.4, 0, 0.2);  H.armR.el.rotation.x = 0.8;
    } else if (P.grounded) {
      if (hSpd > 0.6) {
        // 屋頂與街頭衝刺
        const s = Math.sin(P.runCycle);
        H.hips.position.y = 0.92 + Math.abs(Math.cos(P.runCycle)) * 0.08;
        H.torso.rotation.x = -0.28;
        H.legL.hip.rotation.set(s * 0.9, 0, 0);  H.legL.knee.rotation.x = Math.min(0, -s * 0.9 - 0.25);
        H.legR.hip.rotation.set(-s * 0.9, 0, 0); H.legR.knee.rotation.x = Math.min(0, s * 0.9 - 0.25);
        H.armL.sh.rotation.set(-s * 0.85, 0, -0.18); H.armL.el.rotation.x = 0.95;
        H.armR.sh.rotation.set(s * 0.85, 0, 0.18);   H.armR.el.rotation.x = 0.95;
      } else {
        // 英雄待命微蹲姿態
        const br = Math.sin(T * 0.05) * 0.025;
        H.hips.position.y = 0.84 + br;
        H.torso.rotation.x = -0.22;
        H.head.rotation.x = 0.18;
        H.legL.hip.rotation.set(0.48, 0, -0.2); H.legL.knee.rotation.x = -0.78;
        H.legR.hip.rotation.set(0.34, 0, 0.2);  H.legR.knee.rotation.x = -0.60;
        H.armL.sh.rotation.set(0.18, 0, -0.32); H.armL.el.rotation.x = 0.55;
        H.armR.sh.rotation.set(0.22, 0, 0.32);  H.armR.el.rotation.x = 0.6;
      }
    } else {
      // 空中：放手空翻 / 高空俯衝 / 凌空飛躍
      if (P.flipT > 0) {
        H.hips.rotation.x = -(1 - P.flipT / 0.72) * T2;
        H.legL.hip.rotation.set(1.2, 0, -0.1); H.legL.knee.rotation.x = -1.7;
        H.legR.hip.rotation.set(1.2, 0, 0.1);  H.legR.knee.rotation.x = -1.7;
        H.armL.sh.rotation.set(0.9, 0, -0.4);  H.armL.el.rotation.x = 1.2;
        H.armR.sh.rotation.set(0.9, 0, 0.4);   H.armR.el.rotation.x = 1.2;
      } else if (P.vy < -15) {
        // 高速頭朝下俯衝
        H.hips.rotation.x = -2.25;
        H.head.rotation.x = 0.6;
        H.armL.sh.rotation.set(-0.3, 0, -0.55); H.armL.el.rotation.x = 0.3;
        H.armR.sh.rotation.set(-0.3, 0, 0.55);  H.armR.el.rotation.x = 0.3;
        H.legL.hip.rotation.set(0.2, 0, -0.15); H.legL.knee.rotation.x = -0.4;
        H.legR.hip.rotation.set(0.35, 0, 0.15); H.legR.knee.rotation.x = -0.6;
      } else {
        // 凌空躍起
        H.hips.rotation.x = -0.25;
        H.armL.sh.rotation.set(0.6, 0, -0.75); H.armL.el.rotation.x = 0.6;
        H.armR.sh.rotation.set(0.9, 0, 0.75);  H.armR.el.rotation.x = 0.5;
        H.legL.hip.rotation.set(0.95, 0, -0.15); H.legL.knee.rotation.x = -1.3;
        H.legR.hip.rotation.set(-0.25, 0, 0.15); H.legR.knee.rotation.x = -0.45;
      }
    }
  }

  /* ---------- 每幀畫面渲染 ---------- */
  function render(currentMode) {
    if (!G || !P) return;
    applySky(G.lv);
    const isTitle = currentMode === 'title';

    poseSpiderMan(isTitle);
    spiderHero.root.updateMatrixWorld(true);

    // 攝影機運鏡
    const spd = Math.hypot(P.vx, P.vy, P.vz);
    if (isTitle) {
      // 標題畫面：近距離特寫屋頂經典蹲姿蜘蛛人，微幅緩慢運鏡展示全身戰衣細節與後方摩天大樓群
      const a = Math.sin(T * 0.008) * 0.42 - 0.32;
      const desired = vA.set(P.x + Math.sin(a) * 4.2, P.y + 1.55 + Math.sin(T * 0.01) * 0.18, P.z - Math.cos(a) * 4.2);
      const lookAt = vB.set(P.x + 0.55, P.y + 0.72, P.z);
      if (!camInit) { camPos.copy(desired); camLook.copy(lookAt); camInit = true; }
      else { camPos.lerp(desired, 0.06); camLook.lerp(lookAt, 0.06); }
      camera.fov = lerp(camera.fov, 46, 0.06);
    } else {
      // 遊玩時：第三人稱動態跟隨，高速擺盪自動拉遠並加寬廣角 FOV！
      const dist = 7.8 + clamp(spd * 0.13, 0, 4.8);
      const desiredFov = 56 + clamp((spd - 14) * 0.55, 0, 15);
      camera.fov = lerp(camera.fov, desiredFov, 0.08);

      const cp = Math.cos(camPitch), sp = Math.sin(camPitch);
      const offX = Math.sin(camYaw) * cp * dist;
      const offY = Math.max(1.2, sp * dist + 2.2);
      const offZ = Math.cos(camYaw) * cp * dist;

      vA.set(P.x + offX, Math.max(1.2, P.y + offY), P.z + offZ);
      vB.set(P.x - Math.sin(camYaw) * 4.5, P.y + 1.65, P.z - Math.cos(camYaw) * 4.5);

      if (!camInit) { camPos.copy(vA); camLook.copy(vB); camInit = true; }
      else {
        camPos.lerp(vA, 0.16);
        camLook.lerp(vB, 0.22);
      }

      if (G.shake > 0.02) {
        camPos.x += (Math.random() - 0.5) * G.shake * 0.4;
        camPos.y += (Math.random() - 0.5) * G.shake * 0.4;
      }
    }

    camera.updateProjectionMatrix();
    camera.position.copy(camPos);
    camera.lookAt(camLook);
    camera.updateMatrixWorld();

    // 天空球與太陽光影跟隨蜘蛛人位置，確保陰影永遠精細！
    skyDome.position.copy(camera.position);
    starField.position.copy(camera.position);
    const s = SKY_PRESETS[G.lv];
    sun.position.set(P.x + s.sunDir[0], P.y + s.sunDir[1], P.z + s.sunDir[2]);
    sun.target.position.set(P.x, P.y, P.z);
    rim.position.set(P.x - s.sunDir[0] * 0.6, P.y + 60, P.z - s.sunDir[2] * 0.6);
    rim.target.position.set(P.x, P.y, P.z);
    heroFill.position.set(P.x + 2, P.y + 2.8, P.z + 2);

    // 3D 蛛絲線渲染（精準從手腕射向建築物錨點！）
    webLine1.visible = webLine2.visible = splat.visible = false;
    if (P.swinging && P.anchor) {
      const handObj = P.webHand > 0 ? spiderHero.armR.hand : spiderHero.armL.hand;
      handObj.getWorldPosition(vA);
      const t = P.webShootT;
      const ex = lerp(vA.x, P.anchor.x, t);
      const ey = lerp(vA.y, P.anchor.y, t);
      const ez = lerp(vA.z, P.anchor.z, t);
      placeWeb(webLine1, vA.x, vA.y, vA.z, ex, ey, ez);
      if (t >= 0.95) {
        splat.visible = true;
        splat.position.set(P.anchor.x, P.anchor.y, P.anchor.z);
        splat.lookAt(P.x, P.y + 1.4, P.z);
      }
    } else if (P.zipping && P.zipPoint) {
      const t = P.webShootT;
      spiderHero.armL.hand.getWorldPosition(vA);
      placeWeb(webLine1, vA.x, vA.y, vA.z, lerp(vA.x, P.zipPoint.x, t), lerp(vA.y, P.zipPoint.y, t), lerp(vA.z, P.zipPoint.z, t));
      spiderHero.armR.hand.getWorldPosition(vA);
      placeWeb(webLine2, vA.x, vA.y, vA.z, lerp(vA.x, P.zipPoint.x, t), lerp(vA.y, P.zipPoint.y, t), lerp(vA.z, P.zipPoint.z, t));
      splat.visible = true;
      splat.position.set(P.zipPoint.x, P.zipPoint.y, P.zipPoint.z);
      splat.lookAt(camera.position);
    } else if (P.missWeb) {
      spiderHero.armR.hand.getWorldPosition(vA);
      placeWeb(webLine1, vA.x, vA.y, vA.z, P.missWeb.x, P.missWeb.y, P.missWeb.z);
    }

    // 更新街道車流
    for (let i = 0; i < cars.length && i < CAR_MAX; i++) {
      const c = cars[i];
      const ry = c.axis === 'z' ? (c.dir > 0 ? 0 : PI) : (c.dir > 0 ? PI * 0.5 : -PI * 0.5);
      qt.setFromEuler(eu.set(0, ry, 0));
      m4.compose(vA.set(c.x, 0.62, c.z), qt, sc.set(1, 1, 1));
      carBodyInst.setMatrixAt(i, m4);
      carBodyInst.setColorAt(i, colTmp.set(c.col));

      const fdx = c.axis === 'x' ? c.dir * 2.22 : 0;
      const fdz = c.axis === 'z' ? c.dir * 2.22 : 0;
      m4.compose(vA.set(c.x + fdx, 0.55, c.z + fdz), qt, sc.set(1, 1, 1));
      carHeadInst.setMatrixAt(i, m4);
      m4.compose(vA.set(c.x - fdx, 0.58, c.z - fdz), qt, sc.set(1, 1, 1));
      carTailInst.setMatrixAt(i, m4);
    }
    carBodyInst.count = carHeadInst.count = carTailInst.count = Math.min(cars.length, CAR_MAX);
    carBodyInst.instanceMatrix.needsUpdate = true;
    if (carBodyInst.instanceColor) carBodyInst.instanceColor.needsUpdate = true;
    carHeadInst.instanceMatrix.needsUpdate = true;
    carTailInst.instanceMatrix.needsUpdate = true;

    // 高空光環旋轉與收集隱藏
    for (const rm of ringMeshes) {
      const r = rm.userData.ring;
      rm.visible = !r.collected;
      if (rm.visible) {
        rm.position.y = r.y + Math.sin(T * 0.04 + r.pulse) * 0.65;
        rm.rotation.z = T * 0.025;
      }
    }

    // 尖塔航空警示燈閃爍與路燈光暈
    const blink = Math.sin(T * 0.1) > 0;
    for (const bc of beaconMeshes) bc.visible = blink;
    for (const gl of streetGlows) gl.material.opacity = s.streetGlow * 0.7;

    // 高速風線粒子
    windPoints.position.set(P.x, P.y + 2, P.z);
    windMat.opacity = isTitle ? 0 : clamp((spd - 18) / 26, 0, 0.65);

    // 粒子更新
    const pn = Math.min(particles.length, PART_MAX);
    for (let i = 0; i < pn; i++) {
      const p = particles[i];
      const k = clamp(p.life / p.maxLife, 0, 1);
      m4.compose(vA.set(p.x, p.y, p.z), qt.identity(), sc.setScalar(p.size * k));
      partInst.setMatrixAt(i, m4);
      partInst.setColorAt(i, colTmp.set(p.col));
    }
    partInst.count = pn;
    partInst.instanceMatrix.needsUpdate = true;
    if (partInst.instanceColor) partInst.instanceColor.needsUpdate = true;

    rd.render(scene, camera);
  }

  /* ---------- 螢幕點擊射線偵測：直接點擊任意建築物射絲！ ---------- */
  function raycastBuilding(nx, ny) {
    // nx, ny 為 0..1 螢幕比例
    raycaster.setFromCamera({ x: nx * 2 - 1, y: -(ny * 2 - 1) }, camera);
    raycaster.far = WEB_RANGE + 30;
    const hits = raycaster.intersectObjects(pickableMeshes, false);
    if (!hits.length) return null;
    const hit = hits[0];
    return {
      x: hit.point.x,
      y: hit.point.y,
      z: hit.point.z,
      b: hit.object.userData.building || null
    };
  }

  /* ---------- 將 3D 世界座標投影至螢幕座標（給屋頂鎖定準星使用） ---------- */
  function projectToScreen(x, y, z) {
    vA.set(x, y, z).project(camera);
    if (vA.z > 1) return null; // 在鏡頭後方
    return {
      x: (vA.x * 0.5 + 0.5) * cssW,
      y: (-vA.y * 0.5 + 0.5) * cssH
    };
  }

  function resize(w, h) {
    cssW = w; cssH = h;
    pr = Math.min(window.devicePixelRatio || 1, 2);
    rd.setPixelRatio(pr);
    rd.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  }

  function resetCamera() {
    camInit = false;
  }

  return {
    rebuildCity: rebuildCityMeshes,
    render,
    resize,
    raycastBuilding,
    projectToScreen,
    resetCamera
  };
})();
