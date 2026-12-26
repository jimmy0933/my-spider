/* 畫面：用 three.js 把 logic.js 的 2D 座標畫成立體的布料小鎮。1 單位 = 40 遊戲像素。 */
'use strict';
const View=(()=>{
const U=40,wx=x=>x/U,wy=y=>(GY-y)/U,V3=THREE.Vector3,C=c=>new THREE.Color(c),PI=Math.PI;
const cv=$('c'),rd=new THREE.WebGLRenderer({canvas:cv,antialias:true,powerPreference:'high-performance'});
rd.shadowMap.enabled=true;rd.shadowMap.type=THREE.PCFSoftShadowMap;rd.toneMapping=THREE.ACESFilmicToneMapping;
const scene=new THREE.Scene(),cm=new THREE.PerspectiveCamera(30,16/9,.5,140);
const coarse=matchMedia('(pointer:coarse)').matches;
let pr=Math.min(devicePixelRatio||1,2),cssW=960,cssH=540;
const ANI=Math.min(8,rd.capabilities.getMaxAnisotropy());

/* ---------- 貼圖 ---------- */
function tex(w,h,fn,srgb=true){const c=document.createElement('canvas');c.width=w;c.height=h;fn(c.getContext('2d'),w,h);
  const t=new THREE.CanvasTexture(c);t.wrapS=t.wrapT=THREE.RepeatWrapping;t.anisotropy=ANI;if(srgb)t.colorSpace=THREE.SRGBColorSpace;return t}
function weaveLines(c,w,h,n,a){for(let y=0;y<h;y+=n)for(let x=0;x<w;x+=n){const o=(x/n+y/n)%2,g=o?c.createLinearGradient(x,0,x+n,0):c.createLinearGradient(0,y,0,y+n),j=.6+hash(x*3.1+y*7.7)*.5;
  g.addColorStop(0,`rgba(30,10,30,${a*j})`);g.addColorStop(.5,`rgba(255,250,235,${a*.75*j})`);g.addColorStop(1,`rgba(30,10,30,${a*j})`);c.fillStyle=g;c.fillRect(x,y,n,n)}}
const weaveB=tex(128,128,(c,w,h)=>{c.fillStyle='#777';c.fillRect(0,0,w,h);weaveLines(c,w,h,8,.9)},false);
const feltB=tex(256,256,(c,w,h)=>{c.fillStyle='#888';c.fillRect(0,0,w,h);for(let i=0;i<5200;i++){const x=hash(i)*w,y=hash(i+.5)*h,a=hash(i+.2)*T2,l=5+hash(i+.7)*11,v=hash(i+.9)>.5?255:20;c.strokeStyle=`rgba(${v},${v},${v},.22)`;c.lineWidth=1;c.beginPath();c.moveTo(x,y);c.quadraticCurveTo(x+Math.cos(a)*l*.5+3,y+Math.sin(a)*l*.5,x+Math.cos(a)*l,y+Math.sin(a)*l);c.stroke()}},false);
const feltC=tex(256,256,(c,w,h)=>{c.fillStyle='#fff';c.fillRect(0,0,w,h);for(let i=0;i<3000;i++){const x=hash(i+3)*w,y=hash(i+.4)*h,a=hash(i+.1)*T2,l=4+hash(i+.6)*9;c.strokeStyle=hash(i+.8)>.45?'rgba(255,255,255,.35)':'rgba(70,30,70,.13)';c.beginPath();c.moveTo(x,y);c.lineTo(x+Math.cos(a)*l,y+Math.sin(a)*l);c.stroke()}});
const woodC=tex(256,128,(c,w,h)=>{c.fillStyle='#d9a05c';c.fillRect(0,0,w,h);for(let i=0;i<60;i++){c.strokeStyle=`rgba(${i%3?'120,66,24':'255,214,150'},${.12+hash(i)*.22})`;c.lineWidth=1+hash(i+2)*2;const y=hash(i+5)*h;c.beginPath();c.moveTo(0,y);c.bezierCurveTo(w*.3,y+hash(i+1)*14-7,w*.7,y-hash(i+1)*14+7,w,y);c.stroke()}});
const patC={};
function patTex(col,c2,k){const key=col+c2+k;return patC[key]=patC[key]||tex(256,256,(c,w,h)=>{
  c.fillStyle=col;c.fillRect(0,0,w,h);c.fillStyle=c2;
  if(k===0){c.globalAlpha=.42;for(let i=0;i<w;i+=64){c.fillRect(i,0,32,h);c.fillRect(0,i,w,32)}}
  else if(k===1){for(let j=0;j<4;j++)for(let i=0;i<4;i++){c.globalAlpha=.92;c.beginPath();c.arc((i*64+(j%2)*32+16)%w,j*64+32,12,0,T2);c.fill()}}
  else if(k===2){c.globalAlpha=.6;for(let i=0;i<w;i+=64)c.fillRect(i,0,22,h);c.globalAlpha=.8;for(let i=0;i<w;i+=64)c.fillRect(i+34,0,4,h)}
  else{for(let j=0;j<4;j++)for(let i=0;i<4;i++){const x=(i*64+(j%2)*32+16)%w,y=j*64+32;c.globalAlpha=.9;for(let p=0;p<5;p++){c.beginPath();c.arc(x+Math.cos(p*T2/5)*8,y+Math.sin(p*T2/5)*8,5.500,0,T2);c.fill()}c.fillStyle='#f6b930';c.beginPath();c.arc(x,y,4.500,0,T2);c.fill();c.fillStyle=c2}}
  c.globalAlpha=1;weaveLines(c,w,h,8,.2)})}
const knitC={};
function knitTex(a,b){return knitC[a+b]=knitC[a+b]||tex(128,128,(c,w,h)=>{for(let j=0;j<8;j++){c.fillStyle=mix(j%4<2?a:b,'#2a1030',.35);c.fillRect(0,j*16,w,16);for(let i=0;i<8;i++)for(const s of[-1,1]){const x=i*16+8,y=j*16;const col=j%4<2?a:b,g=c.createLinearGradient(x,0,x+s*8,0);g.addColorStop(0,mix(col,'#2a1030',.25));g.addColorStop(.5,mix(col,'#ffffff',.18));g.addColorStop(1,mix(col,'#2a1030',.2));c.fillStyle=g;c.beginPath();c.moveTo(x,y+15);c.lineTo(x+s*7.500,y+6);c.lineTo(x+s*7.500,y-3);c.lineTo(x,y+7);c.fill()}}})}
const glowT=tex(64,64,(c,w)=>{const g=c.createRadialGradient(32,32,0,32,32,32);g.addColorStop(0,'rgba(255,255,255,1)');g.addColorStop(.35,'rgba(255,255,255,.35)');g.addColorStop(1,'rgba(255,255,255,0)');c.fillStyle=g;c.fillRect(0,0,w,w)});

/* ---------- 材質 ---------- */
const std=o=>new THREE.MeshStandardMaterial({roughness:.92,...o});
const feltM=std({vertexColors:true,map:feltC,bumpMap:feltB,bumpScale:2.200}),paneM=new THREE.MeshBasicMaterial({vertexColors:true}),
  shinyM=std({vertexColors:true,roughness:.28,metalness:.05}),woodM=std({map:woodC,roughness:.55}),
  goldM=std({color:'#ffc02e',roughness:.24,metalness:.6,emissive:'#e08a10',emissiveIntensity:.42}),steelM=std({color:'#dfe8ee',roughness:.2,metalness:.95}),darkM=std({color:'#2b1027',roughness:.12});
const feltCache={};const felt=c=>feltCache[c]=feltCache[c]||std({color:c,map:feltC,bumpMap:feltB,bumpScale:2.200});

/* ---------- 幾何 ---------- */
function rshape(w,h,r){const s=new THREE.Shape(),x=-w/2,y=-h/2;s.moveTo(x+r,y);s.lineTo(x+w-r,y);s.quadraticCurveTo(x+w,y,x+w,y+r);s.lineTo(x+w,y+h-r);s.quadraticCurveTo(x+w,y+h,x+w-r,y+h);s.lineTo(x+r,y+h);s.quadraticCurveTo(x,y+h,x,y+h-r);s.lineTo(x,y+r);s.quadraticCurveTo(x,y,x+r,y);return s}
function ext(s,d,b,seg=5){const g=new THREE.ExtrudeGeometry(s,{depth:Math.max(.001,d-2*b),bevelEnabled:b>0,bevelSize:b,bevelThickness:b,bevelOffset:-b,bevelSegments:2,curveSegments:seg});g.translate(0,0,-(d-2*b)/2);return g}
const rb=(w,h,d,r=.08,b=.04)=>ext(rshape(w,h,r),d,b);
function plump(w,h,d,r,bz=0,n=10){ // 塞了棉花的方塊
  const g=new THREE.BoxGeometry(w,h,d,n,n,Math.max(4,n>>1)),p=g.attributes.position,N=g.attributes.normal,v=new V3,q=new V3,o=new V3;
  for(let i=0;i<p.count;i++){v.fromBufferAttribute(p,i);q.set(clamp(v.x,-w/2+r,w/2-r),clamp(v.y,-h/2+r,h/2-r),clamp(v.z,-d/2+r,d/2-r));o.subVectors(v,q);
    if(o.lengthSq()>1e-9){o.normalize();v.copy(q).addScaledVector(o,r);N.setXYZ(i,o.x,o.y,o.z)}
    const k=bz*Math.cos(v.x/w*PI)*Math.cos(v.y/h*PI);v.z+=Math.sign(v.z)*k;p.setXYZ(i,v.x,v.y,v.z)}
  return g}
const lathe=(pts,n=28)=>new THREE.LatheGeometry(pts.map(p=>new THREE.Vector2(p[0],p[1])),n);
const cyl=(r,h,n=20,r2=r)=>{const b=Math.min(.07,h*.3,r*.4);return lathe([[0,-h/2],[r-b,-h/2],[r,-h/2+b],[r2,h/2-b],[r2-b,h/2],[0,h/2]],n)};
const sph=(r,a=20,b=14)=>new THREE.SphereGeometry(r,a,b);
function tube(pts,r,n=20,k=7){return new THREE.TubeGeometry(new THREE.CatmullRomCurve3(pts.map(p=>new V3(...p))),n,r,k)}
function btnGeo(r){return lathe([[0,.02],[r*.62,.02],[r*.7,r*.13],[r*.88,r*.17],[r,r*.06],[r,-r*.1],[r*.9,-r*.16],[0,-r*.16]],26).rotateX(PI/2)}
/* 把很多小零件併成一個網格，減少繪製次數 */
class Kit{constructor(){this.p=[];this.n=[];this.u=[];this.c=[];this.i=[]}
  add(g,col,x=0,y=0,z=0,rx=0,ry=0,rz=0,s=1){
    const m=new THREE.Matrix4().compose(new V3(x,y,z),new THREE.Quaternion().setFromEuler(new THREE.Euler(rx,ry,rz)),Array.isArray(s)?new V3(...s):new V3(s,s,s)),nm=new THREE.Matrix3().getNormalMatrix(m);
    const P=g.attributes.position,N=g.attributes.normal,b=this.p.length/3,v=new V3,n=new V3,k=C(col);
    for(let i=0;i<P.count;i++){v.fromBufferAttribute(P,i).applyMatrix4(m);n.fromBufferAttribute(N,i).applyMatrix3(nm).normalize();this.p.push(v.x,v.y,v.z);this.n.push(n.x,n.y,n.z);this.c.push(k.r,k.g,k.b);
      const ax=Math.abs(n.x),ay=Math.abs(n.y),az=Math.abs(n.z);az>=ax&&az>=ay?this.u.push(v.x/2.4,v.y/2.4):ax>ay?this.u.push(v.z/2.4,v.y/2.4):this.u.push(v.x/2.4,v.z/2.4)}
    if(g.index)for(let i=0;i<g.index.count;i++)this.i.push(b+g.index.getX(i));else for(let i=0;i<P.count;i++)this.i.push(b+i);
    return this}
  geo(){const g=new THREE.BufferGeometry(),f=(a,k)=>new THREE.Float32BufferAttribute(a,k);g.setAttribute('position',f(this.p,3));g.setAttribute('normal',f(this.n,3));g.setAttribute('uv',f(this.u,2));g.setAttribute('color',f(this.c,3));g.setIndex(this.i);return g}
  mesh(m,cast=true){const o=new THREE.Mesh(this.geo(),m);o.castShadow=cast;o.receiveShadow=true;return o}}
function boxUV(g){return new Kit().add(g,'#ffffff').geo()}
const M=(g,m,x=0,y=0,z=0,cast=true)=>{const o=new THREE.Mesh(g,m);o.position.set(x,y,z);o.castShadow=cast;o.receiveShadow=true;return o};
const stG=new THREE.CapsuleGeometry(.028,.13,2,5);
function stitchLine(k,x0,y0,x1,y1,z,col='#fff6e3'){const d=Math.hypot(x1-x0,y1-y0),n=Math.max(1,Math.round(d/.32)),a=Math.atan2(y1-y0,x1-x0)-PI/2;for(let i=0;i<n;i++){const q=(i+.5)/n;k.add(stG,col,x0+(x1-x0)*q,y0+(y1-y0)*q,z,0,0,a)}}
function addBtn(k,r,col,x,y,z,ry=0){k.add(btnGeo(r),col,x,y,z,0,ry);for(const[a,b]of[[-1,-1],[1,-1],[-1,1],[1,1]])k.add(sph(r*.13,6,4),'#3a1833',x+a*r*.24*Math.cos(ry),y+b*r*.24,z+r*.03,0,0,0,[1,1,.4])}
/* 毛線球：真的用一圈圈線繞出來 */
const loops=(n,r,t,seed)=>{const k=new Kit,g=new THREE.TorusGeometry(r,t,5,30);for(let i=0;i<n;i++){const grp=Math.floor(i/(n/5));k.add(g,'#ffffff',0,0,0,grp*1.3+seed+hash(i+seed)*.16,grp*.9+(i%(n/5)-(n/10))*(.62/(n/10)),grp*2.1);}return k.geo()};
const yarnG=loops(50,.94,.065,1),yarnG2=loops(35,.94,.08,4),wrapG=loops(15,1.07,.075,8),coreG=sph(.93,24,16);
function yarnBall(r,col,big=true){const g=new THREE.Group,m=std({color:col,bumpMap:weaveB,bumpScale:1});g.add(M(big?yarnG:yarnG2,m),M(coreG,std({color:mix(col,'#2a1030',.35)}),0,0,0,false));g.scale.setScalar(r);g.userData.m=m;return g}

/* ---------- 房子 ---------- */
const windowKit=(k,p,x,y,z,ry,lit,box,col)=>{
  const c=Math.cos(ry),s=Math.sin(ry),at=(g,cl,a,b,d,kk=k)=>kk.add(g,cl,x+a*c+d*s,y+b,z-a*s+d*c,0,ry);
  at(W1,'#fff3dc',0,0,.03);at(W2,'#3b2140',0,0,.085);at(W3,lit?'#ffc65a':'#7fb7c9',0,0,.115,p);
  at(W4,'#fff3dc',0,0,.14);at(W5,'#fff3dc',0,0,.14);at(W6,'#fffaf0',0,-.6,.14);
  if(lit)for(const q of[-1,1])at(W7,col,q*.235,.13,.135);
  if(box){at(W8,'#b8743a',0,-.68,.24);for(let i=0;i<4;i++){at(W9,['#ff7b6b','#ffd75a','#ff9ec4','#fff6e3'][(i+box)%4],-.33+i*.22,-.5,.26);at(W9,'#5f9e4a',-.22+i*.22,-.56,.24)}}
};
const W1=rb(.98,1.14,.14,.12),W2=rb(.78,.94,.05,.07,.01),W3=rb(.74,.9,.02,.06,.005),W4=rb(.07,.9,.06,.02,.015),W5=rb(.74,.07,.06,.02,.015),W6=rb(1.08,.13,.3,.05),W7=plump(.2,.6,.07,.03,.02,4),W8=rb(.95,.24,.28,.05),W9=new THREE.IcosahedronGeometry(.13,1);
const arch=(w,h)=>{const s=new THREE.Shape;s.moveTo(-w/2,0);s.lineTo(w/2,0);s.lineTo(w/2,h-w/2);s.absarc(0,h-w/2,w/2,0,PI,false);s.lineTo(-w/2,0);return s};
const D1=ext(arch(1.22,1.75),.2,.05,8),D2=ext(arch(.92,1.55),.14,.04,8);
function doorKit(k,s,x,y,z,col){k.add(D1,'#fff3dc',x,y,z+.02);k.add(D2,col,x,y,z+.12);for(const yy of[.35,.62,.89])stitchLine(k,x-.3,y+yy,x+.3,y+yy,z+.2);addBtn(s,.09,'#ffc02e',x+.28,y+.72,z+.22);k.add(rb(1.5,.14,.7,.05),'#e9c9a0',x,y+.05,z+.25)}
const BZ=-1; // 房子正面
function building(b){
  const g=new THREE.Group,w=b.w/U,h=b.h/U,k=new Kit,p=new Kit,s=new Kit,rnd=i=>hash(b.id*13.7+i*3.1),dc=b.c2==='#fff6e3'?'#127475':b.c2;
  if(b.k==='spool'){
    const r=w/2,dz=.62,pts=[];for(let y=.62;y<h-.6;y+=.105){pts.push([r-.09,y],[r-.015+rnd(y)*.03,y+.03],[r-.015+rnd(y)*.03,y+.075])}pts.push([r-.09,h-.6]);
    const body=M(lathe(pts,44),std({color:b.col,bumpMap:weaveB,bumpScale:1.500}));body.scale.z=dz;g.add(body);
    for(const y of[.33,h-.33]){const f=M(lathe([[0,-.33],[r+.14,-.33],[r+.26,-.2],[r+.26,.12],[r+.12,.3],[r*.8,.33],[0,.33]],44),woodM,0,y);f.scale.z=dz+.06;g.add(f)}
    const rows=Math.floor((h-3.5)/1.55);
    for(let j=0;j<rows;j++)for(const q of[-.42,.42]){const x=q*r,z=Math.sqrt(1-q*q)*r*dz;windowKit(k,p,x,h-1.55-j*1.55,z+.02,Math.atan(q*dz/Math.sqrt(1-q*q)),rnd(j*2+q)>.3,rnd(j+q)>.6?1:0,'#fff3dc')}
    doorKit(k,s,0,.62,r*dz+.02,dc);
    const nd=M(cyl(.05,2.200,8,.035),steelM,r*.5,h+.7,0);nd.rotation.z=-.22;g.add(nd);const eye=M(new THREE.TorusGeometry(.1,.032,6,14),steelM,r*.5+.255,h+1.85,0);eye.scale.y=1.900;eye.rotation.z=-.22;g.add(eye);
    g.position.z=BZ-r*dz-.1;
  }else if(b.k==='cloth'){
    const d=2.800,f=d/2+.1;
    g.add(M(boxUV(plump(w,h,d,.34,.16,12).translate(0,h/2,0)),std({map:patTex(b.col,b.c2,b.pat),bumpMap:weaveB,bumpScale:2})));
    const cols=Math.floor((w-.8)/1.3),rows=Math.floor((h-2.9)/1.5),sx=-(cols-1)*.65;
    for(let j=0;j<rows;j++)for(let i=0;i<cols;i++)windowKit(k,p,sx+i*1.3,h-1.2-j*1.5,f+.03,0,rnd(i*3+j*7)>.35,rnd(i+j*5+1)>.7?1+i:0,b.c2);
    stitchLine(k,-w/2+.3,.2,-w/2+.3,h-.4,f-.09);stitchLine(k,w/2-.3,.2,w/2-.3,h-.4,f-.09);
    // 屋簷：布條滾邊
    k.add(plump(w+.36,.42,d+.36,.2,0,6),'#fff3dc',0,h-.02);stitchLine(k,-w/2,h,w/2,h,d/2+.2,b.col);
    // 遮陽棚
    const n=Math.round(w/.55),aw=(w-.3)/n;for(let i=0;i<n;i++){const x=-w/2+.15+aw*(i+.5),cl=i%2?'#fff6e3':dc;k.add(rb(aw,.09,1,.03,.02),cl,x,2.250,f+.36,.42);k.add(new THREE.CylinderGeometry(aw/2,aw/2,.08,14,1,false,0,PI).rotateX(PI/2),cl,x,2.060,f+.8,0,0,PI)}
    doorKit(k,s,0,0,f-.02,dc==='#127475'?'#e4512f':'#127475');
    for(const q of[-1,1])if(w>4.300){k.add(rb(1.05,.95,.12,.1),'#fff3dc',q*w*.33,1.150,f+.02);p.add(rb(.85,.75,.05,.06,.01),'#ffd98a',q*w*.33,1.150,f+.09);addBtn(s,.2,pick(CLOTH,rnd(q+4)),q*w*.33-.18,1.020,f+.15);k.add(plump(.34,.3,.1,.05,.03,4),pick(CLOTH,rnd(q+7)),q*w*.33+.2,.98,f+.15)}
    if(rnd(9)>.5){const y=h+.2;s.add(cyl(.42,.75,20),pick(CLOTH,rnd(3)),w*.25,y+.36,-.2);k.add(cyl(.52,.16),'#fff3dc',w*.25,y+.02,-.2);k.add(cyl(.52,.16),'#fff3dc',w*.25,y+.78,-.2)}
    else{for(let i=0;i<3;i++)k.add(plump(.62,.5,.5,.16,.05,5),pick(CLOTH,rnd(i+20)),-w*.28+i*.55,y0(h)+(i%2)*.06,-.3,0,i*.4)}
    g.position.z=BZ-d/2-.1;
  }else{
    const d=3,f=d/2+.1,bh=h-b.rh/U,rh=b.rh/U;
    g.add(M(boxUV(plump(w-.5,bh+.3,d,.25,.1,10).translate(0,bh/2,0)),std({map:patTex('#f7e6c4',b.col,b.pat),bumpMap:weaveB,bumpScale:2})));
    for(const q of[-1,1])windowKit(k,p,q*w*.29,bh*.62,f+.02,0,true,1+b.id%3,'#ff9e8a');doorKit(k,s,0,0,f-.04,b.col);
    stitchLine(k,-w/2+.5,.2,-w/2+.5,bh-.2,f-.06,'#c98f4a');stitchLine(k,w/2-.5,.2,w/2-.5,bh-.2,f-.06,'#c98f4a');
    // 番茄針插屋頂
    const dome=sph(1,56,24),P=dome.attributes.position,v=new V3;for(let i=0;i<P.count;i++){v.fromBufferAttribute(P,i);const a=Math.atan2(v.z,v.x),l=1-.075*Math.pow(1-Math.abs(Math.sin(a*4)),4)*Math.sqrt(Math.max(0,1-v.y*v.y*.8)),top=v.y>.6?1-(v.y-.6)*.22:1;P.setXYZ(i,v.x*l,v.y*top,v.z*l)}dome.computeVertexNormals();
    const dm=M(dome,felt('#e8482c'),0,bh);dm.scale.set(w/2+.3,rh*1.09,d/2+.55);g.add(dm);
    for(let i=0;i<7;i++){const a=i/7*T2;k.add(sph(1,10,8),'#5f9e4a',Math.cos(a)*.36,h-.02-.06*Math.abs(Math.sin(a)),Math.sin(a)*.36,0,-a,-.25,[.36,.07,.17])}k.add(cyl(.09,.4,8),'#4f8a3d',0,h+.16);
    for(const[x,y,a,cl]of[[-.33,.75,.5,'#ffc02e'],[.36,.72,-.55,'#3f9fd0'],[.2,.9,-.2,'#fff6e3']]){const px=x*w,py=bh+rh*y;const n=M(cyl(.028,1.100,6),steelM,px,py+.2,.7);n.rotation.z=a;g.add(n);s.add(sph(.17),cl,px-Math.sin(a)*.62,py+.2+Math.cos(a)*.62,.7)}
    g.position.z=BZ-d/2-.1;
  }
  g.add(k.mesh(feltM));if(p.i.length)g.add(p.mesh(paneM,false));if(s.i.length)g.add(s.mesh(shinyM));
  g.position.x=wx(b.x)+w/2;b.zc=g.position.z;return g;
}
const y0=h=>h+.42;

/* ---------- 樹與燈 ---------- */
function decoObj(d){
  const g=new THREE.Group;
  if(d.k==='tree'){const t=M(tube([[0,-.1,0],[.06,1,0],[-.03,2.200,0]],.15,8,8),woodM);g.add(t);const b=yarnBall(1.150,['#7fb04f','#2f9d8f','#b8bf4a'][d.v]);b.position.y=2.900;b.rotation.set(d.x,d.x*.7,0);g.add(b);g.userData.sway=b}
  else{g.add(M(cyl(.06,3.100,8),steelM,0,1.550));const c=['#ffc64a','#ff7a55','#ff9ec4'][d.v],s=M(sph(.42),new THREE.MeshStandardMaterial({color:c,emissive:c,emissiveIntensity:.55,roughness:.2}),0,3.300);g.add(s);const gl=new THREE.Sprite(new THREE.SpriteMaterial({map:glowT,color:c,blending:THREE.AdditiveBlending,depthWrite:false,transparent:true,opacity:.6}));gl.scale.setScalar(4);gl.position.y=3.300;g.add(gl);g.userData.glow=gl}
  g.position.set(wx(d.x),0,-1.350);return g}

/* ---------- 主角：毛茸茸的蠶蛾 ---------- */
const furT=tex(256,256,(c,w,h)=>{c.fillStyle='#000';c.fillRect(0,0,w,h);for(let i=0;i<1500;i++){const x=hash(i+.11)*w,y=hash(i+.37)*h,r=3.200+hash(i+.7)*2.600,v=130+hash(i+.9)*125;for(const ox of[-w,0,w])for(const oy of[-h,0,h]){if(x+ox<-8||x+ox>w+8||y+oy<-8||y+oy>h+8)continue;const g=c.createRadialGradient(x+ox,y+oy,0,x+ox,y+oy,r);g.addColorStop(0,`rgba(${v},${v},${v},1)`);g.addColorStop(1,`rgba(${v},${v},${v},0)`);c.fillStyle=g;c.fillRect(x+ox-r,y+oy-r,r*2,r*2)}}},false);
const FN=coarse?11:15,furMs=[];
function furMats(a,b,rx,ry){const map=furT.clone();map.repeat.set(rx,ry);map.needsUpdate=true;const o=[];for(let i=1;i<=FN;i++){const q=i/FN;o.push(std({color:mix(a,b,Math.sqrt(q)),alphaMap:map,alphaTest:.1+q*.62,roughness:1}))}furMs.push(...o);return o}
function furry(geo,base,mats,len){const g=new THREE.Group;g.add(M(geo,base));mats.forEach((m,i)=>{const q=(i+1)/FN,o=M(geo,m,0,-len*.45*q*q,0,false);o.scale.setScalar(1+len*q);g.add(o)});return g}
const hero=(()=>{
  const g=new THREE.Group,body=new THREE.Group,head=new THREE.Group;g.add(body);body.add(head);
  const cream=std({color:'#dcb888'}),fA=furMats('#d9b27e','#fff8ea',5,3),fB=furMats('#efd4aa','#ffffff',5,2.200),plum=felt('#5b2750');
  const tr=furry(sph(.31,24,18),cream,fA,.16);tr.scale.set(1,1.150,.92);tr.position.y=-.2;body.add(tr);
  const hd=furry(sph(.44,30,22),cream,fA,.17);hd.scale.set(1.100,.97,1);head.add(hd);head.position.y=.42;
  const collar=furry(new THREE.TorusGeometry(.2,.13,10,22).rotateX(PI/2),cream,fB,.22);collar.position.y=.05;body.add(collar);
  // 臉
  const eyes=[];for(const s of[-1,1]){const e=new THREE.Group;const b=M(sph(.105,18,14),darkM,0,0,0,false);b.scale.set(.86,1.250,.6);e.add(b);const wM=new THREE.MeshBasicMaterial({color:'#fff'});e.add(M(sph(.034,8,6),wM,.028,.055,.056,false),M(sph(.017,8,6),wM,-.03,-.045,.062,false));e.position.set(s*.19,.03,.475);e.rotation.y=s*.32;head.add(e);eyes.push(e);
    const ck=M(sph(.08,14,10),new THREE.MeshBasicMaterial({color:'#ff9484',transparent:true,opacity:.75}),s*.325,-.12,.44,false);ck.scale.set(1,.68,.3);ck.rotation.y=s*.6;head.add(ck)}
  head.add(M(tube([[-.065,-.105,.51],[0,-.15,.53],[.065,-.105,.51]],.017,10,6),darkM,0,0,0,false));
  const ant=[];for(const s of[-1,1]){const a=new THREE.Group,k=new Kit;const P=q=>[s*.3*q*q,.6*q,.04*q];k.add(tube([P(0),P(.35),P(.7),P(1)],.026,12,6),'#f0764e');for(let i=2;i<11;i++){const q=i/11,p=P(q),l=.2*Math.sin(q*PI*.9)+.04;for(const t of[-1,1])k.add(new THREE.CapsuleGeometry(.017,l,2,5),'#ff9a6b',p[0]+t*l*.45,p[1]+l*.3,p[2],0,0,-t*1.050)}a.add(k.mesh(feltM));a.position.set(s*.16,.4,0);a.rotation.z=-s*.12;head.add(a);ant.push(a)}
  // 翅膀
  const wing=(sc)=>{const s=new THREE.Shape;s.moveTo(0,0);s.bezierCurveTo(.15,.75,.95,.95,1.080,.42);s.bezierCurveTo(1.120,-.05,.5,-.22,0,0);const k=new Kit;k.add(ext(s,.07,.03,14),'#7fdcc4');const c=(r,cl,z)=>{k.add(new THREE.CylinderGeometry(r,r,.03,24).rotateX(PI/2),cl,.7,.38,z);k.add(new THREE.CylinderGeometry(r,r,.03,24).rotateX(PI/2),cl,.7,.38,-z)};c(.2,'#fff6e3',.04);c(.125,'#ffb52e',.055);c(.055,'#5b2750',.07);
    const pts=s.getPoints(16);for(const z of[.045,-.045])for(let i=1;i<pts.length-1;i++){const p=pts[i],q=pts[i+1];k.add(stG,'#fff6e3',p.x*.9+.04,p.y*.86+.03,z,0,0,Math.atan2(q.y-p.y,q.x-p.x)-PI/2,.62)}const m=k.mesh(feltM);m.scale.setScalar(sc);return m};
  const wings=[];for(const s of[-1,1]){const w=new THREE.Group,a=wing(.95),b=wing(.62);b.rotation.z=-.95;b.position.y=-.08;w.add(a,b);w.scale.x=s;const h=new THREE.Group;h.add(w);h.position.set(s*.1,.02,-.27);body.add(h);wings.push(h)}
  // 手腳
  const limb=(len,r,m)=>{const h=new THREE.Group;h.add(M(new THREE.CapsuleGeometry(r,len,4,10).translate(0,-len/2,0),m));return h};
  const arms=[-1,1].map(s=>{const a=limb(.24,.07,felt('#f6dfb8'));a.add(M(sph(.1,12,10),felt('#fff1d8'),0,-.29,0));a.position.set(s*.27,-.04,.05);body.add(a);return a});
  const legs=[-1,1].map(s=>{const a=limb(.15,.075,plum);const b=M(sph(.135,14,10),plum,0,-.215,.05);b.scale.set(.95,.72,1.350);a.add(b);const c=M(new THREE.TorusGeometry(.085,.034,6,14).rotateX(PI/2),felt('#ffc02e'),0,-.11,0);a.add(c);a.position.set(s*.14,-.45,0);body.add(a);return a});
  g.traverse(o=>o.isMesh&&(o.receiveShadow=true));g.scale.setScalar(1.120);
  g.userData={body,head,eyes,ant,wings,arms,legs,yaw:.5,z:0};scene.add(g);return g})();
// 圍巾
const scarf=(()=>{const n=9,g=new THREE.BufferGeometry,p=new Float32Array(n*6),u=[],ix=[];for(let i=0;i<n;i++){u.push(0,i*.25,.6,i*.25);if(i<n-1){const a=i*2;ix.push(a,a+1,a+2,a+1,a+3,a+2)}}g.setAttribute('position',new THREE.BufferAttribute(p,3));g.setAttribute('uv',new THREE.Float32BufferAttribute(u,2));g.setIndex(ix);
  const m=M(g,std({map:knitTex('#e8482c','#ffb52e'),side:2}));m.frustumCulled=false;scene.add(m);
  const ring=M(new THREE.TorusGeometry(.33,.105,12,28).rotateX(PI/2),std({map:knitTex('#e8482c','#ffb52e')}));ring.material.map=ring.material.map.clone();ring.material.map.repeat.set(5,1);ring.material.map.needsUpdate=true;ring.position.y=.02;ring.scale.y=1.25;hero.userData.body.add(ring);return m})();
function poseHero(t,o){
  const u=hero.userData,f=o.f;let yaw=f*(o.face??.85);u.yaw+=(yaw-u.yaw)*.22;hero.rotation.set(0,u.yaw,0);
  u.body.rotation.set(0,0,0);u.body.position.y=0;
  const sw=o.run?Math.sin(o.run*2.2):0;
  u.legs[0].rotation.x=sw*.9;u.legs[1].rotation.x=-sw*.9;u.arms[0].rotation.set(-sw*.7,0,-.35);u.arms[1].rotation.set(sw*.7,0,.35);
  if(o.run)u.body.position.y=Math.abs(Math.cos(o.run*2.2))*.05;else u.body.position.y=Math.sin(t*.06)*.012;
  if(o.air){u.legs[0].rotation.x=.7;u.legs[1].rotation.x=-.5;u.arms[0].rotation.z=-1.900;u.arms[1].rotation.z=1.900}
  if(o.swing){u.arms[1].rotation.set(-.3,0,2.900);u.arms[0].rotation.set(.3,0,-1);u.legs[0].rotation.x=.55;u.legs[1].rotation.x=.25}
  if(o.held){u.arms[0].rotation.set(0,0,-2.800);u.arms[1].rotation.set(0,0,2.800)}
  if(o.aim!=null)u.arms[1].rotation.set(-1.500-o.aim*-1,0,.1);
  const hit=o.hit||0,e=hit?Math.sin((1-hit/14)*PI):0;u.arms[1].scale.setScalar(1);if(hit){u.arms[1].rotation.set(-1.550,0,0);u.arms[1].scale.set(1.250,1+e*2.100,1.250);u.body.rotation.x=e*.28}
  const fl=o.air?Math.sin(t*.6)*.75:Math.sin(t*.07)*.12;u.wings[0].rotation.y=.25+fl;u.wings[1].rotation.y=-.25-fl;
  u.ant.forEach((a,i)=>{a.rotation.z=(i?-1:1)*(.12+Math.sin(t*.07+i)*.05);a.rotation.x=-.1+Math.sin(t*.09)*.06-(o.swing||o.air?.35:0)-Math.abs(sw)*.1});
  u.head.rotation.set(o.swing?-.25:0,0,Math.sin(t*.045)*.045+(o.tilt||0));
  const bl=t%200<8?.12:1;u.eyes.forEach(q=>q.scale.y=bl);
}

/* ---------- 怪獸、道具 ---------- */
function eyesFor(r,x,y,z){const g=new THREE.Group,open=new THREE.Group,shut=new THREE.Group;g.add(open,shut);
  for(const s of[-1,1]){const k=new Kit;addBtn(k,r,'#fff8e8',s*x,y,z,s*.28);const e=k.mesh(shinyM,false);open.add(e);const br=M(rb(r*2,r*.42,r*.3,r*.2,r*.08),darkM,s*x*.95,y+r*1.150,z+r*.18,false);br.rotation.z=s*.42;open.add(br);
    for(const q of[-1,1]){const c=M(rb(r*1.700,r*.36,r*.2,r*.16,r*.06),darkM,s*x,y,z+r*.12,false);c.rotation.z=q*.78;shut.add(c)}}
  const pts=[];for(let i=0;i<=6;i++)pts.push([(i-3)*r*.34,y-r*1.750+(i%2?-1:1)*r*.17,z+r*.1]);g.add(M(tube(pts,r*.1,24,5),darkM,0,0,0,false));g.userData={open,shut};return g}
const sockG=(()=>{const pts=[];for(let i=0;i<=26;i++)pts.push(i);const path=new THREE.CatmullRomCurve3([[-.05,.62,0],[-.05,.2,0],[-.03,-.18,0],[.14,-.42,0],[.42,-.46,0],[.6,-.44,0]].map(p=>new V3(...p))),g=new THREE.TubeGeometry(path,30,.31,18),p=g.attributes.position,v=new V3,q=new V3;
  for(let i=0;i<=30;i++){const t=i/30,k=t>.82?Math.sqrt(Math.max(0,1-((t-.82)/.18)**2)):1+.16*Math.exp(-(((t-.55)/.14)**2));path.getPointAt(t,q);for(let j=0;j<=18;j++){const n=i*19+j;v.fromBufferAttribute(p,n).sub(q).multiplyScalar(k).add(q);p.setXYZ(n,v.x,v.y,v.z)}}g.computeVertexNormals();return g})();
const pilG=boxUV(plump(1.150,.86,.5,.2,.1,12));
{const p=pilG.attributes.position;for(let i=0;i<p.count;i++){const x=p.getX(i),y=p.getY(i),k=Math.abs(x/.575*y/.43);p.setXYZ(i,x*(1+k*.13),y*(1+k*.15),p.getZ(i)*(1-k*.55))}pilG.computeVertexNormals()}
function pilObj(p){const g=new THREE.Group;g.add(M(pilG,std({map:patTex(p.col,p.col==='#f6b930'?'#e4512f':'#fff6e3',Math.floor(hash(p.x)*4)),bumpMap:weaveB,bumpScale:2})));const k=new Kit;for(const z of[.35,-.35])addBtn(k,.1,'#fff6e3',0,0,z);const t=new Kit;for(const a of[-1,1])for(const b of[-1,1])for(let i=-1;i<2;i++)t.add(new THREE.CapsuleGeometry(.025,.16,2,5),'#ffc02e',a*.68+i*.035*b,b*.53-i*.035*a,0,0,0,-a*b*.8+i*.35);g.add(k.mesh(shinyM),t.mesh(feltM));return g}
function monObj(m){
  const g=new THREE.Group,r=m.r/U,spin=new THREE.Group;g.add(spin);const mats=[];let eyes;
  if(m.k==='yarn'||m.k==='boss'){
    const b=yarnBall(r,m.col);spin.add(b);mats.push(b.userData.m);eyes=eyesFor(r*.3,r*.38,r*.12,r*.98);
    for(const s of[-1,1]){const f=M(sph(r*.27,14,10),felt('#4b2142'),s*r*.42,-r*.93,r*.2);f.scale.set(1,.55,1.400);g.add(f)}
    g.add(M(tube([[-r*.5,-r*.6,-r*.4],[-r*1.200,-r*.95,-r*.2],[-r*1.500,-r*.6,.1],[-r*1.900,-r*.85,0],[-r*2.300,-r*.8,.1]],r*.075,30,6),b.userData.m));
    if(m.k==='boss'){for(const s of[-1,1]){const n=M(cyl(.12,3.200,10,.09),woodM,s*.95,1.900,-.3);n.rotation.z=-s*.42;g.add(n);g.add(M(sph(.3),goldM,s*1.620,3.400,-.3))}
      const k=new Kit;k.add(new THREE.CylinderGeometry(.75,.68,.35,30,1),'#ffb52e',0,1.750,0);for(let i=0;i<8;i++){const a=i/8*T2;k.add(new THREE.ConeGeometry(.24,.6,10),'#ffb52e',Math.cos(a)*.68,2.120,Math.sin(a)*.68);k.add(sph(.1,10,8),i%2?'#e8482c':'#2f9d8f',Math.cos(a)*.68,2.480,Math.sin(a)*.68)}g.add(k.mesh(shinyM))}
  }else if(m.k==='sock'){
    const s=.92,mm=std({map:knitTex(m.col,'#fff3dc'),bumpMap:weaveB,bumpScale:1.500});mm.map=mm.map.clone();mm.map.repeat.set(5,3);mm.map.needsUpdate=true;mats.push(mm);const b=M(sockG,mm);b.scale.setScalar(s);b.rotation.y=-PI/2;spin.add(b);const cuff=M(new THREE.TorusGeometry(.3,.1,10,22).rotateX(PI/2),std({map:knitTex('#fff3dc','#fff3dc')}),0,.56,-.05);spin.add(cuff,M(new THREE.CircleGeometry(.29,20).rotateX(-PI/2),felt('#3a1833'),0,.57,-.05));
    eyes=eyesFor(.135,.15,.22,.26);const sh=new THREE.Shape;sh.moveTo(0,0);sh.bezierCurveTo(.1,.5,.85,.7,.95,.25);sh.quadraticCurveTo(.7,.2,.68,.02);sh.quadraticCurveTo(.45,.08,.38,-.12);sh.quadraticCurveTo(.2,.02,0,0);const wg=ext(sh,.09,.035,8);g.userData.w=[-1,1].map(s=>{const w=M(wg,felt('#fff6e3'),s*.2,.1,-.2);w.scale.x=s;g.add(w);return w});
  }else{
    const mm=std({map:patTex(m.col,'#fff6e3',0),bumpMap:weaveB,bumpScale:2});mats.push(mm);const b=M(pilG,mm);b.scale.set(1.500,1.900,1.900);spin.add(b);eyes=eyesFor(.24,.34,.12,.62);const t=new Kit;for(const a of[-1,1])for(const c of[-1,1]){t.add(sph(.11,10,8),'#ffc02e',a*1.020,c*1.020,0);for(let i=-2;i<3;i++)t.add(new THREE.CapsuleGeometry(.03,.26,2,5),'#ffc02e',a*(1.130)+i*.05*c,c*1.130-i*.05*a,0,0,0,-a*c*.8+i*.2)}g.add(t.mesh(feltM));for(const s of[-1,1]){const f=M(sph(.2,12,9),felt('#4b2142'),s*.4,-.86,.15);f.scale.set(1,.6,1.400);g.add(f)}
  }
  g.add(eyes);const wr=M(wrapG,std({color:'#fff8e8',emissive:'#5a4630',emissiveIntensity:.25}));wr.scale.setScalar(r*(m.k==='sock'?1.350:1.080));wr.visible=false;g.add(wr);
  const hp=new THREE.Group;if(m.k!=='boss')for(let i=0;i<m.hp;i++)hp.add(M(sph(.12,12,8),std({color:'#ff4a35',roughness:.2,emissive:'#7a1008'}),(i-(m.hp-1)/2)*.33,0,0,false));scene.add(hp);
  Object.assign(g.userData,{spin,mats,eyes,wr,hp,yaw:0,z:0});return g}
const seqG=lathe([[.1,-.05],[.1,.05],[.16,.075],[.3,.03],[.36,.06],[.38,0],[.36,-.06],[.3,-.03],[.16,-.075],[.1,-.05]],26).rotateX(PI/2);
const heartG=(()=>{const s=new THREE.Shape;s.moveTo(0,-.38);s.bezierCurveTo(-.75,.12,-.36,.6,0,.24);s.bezierCurveTo(.36,.6,.75,.12,0,-.38);return ext(s,.3,.11,14)})();
const itemObj=i=>{if(i.k==='seq')return M(seqG,goldM);const g=M(heartG,felt('#f0452f'));return g};

/* ---------- 遠景與地面 ---------- */
const SKY=[
 {top:'#3fa7b8',mid:'#a8dfd0',bot:'#ffeec2',fog:'#c9e8cf',near:34,far:92,sun:'#fff0cf',si:3.100,dir:[-7,13,11],hs:'#d8f3f0',hg:'#c79a63',hi:.9,env:.55,lawn:'#8cc26a',hill:['#8fcf9a','#6dbb9a'],btn:'#ffc02e',cloud:'#ffffff',glow:.25,ex:1.020},
 {top:'#c2497a',mid:'#ff8f5e',bot:'#ffe09a',fog:'#ffb98a',near:30,far:84,sun:'#ffc285',si:3.400,dir:[-12,7,9],hs:'#ffc9b0',hg:'#9a5570',hi:.85,env:.45,lawn:'#c99a45',hill:['#e88a5c','#d4685f'],btn:'#ff6a3c',cloud:'#ffe0cc',glow:.6,ex:1.050},
 {top:'#151b4d',mid:'#3d3a8c',bot:'#a06bb8',fog:'#554a96',near:28,far:80,sun:'#a9bcff',si:2.200,dir:[8,13,9],hs:'#7f86e0',hg:'#5b3a78',hi:1,env:.35,lawn:'#3f7f83',hill:['#4c4a9c','#3c3a80'],btn:'#fff0c4',cloud:'#8f8fd8',glow:1,ex:1.180}];
const sun=new THREE.DirectionalLight,rim=new THREE.DirectionalLight('#fff',.9),hemi=new THREE.HemisphereLight;sun.castShadow=true;sun.shadow.mapSize.set(coarse?1536:2048,coarse?1536:2048);sun.shadow.radius=4;sun.shadow.bias=-.0006;sun.shadow.normalBias=.035;
Object.assign(sun.shadow.camera,{left:-19,right:19,top:13,bottom:-10,near:1,far:60});scene.add(sun,sun.target,rim,rim.target,hemi);scene.fog=new THREE.Fog('#fff',30,90);
const pm=new THREE.PMREMGenerator(rd);
const lawnM=std({color:'#8cc26a',map:feltC.clone(),bumpMap:feltB.clone(),bumpScale:3});for(const t of[lawnM.map,lawnM.bumpMap]){t.repeat.set(50,20);t.needsUpdate=true}
const lawn=M(new THREE.PlaneGeometry(150,60).rotateX(-PI/2),lawnM,0,-.16,-18,false);scene.add(lawn);
// 布尺馬路
const TL=30,tapes=[0,1,2].map(()=>{const c=document.createElement('canvas');c.width=2048;c.height=150;const t=new THREE.CanvasTexture(c);t.colorSpace=THREE.SRGBColorSpace;t.anisotropy=ANI;const g=new THREE.Group;const top=M(new THREE.PlaneGeometry(TL,2.300).rotateX(-PI/2),std({map:t,roughness:.6}),TL/2,.012,.25,false);g.add(top,M(new THREE.BoxGeometry(TL,.17,2.300),std({color:'#e0a02c',roughness:.6}),TL/2,-.08,.25,false));for(const z of[-.95,1.450])g.add(M(new THREE.BoxGeometry(TL,.1,.1),steelM,TL/2,-.01,z,false));g.userData={c,t,i:null};scene.add(g);return g});
function drawTape(o,i){const u=o.userData;if(u.i===i)return;u.i=i;o.position.x=i*TL;const c=u.c.getContext('2d'),w=2048,h=150,k=w/100;c.fillStyle='#ffd45c';c.fillRect(0,0,w,h);c.globalAlpha=.5;weaveLines(c,w,h,6,.16);c.globalAlpha=1;c.fillStyle='#4b2142';c.font='46px Huninn,sans-serif';c.textAlign='center';for(let n=0;n<100;n++){const b=n%10===0;c.fillRect(n*k,h-(b?66:n%5?28:44),b?5:3,h);c.fillRect(n*k,0,b?5:3,b?30:14);const v=i*10+n/10;if(b&&v>=0)c.fillText(v,n*k+42,h-60)}u.t.needsUpdate=true}
// 地上的花草，四種區塊輪流用
const CW=22;
const patches=[0,1,2,3,4].map(v=>{const k=new Kit,s=new Kit,h=i=>hash(i*1.7+v*31.3);
  for(let i=0;i<64;i++){const fr=i<34,z=fr?1.800+h(i)*5.500:-2-h(i)*9,x=h(i+.3)*CW;for(let j=0;j<4;j++)k.add(new THREE.ConeGeometry(.055,.45+h(i+j)*.35,5),['#5fa048','#7fbf5a','#4f9166'][(i+j)%3],x+(j-1.5)*.1,.05,z+h(i+j+.5)*.2,0,0,(1.5-j)*.22)}
  for(let i=0;i<13;i++){const x=h(i+90)*CW,z=2.100+h(i+91)*4.600,y=.35+h(i+93)*.4,c=['#ff7a6b','#fff3dc','#ff9ec4','#b28ae0','#ffd050'][i%5];k.add(cyl(.035,y+.2,6),'#4f9166',x,y/2-.12,z);for(let p=0;p<6;p++){const a=p/6*T2;k.add(sph(.13,8,6),c,x+Math.cos(a)*.16,y+.02,z+Math.sin(a)*.16,0,0,0,[1,.42,1])}s.add(sph(.1,10,8),'#ffc02e',x,y+.06,z)}
  for(let i=0;i<4;i++){const x=h(i+120)*CW,z=2+h(i+121)*3.500,q=.6+h(i+122)*.6;k.add(cyl(.13*q,.5*q,10,.1*q),'#fff3dc',x,.05,z);k.add(new THREE.SphereGeometry(.4*q,20,10,0,T2,0,PI/2),i%2?'#ee5b45':'#8a5bb0',x,.25*q,z);for(let d=0;d<6;d++){const a=d*1.900,e=.6;s.add(sph(.055*q,6,5),'#fff6e3',x+Math.cos(a)*.31*q,.25*q+.24*q,z+Math.sin(a)*.31*q)}}
  for(let i=0;i<3;i++)addBtn2(s,.34,pick(CLOTH,h(i+140)),h(i+141)*CW,-.08,2.200+h(i+142)*4);
  const g=new THREE.Group;const a=k.mesh(feltM);g.add(a,s.mesh(shinyM));scene.add(g);return g});
function addBtn2(k,r,col,x,y,z){k.add(btnGeo(r),col,x,y,z,-PI/2);for(const[a,b]of[[-1,-1],[1,-1],[-1,1],[1,1]])k.add(sph(r*.13,6,4),'#3a1833',x+a*r*.24,y+.02,z+b*r*.24,0,0,0,[1,.4,1])}
// 遠方小鎮
const TWN=30,towns=[0,1,2].map(v=>{const k=new Kit,p=new Kit,h=i=>hash(i*2.3+v*17.1);for(let r=0;r<2;r++)for(let i=0;i<7;i++){const n=i+r*9,x=i*4.300+h(n)*1.200+r*2,z=-9-r*5-h(n+.2)*2,w=2.300+h(n+.4)*1.200,ht=3+h(n+.6)*4+r*1.500,c=pick(CLOTH,h(n+.8)),t=Math.floor(h(n+.9)*3);
    if(t===0){k.add(cyl(w/2,ht,22),c,x,ht/2,z);k.add(cyl(w/2+.25,.4,22),'#d9a05c',x,.2,z);k.add(cyl(w/2+.25,.4,22),'#d9a05c',x,ht,z)}else if(t===1){k.add(plump(w,ht,2,.25,.1,5),c,x,ht/2,z);k.add(plump(w+.3,.36,2.300,.17,0,4),'#fff3dc',x,ht,z)}else{k.add(plump(w,ht*.65,2,.2,.1,5),'#f7e6c4',x,ht*.32,z);k.add(sph(1,22,14),c,x,ht*.62,z,0,0,0,[w*.62,1.300,1.400])}
    for(let a=0;a<2;a++)for(let b=0;b<Math.floor(ht*(t===2?.6:.9)/1.300);b++)if(h(n+a*3+b*7)>.25)p.add(rb(.42,.55,.1,.1,.02),h(n+a+b)>.3?'#ffcf6b':'#ffe9b0',x+(a-.5)*w*.42,.9+b*1.200,z+(t===0?w/2*.93:1.120))}
  const g=new THREE.Group;const m=k.mesh(feltM,false);m.receiveShadow=false;g.add(m,p.mesh(paneM,false));scene.add(g);return g});
// 拼布山丘
const quilt=tex(512,512,(c,w,h)=>{for(let i=0;i<4;i++)for(let j=0;j<4;j++){const v=hash(i*5+j*3+.3);c.fillStyle=`hsl(0,0%,${74+v*26}%)`;c.fillRect(i*128,j*128,128,128);c.fillStyle='rgba(255,255,255,.35)';if((i+j)%3===0)for(let a=0;a<4;a++)for(let b=0;b<4;b++){c.beginPath();c.arc(i*128+a*32+16,j*128+b*32+16,6,0,T2);c.fill()}else if((i+j)%3===1)for(let a=0;a<128;a+=26)c.fillRect(i*128+a,j*128,10,128)}
  c.setLineDash([13,9]);c.lineCap='round';c.lineWidth=4;c.strokeStyle='rgba(255,252,240,.95)';for(let i=0;i<4;i++)for(const o of[8,120]){c.beginPath();c.moveTo(i*128+o,0);c.lineTo(i*128+o,h);c.moveTo(0,i*128+o);c.lineTo(w,i*128+o);c.stroke()}});
const HP=80,hills=[[-21,4.500,2.200,0],[-32,9,3.400,2]].map(([z,b,a,ph],n)=>{const g=new THREE.PlaneGeometry(HP*2,18+n*6,160,16),p=g.attributes.position;for(let i=0;i<p.count;i++){const x=p.getX(i),v=(p.getY(i)/(18+n*6)+.5),top=b+Math.sin(x/HP*T2*2+ph)*a+Math.sin(x/HP*T2*3+ph*2)*a*.45,puffy=Math.abs(Math.sin(x*PI/4))*Math.abs(Math.sin(v*PI*4))*.5;p.setXYZ(i,x,-3+(top+3)*Math.sin(v*PI/2),-(v*v)*9+puffy)}g.computeVertexNormals();const t=quilt.clone();t.repeat.set(HP*2/16,1);t.needsUpdate=true;const m=M(g,std({map:t}),0,0,z,false);m.receiveShadow=false;scene.add(m);return m});
// 棉花雲
const cloudM=std({color:'#fff',roughness:1,bumpMap:feltB,bumpScale:5,emissive:'#fff',emissiveIntensity:.18});
const cloudG=[0,1,2].map(v=>{const k=new Kit;for(let i=0;i<9;i++){const g=new THREE.IcosahedronGeometry(1,3),p=g.attributes.position,q=new V3;for(let j=0;j<p.count;j++){q.fromBufferAttribute(p,j);const n=1+.09*Math.sin(q.x*7+i)*Math.sin(q.y*8+v)*Math.sin(q.z*7);p.setXYZ(j,q.x*n,q.y*n,q.z*n)}g.computeVertexNormals();const a=i/8-.5,r=(1-Math.abs(a)*1.100)*(1+hash(i+v*5)*.35);k.add(g,'#ffffff',a*5.400,hash(i*3+v)*.55-Math.abs(a)*.7,(hash(i+v*2)-.5)*1.100,0,0,0,r)}return k.geo()});
const clouds=[...Array(8)].map((_,i)=>{const g=new THREE.Group;const m=M(cloudG[i%3],cloudM,0,0,0,false);m.receiveShadow=false;g.add(m);for(const s of[-1,1])g.add(M(new THREE.CylinderGeometry(.02,.02,14,4),new THREE.MeshBasicMaterial({color:'#fff6e3',transparent:true,opacity:.6}),s*1.300,7.500,0,false));g.scale.setScalar(.75+hash(i)*.6);scene.add(g);return g});
// 太陽鈕扣
const sunB=(()=>{const g=new THREE.Group;const m=std({color:'#ffc02e',roughness:.35,emissive:'#ffc02e',emissiveIntensity:.35});g.add(M(btnGeo(2.600),m,0,0,0,false));for(const[a,b]of[[-1,-1],[1,-1],[-1,1],[1,1]])g.add(M(cyl(.33,.3,16).rotateX(PI/2),felt('#7a3a3a'),a*.65,b*.65,.02,false));g.add(M(new THREE.CylinderGeometry(.045,.045,16,6),new THREE.MeshBasicMaterial({color:'#fff6e3'}),0,10.300,-.1,false));const gl=new THREE.Sprite(new THREE.SpriteMaterial({map:glowT,blending:THREE.AdditiveBlending,depthWrite:false,transparent:true,opacity:.55,fog:false}));gl.scale.setScalar(17);gl.position.z=-1;g.add(gl);g.userData={m,gl};scene.add(g);return g})();
const starN=90,stars=new THREE.InstancedMesh(new THREE.OctahedronGeometry(.13),new THREE.MeshBasicMaterial({color:'#ffe6a3',fog:false}),starN);stars.frustumCulled=false;scene.add(stars);
let skyI=-1;const heroLight=new THREE.PointLight('#ffd08a',0,9,1.600);scene.add(heroLight);
function setSky(i){if(skyI===i)return;skyI=i;const s=SKY[i];
  const bg=tex(16,512,(c,w,h)=>{const g=c.createLinearGradient(0,0,0,h);g.addColorStop(0,s.top);g.addColorStop(.5,s.mid);g.addColorStop(.82,s.bot);c.fillStyle=g;c.fillRect(0,0,w,h)});if(scene.background)scene.background.dispose();scene.background=bg;
  scene.fog.color.set(s.fog);scene.fog.near=s.near;scene.fog.far=s.far;sun.color.set(s.sun);sun.intensity=s.si;hemi.color.set(s.hs);hemi.groundColor.set(s.hg);hemi.intensity=s.hi;rim.color.set(s.bot);
  lawnM.color.set(s.lawn);hills.forEach((h,n)=>h.material.color.set(s.hill[n]));sunB.userData.m.color.set(s.btn);sunB.userData.m.emissive.set(s.btn);sunB.userData.gl.material.color.set(s.sun);cloudM.color.set(s.cloud);cloudM.emissive.set(s.cloud);stars.visible=i===2;heroLight.intensity=i===2?16:0;rd.toneMappingExposure=s.ex;
  // 環境反光
  const e=new THREE.Scene;e.add(new THREE.Mesh(sph(20),new THREE.MeshBasicMaterial({side:1,map:bg})));const lamp=(x,y,z,k,c)=>{const o=new THREE.Mesh(new THREE.PlaneGeometry(9,6),new THREE.MeshBasicMaterial({color:C(c).multiplyScalar(k),side:2}));o.position.set(x,y,z);o.lookAt(0,0,0);e.add(o)};lamp(-8,11,8,5,s.sun);lamp(10,6,9,2.500,'#ffffff');if(scene.environment)scene.environment.dispose();scene.environment=pm.fromScene(e,.03).texture;
  scene.traverse(o=>{if(o.isMesh&&o.material.isMeshStandardMaterial)o.material.envMapIntensity=s.env});envI=s.env}
let envI=.5;

/* ---------- 特效 ---------- */
const FXN=220,cuts=new THREE.InstancedMesh(new THREE.TorusGeometry(.17,.035,5,12,2.600),std({roughness:.7}),FXN),dots=new THREE.InstancedMesh(new THREE.IcosahedronGeometry(1,1),std({color:'#fff6e3',roughness:1}),90),rings=[...Array(8)].map(()=>{const m=M(new THREE.TorusGeometry(1,.05,6,28),new THREE.MeshBasicMaterial({color:'#ffe08a',transparent:true}),0,0,.6,false);m.visible=false;scene.add(m);return m});
cuts.frustumCulled=dots.frustumCulled=false;scene.add(cuts,dots);
const silkT=tex(32,64,(c,w,h)=>{c.fillStyle='#fff8e8';c.fillRect(0,0,w,h);c.strokeStyle='rgba(180,140,90,.6)';c.lineWidth=7;for(let i=-1;i<4;i++){c.beginPath();c.moveTo(0,i*32);c.lineTo(w,i*32+32);c.stroke()}});
const threads=[...Array(6)].map(()=>{const t=silkT.clone();t.needsUpdate=true;const m=M(new THREE.CylinderGeometry(.06,.06,1,8,1,true).translate(0,.5,0),std({map:t,emissive:'#fff2d0',emissiveIntensity:.28}));m.visible=false;scene.add(m);return m});let tn=0;
const splat=M((()=>{const k=new Kit;for(let i=0;i<9;i++){const a=i/9*T2,l=.36+hash(i)*.2;k.add(new THREE.CapsuleGeometry(.045,l,3,6),'#fffaf0',Math.cos(a)*l*.5,Math.sin(a)*l*.5,0,0,0,a-PI/2)}k.add(sph(.14,10,8),'#fffaf0');return k.geo()})(),std({vertexColors:true,emissive:'#fff2d0',emissiveIntensity:.25}));splat.visible=false;scene.add(splat);
const up=new V3(0,1,0),va=new V3,vb=new V3,vd=new V3;
function thread(ax,ay,az,bx,by,bz){const t=threads[tn++];if(!t)return;va.set(ax,ay,az);vb.set(bx,by,bz);vd.subVectors(vb,va);const l=vd.length()||.01;t.visible=true;t.position.copy(va);t.scale.set(1,l,1);t.quaternion.setFromUnitVectors(up,vd.normalize());t.material.map.repeat.y=l*3}
const motes=new THREE.Points((()=>{const g=new THREE.BufferGeometry,p=[];for(let i=0;i<70;i++)p.push(hash(i)*30,hash(i+.3)*13,hash(i+.6)*7-3);g.setAttribute('position',new THREE.Float32BufferAttribute(p,3));return g})(),new THREE.PointsMaterial({map:glowT,size:.2,transparent:true,opacity:.65,depthWrite:false,blending:THREE.AdditiveBlending,color:'#fff0c0'}));motes.frustumCulled=false;scene.add(motes);

/* ---------- 物件同步 ---------- */
const live=new Map;
function sync(list,make,upd){for(const e of list){let o=live.get(e);if(!o){o=make(e);o.traverse(m=>{if(m.isMesh&&m.material.isMeshStandardMaterial)m.material.envMapIntensity=envI});scene.add(o);live.set(e,o)}o.userData.seen=T3;upd&&upd(e,o)}}
let T3=0;
const shared=new Set([yarnG,yarnG2,wrapG,coreG,pilG,sockG,seqG,heartG]);
function drop(o){scene.remove(o);if(o.userData.hp)scene.remove(o.userData.hp);o.traverse(m=>{if(m.isMesh&&!shared.has(m.geometry))m.geometry.dispose()})}
const m4=new THREE.Matrix4,qt=new THREE.Quaternion,eu=new THREE.Euler,sc=new V3,col=new THREE.Color;
const zRoof=(x,y)=>{for(const b of blds)if(x>=b.p0-6&&x<=b.p1+6&&y<=b.y+4&&b.y-y<220)return b.zc??-2.300;return 0};
const cur=new V3(0,6,25),look=new V3;let camInit=false,zoom=0,titleK=1;
const wordsEl=$('words'),wordMap=new Map;
const pv=new V3;
function project(x,y,z){pv.set(x,y,z).project(cm);return[(pv.x*.5+.5)*cssW,(-pv.y*.5+.5)*cssH]}

function sceneUpdate(mode){
  T3++;setSky(G.lv);tn=0;threads.forEach(t=>t.visible=false);
  const title=mode==='title',cx=wx(cam.x+W/2),D=6.750/Math.tan(15*PI/180);
  // 攝影機：標題時靠近主角，開始後拉遠
  titleK+=((title?1:0)-titleK)*(camInit?.055:1);const k=titleK*titleK*(3-2*titleK),px=wx(P.x),sp=Math.hypot(P.vx,P.vy);zoom+=((sp>10?1.200:0)-zoom)*.03;
  const asp=W/H,near=6.400;va.set(cx,4.800+3.300,D+zoom);vb.set(px+asp*1.020,1.750+Math.sin(T*.012)*.06,near);cur.lerpVectors(va,vb,k);look.set(cx,4.700,0).lerp(vd.set(px+asp*1.020,1.500,0),k);
  if(G.shake>.5){cur.x+=Math.sin(T*2.3)*G.shake*.012;cur.y+=Math.cos(T*2.9)*G.shake*.012}
  cm.position.copy(cur);cm.lookAt(look);cm.updateMatrixWorld();camInit=true;const vx=k>.5?px+2:cx;
  const s=SKY[G.lv];sun.position.set(vx+s.dir[0],s.dir[1],s.dir[2]);sun.target.position.set(vx,2,-1);rim.position.set(vx+6,9,-14);rim.target.position.set(vx,2,0);
  lawn.position.x=Math.round(vx/3)*3;const ti=Math.floor((vx-TL*.5)/TL);for(let i=0;i<3;i++)drawTape(tapes[mod(ti+i,3)],ti+i);
  const pi=Math.floor((vx-CW*2)/CW);for(let i=0;i<5;i++)patches[mod(pi+i,5)].position.x=(pi+i)*CW;
  const wi=Math.floor((vx-TWN*1.5)/TWN);for(let i=0;i<3;i++)towns[mod(wi+i,3)].position.x=(wi+i)*TWN;
  hills.forEach(h=>h.position.x=Math.round(vx/HP)*HP);
  clouds.forEach((c,i)=>{const span=64,x=mod(i*8.300+T*.0035-vx*.22,span)-span/2;c.position.set(vx+x,8.400+hash(i+2)*5.500+Math.sin(T*.008+i)*.12,-15-hash(i+7)*5)});
  sunB.position.set(vx+(title?9:8.500),11.300,-19);sunB.rotation.z=Math.sin(T*.012)*.06;
  if(stars.visible){for(let i=0;i<starN;i++){const t=.6+.5*Math.sin(T*.05+i*2);m4.compose(va.set(vx+mod(i*3.700-vx*.04,72)-36,5+hash(i)*19,-34+hash(i+4)*4),qt.identity(),sc.setScalar((.5+hash(i+3))*t));stars.setMatrixAt(i,m4)}stars.instanceMatrix.needsUpdate=true}
  motes.position.set(vx-15+Math.sin(T*.004)*2,Math.sin(T*.006)*.5,0);

  let made=0;sync(blds.filter(b=>{if(live.has(b))return true;const v=wx(b.x);if(Math.abs(v-vx)<22)return true;return Math.abs(v-vx)<34&&!made++}),building,(b,o)=>o.visible=Math.abs(o.position.x-vx)<26);
  sync(deco.filter(d=>Math.abs(wx(d.x)-vx)<24),decoObj,(d,o)=>{if(o.userData.sway)o.userData.sway.position.x=Math.sin(T*.02+d.x)*.06;if(o.userData.glow)o.userData.glow.material.opacity=.15+s.glow*.6});
  sync(items.filter(i=>Math.abs(wx(i.x)-vx)<22),itemObj,(i,o)=>{if(i.z===undefined)i.z=zRoof(i.x,i.y+20);o.position.set(wx(i.x),wy(i.y)+Math.sin(T*.07+i.x)*.09,i.z);o.rotation.y=T*.05+i.x*.01});
  // 主角
  const u=hero.userData,tz=P.an?0:zRoof(P.x,P.y+28)*(P.y+28<GY-100?1:0);u.z+=(tz-u.z)*.16;const hz=u.z,hx=wx(P.x),hy=wy(P.y);
  hero.position.set(hx,hy,hz);const q=P.sq*.018;hero.scale.set(1.120*(1+q),1.120*(1-q),1.120*(1+q));hero.position.y-=.7*q-.045;
  poseHero(T,title?{f:1,face:.32,tilt:.05}:{f:P.f,air:!P.gr&&!P.an,swing:!!P.an,run:P.gr&&Math.abs(P.vx)>.6?P.run:0,hit:P.thrown?0:P.hit,aim:P.shoot>0?P.aim:null,held:!!P.held,face:P.hit||P.shoot?1.400:.85});
  if(P.an)hero.rotation.z=-Math.atan2(P.an.x-P.x,P.y-10-P.an.y)*.8;else if(!P.gr)hero.rotation.z=-clamp(P.vx*.025,-.3,.3);
  hero.visible=!(P.inv&&P.inv%10<4);scarf.visible=hero.visible;
  heroLight.position.set(hx+1,hy+1.800,hz+2.500);
  const sp2=P.scarf,ap=scarf.geometry.attributes.position;for(let i=0;i<9;i++){let x=wx(sp2[i].x),y=wy(sp2[i].y),z=hz-.3-i*.03;if(title){x=hx-.15-i*.13;y=hy+.02+Math.sin(T*.06-i*.6)*.035*i-i*.02;z=-.25-i*.05}const w=.11+i*.007;ap.setXYZ(i*2,x,y+w,z+Math.sin(T*.12+i)*.05);ap.setXYZ(i*2+1,x+.02,y-w,z+.06)}ap.needsUpdate=true;scarf.geometry.computeVertexNormals();
  // 絲
  const hax=hx+P.f*.18,hay=hy+.25,haz=hz+.25;splat.visible=false;
  if(P.an){const x=wx(P.an.x),y=wy(P.an.y);thread(hx+Math.sin(-hero.rotation.z)*.75,hy+Math.cos(hero.rotation.z)*.75,haz,x,y,BZ+.12);splat.visible=true;splat.position.set(x,y,BZ+.14)}
  if(P.pend){const t=Math.min(1,P.pend.t);thread(hax,hay,haz,hax+(wx(P.pend.x)-hax)*t,hay+(wy(P.pend.y)-hay)*t,haz+(BZ-haz)*t)}
  if(P.miss)thread(hax,hay,haz,hax+(wx(P.miss.x)-hax)*P.miss.t/14,hay+(wy(P.miss.y)-hay)*P.miss.t/14,0);
  for(const o of shots)thread(hax,hay,haz,wx(o.x),wy(o.y),0);
  sync(pils.filter(p=>Math.abs(wx(p.x)-vx)<24),pilObj,(p,o)=>{const z=p.s==='held'?hz:p.s==='idle'||p.s==='drop'?.45:0;o.position.set(wx(p.x),wy(p.y)+.02,z);o.rotation.set(p.s==='idle'?-.5:0,p.s==='fly'?p.a*.6:.25,-p.a);if(p.s==='pull')thread(hax,hay,haz,o.position.x,o.position.y,.4)});
  // 怪獸
  sync(mons,monObj,(m,o)=>{const d=o.userData,r=m.r/U,hop=m.k==='yarn'&&!m.wrap?Math.abs(Math.sin(m.t*.1+m.ph))*.2:0;const z=m.pl?zRoof(m.x,m.y+m.r):0;d.z+=(z-d.z)*.2;o.position.set(wx(m.x),wy(m.y)+hop,d.z);d.yaw+=((m.dir||1)*(m.k==='boss'?.45:.62)-d.yaw)*.12;o.rotation.y=d.yaw;
    if(m.k==='yarn'||m.k==='boss')d.spin.children[0].rotation.z=m.wrap?d.spin.children[0].rotation.z:-m.x*(m.k==='boss'?.012:.03);
    const squash=m.fl>0?1+Math.sin(m.fl)*.13:m.k==='boss'&&m.vy===0?1+Math.sin(m.t*.1)*.03:1;o.scale.set(squash,2-squash,squash);
    if(d.w)d.w.forEach((w,i)=>w.rotation.y=(i?-1:1)*(m.wrap?1.200:Math.sin(m.t*.4)*.8));
    d.eyes.userData.open.visible=!m.wrap;d.eyes.userData.shut.visible=!!m.wrap;d.wr.visible=!!m.wrap&&!(m.wrap<45&&m.wrap%10<5);d.wr.rotation.y=Math.sin(m.t*.5)*.08;
    for(const t of d.mats){t.emissive.set(m.fl>0?'#ffffff':'#000000');t.emissiveIntensity=m.fl>0?.55:0}
    d.hp.position.set(wx(m.x),wy(m.y)+r+(m.k==='sock'?.55:.42)+hop,d.z);d.hp.children.forEach((c,i)=>c.visible=i<m.hp)});
  // 特效
  let nc=0,nd=0,nr=0;const seenW=new Set;
  for(const p of parts){const a=Math.min(1,p.l/(p.m*.5)),x=wx(p.x),y=wy(p.y);
    if(p.k==='cut'&&nc<FXN){m4.compose(va.set(x,y,.5+Math.sin(p.a*3)),qt.setFromEuler(eu.set(p.l*.12,p.a+p.l*.1,p.a)),sc.setScalar(a*p.s/8));cuts.setMatrixAt(nc,m4);cuts.setColorAt(nc++,col.set(p.c))}
    else if(p.k==='dot'&&nd<90){m4.compose(va.set(x,y,hz+.4),qt.identity(),sc.setScalar(a*p.s/U*1.200));dots.setMatrixAt(nd++,m4)}
    else if(p.k==='ring'&&nr<8){const g=rings[nr++];g.visible=true;g.position.set(x,y,.5);g.scale.setScalar(.35+(1-p.l/p.m)*.7);g.material.opacity=a}
    else if(p.k==='t'){seenW.add(p);let e=wordMap.get(p);if(!e){e=document.createElement('b');e.textContent=p.t;e.style.color=p.c;wordsEl.append(e);wordMap.set(p,e)}const[sx,sy]=project(x,y,.4);e.style.transform=`translate(${sx}px,${sy}px) translate(-50%,-50%) scale(${Math.min(1,(p.m-p.l)/7+.4)})`;e.style.opacity=a}}
  for(let i=nr;i<8;i++)rings[i].visible=false;for(const[p,e]of wordMap)if(!seenW.has(p)){e.remove();wordMap.delete(p)}
  cuts.count=nc;dots.count=nd;cuts.instanceMatrix.needsUpdate=dots.instanceMatrix.needsUpdate=true;if(cuts.instanceColor)cuts.instanceColor.needsUpdate=true;
  for(const[e,o]of live)if(o.userData.seen!==T3){drop(o);live.delete(e)}
}
/* 太慢就自動降畫質 */
let slow=0,frames=0,sum=0,lvl=0;
function pace(dt){if(dt>1000)return;sum+=dt;if(++frames<80&&sum<2500)return;const a=sum/frames;frames=sum=0;if(a>23&&lvl<4){lvl++;pr=Math.max(.75,pr*.8);if(lvl===2)sun.shadow.mapSize.set(1024,1024),sun.shadow.map&&(sun.shadow.map.dispose(),sun.shadow.map=null);if(lvl===4){rd.shadowMap.type=THREE.BasicShadowMap;scene.traverse(o=>o.isMesh&&(o.material.needsUpdate=true))}resize(cssW,cssH)}}
function resize(w,h){cssW=w;cssH=h;rd.setPixelRatio(pr);rd.setSize(w,h,false);cm.aspect=w/h;cm.updateProjectionMatrix()}
const rc=new THREE.Raycaster,pl=new THREE.Plane(new V3(0,0,1),.4),hitP=new V3;
return{project:(x,y,z)=>project(wx(x),wy(y),z),depth:m=>live.get(m)?.position.z||0,
  render(mode){sceneUpdate(mode);rd.render(scene,cm)},resize,pace,parts:{hero,scene,cm,rd,live},info:()=>({...rd.info.render,lvl,pr}),cut(){camInit=false;titleK=0},
  toGame(nx,ny){rc.setFromCamera({x:nx*2-1,y:1-ny*2},cm);return rc.ray.intersectPlane(pl,hitP)?[hitP.x*U,GY-hitP.y*U]:null}};
})();
