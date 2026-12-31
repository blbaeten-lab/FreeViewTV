"""Modify only secondary pred_weight_table entries in original synthetic B clips.
Header positions from exact trace, preserve all CABAC payload and byte alignment."""
import re,sys
from pathlib import Path
def rbsp(n):
 o=bytearray();z=0
 for b in n[2:]:
  if z>=2 and b==3:z=0;continue
  o.append(b);z=z+1 if b==0 else 0
 return bytes(o)
def ebsp(h,b):
 o=bytearray(h);z=0
 for v in b:
  if z>=2 and v<=3:o.append(3);z=0
  o.append(v);z=z+1 if v==0 else 0
 return bytes(o)
def bits(b):return ''.join(f'{x:08b}' for x in b)
def bytes8(s):
 assert len(s)%8==0
 return bytes(int(s[i:i+8],2) for i in range(0,len(s),8))
def ue(n):
 b=bin(n+1)[2:];return '0'*(len(b)-1)+b
def se(n):return ue(2*n-1 if n>0 else -2*n)
class Reader:
 def __init__(self,b):self.b=b;self.p=0
 def bit(self):v=int(self.b[self.p]);self.p+=1;return v
 def ue(self):
  n=0
  while self.bit()==0:n+=1
  v=int(self.b[self.p:self.p+n],2) if n else 0;self.p+=n;return (1<<n)-1+v
 def se(self):
  v=self.ue();return (v+1)//2 if v%2 else -(v//2)
def parse_list(r,n):
 l=[r.bit() for _ in range(n)];c=[r.bit() for _ in range(n)];a=[]
 for x,y in zip(l,c):
  a.append((x,y,[r.se(),r.se()] if x else [],[r.se(),r.se(),r.se(),r.se()] if y else []))
 return a
def encode_list(a):
 return ''.join(str(x[0]) for x in a)+''.join(str(x[1]) for x in a)+''.join(''.join(se(v) for v in x[2]+x[3]) for x in a)
source,dest,trace=sys.argv[1:]
s=Path(trace).read_text();positions=[tuple(map(int,x)) for x in re.findall(r'WT (\d+) (\d+) (\d+) (\d+) (\d+) (\d+)',s)]
align=dict((int(p),int(a)) for p,a in re.findall(r'ALIGN (\d+) (\d+)',s))
ns=re.split(rb'\x00\x00\x00?\x01',Path(source).read_bytes())[1:];out=[];i=0
for n in ns:
 t=(n[0]>>1)&63
 if t in (0,1):
  poc,stype,c0,c1,start,end=positions[i];i+=1
  if stype==0 and (c0>1 or c1>1):
   raw=bits(rbsp(n));a=align[poc];old=(a+8)//8*8;assert raw[a]=='1'
   r=Reader(raw[start:end]);l=r.ue();c=r.se();l0=parse_list(r,c0);l1=parse_list(r,c1);assert r.p==end-start
   # Known original synthetic material, all chosen secondary refs now nonidentity.
   for j in range(1,c0):l0[j]=(1,1,[3,5],[2,4,-2,3])
   for j in range(1,c1):l1[j]=(1,1,[-4,7],[-3,4,2,-2])
   table=ue(l)+se(c)+encode_list(l0)+encode_list(l1)
   hdr=raw[:start]+table+raw[end:a]+'1';hdr+='0'*((-len(hdr))%8)
   n=ebsp(n[:2],bytes8(hdr+raw[old:]))
 out.append(b'\x00\x00\x00\x01'+n)
assert i==len(positions)
Path(dest).write_bytes(b''.join(out))
