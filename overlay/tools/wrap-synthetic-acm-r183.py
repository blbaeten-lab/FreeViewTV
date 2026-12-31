import sys,struct
from pathlib import Path
def vint(b,p,identifier=False):
 first=b[p];width=1;mask=128
 while not first&mask:width+=1;mask>>=1
 if width>8:raise ValueError('invalid vint')
 v=first if identifier else first&(mask-1)
 for q in range(1,width):v=(v<<8)|b[p+q]
 return v,width
def elems(b):
 p=0
 while p<len(b):
  id,n=vint(b,p,True);size,m=vint(b,p+n);start=p+n+m;end=start+size
  if end>len(b):raise ValueError('invalid element bounds')
  yield id,b[start:end]
  p=end
def eb(id,b):
 raw=id.to_bytes((id.bit_length()+7)//8,'big')
 for n in range(1,9):
  if len(b)<(1<<(7*n))-1:return raw+((1<<(7*n))|len(b)).to_bytes(n,'big')+b
 raise ValueError('element too big')
def wave(bits,ch,tag,ext,valid):
 align=ch*(bits//8); fmt=struct.pack('<HHIIHHH',65534 if ext else tag,ch,8000,8000*align,align,bits,22 if ext else 0)
 if ext:fmt+=struct.pack('<HI IHH8B',valid,4 if ch==1 else 3,tag,0,16,128,0,0,170,0,56,155,113)
 return fmt
mode,src,dest,bits,ch,tag,ext,valid=sys.argv[1:];bits,ch,tag,ext,valid=map(int,(bits,ch,tag,ext,valid));fmt=wave(bits,ch,tag,ext,valid)
b=Path(src).read_bytes();out=[];found=0
for id,v in elems(b):
 if id!=0x18538067:out.append(eb(id,v));continue
 segments=[]
 for sid,sv in elems(v):
  if sid in (0x114d9b74,0x1c53bb6b,0xec):continue # stale offsets and voids removed
  if sid!=0x1654ae6b:segments.append(eb(sid,sv));continue
  tracks=[]
  for tid,tv in elems(sv):
   if tid==0xbf:continue # CRC from rewritten track list
   if tid!=0xae:tracks.append(eb(tid,tv));continue
   entries=list(elems(tv));typ=next((int.from_bytes(x,'big') for i,x in entries if i==0x83),None)
   if typ!=2:tracks.append(eb(tid,tv));continue
   clean=[]
   for i,x in entries:
    if i in (0xbf,0x63a2):continue
    clean.append(eb(i,b'A_MS/ACM' if i==0x86 else x))
   clean.append(eb(0x63a2,fmt));tracks.append(eb(tid,b''.join(clean)));found+=1
  segments.append(eb(sid,b''.join(tracks)))
 out.append(eb(id,b''.join(segments)))
assert found==1
Path(dest).write_bytes(b''.join(out))
