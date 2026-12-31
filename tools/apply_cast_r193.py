#!/usr/bin/env python3
"""Experimental R193 cast validation; exact stable 4367 and R192 remain untouched."""
from pathlib import Path,PurePosixPath
import hashlib,json,stat,subprocess,sys,tempfile,zipfile
base,out=map(Path,sys.argv[1:3]);here=Path(__file__).resolve().parent
pins=json.loads((here/'cast-ui/pins.json').read_text(encoding='utf-8'))
def sha(d):return hashlib.sha256(d).hexdigest()
assert sha(base.read_bytes())==pins['sourceZip']
main='app/src/main/java/com/freeview/tv/MainActivity.java'
changes={}
with zipfile.ZipFile(base) as z:
 names=z.namelist();assert z.testzip() is None and len(names)==len(set(names))
 data=z.read(main);assert sha(data)==pins['mainBaseline']
 patch=here/'cast-ui/MainActivity.patch';assert sha(patch.read_bytes())==pins['patch']
 with tempfile.TemporaryDirectory() as d:
  p=Path(d)/'MainActivity.java';p.write_bytes(data)
  subprocess.run(['patch','--batch','--forward','--fuzz=0',str(p),'-i',str(patch)],check=True)
  changes[main]=p.read_bytes()
 assert sha(changes[main])==pins['overlay'][main]
 for rel,digest in pins['overlay'].items():
  if rel==main:continue
  assert rel not in names,rel
  data=(here.parent/'overlay'/rel).read_bytes();assert sha(data)==digest,rel
  changes[rel]=data
 expected=set(changes)
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as dest:
  for item in z.infolist():
   p=PurePosixPath(item.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(item.external_attr>>16)
   dest.writestr(item,changes.pop(item.filename) if item.filename in changes else z.read(item))
  for rel,data in sorted(changes.items()):
   item=zipfile.ZipInfo(rel,(1980,1,1,0,0,0));item.create_system=3;item.compress_type=zipfile.ZIP_DEFLATED;item.external_attr=0o100644<<16;dest.writestr(item,data)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
 assert b.testzip() is None and all(a.read(n)==b.read(n) for n in a.namelist() if n not in expected)
print('Exact R193 experimental movie credits validation source only, SHA',sha(out.read_bytes()))
