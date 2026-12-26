/* 遊戲規則：物理、關卡、怪獸、聲音。座標用 960x540 左右的 2D 平面，畫面由 view.js 負責。 */
'use strict';
const H=540,GY=462,GRAV=.55,RANGE=600,T2=Math.PI*2;
let W=960,T=0;
let finish=()=>{};
const $=i=>document.getElementById(i);
/* ---------- 小工具 ---------- */
const rng=a=>()=>{a=a+0x6D2B79F5|0;let t=Math.imul(a^a>>>15,1|a);t=t+Math.imul(t^t>>>7,61|t)^t;return((t^t>>>14)>>>0)/4294967296};
const hash=n=>{const s=Math.sin(n*127.1+311.7)*43758.5453;return s-Math.floor(s)};
const clamp=(v,a,b)=>Math.max(a,Math.min(b,v)),sgn=v=>v>0?1:v<0?-1:0,dist=(a,b,c,d)=>Math.hypot(c-a,d-b);
const mod=(a,b)=>((a%b)+b)%b,pick=(a,r)=>a[Math.floor(r*a.length)];
const mix=(a,b,t)=>'#'+[1,3,5].map(i=>{const x=parseInt(a.slice(i,i+2),16),y=parseInt(b.slice(i,i+2),16);return Math.round(x+(y-x)*t).toString(16).padStart(2,'0')}).join('');

/* ---------- 聲音 ---------- */
let AC=null,muted=false,beat=0,nextBeat=0;
try{muted=localStorage.getItem('silk-mute')==='1'}catch(e){}
function audio(){try{AC=AC||new(window.AudioContext||window.webkitAudioContext)();if(AC.state==='suspended')AC.resume()}catch(e){}}
function tone(a,b,d,type='sine',v=.12,at=0){
  if(muted||!AC)return;
  const t=AC.currentTime+at,o=AC.createOscillator(),g=AC.createGain();o.type=type;
  o.frequency.setValueAtTime(a,t);o.frequency.exponentialRampToValueAtTime(b,t+d);
  g.gain.setValueAtTime(v,t);g.gain.exponentialRampToValueAtTime(.001,t+d);o.connect(g).connect(AC.destination);o.start(t);o.stop(t+d+.02);
}
const S={silk:()=>tone(700,1500,.12,'triangle',.1),stick:()=>tone(420,240,.09,'triangle',.16),whack:()=>tone(240,90,.12,'square',.07),
  hit:()=>tone(520,180,.14,'square',.07),coin:()=>{tone(990,990,.06);tone(1320,1320,.12,'sine',.12,.06)},ouch:()=>tone(330,120,.28,'sawtooth',.08),
  jump:()=>tone(320,620,.13,'sine',.12),ko:()=>[520,660,880].forEach((f,i)=>tone(f,f*1.2,.1,'triangle',.12,i*.06)),
  win:()=>[523,659,784,988,1175].forEach((f,i)=>tone(f,f,.25,'triangle',.13,i*.12))};
function music(){ // 隨關卡種子排出來的五聲音階小調子
  if(!AC||muted)return;
  const now=AC.currentTime;if(nextBeat<now)nextBeat=now+.05;
  if(nextBeat-now<.12){
    const sc=[0,2,4,7,9,12,14,16],h=hash((beat%32)*3.7+G.lv*11),base=[262,294,220][G.lv];
    if(h>.28)tone(base*2**(sc[Math.floor(h*97)%8]/12),base*2**(sc[Math.floor(h*97)%8]/12),.22,'triangle',.028,nextBeat-now);
    if(beat%4===0)tone(base/2*[1,1,1.335,1.498][(beat>>3)%4],base/2*[1,1,1.335,1.498][(beat>>3)%4],.35,'sine',.05,nextBeat-now);
    beat++;nextBeat+=.21;
  }
}

/* ---------- 關卡 ---------- */
const LV=[
 {name:'鈕扣街',time:'早晨',goal:6,want:2},
 {name:'毛衣坡',time:'黃昏',goal:9,want:3},
 {name:'星星棚',time:'夜晚',goal:8,want:3,boss:true}];
let opened=1,best=[0,0,0];try{opened=clamp(+localStorage.getItem('silk-open')||1,1,3);best=JSON.parse(localStorage.getItem('silk-best'))||best}catch(e){}

let G,P,blds,items,deco,mons,pils,shots,parts,genX,R,bid,cam={x:0},mode='title';
const keys={left:false,right:false},seen={};
function load(lv){
  R=rng(lv*977+Date.now()%9999);bid=0;
  G={lv,t:0,stars:0,kills:0,hearts:5,cd:200,n:0,boss:false,over:0,shake:0,fall:0,stop:0};
  P={x:170,y:GY-28,vx:0,vy:0,f:1,gr:true,jumps:0,an:null,pend:null,rope:0,rt:0,at:0,gt:0,inv:0,hit:0,hcd:0,scd:0,aim:0,run:0,sid:null,miss:null,held:null,scarf:[],glide:false,sq:0};
  for(let i=0;i<9;i++)P.scarf.push({x:P.x-i*4,y:P.y-8});
  blds=[];items=[];deco=[];mons=[];pils=[];shots=[];parts=[];genX=330;cam.x=-60;gen(2600);
}
const CLOTH=['#e4512f','#f6b930','#1f8f8a','#d96b8f','#7a5aa6','#5f9e4a','#3f7fb5'];
function gen(to){
  while(genX<to){
    const gap=80+Math.floor(R()*130),x=genX+gap,k=R();let b;
    if(k<.34){const w=150+Math.floor(R()*50),h=230+Math.floor(R()*140);b={k:'spool',w,h,p0:-8,p1:w+8}}
    else if(k<.72){const w=170+Math.floor(R()*9)*10,h=170+Math.floor(R()*170);b={k:'cloth',w,h,p0:-4,p1:w+4}}
    else{const w=170+Math.floor(R()*40),h=190;b={k:'pin',w,h,rh:84,p0:w*.3,p1:w*.7}}
    Object.assign(b,{id:bid++,x,y:GY-b.h,col:pick(CLOTH,R()),c2:pick(CLOTH,R()),pat:Math.floor(R()*4)});b.p0+=x;b.p1+=x;
    if(b.c2===b.col)b.c2='#fff6e3';
    blds.push(b);
    const mx=x+b.w/2,q=R();
    if(q<.08)items.push({x:mx,y:b.y-36,k:'heart'});
    else if(q<.7){const n=b.k==='pin'?1:3;for(let i=0;i<n;i++)items.push({x:mx+(i-(n-1)/2)*40,y:b.y-36,k:'seq'})}
    if(R()<.55)for(let i=-1;i<=1;i++)items.push({x:x-gap/2+i*42,y:225+Math.abs(i)*24,k:'seq'});
    if(R()<.7)deco.push({x:genX+gap*(.3+R()*.4),k:R()<.6?'tree':'pin',v:Math.floor(R()*3)});
    if(R()<.5)pils.push({x:x+30+R()*(b.w-60),y:GY-17,vx:0,vy:0,s:'idle',col:pick(CLOTH,R()),a:0});
    genX=x+b.w;
  }
}

/* ---------- 動作 ---------- */
function roofY(b,x){const m=b.x+b.w/2,h=b.w/2+10;return b.y+b.rh*(1-Math.sqrt(Math.max(0,1-((x-m)/h)**2)))}
function anchor(tx,ty){
  let best=null,bd=1e9;const ox=P.x,oy=P.y-10;
  for(const b of blds){
    const cx=clamp(tx,b.x+4,b.x+b.w-4);let cy=clamp(ty,b.y+3,GY-60);
    if(b.k==='pin')cy=Math.max(cy,roofY(b,cx)+4);
    const d=dist(tx,ty,cx,cy),o=dist(ox,oy,cx,cy);
    if(d>200||o>RANGE||o<60||cy>oy+10||d>=bd)continue;
    bd=d;best={x:cx,y:cy};
  }
  return best;
}
function swing(tx,ty,id){
  if(mode!=='play'||P.an||P.pend)return;
  P.sid=id;S.silk();
  const a=anchor(tx,ty);
  if(!a){const g=Math.atan2(ty-P.y,tx-P.x);P.miss={x:P.x+Math.cos(g)*260,y:P.y+Math.sin(g)*260,t:14};say('這裡黏不到，靠近房子一點再試！');return}
  P.f=a.x>=P.x?1:-1;P.pend={...a,t:0};
}
function letGo(id){
  if(P.sid!==id)return;P.sid=null;P.pend=null;
  if(P.an){P.an=null;P.jumps=1;if(Math.hypot(P.vx,P.vy)>4){P.vx*=1.1;if(P.vy<2)P.vy-=2.5}}
}
function autoSwing(id){swing(P.x+P.f*250,P.y-290,id)}
function jump(){
  if(mode!=='play')return;
  if(P.an){letGo(P.sid);P.vy=Math.min(P.vy,0)-5}
  else if(P.gr){P.vy=-12.6;P.jumps=1;puff(P.x,P.y+28,4)}
  else if(P.jumps<2){P.vy=-10.8;P.jumps=2;puff(P.x,P.y+18,5)}
  else return;
  P.gr=false;P.sq=-8;S.jump();
}
function near(max,front){
  let b=null,s=1e9;
  for(const m of mons){const d=dist(P.x,P.y,m.x,m.y)-m.r;if(d>max||m.x<cam.x-20||m.x>cam.x+W+20)continue;
    const v=d+((m.x-P.x)*P.f<0?(front?1e3:160):0)+(m.wrap&&!front?400:0);if(v<s){s=v;b=m}}
  return b;
}
function silk(t){
  if(mode!=='play'||P.scd>0)return;
  if(!t){t=near(640);if(!t||t.wrap){const p=pils.filter(p=>p.s==='idle'&&dist(p.x,p.y,P.x,P.y)<420).sort((a,b)=>dist(a.x,a.y,P.x,P.y)-dist(b.x,b.y,P.x,P.y))[0];if(p&&!P.held)t=p}}
  P.scd=20;P.shoot=10;S.silk();
  if(!t){shots.push({x:P.x,y:P.y-12,vx:P.f*18,life:20});return}
  if(t.s&&P.held)return;
  P.f=t.x>=P.x?1:-1;P.aim=Math.atan2(t.y-P.y+10,(t.x-P.x)*P.f);shots.push({x:P.x,y:P.y-12,t,life:80});
}
function whack(){
  if(mode!=='play'||P.hcd>0)return;
  P.hit=14;P.hcd=19;S.whack();
  if(P.held){
    const p=P.held,t=near(700,true);P.held=null;p.s='fly';p.y=P.y-44;p.x=P.x;p.life=90;
    const a=t&&(t.x-P.x)*P.f>0?Math.atan2(t.y-p.y,t.x-p.x):-.25;
    p.vx=t&&(t.x-P.x)*P.f>0?Math.cos(a)*17:P.f*15;p.vy=Math.sin(a)*17-(t?1:0);P.hit=8;P.thrown=true;
  }else P.thrown=false;
}

/* ---------- 效果 ---------- */
function puff(x,y,n){for(let i=0;i<n;i++)parts.push({x,y,vx:(Math.random()-.5)*4,vy:-Math.random()*2,l:22,m:22,c:'#fff6e3',s:4+Math.random()*4,k:'dot'})}
function snips(x,y,n,cols){for(let i=0;i<n;i++){const a=Math.random()*T2,s=2+Math.random()*5;parts.push({x,y,vx:Math.cos(a)*s,vy:Math.sin(a)*s-2,l:46,m:46,c:pick(cols,Math.random()),s:5+Math.random()*7,k:'cut',a})}}
function word(x,y,t,c='#fff6e3'){parts.push({x,y,vx:0,vy:-1.1,l:52,m:52,c,t,k:'t'})}
let tt=0,lastSay='',sayAt=0;
function say(m,ms=3200){const n=performance.now();if(m===lastSay&&n-sayAt<6000)return;lastSay=m;sayAt=n;const t=$('toast');t.textContent=m;t.classList.add('on');clearTimeout(tt);tt=setTimeout(()=>t.classList.remove('on'),ms)}
const once=(k,m,ms)=>{if(!seen[k]){seen[k]=1;say(m,ms)}};
function hud(){
  $('hearts').innerHTML=[0,1,2,3,4].map(i=>`<svg class="${i<G.hearts?'':'off'}"><use href="#heart"/></svg>`).join('');
  $('stars').textContent=G.stars;const n=LV[G.lv].goal,k=Math.min(n,G.kills);$('left').textContent=k+' / '+n;$('bar').style.width=k/n*100+'%';
}

/* ---------- 怪獸 ---------- */
function spawn(){
  const L=LV[G.lv],rest=L.goal-G.kills-mons.length;if(rest<=0)return;
  if(L.boss&&G.kills>=L.goal-1){
    G.boss=true;mons.push({k:'boss',x:cam.x+W+120,y:GY-70,r:70,hp:12,max:12,sp:1,col:'#d96b8f',t:0,ph:0,vy:0,wrap:0,fl:0,cd:0,kx:0,dir:-1});
    say('毛線大王來了！先包住牠，再用抱枕丟牠！',4500);
    for(let i=0;i<3;i++)pils.push({x:P.x+120+i*130,y:-40-i*60,vx:0,vy:0,s:'drop',col:CLOTH[i],a:0});return}
  if(L.boss&&rest<=1)return;
  G.n++;const k=G.n%5===0&&G.lv>0?'cush':Math.random()<.55?'yarn':'sock';
  const m={k,x:cam.x+W+60+Math.random()*160,r:{yarn:23,sock:21,cush:36}[k],hp:k==='cush'?4:2,sp:(k==='sock'?1.15:k==='cush'?.65:.85)+G.lv*.12,col:pick(CLOTH,Math.random()),t:0,ph:Math.random()*6,wrap:0,fl:0,cd:0,kx:0,dir:-1};
  m.y=GY-m.r;if(k==='sock')m.y=m.by=150+Math.random()*170;
  else if(k==='yarn'&&Math.random()<.35){const b=blds.find(b=>b.x>cam.x+W+10&&b.k!=='pin');if(b){m.x=b.x+b.w/2;m.pl=[b.x+24,b.x+b.w-24];m.y=b.y-m.r}}
  mons.push(m);
}
function hurt(m,d,kx){
  if(m.dead)return;m.hp-=d;m.fl=8;if(m.k!=='boss')m.kx=kx*7;else m.kx=kx*2;S.hit();snips(m.x,m.y,5,[m.col,'#fff6e3']);
  if(m.hp>0)return;
  m.dead=true;S.ko();snips(m.x,m.y,m.k==='boss'?50:16,[m.col,'#f6b930','#fff6e3']);word(m.x,m.y-m.r,m.k==='boss'?'大王解開了！':'解開了！','#f6b930');
  G.kills++;G.stars+=m.k==='boss'?20:m.k==='cush'?5:2;G.shake=m.k==='boss'?16:5;G.stop=m.k==='boss'?16:4;hud();
  if(G.kills>=LV[G.lv].goal)G.over=80;
}
function ouch(dir){
  if(P.inv>0||G.over)return;
  G.hearts--;P.inv=100;P.vx=dir*5.500;P.vy=-6;P.gr=false;P.an=P.pend=null;P.sid=null;S.ouch();word(P.x,P.y-44,'哎呀！','#fff6e3');G.shake=6;
  if(G.hearts<=0){G.fall++;G.hearts=5;P.inv=220;for(const m of mons)if(Math.abs(m.x-P.x)<600)m.wrap=170;say('沒關係，愛心補滿了，再來一次！',3600)}
  hud();
}

/* ---------- 更新 ---------- */
function stepP(){
  const ax=keys.right-keys.left,pf=P.y+28,was=P.gr,pv=P.vy;
  if(ax&&!P.an)P.f=ax;
  if(P.pend&&(P.pend.t+=.34)>=1){
    const a=P.an={x:P.pend.x,y:P.pend.y},d=dist(P.x,P.y-10,a.x,a.y)||1;P.pend=null;P.rope=d;
    P.rt=Math.min(d,Math.max(150,GY-90-a.y));P.at=40;
    P.vx+=(a.x-P.x)/d*5;P.vy+=(a.y-P.y+10)/d*5-(P.gr?3:0);if(P.gr){P.y-=4;P.gr=false}
    S.stick();snips(a.x,a.y,4,['#fff6e3']);once('swing','抓緊！放開手就會飛出去！');
  }
  P.glide=!P.an&&!P.gr&&P.vy>1&&P.jumps===2;
  P.vy+=P.glide?GRAV*.42:GRAV;
  if(P.an){P.vx+=ax*.28+(ax?0:sgn(P.vx)*.05);P.vx*=.9988;P.vy*=.9988}
  else if(P.gr){if(ax)P.vx=clamp(P.vx+ax*.9,-4.8,4.8);else P.vx=Math.abs(P.vx)<.05?0:P.vx*.78}
  else{if(ax&&(Math.abs(P.vx)<7||sgn(P.vx)!==ax))P.vx+=ax*.36;P.vx*=.996}
  const sp=Math.hypot(P.vx,P.vy);if(sp>17){P.vx*=17/sp;P.vy*=17/sp}
  P.x+=P.vx;P.y+=P.vy;
  if(P.an){
    const dx=P.x-P.an.x,dy=P.y-10-P.an.y,d=Math.hypot(dx,dy)||1;
    if(d>P.rope){const nx=dx/d,ny=dy/d,v=P.vx*nx+P.vy*ny;P.x=P.an.x+nx*P.rope;P.y=P.an.y+ny*P.rope+10;if(v>0){P.vx-=v*nx;P.vy-=v*ny}}
    P.rt=Math.max(140,P.rt-.4);P.rope=Math.max(P.rt,P.rope-12);
  }
  if(P.y<36){P.y=36;P.vy=Math.max(0,P.vy)}
  if(P.x<-20){P.x=-20;P.vx=Math.max(0,P.vx)}
  P.gr=false;const ft=P.y+28;
  if(P.vy>=0){
    if(ft>=GY){P.y=GY-28;P.vy=0;P.gr=true}
    else if(!P.an)for(const b of blds)if(P.x>=b.p0&&P.x<=b.p1&&pf<=b.y+8&&ft>=b.y){P.y=b.y-28;P.vy=0;P.gr=true;break}
  }
  if(P.at>0)P.at--;
  if(P.gr){P.jumps=0;P.run+=Math.abs(P.vx)*.09;if(!was&&pv>6){puff(P.x,P.y+28,5);P.sq=8}
    if(P.an&&P.at<=0&&++P.gt>14){P.an=null;P.gt=0}}else P.gt=0;
  if(!P.gr&&!P.an&&Math.abs(P.vx)>1.2&&!ax)P.f=sgn(P.vx);
  P.sq*=.85;
  for(const k of['inv','hcd','scd','shoot'])if(P[k]>0)P[k]--;
  if(P.miss&&--P.miss.t<=0)P.miss=null;
  if(P.hit>0&&--P.hit===9&&!P.thrown)for(const m of mons){
    if((m.x-P.x)*P.f>-m.r&&Math.abs(m.x-P.x)<88+m.r&&Math.abs(m.y-P.y)<m.r+42)hurt(m,m.wrap?2:1,P.f);
  }
  // 圍巾
  const s=P.scarf;s[0].x=P.x-P.f*7;s[0].y=P.y-3;
  for(let i=1;i<s.length;i++){s[i].y+=1.1;s[i].x-=P.f*.5;s[i].y+=Math.sin(G.t*.2+i)*.5;const dx=s[i].x-s[i-1].x,dy=s[i].y-s[i-1].y,d=Math.hypot(dx,dy)||1;s[i].x=s[i-1].x+dx/d*4.600;s[i].y=s[i-1].y+dy/d*4.600}
  items=items.filter(i=>{
    if(dist(P.x,P.y,i.x,i.y)>38)return i.x>cam.x-600;
    S.coin();if(i.k==='heart'&&G.hearts<5){G.hearts++;word(i.x,i.y,'愛心加一')}else{G.stars+=i.k==='heart'?3:1;parts.push({x:i.x,y:i.y,vx:0,vy:-1,l:18,m:18,c:'#f6b930',s:20,k:'ring'})}hud();return false});
}
function stepShots(){
  shots=shots.filter(s=>{
    if(--s.life<=0)return false;
    if(!s.t){s.x+=s.vx;return true}
    if(s.t.dead)return false;
    const dx=s.t.x-s.x,dy=s.t.y-s.y,d=Math.hypot(dx,dy)||1;
    if(d<(s.t.r||16)+12){
      S.stick();
      if(s.t.s){if(s.t.s==='idle'&&!P.held)s.t.s='pull'}
      else{const m=s.t;m.wrap=m.k==='boss'?100:210;m.fl=5;snips(m.x,m.y,5,['#fff6e3']);word(m.x,m.y-m.r-8,'包住了！');once('wrap','包住了！快去打牠！')}
      return false}
    s.x+=dx/d*21;s.y+=dy/d*21;return true});
}
function stepPils(){
  for(const p of pils){
    if(p.s==='pull'){const dx=P.x-p.x,dy=P.y-40-p.y,d=Math.hypot(dx,dy);p.a+=.2;if(P.held&&P.held!==p){p.s='drop';continue}if(d<24){p.s='held';P.held=p;once('pil','拿到抱枕了！按「打」丟出去！')}else{p.x+=dx/d*16;p.y+=dy/d*16}}
    else if(p.s==='held'){p.x=P.x;p.y=P.y-50;p.a=Math.sin(G.t*.15)*.08}
    else if(p.s==='fly'){
      p.x+=p.vx;p.y+=p.vy;p.vy+=.16;p.a+=.35;
      for(const m of mons)if(dist(p.x,p.y,m.x,m.y)<m.r+20){hurt(m,3,sgn(p.vx));snips(p.x,p.y,8,[p.col,'#fff6e3']);p.s='drop';p.vx=-p.vx*.2;p.vy=-6;break}
      if(p.y>GY-17||--p.life<0){p.s='drop'}
    }else if(p.s==='drop'){p.vy+=.5;p.x+=p.vx;p.vx*=.95;p.y+=p.vy;if(p.y>=GY-17){p.y=GY-17;p.vy*=-.35;p.a=0;if(Math.abs(p.vy)<1.5){p.vy=p.vx=0;p.s='idle'}}}
  }
  pils=pils.filter(p=>p.s==='held'||p.x>cam.x-500);
}
function stepM(){
  for(const m of mons){
    m.t++;if(m.fl>0)m.fl--;if(m.cd>0)m.cd--;
    m.x+=m.kx;m.kx*=.85;
    const dx=P.x-m.x;
    if(m.k==='boss'){
      if(!m.wrap||m.y<GY-m.r){m.vy+=.42;m.y+=m.vy;if(!m.wrap)m.x+=m.dir*(m.y<GY-m.r-2?2.700:0);
        if(m.y>=GY-m.r){if(m.vy>6){G.shake=8;puff(m.x-40,GY,5);puff(m.x+40,GY,5)}m.y=GY-m.r;m.vy=0;if(!m.wrap&&m.t%80===0){m.dir=sgn(dx)||1;m.vy=m.hp<6?-11.5:-9.5}}}
    }else if(m.wrap){m.pl=null;if(m.k!=='sock'&&m.y<GY-m.r){m.vy=(m.vy||0)+.5;m.y=Math.min(GY-m.r,m.y+m.vy)}if(m.k==='sock'){m.by=Math.min(m.by+3,GY-m.r);m.y=m.by}}
    else if(m.k==='sock'){m.x+=sgn(dx)*m.sp;m.by+=clamp(P.y-m.by,-.35,.35);m.by=Math.min(m.by,GY-80);m.y=m.by+Math.sin(m.t*.06+m.ph)*20;m.dir=sgn(dx)}
    else if(m.pl){m.x+=m.dir*m.sp;if(m.x<m.pl[0])m.dir=1;if(m.x>m.pl[1])m.dir=-1}
    else{m.dir=sgn(dx)||1;m.x+=m.dir*m.sp;if(m.y<GY-m.r){m.vy=(m.vy||0)+.5;m.y=Math.min(GY-m.r,m.y+m.vy)}}
    if(m.wrap)m.wrap--;
    if(!m.cd&&!m.dead&&Math.abs(m.x-P.x)<m.r+11&&Math.abs(m.y-P.y)<m.r+24){
      if(P.vy>2&&P.y<m.y-m.r*.3){m.cd=22;P.vy=-10;P.jumps=1;hurt(m,1,0);word(m.x,m.y-m.r,'踩！')}
      else if(Math.hypot(P.vx,P.vy)>9){m.cd=24;const f=sgn(P.vx)||1;hurt(m,2,f);P.vx*=.7;word(m.x,m.y-m.r,'飛撞！')}
      else if(!m.wrap){m.cd=30;ouch(sgn(P.x-m.x)||1)}
    }
    if(!m.pl&&m.k!=='boss'&&m.x<cam.x-160)m.x=cam.x-160;
    if(m.x>cam.x+20&&m.x<cam.x+W-60)once('mon','怪獸來了！按「吐絲」包住，再按「打」！',4200);
  }
  mons=mons.filter(m=>!m.dead&&(m.k==='boss'||m.x>cam.x-700));
  if(G.cd>0)G.cd--;else if(mons.length<(G.boss?1:LV[G.lv].want)){spawn();G.cd=120}
}
function update(){
  if(G.stop>0){G.stop--;stepFx();return}
  G.t++;stepP();stepShots();stepPils();stepM();stepFx();
  cam.x+=(P.x-W*.38+P.vx*14-cam.x)*.1;cam.x=Math.max(cam.x,-90);
  gen(cam.x+W+1400);
  while(blds[0]&&blds[0].x+blds[0].w<cam.x-900)blds.shift();
  while(deco[0]&&deco[0].x<cam.x-900)deco.shift();
  if(G.over&&--G.over===0)finish();
}
function stepFx(){if(G.shake>0)G.shake*=.88;parts=parts.filter(p=>{p.x+=p.vx;p.y+=p.vy;if(p.k==='cut'||p.k==='dot')p.vy+=.17;return--p.l>0})}

