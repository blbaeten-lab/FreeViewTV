"""Change only PPS list flag and P-slice list header in original synthetic HEVC.
Keep original CABAC data, produce independent decoded output. Original header bit
positions were independently traced from valid unmodified R117 variant2 clips.
"""
import re,sys
from pathlib import Path
def rbsp(n):
 out=bytearray();z=0
 for b in n[2:]:
  if z>=2 and b==3:z=0;continue
  out.append(b);z=z+1 if b==0 else 0
 return bytes(out)
def ebsp(h,b):
 out=bytearray(h);z=0
 for v in b:
  if z>=2 and v<=3:out.append(3);z=0
  out.append(v);z=z+1 if v==0 else 0
 return bytes(out)
def bits(b):return ''.join(f'{x:08b}' for x in b)
def bytes8(s):
 assert len(s)%8==0
 return bytes(int(s[i:i+8],2) for i in range(0,len(s),8))
src,dest,mode=sys.argv[1:]
ns=re.split(rb'\x00\x00\x00?\x01',Path(src).read_bytes())[1:];out=[];poc=0
for n in ns:
 t=(n[0]>>1)&63
 if t==34:
  raw=bits(rbsp(n));assert raw[28]=='0';n=ebsp(n[:2],bytes8(raw[:28]+'1'+raw[29:]))
 elif t in (0,1):
  poc+=1
  if poc>=2:
   raw=bits(rbsp(n));assert raw[34:40]=='100000'
   # explicit [1,0] swap or [0,0] repeated ref; ref count remains 2.
   inserted='110' if mode=='swap' else '100'
   hdr=raw[:26]+inserted+raw[26:34]+'1'
   hdr+='0'*((-len(hdr))%8)
   n=ebsp(n[:2],bytes8(hdr+raw[40:]))
 out.append(b'\x00\x00\x00\x01'+n)
assert poc==5
Path(dest).write_bytes(b''.join(out))
