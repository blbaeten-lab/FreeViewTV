#!/usr/bin/env python3
from pathlib import Path,PurePosixPath
import hashlib,stat,subprocess,sys,zipfile
base,out,archive=map(Path,sys.argv[1:4]);here=Path(__file__).resolve().parent
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())=='d102b1b4ab3563ae409f219820a15689f873c938e7d420547b283ce8295fab78'
assert sha((here/'integration/apply-510.py').read_bytes())=='ff70e586194a7a5588b92e939f05fbce8249a922cae44948f428e54d05f64966'
assert sha((here/'integration/pins.json').read_bytes())=='86aaed4eb9f618a6a80d5f6b1c6d444bd3181a864175ee9d3b38e0a1d77ef5ee'
out.mkdir(parents=True,exist_ok=False)
with zipfile.ZipFile(base) as z:
 names=z.namelist();assert len(names)==len(set(names)) and z.testzip() is None
 for f in z.infolist():
  p=PurePosixPath(f.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(f.external_attr>>16)
 z.extractall(out)
subprocess.run([sys.executable,str(here/'integration/apply-510.py'),str(out)],check=True)
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
 for p in sorted(out.rglob('*')):
  if p.is_file():
   item=zipfile.ZipInfo(p.relative_to(out).as_posix(),(1980,1,1,0,0,0));item.create_system=3;item.external_attr=0o100644<<16;item.compress_type=zipfile.ZIP_DEFLATED
   z.writestr(item,p.read_bytes())
with zipfile.ZipFile(archive) as z:assert z.testzip() is None
print('Exact stable-compatible Windows 510 source:',sha(archive.read_bytes()))
