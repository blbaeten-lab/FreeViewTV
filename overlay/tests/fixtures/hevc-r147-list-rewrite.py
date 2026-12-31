"""Modify only actual original synthetic slice reference-list syntax, preserving CABAC payload."""
from pathlib import Path
import re,sys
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
def pack(s):assert len(s)%8==0;return bytes(int(s[i:i+8],2) for i in range(0,len(s),8))
src,dst,trace,mode=sys.argv[1:];t=Path(trace).read_text()
pflag={int(x)-16 for x in re.findall(r'\]\s+(\d+)\s+lists_modification_present_flag\s+0 = 0',t)};assert len(pflag)==1;pflag=pflag.pop()
defaults=[set(map(int,re.findall(r'num_ref_idx_l'+str(i)+r'_default_active_minus1\s+[01]+\s+= (\d+)',t))) for i in (0,1)];assert all(len(x)==1 for x in defaults);defaults=[x.pop()+1 for x in defaults]
headers=[]
def field(s,name):
 m=re.search(r'\]\s+(\d+)\s+'+name+r'\s+([01]+)\s+= (\d+)',s)
 return None if m is None else (int(m[1])-16,m[2],int(m[3]))
for part in t.split('Slice Segment Header')[1:]:
 st=field(part,'slice_type');align=field(part,'alignment_bit_equal_to_one');assert st and align
 if st[2]==2:headers.append(None);continue
 total=len(re.findall(r'used_by_curr_pic_s[01]_flag\[\d+\]\s+1 = 1',part));flag=field(part,'num_ref_idx_active_override_flag');assert flag
 pos=flag[0]+len(flag[1]);c0,c1=defaults[0],defaults[1]
 if flag[2]:
  a=field(part,'num_ref_idx_l0_active_minus1');c0=a[2]+1;pos=a[0]+len(a[1])
  if st[2]==0:
   b=field(part,'num_ref_idx_l1_active_minus1');c1=b[2]+1;pos=b[0]+len(b[1])
 headers.append((st[2],total,pos,c0,c1,align[0]))
assert len(headers)==9
ns=re.split(rb'\x00\x00\x00?\x01',Path(src).read_bytes())[1:];out=[];j=0;mods=0
for n in ns:
 typ=(n[0]>>1)&63
 if typ==34:
  raw=bits(rbsp(n));assert raw[pflag]=='0';n=ebsp(n[:2],pack(raw[:pflag]+'1'+raw[pflag+1:]))
 elif typ in (0,1,19,20):
  h=headers[j];j+=1
  if h is not None:
   st,total,pos,c0,c1,align=h
   if total>1:
    if st==0:
     width=(total-1).bit_length()
     vals=lambda count: [((i+1)%total if mode=='rotate' else total-1) for i in range(count)]
     added='1'+''.join(f'{x:0{width}b}' for x in vals(c0))+'1'+''.join(f'{x:0{width}b}' for x in vals(c1));mods+=1
    else:added='0'
    raw=bits(rbsp(n));assert raw[align]=='1'
    old=(align+8)//8*8;hdr=raw[:pos]+added+raw[pos:align]+'1';hdr+='0'*((-len(hdr))%8)
    n=ebsp(n[:2],pack(hdr+raw[old:]))
 out.append(b'\x00\x00\x00\x01'+n)
assert j==9 and mods==5,(j,mods)
Path(dst).write_bytes(b''.join(out));print('modified both B lists in',mods,'pictures',dst)
