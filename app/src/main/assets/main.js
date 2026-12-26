/* 選單、輸入和主迴圈 */
'use strict';
{
const stage=$('stage'),cv=$('c');
function resize(){
  const vw=innerWidth,vh=innerHeight;W=Math.round(clamp(H*vw/vh,860,1240));const k=Math.min(vw/W,vh/H);
  stage.style.width=W*k+'px';stage.style.height=H*k+'px';stage.style.setProperty('--u',k);View.resize(W*k,H*k);
}
addEventListener('resize',resize);

let last=performance.now(),acc=0;
function frame(n){
  const dt=n-last;last=n;acc=Math.min(acc+dt,100);View.pace(dt);
  while(acc>=1000/60){acc-=1000/60;if(mode==='pause')continue;T++;if(mode==='play')update();else stepFx()}
  if(mode==='play'){music();const b=mons.find(m=>m.k==='boss');$('boss').hidden=!b;if(b)$('bhp').style.width=Math.max(0,b.hp/b.max*100)+'%'}
  View.render(mode);requestAnimationFrame(frame);
}
function show(m){mode=m;document.body.classList.toggle('play',m==='play');for(const i of['title','pause','end'])$(i).hidden=m!==i;$('help').hidden=true;keys.left=keys.right=false;if(m!=='play')$('toast').classList.remove('on')}
/* 圓形轉場 */
let busy=false;
function wipe(fn){if(busy)return;busy=true;$('iris').classList.add('shut');setTimeout(()=>{fn();setTimeout(()=>{$('iris').classList.remove('shut');busy=false},60)},400)}
function start(lv){load(lv);hud();show('play');say(lv?LV[lv].name+'開始！':'按住旁邊的房子，吐絲盪過去！',4200)}
function home(){load(0);menu();show('title');View.cut()}
const starsOf=n=>[1,2,3].map(i=>`<svg class="${i<=n?'y':''}"><use href="#star"/></svg>`).join('');
function menu(){$('lv').innerHTML=LV.map((l,i)=>`<button data-l="${i}" ${i<opened?'':'disabled'} aria-label="${l.name}${i<opened?'':'，還沒開'}"><i style="background-image:url(lv${i}.jpg)"></i>${i<opened?'':'<svg class="lk"><use href="#lock"/></svg>'}<strong>${l.name}</strong><em>${starsOf(best[i]||0)}</em></button>`).join('')}
finish=()=>{
  const z=G.lv===2,n=1+(G.fall===0)+(G.stars>=[12,18,24][G.lv]);S.win();if(!z)opened=Math.max(opened,G.lv+2);best[G.lv]=Math.max(best[G.lv]||0,n);
  try{localStorage.setItem('silk-open',opened);localStorage.setItem('silk-best',JSON.stringify(best))}catch(e){}
  $('eh').textContent=z?'全鎮都得救了！':LV[G.lv].name+'過關！';$('es').innerHTML=starsOf(n);$('ep').textContent=`解開 ${G.kills} 隻毛線怪，收集 ${G.stars} 個亮片`;
  $('next').textContent=z?'再玩一次':'下一關';show('end');for(let i=0;i<70;i++)snips(cam.x+Math.random()*W,Math.random()*200,1,CLOTH);
};
$('logo').innerHTML=[...'蠶寶大冒險'].map((c,i)=>`<span style="background:linear-gradient(${['#ff8a68,#e0401f','#ffc94f,#f0940f','#4cc4b4,#128079','#ff9cba,#d9507f','#a98be0,#7150b0'][i]});transform:rotate(${[-6,4,-3,5,-4][i]}deg) translateY(${[.03,-.05,.04,-.03,.05][i]}em)">${c}</span>`).join('');
$('lv').onclick=e=>{const b=e.target.closest('button');if(b&&!b.disabled){audio();wipe(()=>{start(+b.dataset.l);View.cut()})}};
$('next').onclick=()=>wipe(()=>{start(G.lv===2?0:G.lv+1);View.cut()});
$('home1').onclick=$('home2').onclick=()=>wipe(home);
$('askb').onclick=()=>$('help').hidden=false;$('ok').onclick=()=>$('help').hidden=true;
const pause=()=>{if(mode==='play'){letGo(P.sid);show('pause')}};
$('pz').onclick=pause;$('resume').onclick=()=>{audio();show('play')};
const ms=document.querySelectorAll('.mute'),mu=()=>ms.forEach(m=>{m.style.opacity=muted?.5:1;m.setAttribute('aria-pressed',muted)});mu();
ms.forEach(m=>m.onclick=()=>{muted=!muted;audio();mu();try{localStorage.setItem('silk-mute',muted?'1':'0')}catch(e){}});
document.addEventListener('visibilitychange',()=>{if(document.hidden)pause()});

cv.addEventListener('pointerdown',e=>{
  if(mode!=='play')return;audio();const r=cv.getBoundingClientRect(),q=View.toGame((e.clientX-r.left)/r.width,(e.clientY-r.top)/r.height);if(!q)return;const[x,y]=q;
  // 屋頂的怪獸離鏡頭比較遠，所以用畫面上的位置判斷
  const sx=e.clientX-r.left,sy=e.clientY-r.top,k=r.height/H,m=mons.find(m=>{const[a,b]=View.project(m.x,m.y,View.depth(m));return dist(sx,sy,a,b)<(m.r+28)*k});
  if(m)return silk(m);
  const p=pils.find(p=>p.s==='idle'&&dist(x,y,p.x,p.y)<40);if(p)return silk(p);
  swing(x,y,e.pointerId);
});
for(const n of['pointerup','pointercancel'])addEventListener(n,e=>letGo(e.pointerId));
const down={left:()=>keys.left=true,right:()=>keys.right=true,jump,hit:whack,silk:()=>silk(),swing:()=>autoSwing('b')};
const up={left:()=>keys.left=false,right:()=>keys.right=false,swing:()=>letGo('b')};
document.querySelectorAll('.pb').forEach(b=>{
  const k=b.dataset.k;
  b.addEventListener('pointerdown',e=>{e.preventDefault();audio();b.setPointerCapture(e.pointerId);b.classList.add('on');down[k]()});
  b.addEventListener('lostpointercapture',()=>{b.classList.remove('on');up[k]&&up[k]()});
  b.addEventListener('contextmenu',e=>e.preventDefault());
});
const KM={ArrowLeft:'left',KeyA:'left',ArrowRight:'right',KeyD:'right',ArrowUp:'jump',KeyW:'jump',Space:'jump',KeyJ:'hit',KeyK:'silk',ShiftLeft:'swing',ShiftRight:'swing'};
addEventListener('keydown',e=>{
  if(e.repeat)return;if(e.code==='KeyP'||e.code==='Escape')return mode==='pause'?show('play'):pause();
  const k=KM[e.code];if(k&&mode==='play'){e.preventDefault();audio();down[k]()}
});
addEventListener('keyup',e=>{const k=KM[e.code];if(k&&up[k])up[k]()});
addEventListener('blur',()=>{keys.left=keys.right=false;if(P)letGo(P.sid)});

resize();home();requestAnimationFrame(frame);
window.game={start,down,up,show};
}
