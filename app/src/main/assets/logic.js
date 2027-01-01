/* 蜘蛛人 3D：物理引擎、城市生成、射絲擺盪、鎖定飛躍、飛簷走壁與程式化音效 */
'use strict';

const DT = 1 / 60;
const GRAV = 27.5;
const BLOCK = 58;          // 每個街區間距（公尺）
const GRID_HALF = 5;       // 11x11 街區 = 638m x 638m
const CITY_LIMIT = (GRID_HALF + 0.65) * BLOCK;
const WEB_RANGE = 118;     // 最大射絲距離
const ZIP_RANGE = 96;      // 最大屋頂飛躍距離
const T2 = Math.PI * 2;

const $ = id => document.getElementById(id);
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const lerp = (a, b, t) => a + (b - a) * t;
const sgn = v => (v > 0 ? 1 : v < 0 ? -1 : 0);
const hash = n => { const s = Math.sin(n * 127.1 + 311.7) * 43758.5453123; return s - Math.floor(s); };
const rng = seed => {
  let a = seed | 0;
  return () => {
    a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
};
const angDiff = (a, b) => {
  let d = ((b - a + Math.PI) % T2 + T2) % T2 - Math.PI;
  return d;
};

/* ---------- 程式化寫實音效 ---------- */
let AC = null, muted = false;
let windGain = null, windFilter = null;
try { muted = localStorage.getItem('spidey-mute') === '1'; } catch (e) {}

function audioInit() {
  try {
    if (!AC) {
      AC = new (window.AudioContext || window.webkitAudioContext)();
      // 持續風聲（白噪音 + 帶通濾波器，隨速度動態調整）
      const buf = AC.createBuffer(1, AC.sampleRate * 2, AC.sampleRate);
      const data = buf.getChannelData(0);
      for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
      const src = AC.createBufferSource();
      src.buffer = buf;
      src.loop = true;
      windFilter = AC.createBiquadFilter();
      windFilter.type = 'bandpass';
      windFilter.frequency.value = 320;
      windFilter.Q.value = 1.4;
      windGain = AC.createGain();
      windGain.gain.value = 0.0001;
      src.connect(windFilter).connect(windGain).connect(AC.destination);
      src.start();
    }
    if (AC.state === 'suspended') AC.resume();
  } catch (e) {}
}

function updateWindAudio(speed, active) {
  if (!AC || !windGain || !windFilter) return;
  const now = AC.currentTime;
  if (muted || !active) {
    windGain.gain.setTargetAtTime(0.0001, now, 0.08);
    return;
  }
  const k = clamp((speed - 8) / 36, 0, 1);
  windGain.gain.setTargetAtTime(0.0001 + k * k * 0.14, now, 0.08);
  windFilter.frequency.setTargetAtTime(220 + k * 1150, now, 0.08);
}

function noiseBurst(dur, freqStart, freqEnd, vol, q = 2.0) {
  if (muted || !AC) return;
  const now = AC.currentTime;
  const len = Math.max(1, Math.floor(AC.sampleRate * dur));
  const buf = AC.createBuffer(1, len, AC.sampleRate);
  const d = buf.getChannelData(0);
  for (let i = 0; i < len; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / len, 1.6);
  const src = AC.createBufferSource();
  src.buffer = buf;
  const f = AC.createBiquadFilter();
  f.type = 'bandpass';
  f.Q.value = q;
  f.frequency.setValueAtTime(freqStart, now);
  f.frequency.exponentialRampToValueAtTime(Math.max(40, freqEnd), now + dur);
  const g = AC.createGain();
  g.gain.setValueAtTime(vol, now);
  g.gain.exponentialRampToValueAtTime(0.001, now + dur);
  src.connect(f).connect(g).connect(AC.destination);
  src.start(now);
}

function tone(a, b, dur, type = 'sine', vol = 0.09, delay = 0) {
  if (muted || !AC) return;
  const t = AC.currentTime + delay;
  const o = AC.createOscillator(), g = AC.createGain();
  o.type = type;
  o.frequency.setValueAtTime(a, t);
  o.frequency.exponentialRampToValueAtTime(Math.max(20, b), t + dur);
  g.gain.setValueAtTime(vol, t);
  g.gain.exponentialRampToValueAtTime(0.001, t + dur);
  o.connect(g).connect(AC.destination);
  o.start(t);
  o.stop(t + dur + 0.02);
}

const SFX = {
  thwip: () => {
    noiseBurst(0.11, 3400, 950, 0.22, 3.2);
    tone(1100, 320, 0.08, 'triangle', 0.09);
  },
  zip: () => {
    noiseBurst(0.14, 4200, 1400, 0.24, 2.8);
    tone(680, 1420, 0.13, 'sine', 0.08);
    tone(980, 1950, 0.12, 'triangle', 0.06, 0.04);
  },
  release: () => {
    noiseBurst(0.22, 900, 260, 0.14, 1.3);
    tone(240, 440, 0.12, 'sine', 0.05);
  },
  jump: () => {
    tone(190, 460, 0.13, 'sine', 0.09);
    noiseBurst(0.08, 1200, 450, 0.08, 1.5);
  },
  land: (impact = 1) => {
    const v = clamp(impact, 0.3, 1.2);
    tone(110, 42, 0.12, 'sine', 0.14 * v);
    noiseBurst(0.09, 480, 120, 0.12 * v, 1.0);
  },
  ring: (combo = 1) => {
    const base = 523 * Math.pow(1.06, Math.min(combo, 12));
    tone(base, base * 1.25, 0.14, 'triangle', 0.11);
    tone(base * 1.5, base * 2, 0.18, 'sine', 0.09, 0.06);
  },
  complete: () => {
    [523, 659, 784, 1046].forEach((f, i) => tone(f, f * 1.02, 0.32, 'triangle', 0.11, i * 0.09));
  }
};

/* ---------- 關卡 / 時段設定 ---------- */
const LV = [
  { name: '曼哈頓晨光', sub: 'MIDTOWN DAYLIGHT', desc: '晴朗藍天與高反光玻璃帷幕摩天樓群', goal: 15, seed: 20271 },
  { name: '夕陽金輝',   sub: 'GOLDEN SUNSET',    desc: '低角度金色斜陽穿透摩天峽谷，窗光漸亮', goal: 15, seed: 20272 },
  { name: '霓虹夜城',   sub: 'MIDNIGHT NEON',    desc: '璀璨都市夜景、大樓燈火與穿梭車流光軌', goal: 15, seed: 20273 }
];

let bestScore = [0, 0, 0];
try { bestScore = JSON.parse(localStorage.getItem('spidey-best')) || bestScore; } catch (e) {}

/* ---------- 全域遊戲狀態 ---------- */
let mode = 'title'; // 'title' | 'play' | 'pause' | 'end'
let T = 0;
let G = null;
let P = null;
let buildings = [];
let rings = [];
let cars = [];
let particles = [];
let zipTarget = null;
let camYaw = 0;       // 攝影機水平角（弧度，0 代表朝 -Z）
let camPitch = 0.22;  // 攝影機俯仰角
let onMissionComplete = () => {};

const input = {
  moveX: 0, // -1..1 (右正)
  moveZ: 0, // -1..1 (前正)
  sprint: false
};

/* ---------- 3D 城市生成 ---------- */
const STYLES = ['glass_blue', 'glass_dark', 'glass_teal', 'limestone', 'brick', 'artdeco'];

function generateCity(seed) {
  const R = rng(seed);
  buildings = [];
  rings = [];
  cars = [];
  let id = 0;

  for (let gx = -GRID_HALF; gx <= GRID_HALF; gx++) {
    for (let gz = -GRID_HALF; gz <= GRID_HALF; gz++) {
      // 中央廣場 (0, 0) 保留空地作為起點與低空穿梭區
      if (gx === 0 && gz === 0) continue;

      const cx = gx * BLOCK;
      const cz = gz * BLOCK;
      const distCenter = Math.hypot(gx, gz);

      // 越靠近市中心越高的摩天大樓
      const isLandmark = (gx === 0 && gz === -1) || (gx === 1 && gz === -2) || (gx === -2 && gz === -1);
      const baseH = isLandmark
        ? 112 + R() * 34
        : Math.max(24, (98 - distCenter * 8.5) * (0.55 + R() * 0.72));

      const w = isLandmark ? 34 : 24 + R() * 14;
      const d = isLandmark ? 34 : 24 + R() * 14;
      const ox = (R() - 0.5) * (38 - w);
      const oz = (R() - 0.5) * (38 - d);

      let style;
      if (isLandmark) style = R() < 0.6 ? 'glass_blue' : 'artdeco';
      else if (baseH > 68) style = STYLES[Math.floor(R() * 3)]; // 玻璃帷幕高樓
      else if (baseH > 46) style = STYLES[Math.floor(R() * 5)];
      else style = R() < 0.55 ? 'brick' : 'limestone';

      const b = {
        id: id++,
        x: cx + ox,
        z: cz + oz,
        w, d,
        h: Math.round(baseH),
        style,
        seed: R(),
        setback: null,
        spire: 0,
        waterTower: false,
        helipad: false,
        billboard: false
      };

      // 高樓退縮層（Setback）與屋頂設施
      if (b.h > 62 && R() < 0.68) {
        const sh = Math.round(12 + R() * 20);
        b.setback = { w: w * (0.62 + R() * 0.14), d: d * (0.62 + R() * 0.14), h: sh };
        b.topH = b.h + sh;
      } else {
        b.topH = b.h;
      }

      if (isLandmark || (b.topH > 88 && R() < 0.6)) b.spire = 16 + R() * 18;
      if ((style === 'brick' || style === 'limestone') && b.h < 68 && R() < 0.58) b.waterTower = true;
      if (b.style.startsWith('glass') && !b.spire && b.topH > 60 && R() < 0.45) b.helipad = true;
      if (distCenter <= 3.2 && R() < 0.35) b.billboard = true;

      // 預先計算此建物的屋頂飛躍鎖定點（四角 + 中心屋頂邊緣）
      const hw = w * 0.5, hd = d * 0.5;
      b.zipPoints = [
        { x: b.x - hw + 1.2, y: b.h, z: b.z - hd + 1.2, b },
        { x: b.x + hw - 1.2, y: b.h, z: b.z - hd + 1.2, b },
        { x: b.x - hw + 1.2, y: b.h, z: b.z + hd - 1.2, b },
        { x: b.x + hw - 1.2, y: b.h, z: b.z + hd - 1.2, b }
      ];
      if (b.setback) {
        b.zipPoints.push({ x: b.x, y: b.topH, z: b.z, b });
      }
      buildings.push(b);
    }
  }

  // 生成高空光環（穿梭檢查點），分佈在大道峽谷與屋頂上方
  const ringSpots = [];
  for (let i = 0; i < 24; i++) {
    const lane = (Math.floor(R() * 7) - 3) * BLOCK + BLOCK * 0.5;
    const along = (R() * 6 - 3) * BLOCK;
    const horiz = i % 2 === 0;
    const x = horiz ? along : lane;
    const z = horiz ? lane : along;
    const y = 26 + R() * 52;
    ringSpots.push({
      id: i,
      x, y, z,
      rotY: horiz ? Math.PI * 0.5 : 0,
      collected: false,
      pulse: R() * T2
    });
  }
  rings = ringSpots;

  // 生成穿梭於街道的寫實車流
  for (let i = 0; i < 44; i++) {
    const axis = i % 2 === 0 ? 'x' : 'z';
    const laneIdx = (Math.floor(R() * 9) - 4);
    const dir = R() < 0.5 ? 1 : -1;
    const roadCenter = laneIdx * BLOCK + BLOCK * 0.5;
    const laneOffset = dir * 3.4;
    const pos = (R() * 2 - 1) * (CITY_LIMIT - 20);
    cars.push({
      axis, dir,
      x: axis === 'x' ? pos : roadCenter + laneOffset,
      z: axis === 'z' ? pos : roadCenter + laneOffset,
      speed: 11 + R() * 9,
      col: ['#d6dce4', '#1d242e', '#8f2424', '#2a4d6e', '#e5b83b', '#4d5560'][Math.floor(R() * 6)]
    });
  }
}

/* ---------- 載入關卡 ---------- */
function loadLevel(lvIndex) {
  const L = LV[lvIndex] || LV[0];
  generateCity(L.seed);
  particles = [];
  zipTarget = null;

  // 讓蜘蛛人開局站在市中心廣場旁一棟低矮建物的屋頂或直接面對摩天峽谷
  const startBld = buildings.find(b => b.x > 10 && b.z < 10 && b.z > -80 && b.h < 55) || buildings[0];
  const sx = startBld ? startBld.x : 0;
  const sy = startBld ? startBld.h : 0;
  const sz = startBld ? startBld.z + startBld.d * 0.35 : 10;

  G = {
    lv: lvIndex,
    t: 0,
    score: 0,
    ringsGot: 0,
    goal: L.goal,
    combo: 0,
    comboTimer: 0,
    maxSpeed: 0,
    swings: 0,
    completed: false,
    shake: 0
  };

  P = {
    x: sx, y: sy, z: sz,
    vx: 0, vy: 0, vz: 0,
    yaw: 0,
    pitch: 0,
    roll: 0,
    grounded: true,
    onBuilding: startBld || null,
    // 射絲擺盪狀態
    swinging: false,
    swingId: null,
    anchor: null,        // { x, y, z, b }
    ropeLen: 0,
    webHand: 1,          // 1 右手, -1 左手
    webShootT: 0,        // 射絲延伸動畫 0..1
    // 屋頂飛躍狀態 (Web-Zip)
    zipping: false,
    zipPoint: null,
    zipT: 0,
    // 飛簷走壁狀態
    wallRunning: false,
    wallNormal: { x: 0, z: 0 },
    wallBld: null,
    // 動畫狀態
    runCycle: 0,
    flipT: 0,
    crouchT: 0,
    airTime: 0,
    pointLaunchWindow: 0,
    missWeb: null        // { x, y, z, t }
  };

  camYaw = 0;
  camPitch = 0.16;
}

/* ---------- 提示訊息 ---------- */
let toastTimer = 0, lastToast = '', toastAt = 0;
function say(msg, ms = 3000) {
  const now = performance.now();
  if (msg === lastToast && now - toastAt < 4500) return;
  lastToast = msg;
  toastAt = now;
  const el = $('toast');
  if (!el) return;
  el.textContent = msg;
  el.classList.add('on');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('on'), ms);
}

/* ---------- 3D 射絲錨點搜尋 ---------- */
function closestPointOnBuildingWall(b, px, py, pz) {
  const minX = b.x - b.w * 0.5, maxX = b.x + b.w * 0.5;
  const minZ = b.z - b.d * 0.5, maxZ = b.z + b.d * 0.5;
  let cx = clamp(px, minX, maxX);
  let cz = clamp(pz, minZ, maxZ);
  // 若點在內部，推到最近的牆面
  if (cx > minX && cx < maxX && cz > minZ && cz < maxZ) {
    const dl = cx - minX, dr = maxX - cx, df = cz - minZ, db = maxZ - cz;
    const m = Math.min(dl, dr, df, db);
    if (m === dl) cx = minX;
    else if (m === dr) cx = maxX;
    else if (m === df) cz = minZ;
    else cz = maxZ;
  }
  const cy = clamp(py, 10, b.h - 1.5);
  return { x: cx, y: cy, z: cz, b };
}

function findAutoAnchor() {
  const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
  const rx = Math.cos(camYaw), rz = -Math.sin(camYaw);
  // 預判前方一點的位置
  const lookAhead = 28 + clamp(Math.hypot(P.vx, P.vz) * 0.65, 0, 26);
  const targetX = P.x + fx * lookAhead;
  const targetZ = P.z + fz * lookAhead;
  const targetY = P.y + 34;

  let best = null, bestScore = 1e9;
  for (const b of buildings) {
    if (b.h < P.y + 6 && b.h < 22) continue;
    const pt = closestPointOnBuildingWall(b, targetX, Math.min(b.h - 2, targetY), targetZ);
    const dx = pt.x - P.x, dy = pt.y - (P.y + 1.4), dz = pt.z - P.z;
    const dist = Math.hypot(dx, dy, dz);
    if (dist < 11 || dist > WEB_RANGE) continue;
    if (dy < 4) continue; // 錨點必須高於玩家才能擺盪

    const hDist = Math.hypot(dx, dz) || 1;
    const fwdDot = (dx * fx + dz * fz) / hDist;
    if (fwdDot < 0.08) continue; // 必須在鏡頭前方

    const side = Math.abs((dx * rx + dz * rz) / hDist);
    // 偏好前方 25~65m、高度高出 18~52m 的大樓側面
    const score = Math.abs(dist - 46) * 0.9 + (1 - fwdDot) * 58 + Math.abs(dy - 30) * 0.6 - side * 6;
    if (score < bestScore) {
      bestScore = score;
      best = pt;
    }
  }
  return best;
}

function attachSwing(pt, id) {
  if (!pt) return false;
  const dx = pt.x - P.x, dy = pt.y - (P.y + 1.4), dz = pt.z - P.z;
  const d = Math.hypot(dx, dy, dz);
  if (d < 6 || d > WEB_RANGE + 25) return false;

  P.swinging = true;
  P.zipping = false;
  P.wallRunning = false;
  P.grounded = false;
  P.onBuilding = null;
  P.swingId = id;
  P.anchor = pt;
  P.ropeLen = clamp(d, 10, WEB_RANGE);
  P.webShootT = 0;

  // 決定用左手還是右手射絲
  const rx = Math.cos(P.yaw), rz = -Math.sin(P.yaw);
  P.webHand = (dx * rx + dz * rz) >= 0 ? 1 : -1;

  // 如果原本站在地面或屋頂，給一個起跳離地衝量
  if (P.vy < 4 && P.y < pt.y - 8) P.vy += 5.5;
  // 稍微給一個朝前的啟動速度
  const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
  const fwdSpd = P.vx * fx + P.vz * fz;
  if (fwdSpd < 14) {
    P.vx += fx * 6.5;
    P.vz += fz * 6.5;
  }

  G.swings++;
  SFX.thwip();
  spawnSparks(pt.x, pt.y, pt.z, 8, '#ffffff');
  return true;
}

function startAutoSwing(id) {
  if (mode !== 'play' || P.swinging) return;
  const pt = findAutoAnchor();
  if (!pt) {
    const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
    P.missWeb = { x: P.x + fx * 35, y: P.y + 22, z: P.z + fz * 35, t: 0.2 };
    SFX.thwip();
    say('附近沒有夠高的大樓，往市中心方向試試！', 2200);
    return;
  }
  attachSwing(pt, id);
}

function startSwingAtPoint(pt, id) {
  if (mode !== 'play') return;
  if (P.swinging) releaseSwing(P.swingId);
  const d = Math.hypot(pt.x - P.x, pt.y - (P.y + 1.4), pt.z - P.z);
  if (d > WEB_RANGE + 15) {
    say('這棟大樓太遠了，靠近一點再射絲！', 2000);
    return;
  }
  // 如果點擊的點比自己低，改為射絲飛躍過去！
  if (pt.y < P.y + 3) {
    triggerZipTo(pt);
    return;
  }
  attachSwing(pt, id);
}

function releaseSwing(id, withJump = false) {
  if (!P.swinging) return;
  if (id !== undefined && id !== null && P.swingId !== id) return;
  P.swinging = false;
  P.swingId = null;
  P.anchor = null;

  const hSpd = Math.hypot(P.vx, P.vz);
  if (hSpd > 10 || withJump) {
    const boost = withJump ? 1.24 : 1.15;
    P.vx *= boost;
    P.vz *= boost;
    P.vy = Math.max(P.vy + (withJump ? 9.5 : 6.2), withJump ? 14 : 9.5);
    P.flipT = 0.72; // 空中帥氣翻滾
    SFX.release();
  }
}

/* ---------- 屋頂鎖定飛躍 (Web-Zip) ---------- */
function findBestZipTarget() {
  const fx = -Math.sin(camYaw) * Math.cos(camPitch);
  const fy = Math.sin(camPitch);
  const fz = -Math.cos(camYaw) * Math.cos(camPitch);

  let best = null, bestScore = 1e9;
  for (const b of buildings) {
    if (Math.abs(b.x - P.x) > ZIP_RANGE + 25 || Math.abs(b.z - P.z) > ZIP_RANGE + 25) continue;
    for (const zp of b.zipPoints) {
      const dx = zp.x - P.x, dy = zp.y - (P.y + 1.5), dz = zp.z - P.z;
      const dist = Math.hypot(dx, dy, dz);
      if (dist < 12 || dist > ZIP_RANGE) continue;
      const dot = (dx * fx + dy * fy + dz * fz) / dist;
      if (dot < 0.78) continue; // 約 38 度視錐內
      const score = (1 - dot) * 140 + dist * 0.45;
      if (score < bestScore) {
        bestScore = score;
        best = zp;
      }
    }
  }
  return best;
}

function triggerZipTo(pt) {
  if (!pt) return;
  P.swinging = false;
  P.swingId = null;
  P.anchor = null;
  P.wallRunning = false;
  P.grounded = false;
  P.onBuilding = null;
  P.zipping = true;
  P.zipPoint = { x: pt.x, y: pt.y + 0.2, z: pt.z, b: pt.b || null };
  P.zipT = 0;
  P.webShootT = 0;
  SFX.zip();
  spawnSparks(pt.x, pt.y, pt.z, 10, '#e8f6ff');
}

function webZip() {
  if (mode !== 'play') return;
  const target = zipTarget || findBestZipTarget();
  if (!target) {
    say('把準星對準前方大樓屋頂邊緣即可飛躍！', 2200);
    return;
  }
  triggerZipTo(target);
}

/* ---------- 跳躍 / 飛簷蹬牆 / 屋頂彈射 ---------- */
function jumpAction() {
  if (mode !== 'play') return;

  // 擺盪中按跳：帥氣彈射
  if (P.swinging) {
    releaseSwing(P.swingId, true);
    SFX.jump();
    return;
  }

  // 屋頂飛躍剛抵達時按跳：Point Launch 超高彈射
  if (P.zipping || P.pointLaunchWindow > 0) {
    P.zipping = false;
    P.zipPoint = null;
    P.pointLaunchWindow = 0;
    P.grounded = false;
    const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
    P.vx = fx * 30;
    P.vz = fz * 30;
    P.vy = 22;
    P.flipT = 0.85;
    SFX.zip();
    say('屋頂彈射！', 1200);
    return;
  }

  // 飛簷走壁蹬牆跳
  if (P.wallRunning) {
    P.wallRunning = false;
    P.vx = P.wallNormal.x * 16 - Math.sin(camYaw) * 10;
    P.vz = P.wallNormal.z * 16 - Math.cos(camYaw) * 10;
    P.vy = 18;
    P.flipT = 0.55;
    SFX.jump();
    return;
  }

  // 地面或屋頂起跳
  if (P.grounded) {
    P.grounded = false;
    P.onBuilding = null;
    P.vy = 15.8;
    const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
    if (Math.hypot(input.moveX, input.moveZ) > 0.2) {
      P.vx += fx * 4.5;
      P.vz += fz * 4.5;
    }
    SFX.jump();
    return;
  }

  // 空中快速自動射絲擺盪（超直覺）
  startAutoSwing('space');
}

/* ---------- 粒子特效 ---------- */
function spawnSparks(x, y, z, n, col = '#ffffff') {
  for (let i = 0; i < n; i++) {
    const a = Math.random() * T2;
    const e = (Math.random() - 0.3) * Math.PI;
    const sp = 3 + Math.random() * 8;
    particles.push({
      x, y, z,
      vx: Math.cos(a) * Math.cos(e) * sp,
      vy: Math.sin(e) * sp + 2,
      vz: Math.sin(a) * Math.cos(e) * sp,
      life: 0.45 + Math.random() * 0.35,
      maxLife: 0.8,
      col,
      size: 0.14 + Math.random() * 0.16
    });
  }
}

/* ---------- 3D 建築物碰撞解析 ---------- */
function resolveBuildings(prevY) {
  const R = 0.55; // 玩家碰撞半徑
  let landed = false;
  let wallHit = null;

  for (const b of buildings) {
    // 粗略距離剔除
    const hw = b.w * 0.5 + R, hd = b.d * 0.5 + R;
    if (Math.abs(P.x - b.x) > hw || Math.abs(P.z - b.z) > hd) continue;

    // 檢查是否踩在主屋頂上
    if (P.y <= b.h + 0.35 && prevY >= b.h - 1.2 && P.vy <= 0.5 && !P.swinging) {
      P.y = b.h;
      if (P.vy < -14) SFX.land(Math.abs(P.vy) / 24);
      P.vy = 0;
      P.grounded = true;
      P.onBuilding = b;
      P.wallRunning = false;
      landed = true;
      continue;
    }

    // 側面碰撞（建築主體）
    if (P.y < b.h - 0.4) {
      const dx = P.x - b.x, dz = P.z - b.z;
      const penX = hw - Math.abs(dx);
      const penZ = hd - Math.abs(dz);
      let nx = 0, nz = 0;
      if (penX < penZ) {
        nx = dx >= 0 ? 1 : -1;
        P.x = b.x + nx * hw;
        if (P.vx * nx < 0) P.vx *= -0.15;
      } else {
        nz = dz >= 0 ? 1 : -1;
        P.z = b.z + nz * hd;
        if (P.vz * nz < 0) P.vz *= -0.15;
      }
      wallHit = { nx, nz, b };
    }

    // 檢查退縮上層 (Setback)
    if (b.setback && P.y >= b.h - 0.5) {
      const shw = b.setback.w * 0.5 + R, shd = b.setback.d * 0.5 + R;
      if (Math.abs(P.x - b.x) < shw && Math.abs(P.z - b.z) < shd) {
        if (P.y <= b.topH + 0.35 && prevY >= b.topH - 1.2 && P.vy <= 0.5 && !P.swinging) {
          P.y = b.topH;
          P.vy = 0;
          P.grounded = true;
          P.onBuilding = b;
          P.wallRunning = false;
          landed = true;
        } else if (P.y < b.topH - 0.4) {
          const dx = P.x - b.x, dz = P.z - b.z;
          const penX = shw - Math.abs(dx), penZ = shd - Math.abs(dz);
          if (penX < penZ) {
            const nx = dx >= 0 ? 1 : -1;
            P.x = b.x + nx * shw;
            if (P.vx * nx < 0) P.vx = 0;
          } else {
            const nz = dz >= 0 ? 1 : -1;
            P.z = b.z + nz * shd;
            if (P.vz * nz < 0) P.vz = 0;
          }
        }
      }
    }
  }

  // 飛簷走壁判定：在空中貼著大樓牆面且有前進輸入時自動貼牆奔跑！
  if (!landed && !P.swinging && !P.zipping && wallHit && (input.moveZ > 0.15 || Math.abs(input.moveX) > 0.2)) {
    P.wallRunning = true;
    P.wallNormal = { x: wallHit.nx, z: wallHit.nz };
    P.wallBld = wallHit.b;
  } else if (!wallHit) {
    P.wallRunning = false;
    P.wallBld = null;
  }

  // 地面碰撞
  if (P.y <= 0) {
    if (!P.grounded && P.vy < -14) {
      SFX.land(Math.abs(P.vy) / 24);
      G.shake = clamp(Math.abs(P.vy) / 26, 0.2, 0.8);
      spawnSparks(P.x, 0.1, P.z, 8, '#cbd5e1');
    }
    P.y = 0;
    P.vy = 0;
    P.grounded = true;
    P.onBuilding = null;
    P.wallRunning = false;
    landed = true;
  }

  if (!landed && P.grounded) {
    // 離開屋頂邊緣
    P.grounded = false;
    P.onBuilding = null;
  }
}

/* ---------- 每幀物理更新 (60Hz) ---------- */
function stepPhysics() {
  G.t += DT;
  if (G.shake > 0) G.shake = Math.max(0, G.shake - DT * 2.8);
  if (G.comboTimer > 0) {
    G.comboTimer -= DT;
    if (G.comboTimer <= 0) G.combo = 0;
  }
  if (P.flipT > 0) P.flipT = Math.max(0, P.flipT - DT);
  if (P.pointLaunchWindow > 0) P.pointLaunchWindow = Math.max(0, P.pointLaunchWindow - DT);
  if (P.missWeb) {
    P.missWeb.t -= DT;
    if (P.missWeb.t <= 0) P.missWeb = null;
  }

  const prevY = P.y;
  const fx = -Math.sin(camYaw), fz = -Math.cos(camYaw);
  const rx = Math.cos(camYaw), rz = -Math.sin(camYaw);
  const wishX = fx * input.moveZ + rx * input.moveX;
  const wishZ = fz * input.moveZ + rz * input.moveX;
  const wishLen = Math.hypot(wishX, wishZ);
  const nxWish = wishLen > 0.01 ? wishX / wishLen : 0;
  const nzWish = wishLen > 0.01 ? wishZ / wishLen : 0;

  if (P.zipping && P.zipPoint) {
    // 雙手射絲飛躍至目標建物
    P.webShootT = Math.min(1, P.webShootT + DT * 10);
    P.zipT += DT;
    const dx = P.zipPoint.x - P.x, dy = P.zipPoint.y - P.y, dz = P.zipPoint.z - P.z;
    const dist = Math.hypot(dx, dy, dz);
    if (dist < 2.2 || P.zipT > 2.2) {
      P.x = P.zipPoint.x;
      P.y = P.zipPoint.y;
      P.z = P.zipPoint.z;
      P.vx *= 0.25; P.vy = 0; P.vz *= 0.25;
      P.zipping = false;
      P.zipPoint = null;
      P.grounded = true;
      P.pointLaunchWindow = 0.45; // 抵達瞬間可按跳躍超級彈射
      SFX.land(0.7);
    } else {
      const spd = 46;
      P.vx = (dx / dist) * spd;
      P.vy = (dy / dist) * spd + (dist > 8 ? 3.5 : 0);
      P.vz = (dz / dist) * spd;
      P.x += P.vx * DT;
      P.y += P.vy * DT;
      P.z += P.vz * DT;
      P.yaw = Math.atan2(-dx, -dz);
    }
  } else if (P.swinging && P.anchor) {
    // 3D 真實鐘擺射絲擺盪
    P.webShootT = Math.min(1, P.webShootT + DT * 11);
    P.vy -= GRAV * DT;

    // 擺盪推進力（順著視角與搖桿方向加速）
    const pump = wishLen > 0.1 ? 26 : 11;
    const dirX = wishLen > 0.1 ? nxWish : fx;
    const dirZ = wishLen > 0.1 ? nzWish : fz;
    P.vx += dirX * pump * DT;
    P.vz += dirZ * pump * DT;

    // 若快貼地時自動微幅收絲，讓蜘蛛人貼著車頂優雅掠過！
    if (P.y < 11 && P.ropeLen > 12) {
      P.ropeLen = Math.max(11, P.ropeLen - 18 * DT);
    }

    P.x += P.vx * DT;
    P.y += P.vy * DT;
    P.z += P.vz * DT;

    // 球面繩長約束
    const ax = P.anchor.x, ay = P.anchor.y, az = P.anchor.z;
    const rxv = P.x - ax, ryv = (P.y + 1.4) - ay, rzv = P.z - az;
    const dist = Math.hypot(rxv, ryv, rzv) || 0.001;
    if (dist > P.ropeLen) {
      const nx = rxv / dist, ny = ryv / dist, nz = rzv / dist;
      P.x = ax + nx * P.ropeLen;
      P.y = ay + ny * P.ropeLen - 1.4;
      P.z = az + nz * P.ropeLen;
      const vRad = P.vx * nx + P.vy * ny + P.vz * nz;
      if (vRad > 0) {
        P.vx -= vRad * nx;
        P.vy -= vRad * ny;
        P.vz -= vRad * nz;
      }
      // 擺盪弧線微幅動能補償，保持爽快速度感
      const hSpd = Math.hypot(P.vx, P.vz);
      if (hSpd > 6 && hSpd < 44) {
        P.vx *= 1.004;
        P.vz *= 1.004;
      }
    }

    // 限速
    const spd = Math.hypot(P.vx, P.vy, P.vz);
    if (spd > 52) {
      const k = 52 / spd;
      P.vx *= k; P.vy *= k; P.vz *= k;
    }

    // 角色朝向速度方向
    if (Math.hypot(P.vx, P.vz) > 2) {
      const targetYaw = Math.atan2(-P.vx, -P.vz);
      P.yaw += angDiff(P.yaw, targetYaw) * 0.14;
    }
  } else if (P.wallRunning) {
    // 沿著摩天大樓玻璃帷幕垂直/斜向奔跑！
    P.vy = 16.5;
    // 沿著牆面切線移動
    const dotN = wishX * P.wallNormal.x + wishZ * P.wallNormal.z;
    const tx = wishX - dotN * P.wallNormal.x;
    const tz = wishZ - dotN * P.wallNormal.z;
    P.vx = lerp(P.vx, tx * 14, 0.2);
    P.vz = lerp(P.vz, tz * 14, 0.2);
    P.x += P.vx * DT;
    P.y += P.vy * DT;
    P.z += P.vz * DT;
    P.runCycle += DT * 16;
    P.yaw = Math.atan2(P.wallNormal.x, P.wallNormal.z);

    // 衝上屋頂邊緣自動翻上屋頂！
    if (P.wallBld && P.y >= P.wallBld.h - 0.6) {
      P.y = P.wallBld.h;
      P.x -= P.wallNormal.x * 1.4;
      P.z -= P.wallNormal.z * 1.4;
      P.vy = 6.5;
      P.wallRunning = false;
      P.flipT = 0.4;
      SFX.jump();
    }
  } else if (P.grounded) {
    // 地面 / 屋頂奔跑
    const maxRun = 15.5;
    if (wishLen > 0.05) {
      P.vx = lerp(P.vx, nxWish * maxRun, 0.18);
      P.vz = lerp(P.vz, nzWish * maxRun, 0.18);
      const targetYaw = Math.atan2(-nxWish, -nzWish);
      P.yaw += angDiff(P.yaw, targetYaw) * 0.22;
      P.runCycle += Math.hypot(P.vx, P.vz) * DT * 1.15;
    } else {
      P.vx *= 0.8;
      P.vz *= 0.8;
      if (Math.hypot(P.vx, P.vz) < 0.1) P.vx = P.vz = 0;
    }
    P.x += P.vx * DT;
    P.z += P.vz * DT;
    P.airTime = 0;
  } else {
    // 空中自由落體 / 滑翔微調
    P.vy -= GRAV * DT;
    P.vy = Math.max(P.vy, -46);
    if (wishLen > 0.05) {
      P.vx += nxWish * 14 * DT;
      P.vz += nzWish * 14 * DT;
      const targetYaw = Math.atan2(-P.vx, -P.vz);
      P.yaw += angDiff(P.yaw, targetYaw) * 0.08;
    }
    P.vx *= 0.996;
    P.vz *= 0.996;
    P.x += P.vx * DT;
    P.y += P.vy * DT;
    P.z += P.vz * DT;
    P.airTime += DT;
  }

  // 城市邊界柔和引導回市中心
  if (Math.abs(P.x) > CITY_LIMIT) {
    P.x = sgn(P.x) * CITY_LIMIT;
    P.vx = -sgn(P.x) * Math.max(10, Math.abs(P.vx) * 0.6);
  }
  if (Math.abs(P.z) > CITY_LIMIT) {
    P.z = sgn(P.z) * CITY_LIMIT;
    P.vz = -sgn(P.z) * Math.max(10, Math.abs(P.vz) * 0.6);
  }

  resolveBuildings(prevY);

  // 更新屋頂鎖定目標
  zipTarget = P.zipping ? null : findBestZipTarget();

  // 更新最高速度與風聲
  const totalSpd = Math.hypot(P.vx, P.vy, P.vz);
  if (totalSpd > G.maxSpeed) G.maxSpeed = totalSpd;
  updateWindAudio(totalSpd, mode === 'play');

  // 檢查高空光環收集
  for (const r of rings) {
    if (r.collected) continue;
    const d = Math.hypot(P.x - r.x, (P.y + 0.9) - r.y, P.z - r.z);
    if (d < 5.6) {
      r.collected = true;
      G.ringsGot++;
      G.combo++;
      G.comboTimer = 8.0;
      const pts = 100 * G.combo;
      G.score += pts;
      SFX.ring(G.combo);
      spawnSparks(r.x, r.y, r.z, 22, '#38bdf8');
      // 穿過光環給予微幅加速快感
      P.vx *= 1.12;
      P.vz *= 1.12;
      P.vy = Math.max(P.vy, 4);
      if (G.combo >= 2) say(`空中連擊 x${G.combo}！+${pts}`, 1600);
      if (!G.completed && G.ringsGot >= G.goal) {
        G.completed = true;
        SFX.complete();
        bestScore[G.lv] = Math.max(bestScore[G.lv] || 0, G.score);
        try { localStorage.setItem('spidey-best', JSON.stringify(bestScore)); } catch (e) {}
        onMissionComplete();
      }
    }
  }

  // 更新街道車流
  for (const c of cars) {
    if (c.axis === 'x') {
      c.x += c.dir * c.speed * DT;
      if (Math.abs(c.x) > CITY_LIMIT) c.x = -c.dir * CITY_LIMIT;
    } else {
      c.z += c.dir * c.speed * DT;
      if (Math.abs(c.z) > CITY_LIMIT) c.z = -c.dir * CITY_LIMIT;
    }
  }

  // 更新粒子
  for (let i = particles.length - 1; i >= 0; i--) {
    const p = particles[i];
    p.x += p.vx * DT;
    p.y += p.vy * DT;
    p.z += p.vz * DT;
    p.vy -= 14 * DT;
    p.life -= DT;
    if (p.life <= 0) particles.splice(i, 1);
  }
}

function stepAmbient() {
  // 標題畫面背景依然讓車流與粒子運作
  for (const c of cars) {
    if (c.axis === 'x') {
      c.x += c.dir * c.speed * DT;
      if (Math.abs(c.x) > CITY_LIMIT) c.x = -c.dir * CITY_LIMIT;
    } else {
      c.z += c.dir * c.speed * DT;
      if (Math.abs(c.z) > CITY_LIMIT) c.z = -c.dir * CITY_LIMIT;
    }
  }
}
