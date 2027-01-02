# 從 README 列出的實拍原圖裁出新的店面：python3 tools/city/src/shops_crop.py <原圖資料夾>
import cv2, numpy as np, random
P=__import__('sys').argv[1]+'/o2/%d.jpg'; O='tools/city/src/photo/'
rd=lambda i,b: cv2.resize(cv2.imread(P%i)[b[1]:b[3],b[0]:b[2]],(512,512),interpolation=cv2.INTER_AREA)
def w(n,a): cv2.imwrite(O+n+'.jpg',np.clip(a,0,255).astype('u1'),[1,91]); return np.clip(a,0,255).astype('u1')
R=[]
R.append(w('s_noodle',rd(24,(1085,640,1905,1900))))
a=rd(14,(1135,600,1640,965)).astype('f4'); y0,y1,x0,x1=40,245,318,420; rs=np.random.RandomState(1)      # 木招牌上的店名蓋掉，只留木紋
m=np.median(a[y0:y1,x0:x1],axis=(0,1)); x0,x1,y0,y1=334,430,24,186; g=cv2.resize(rs.rand(1,24).astype('f4'),(x1-x0,y1-y0))[...,None]; a[y0:y1,x0:x1]=np.array((96,158,206))*(.86+.24*g)*np.linspace(1.15,.8,y1-y0)[:,None,None]
mk=np.zeros((512,512),'u1'); mk[62:210,84:136]=(cv2.cvtColor(a.astype('u1'),6)[62:210,84:136]<62)*255; a=cv2.inpaint(a.astype('u1'),cv2.dilate(mk,np.ones((3,3),'u1')),4,cv2.INPAINT_TELEA); R.append(w('s_resto',a))
a=rd(40,(0,0,1900,1330)); s=cv2.resize(a,(200,118),interpolation=cv2.INTER_AREA); c=np.full((512,512,3),(40,58,74),'f4')
for j in range(3):
    row=np.hstack([s,s[:,::-1],s]); row=np.roll(row,j*77,1)[:,:464]; c[70+j*112:70+j*112+108,24:488]=row[:108]*(1.08-.12*j); c[70+j*112+104:70+j*112+112,24:488]=(60,92,120)
c[0:62]=(38,52,66); c[20:28,60:452]=(200,232,255); c[412:]=np.array((58,84,108))*(.8+.4*rs.rand(1,512,1)); c[412:418]=(150,180,200)
for x in (16,172,330,486): c[62:412,x:x+10]=(28,34,40)
R.append(w('s_bakery',cv2.GaussianBlur(c,(0,0),.7)))
R.append(w('s_stair',rd(34,(600,720,1000,1230))))
a=rd(34,(1090,760,1465,1060)).astype('f4'); a[318:348,222:340]=a[330:331,200:201]; a[186:196,120:160]=a[200:201,118:119]; R.append(w('s_window',a))
# 超商：鋁框玻璃門、整排貨架與冷藏櫃，玻璃上映著對街
r=random.Random(5); c=np.full((512,512,3),214,'f4'); c[:96]=(226,232,232)
for x in range(20,512,98): c[22:34,x:x+66]=255
for j,y in enumerate((120,178,236,294,352)):
    x=0
    while x<512:
        bw=r.randrange(5,13); hh=r.randrange(26,46); n=r.randrange(1,5); col=np.array(r.choice([(52,60,190),(60,150,215),(70,140,70),(170,110,50),(215,215,220),(90,70,60),(60,170,225),(150,60,120),(180,180,90),(40,90,160)]),'f4')*r.uniform(.7,1.1)
        for k in range(n):
            if x+bw>512: break
            c[y+50-hh:y+50,x:x+bw-1]=col*r.uniform(.9,1.05); c[y+50-hh+hh//3:y+50-hh+hh//2+2,x+1:x+bw-2]=np.minimum(255,col*.4+150); c[y+50-hh:y+50,x]*=.6; x+=bw
        x+=r.randrange(0,3)
    c[y+50:y+55]=(190,196,200); c[y+55:y+62]*=.55
    for k in range(0,512,26): c[y+50:y+55,k+4:k+20]=(235,245,250) if r.random()<.7 else (60,80,220)
c[414:470]=(96,100,104); c[470:]=(168,176,180)
c=cv2.GaussianBlur(c,(0,0),1.3); c*=np.linspace(1.05,.72,512)[:,None,None]
rf=cv2.resize(cv2.imread(__import__('sys').argv[1]+'/o/4.jpg')[100:1200,200:1500],(512,512))[:,::-1].astype('f4'); c=c*.80+cv2.GaussianBlur(rf,(0,0),1.5)*.17
for x0,x1 in ((0,12),(122,130),(250,262),(382,390),(500,512)): c[:,x0:x1]=(58,58,60); c[:,x0:x0+2]=(130,132,134)
c[:10]=(60,60,62); c[486:]=(52,52,54); c[92:98,:]=(70,70,72); c[250:300,240:246]=(190,195,198); c[250:300,266:272]=(190,195,198)
R.append(w('s_mart',c))
