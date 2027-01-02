// 把 Microsoft Rocketbox 真人模型（MIT 授權）轉成遊戲用的輕量 GLB。
// 需要: npm i three@0.160 @gltf-transform/core@4 @gltf-transform/functions@4 meshoptimizer，以及 playwright
// 用法: node convert.js <Microsoft-Rocketbox 資料夾> <node_modules 所在資料夾> <輸出資料夾> [三角形數]
const [, , RB, NM, OUT, TRI = '3200'] = process.argv;
const http = require('http'), fs = require('fs'), path = require('path'), { execFileSync } = require('child_process');
const req = m => require(require.resolve(m, { paths: [NM, ...module.paths] }));
// 依套件自己的 exports 找 ES 模組入口
const imp = m => { const d = path.join(NM, m), j = JSON.parse(fs.readFileSync(d + '/package.json')), e = j.exports && (j.exports['.'] || j.exports), g = x => typeof x === 'string' ? x : x && (g(x.import) || g(x.default)); return import(path.join(d, g(e) || j.module || j.main)); };
const { chromium } = (() => { try { return require('playwright'); } catch (e) { return req('playwright'); } })();
const A = 'Assets/Avatars/Adults/', C = 'Assets/Avatars/Children/', AN = 'Assets/Animations/all_animations_max_motextr_xy/';
const LIST = [['Female_Adult_02', 'f002'], ['Male_Adult_08', 'm014'], ['Female_Adult_05', 'f005'], ['Male_Adult_01', 'm002'], ['Female_Adult_12', 'f012'],
    ['Male_Adult_06', 'm011'], ['Female_Adult_09', 'f009'], ['Male_Adult_09', 'm017'], ['Female_Adult_03', 'f003'], ['Male_Child_01', 'cm001']];
const TMP = fs.mkdtempSync(path.join(require('os').tmpdir(), 'ped'));
// 身體＋頭併成一張 1024x512；半透明（頭髮、睫毛）另外一張 PNG
execFileSync('python3', ['-I', '-c', `
import sys,os
from PIL import Image
rb,out=sys.argv[1:3]
for a in sys.argv[3:]:
    n,p=a.split(':'); d=f"{rb}/Assets/Avatars/{'Children' if 'Child' in n else 'Adults'}/{n}/Textures/{p}_"
    im=Image.new('RGB',(1024,512))
    for k,f in enumerate(('body','head')): im.paste(Image.open(d+f+'_color.tga').convert('RGB').resize((512,512),Image.LANCZOS),(k*512,0))
    im.save(f'{out}/{n}.jpg',quality=88)
    o=d+'opacity_color.tga'
    if os.path.exists(o): Image.open(o).convert('RGBA').resize((256,256),Image.LANCZOS).save(f'{out}/{n}.png')
`, RB, TMP, ...LIST.map(l => l.join(':'))]);
const PAGE = `<script type="importmap">{"imports":{"three":"/m/build/three.module.js","three/addons/":"/m/examples/jsm/"}}</script><script type="module">
import * as T from 'three'; import {FBXLoader} from 'three/addons/loaders/FBXLoader.js'; import {GLTFExporter} from 'three/addons/exporters/GLTFExporter.js'; import {mergeVertices} from 'three/addons/utils/BufferGeometryUtils.js';
const L=new FBXLoader(), TL=new T.TextureLoader();
const KEEP=/^Bip01(_(Pelvis|Spine|Spine1|Spine2|Neck|Head|[LR]_(Clavicle|UpperArm|Forearm|Hand|Thigh|Calf|Foot|Toe0)))?$/;
window.go=async(n,walk,hasOp)=>{
  const g=await L.loadAsync('/b/'+(n.includes('Child')?'${C}':'${A}')+n+'/Export/'+n+'.fbx'), w=await L.loadAsync('/b/${AN}'+walk);
  g.updateMatrixWorld(true); let src; g.traverse(x=>{ if(x.isSkinnedMesh&&(!src||x.geometry.attributes.position.count>src.geometry.attributes.position.count)) src=x; });
  const nm=b=>b.name.replace('Bip02','Bip01'), bones=src.skeleton.bones, all=[]; g.traverse(x=>{ if(nm(x).startsWith('Bip01')) all.push(x); });
  const keep=all.filter(b=>KEEP.test(nm(b))), idx=new Map(keep.map((b,i)=>[b,i]));
  const up=b=>{ while(b&&!idx.has(b)) b=b.parent; return b?idx.get(b):0; }, remap=bones.map(up);
  // 新骨架（公尺）
  const S=.01, nb=keep.map(b=>{ const o=new T.Bone(); o.name=nm(b); o.position.copy(b.position).multiplyScalar(S); o.quaternion.copy(b.quaternion); return o; }); const root=new T.Group(); root.name='Person';
  keep.forEach((b,i)=>{ let p=b.parent; while(p&&!idx.has(p)) p=p.parent; (p?nb[idx.get(p)]:root).add(nb[i]); }); root.updateMatrixWorld(true);
  const geo=src.geometry, mats=[].concat(src.material), G=geo.attributes, W=new T.Matrix4().makeScale(S,S,S).multiply(src.matrixWorld), N=new T.Matrix3().getNormalMatrix(W);
  const sk=new T.Skeleton(nb), parts=[{v:[],op:false},{v:[],op:true}];
  for(const r of geo.groups.length?geo.groups:[{start:0,count:G.position.count,materialIndex:0}]){ const m=mats[r.materialIndex].name.toLowerCase(), op=m.includes('opacity'), head=m.includes('head'); for(let i=r.start;i<r.start+r.count;i++) parts[op?1:0].v.push([i,head]); }
  const img=await TL.loadAsync('/t/'+n+'.jpg'), opT=hasOp?await TL.loadAsync('/t/'+n+'.png'):null; [img,opT].forEach(t=>{ if(t){t.colorSpace=T.SRGBColorSpace; t.flipY=false; } });
  const info=[];
  for(const P of parts){ if(!P.v.length||(P.op&&!hasOp)) continue; const c=P.v.length, po=new Float32Array(c*3), no=new Float32Array(c*3), uv=new Float32Array(c*2), si=new Uint16Array(c*4), sw=new Float32Array(c*4), v=new T.Vector3();
    P.v.forEach(([i,head],k)=>{ v.fromBufferAttribute(G.position,i).applyMatrix4(W).toArray(po,k*3); v.fromBufferAttribute(G.normal,i).applyMatrix3(N).normalize().toArray(no,k*3);
      let a=G.uv.getX(i), b=G.uv.getY(i); if(!P.op){ a=a-Math.floor(Math.min(a,.99999)); a=Math.min(.998,Math.max(.002,a))*.5+(head?.5:0); } uv[k*2]=a; uv[k*2+1]=1-b;
      const q=new Map(); for(let j=0;j<4;j++){ const wt=G.skinWeight.getComponent(i,j); if(wt>0){ const t=remap[G.skinIndex.getComponent(i,j)]; q.set(t,(q.get(t)||0)+wt); } }
      const e=[...q.entries()].sort((x,y)=>y[1]-x[1]), s=e.reduce((x,y)=>x+y[1],0)||1; e.forEach(([t,wt],j)=>{ si[k*4+j]=t; sw[k*4+j]=wt/s; }); });
    let bg=new T.BufferGeometry(); bg.setAttribute('position',new T.BufferAttribute(po,3)); bg.setAttribute('normal',new T.BufferAttribute(no,3)); bg.setAttribute('uv',new T.BufferAttribute(uv,2)); bg.setAttribute('skinIndex',new T.BufferAttribute(si,4)); bg.setAttribute('skinWeight',new T.BufferAttribute(sw,4));
    bg=mergeVertices(bg,1e-5); const m=new T.MeshStandardMaterial({name:P.op?'Hair':'Person',map:P.op?opT:img,roughness:.85,metalness:0}); if(P.op){ m.alphaTest=.45; m.side=T.DoubleSide; }
    const me=new T.SkinnedMesh(bg,m); me.name=P.op?'Hair':'Body'; root.add(me); me.bind(sk,new T.Matrix4()); info.push(me.name+' '+bg.index.count/3); }
  // 走路動作：只留旋轉與骨盆上下左右
  const cl=w.animations[0], tr=[], hip=keep[0].position.y, names=new Set(nb.map(b=>b.name));
  for(const t of cl.tracks){ const [b,p]=t.name.split('.'); if(!names.has(b)) continue; if(p==='quaternion') tr.push(new T.QuaternionKeyframeTrack(b+'.quaternion',t.times,t.values));
    if(b==='Bip01'&&p==='position'){ const k=hip/t.values[1], q=t.values.map((x,i)=>x*S*k); for(let i=0;i<q.length;i+=3) q[i+2]=0; tr.push(new T.VectorKeyframeTrack('Bip01.position',t.times,q)); } }
  const clip=new T.AnimationClip('walk',cl.duration,tr);
  const buf=await new GLTFExporter().parseAsync(root,{binary:true,animations:[clip],onlyVisible:false}); let s=''; const u=new Uint8Array(buf); for(let i=0;i<u.length;i+=32768) s+=String.fromCharCode(...u.subarray(i,i+32768)); return {d:btoa(s),info:info.join(', ')+' bones '+nb.length+' mats '+mats.map(m=>m.name)};
}; document.title='ok';</script>`;
const srv = http.createServer((q, r) => {
    const u = decodeURIComponent(q.url.split('?')[0]), f = u.startsWith('/b/') ? path.join(RB, u.slice(3)) : u.startsWith('/t/') ? path.join(TMP, u.slice(3)) : u.startsWith('/m/') ? path.join(NM, 'three', u.slice(3)) : null;
    if (u === '/') { r.setHeader('content-type', 'text/html'); return r.end(PAGE); }
    if (!f || !fs.existsSync(f)) { r.statusCode = 404; return r.end(); }
    if (f.endsWith('.js')) r.setHeader('content-type', 'text/javascript'); fs.createReadStream(f).pipe(r);
}).listen(0, async () => {
    const { NodeIO } = await imp('@gltf-transform/core'), F = await imp('@gltf-transform/functions'), { MeshoptSimplifier } = await imp('meshoptimizer');
    await MeshoptSimplifier.ready;
    const b = await chromium.launch(), p = await b.newPage(); p.on('pageerror', e => console.log('E', e.message));
    await p.goto('http://localhost:' + srv.address().port + '/'); await p.waitForFunction(() => document.title === 'ok');
    for (const [k, [n]] of LIST.entries()) {
        const o = await p.evaluate(a => window.go(...a), [n, (n[0] === 'F' ? 'f' : 'm') + '_walk_neutral_01.max.fbx', fs.existsSync(path.join(TMP, n + '.png'))]);
        const io = new NodeIO(), doc = await io.readBinary(new Uint8Array(Buffer.from(o.d, 'base64')));
        let body = 0; for (const m of doc.getRoot().listMeshes()) if (m.getName() === 'Body' || m.listPrimitives()[0].getMaterial().getName() === 'Person') body = m.listPrimitives()[0].getIndices().getCount() / 3;
        await doc.transform(F.weld(), F.simplify({ simplifier: MeshoptSimplifier, ratio: Math.min(1, TRI / body), error: .02 }), F.resample(), F.prune(), F.dedup());
        for (const t of doc.getRoot().listTextures()) { const px = path.join(TMP, n + '.jpg'); if (t.getSize()[0] === 1024) t.setImage(new Uint8Array(fs.readFileSync(px))).setMimeType('image/jpeg'); }
        const out = await io.writeBinary(doc); fs.writeFileSync(path.join(OUT, `ped_${k}.glb`), out);
        console.log(k, n, o.info, '->', doc.getRoot().listMeshes().map(m => m.listPrimitives()[0].getIndices().getCount() / 3).join('+'), (out.length >> 10) + 'KB');
    }
    await b.close(); fs.rmSync(TMP, { recursive: true }); process.exit();
});
