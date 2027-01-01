/* 蜘蛛人 3D：輸入控制（虛擬搖桿、觸控點擊建物射絲、滑鼠/鍵盤）、HUD 更新與主迴圈 */
'use strict';

(() => {
  const cv = $('c');
  const joyZone = $('joyZone');
  const joyKnob = $('joyKnob');
  const zipReticle = $('zipReticle');
  const btnZip = $('btnZip');
  const btnSwing = $('btnSwing');
  const btnJump = $('btnJump');

  function resize() {
    View.resize(window.innerWidth, window.innerHeight);
  }
  window.addEventListener('resize', resize);

  /* ---------- 畫面切換與選單 ---------- */
  function show(nextMode) {
    mode = nextMode;
    document.body.classList.toggle('play', nextMode === 'play');
    $('title').hidden = nextMode !== 'title';
    $('pause').hidden = nextMode !== 'pause';
    $('end').hidden = nextMode !== 'end';
    $('help').hidden = true;
    if (nextMode !== 'play') {
      input.moveX = input.moveZ = 0;
      $('toast').classList.remove('on');
      updateWindAudio(0, false);
    }
  }

  function renderMenu() {
    $('lvList').innerHTML = LV.map((l, i) => `
      <button class="lv-card" data-lv="${i}">
        <div class="lv-thumb" style="background-image:url(lv${i}.jpg)"></div>
        <div class="lv-body">
          <strong>${l.name}</strong>
          <small>${l.sub}</small>
          <div class="lv-meta">
            <span>自由擺盪 + 巡邏</span>
            <span>${bestScore[i] ? '最高 ' + bestScore[i] : '立即出發 →'}</span>
          </div>
        </div>
      </button>
    `).join('');
  }

  function startGame(lvIndex) {
    audioInit();
    loadLevel(lvIndex);
    View.rebuildCity();
    View.resetCamera();
    show('play');
    say(`${LV[lvIndex].name} — 按住大樓或「擺盪」鍵開始射絲！`, 3800);
  }

  function goHome() {
    loadLevel(1); // 標題背景預設展示電影感夕陽摩天樓群
    View.rebuildCity();
    View.resetCamera();
    renderMenu();
    show('title');
  }

  onMissionComplete = () => {
    const kmh = Math.round(G.maxSpeed * 3.6);
    $('endStats').textContent = `已完成 ${G.ringsGot} 個高空光環巡邏，總分 ${G.score} 分，最高擺盪時速 ${kmh} km/h，累計射絲 ${G.swings} 次！`;
    show('end');
  };

  $('lvList').addEventListener('click', e => {
    const btn = e.target.closest('.lv-card');
    if (btn) startGame(Number(btn.dataset.lv));
  });
  $('btnHelp').onclick = $('btnHelp2').onclick = () => { $('help').hidden = false; };
  $('btnHelpOk').onclick = () => { $('help').hidden = true; };
  $('btnPause').onclick = () => { if (mode === 'play') { releaseSwing(); show('pause'); } };
  $('btnResume').onclick = () => { audioInit(); show('play'); };
  $('btnFreeRoam').onclick = () => { audioInit(); show('play'); say('自由探索模式：盡情在城市高樓間擺盪吧！', 2600); };
  $('btnHome1').onclick = $('btnHome2').onclick = goHome;

  // 靜音切換
  const muteBtns = document.querySelectorAll('.mute');
  function syncMuteUI() {
    muteBtns.forEach(b => {
      b.style.opacity = muted ? '0.45' : '1';
      b.setAttribute('aria-pressed', String(muted));
    });
  }
  syncMuteUI();
  muteBtns.forEach(b => b.addEventListener('click', () => {
    muted = !muted;
    audioInit();
    syncMuteUI();
    try { localStorage.setItem('spidey-mute', muted ? '1' : '0'); } catch (e) {}
  }));

  document.addEventListener('visibilitychange', () => {
    if (document.hidden && mode === 'play') {
      releaseSwing();
      show('pause');
    }
  });

  /* ---------- 虛擬類比搖桿（支援多點觸控與滑鼠拖曳） ---------- */
  let joyId = null, joyCenterX = 0, joyCenterY = 0;
  const JOY_R = 42;
  joyZone.addEventListener('pointerdown', e => {
    if (mode !== 'play') return;
    e.preventDefault();
    audioInit();
    joyId = e.pointerId;
    joyZone.setPointerCapture(joyId);
    const r = joyZone.getBoundingClientRect();
    joyCenterX = r.left + r.width * 0.5;
    joyCenterY = r.top + r.height * 0.5;
    updateJoy(e.clientX, e.clientY);
  });
  joyZone.addEventListener('pointermove', e => {
    if (e.pointerId !== joyId) return;
    updateJoy(e.clientX, e.clientY);
  });
  function endJoy(e) {
    if (e.pointerId !== joyId) return;
    joyId = null;
    joyKnob.style.transform = 'translate(0, 0)';
    input.moveX = 0;
    input.moveZ = 0;
  }
  joyZone.addEventListener('pointerup', endJoy);
  joyZone.addEventListener('pointercancel', endJoy);
  function updateJoy(cx, cy) {
    const dx = cx - joyCenterX, dy = cy - joyCenterY;
    const d = Math.hypot(dx, dy);
    const clamped = Math.min(d, JOY_R);
    const nx = d > 1 ? (dx / d) * clamped : 0;
    const ny = d > 1 ? (dy / d) * clamped : 0;
    joyKnob.style.transform = `translate(${nx}px, ${ny}px)`;
    input.moveX = nx / JOY_R;
    input.moveZ = -ny / JOY_R; // 往上推為前進 (+Z)
  }

  /* ---------- 右側動作按鈕 ---------- */
  btnSwing.addEventListener('pointerdown', e => {
    e.preventDefault(); audioInit();
    btnSwing.setPointerCapture(e.pointerId);
    btnSwing.classList.add('on');
    startAutoSwing('btn');
  });
  btnSwing.addEventListener('lostpointercapture', () => {
    btnSwing.classList.remove('on');
    releaseSwing('btn');
  });
  btnZip.addEventListener('pointerdown', e => {
    e.preventDefault(); audioInit();
    btnZip.classList.add('on');
    webZip();
    setTimeout(() => btnZip.classList.remove('on'), 140);
  });
  btnJump.addEventListener('pointerdown', e => {
    e.preventDefault(); audioInit();
    btnJump.classList.add('on');
    jumpAction();
    setTimeout(() => btnJump.classList.remove('on'), 140);
  });

  /* ---------- 畫布互動：拖曳旋轉 3D 鏡頭 + 直接點擊/按住大樓射絲！ ---------- */
  const pointers = new Map();
  cv.addEventListener('contextmenu', e => e.preventDefault());
  cv.addEventListener('pointerdown', e => {
    if (mode !== 'play') return;
    audioInit();
    cv.setPointerCapture(e.pointerId);
    // 右鍵直接自動射絲擺盪
    if (e.button === 2) {
      startAutoSwing('rmb');
      return;
    }
    const r = cv.getBoundingClientRect();
    const nx = (e.clientX - r.left) / r.width;
    const ny = (e.clientY - r.top) / r.height;
    const hit = View.raycastBuilding(nx, ny);
    const rec = {
      sx: e.clientX, sy: e.clientY,
      lx: e.clientX, ly: e.clientY,
      moved: false,
      swung: false,
      hit
    };
    pointers.set(e.pointerId, rec);
    // 若直接點在摩天大樓上方，立即射絲黏住該點開始擺盪！
    if (hit && hit.y > P.y + 4) {
      startSwingAtPoint(hit, e.pointerId);
      rec.swung = true;
    }
  });
  cv.addEventListener('pointermove', e => {
    const rec = pointers.get(e.pointerId);
    if (!rec) return;
    const dx = e.clientX - rec.lx, dy = e.clientY - rec.ly;
    rec.lx = e.clientX; rec.ly = e.clientY;
    if (Math.hypot(e.clientX - rec.sx, e.clientY - rec.sy) > 8) rec.moved = true;
    // 拖曳旋轉 3D 視角
    camYaw -= dx * 0.0055;
    camPitch = clamp(camPitch + dy * 0.0045, -0.35, 1.05);
  });
  function endCanvasPtr(e) {
    if (e.button === 2) {
      releaseSwing('rmb');
      return;
    }
    const rec = pointers.get(e.pointerId);
    if (rec) {
      if (rec.swung) releaseSwing(e.pointerId);
      else if (!rec.moved && rec.hit) startSwingAtPoint(rec.hit, e.pointerId);
      pointers.delete(e.pointerId);
    }
  }
  cv.addEventListener('pointerup', endCanvasPtr);
  cv.addEventListener('pointercancel', endCanvasPtr);

  /* ---------- 鍵盤控制 ---------- */
  const kDown = {};
  function syncKeys() {
    if (joyId !== null) return;
    const mx = (kDown.KeyD || kDown.ArrowRight ? 1 : 0) - (kDown.KeyA || kDown.ArrowLeft ? 1 : 0);
    const mz = (kDown.KeyW || kDown.ArrowUp ? 1 : 0) - (kDown.KeyS || kDown.ArrowDown ? 1 : 0);
    input.moveX = mx;
    input.moveZ = mz;
  }
  window.addEventListener('keydown', e => {
    if (e.repeat) return;
    if (e.code === 'Escape' || e.code === 'KeyP') {
      if (mode === 'play') { releaseSwing(); show('pause'); }
      else if (mode === 'pause') show('play');
      return;
    }
    if (mode !== 'play') return;
    kDown[e.code] = true;
    syncKeys();
    if (e.code === 'Space') { e.preventDefault(); audioInit(); jumpAction(); }
    else if (e.code === 'ShiftLeft' || e.code === 'ShiftRight') { e.preventDefault(); audioInit(); startAutoSwing('shift'); }
    else if (e.code === 'KeyE' || e.code === 'KeyK' || e.code === 'KeyF') { e.preventDefault(); audioInit(); webZip(); }
  });
  window.addEventListener('keyup', e => {
    kDown[e.code] = false;
    syncKeys();
    if (e.code === 'ShiftLeft' || e.code === 'ShiftRight') releaseSwing('shift');
    else if (e.code === 'Space') releaseSwing('space');
  });
  window.addEventListener('blur', () => {
    for (const k in kDown) kDown[k] = false;
    input.moveX = input.moveZ = 0;
    releaseSwing();
  });

  /* ---------- HUD 與 3D 鎖定準星同步 ---------- */
  function updateHUD() {
    if (!G || !P) return;
    const spdKmh = Math.round(Math.hypot(P.vx, P.vy, P.vz) * 3.6);
    $('spd').textContent = spdKmh;
    $('alt').textContent = Math.max(0, Math.round(P.y));
    $('rings').textContent = `${G.ringsGot} / ${G.goal}`;
    $('score').textContent = G.score;

    const cb = $('comboBox');
    if (G.combo >= 2) {
      cb.hidden = false;
      $('comboVal').textContent = 'x' + G.combo;
    } else {
      cb.hidden = true;
    }

    // 投影屋頂鎖定目標到螢幕座標
    if (zipTarget && mode === 'play') {
      const pt = View.projectToScreen(zipTarget.x, zipTarget.y, zipTarget.z);
      if (pt && pt.x > 40 && pt.x < window.innerWidth - 40 && pt.y > 40 && pt.y < window.innerHeight - 40) {
        zipReticle.style.left = pt.x + 'px';
        zipReticle.style.top = pt.y + 'px';
        zipReticle.classList.add('on');
        btnZip.classList.add('ready');
      } else {
        zipReticle.classList.remove('on');
        btnZip.classList.remove('ready');
      }
    } else {
      zipReticle.classList.remove('on');
      btnZip.classList.remove('ready');
    }
  }

  /* ---------- 主迴圈 ---------- */
  let last = performance.now(), acc = 0;
  function frame(now) {
    const dt = Math.min(now - last, 100);
    last = now;
    acc += dt;
    while (acc >= 1000 / 60) {
      acc -= 1000 / 60;
      if (mode === 'pause') continue;
      T++;
      if (mode === 'play') stepPhysics();
      else stepAmbient();
    }
    if (mode === 'play') {
      // Q / R 鍵輔助微調鏡頭（給沒滑鼠的筆電用戶）
      if (kDown.KeyQ) camYaw += 0.032;
      if (kDown.KeyR) camYaw -= 0.032;
      updateHUD();
    }
    View.render(mode);
    requestAnimationFrame(frame);
  }

  resize();
  goHome();
  requestAnimationFrame(frame);

  window.game = { startGame, goHome, startAutoSwing, releaseSwing, webZip, jumpAction };
})();
