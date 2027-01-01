"""把「臺北市建築執照套繪圖」(data.gov.tw/dataset/151936，政府資料開放授權條款第1版) 的樓層數轉成 floors.json。
用法: python3 floors.py <解壓後 shp 的路徑，不含副檔名> <輸出 floors.json>"""
import struct, math, json, re, sys
D=sys.argv[1];a=6378137.0;f=1/298.257222101;k0=.9999;e2=f*(2-f);L0=math.radians(121)
def inv(E,N):
    x=(E-250000)/k0;M=N/k0;e1=(1-math.sqrt(1-e2))/(1+math.sqrt(1-e2));mu=M/(a*(1-e2/4-3*e2**2/64-5*e2**3/256))
    p=mu+(3*e1/2-27*e1**3/32)*math.sin(2*mu)+(21*e1**2/16-55*e1**4/32)*math.sin(4*mu)+151*e1**3/96*math.sin(6*mu)
    ep=e2/(1-e2);C=ep*math.cos(p)**2;T=math.tan(p)**2;s=1-e2*math.sin(p)**2;N1=a/math.sqrt(s);R=a*(1-e2)/s**1.5;d=x/N1
    la=p-N1*math.tan(p)/R*(d*d/2-(5+3*T+10*C-4*C*C-9*ep)*d**4/24);lo=L0+(d-(1+2*T+C)*d**3/6)/math.cos(p)
    return math.degrees(lo),math.degrees(la)
d=open(D+'.dbf','rb').read();n,h,r=struct.unpack_from('<IHH',d,4);s=open(D+'.shp','rb').read();o=100;out=[];i=0

while o<len(s):
    l=struct.unpack_from('>I',s,o+4)[0]*2;c=o+8;t=struct.unpack_from('<I',s,c)[0];rec=d[h+i*r+1:h+(i+1)*r];i+=1
    if t in(5,15):
        np_,nv=struct.unpack_from('<II',s,c+36);pa=struct.unpack_from(f'<{np_}I',s,c+44);P=struct.unpack_from(f'<{2*nv}d',s,c+44+4*np_)
        fl=int(float(rec[508:528].decode().strip() or 0));m=re.search(r'(\d+)F',rec[528+254:].decode('utf8','ignore'))
        if m: fl=int(m.group(1))
        if fl>50: fl=0        # 明顯填錯的樓層數（151、1512…）不採用
        if 301300<P[0]<308600 and 2769600<P[1]<2777500 and fl: out.append((fl,[inv(P[2*j],P[2*j+1]) for j in range(nv if np_==1 else pa[1])]))
    o+=8+l
json.dump(out,open(sys.argv[2],'w'));print(len(out),out[0][1][0])
