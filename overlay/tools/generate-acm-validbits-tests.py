#!/usr/bin/env python3
"""Generate private runtime-only synthetic PCM test packets using Python.
The already approved synthetic R179 fixture supplies the unchanged 32x32 MJPEG
packets and packet timestamps only. New audio is deterministic random test
samples, not fetched media/music. No new test media is written into source ZIPs.
"""
import hashlib,pathlib,random,struct
root=pathlib.Path(__file__).resolve().parents[1]
dest=root/'tests/fixtures'
raw=(dest/'audio-r179-ext24.mkv').read_bytes()
if hashlib.sha256(raw).hexdigest()!='18be831d2a45936b9b3488e602295a5705300add38bc6b3ee2b91ab0bb131f45':raise SystemExit('unexpected base synthetic fixture')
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
def wave(bits,valid):
 align=2*(bits//8)
 return struct.pack('<HHIIHHH',65534,2,8000,8000*align,align,bits,22)+struct.pack('<HIIHH8B',valid,3,1,0,16,128,0,0,170,0,56,155,113)
def make(container,valid):
 rng=random.Random(183900+valid);counts=0;track_id=None;expected=bytearray()
 def block(b):
  nonlocal counts
  id,n=vint(b,0)
  if id!=track_id:return b
  h=b[:n+3];payload=b[n+3:]
  if ((h[-1]>>1)&3)!=0 or len(payload)%6:raise ValueError('unexpected laced or partial base audio')
  out=bytearray()
  for i in range(len(payload)//3):
   v=rng.randrange(-(1<<(valid-2)),1<<(valid-2))
   out.extend((v<<(container-valid)).to_bytes(container//8,'little',signed=True))
   expected.extend(struct.pack('<h',v>>(valid-16)))
   counts+=1
  return h+bytes(out)
 out=[]
 for id,v in elems(raw):
  if id!=0x18538067:out.append(eb(id,v));continue
  seg=[]
  for sid,sv in elems(v):
   if sid in (0x114d9b74,0x1c53bb6b,0xec,0xbf):continue
   if sid==0x1654ae6b:
    tracks=[]
    for tid,tv in elems(sv):
     if tid==0xbf:continue
     if tid!=0xae:tracks.append(eb(tid,tv));continue
     es=list(elems(tv));typ=next((int.from_bytes(x,'big') for i,x in es if i==0x83),None)
     if typ!=2:tracks.append(eb(tid,tv));continue
     track_id=next(int.from_bytes(x,'big') for i,x in es if i==0xd7)
     entries=[]
     for i,x in es:
      if i==0xbf:continue
      if i==0x63a2:x=wave(container,valid)
      elif i==0xe1:x=b''.join(eb(j,container.to_bytes(1,'big') if j==0x6264 else y) for j,y in elems(x) if j!=0xbf)
      entries.append(eb(i,x))
     tracks.append(eb(tid,b''.join(entries)))
    seg.append(eb(sid,b''.join(tracks)))
   elif sid==0x1f43b675:
    if track_id is None:raise ValueError('tracks must precede cluster')
    blocks=[]
    for bid,bv in elems(sv):
     if bid==0xbf:continue
     if bid==0xa3:bv=block(bv)
     elif bid==0xa0:bv=b''.join(eb(j,block(y) if j==0xa1 else y) for j,y in elems(bv) if j!=0xbf)
     blocks.append(eb(bid,bv))
    seg.append(eb(sid,b''.join(blocks)))
   else:seg.append(eb(sid,sv))
  out.append(eb(id,b''.join(seg)))
 if counts!=9600:raise ValueError('unexpected base packet inventory')
 (dest/f'audio-r183-{valid}.mkv').write_bytes(b''.join(out))
 (dest/f'audio-r183-{valid}.pcm').write_bytes(expected)
for container,valid in [(24,20),(32,24)]:make(container,valid)
print('Generated two local synthetic valid-bit ACM fixtures using Python only; no media uploaded.')
