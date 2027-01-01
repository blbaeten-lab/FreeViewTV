#!/usr/bin/env python3
"""Isolated iPhone proof based on the exact successful 377 artifact, no signing."""
from pathlib import Path,PurePosixPath
import hashlib,json,stat,subprocess,sys,zipfile
base,out,bundle=map(Path,sys.argv[1:4]);here=Path(__file__).resolve().parent
pins=json.loads((here/'pins.json').read_text())
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())==pins['sourceSHA']
assert sha((here/'Main.patch').read_bytes())==pins['patchSHA']
out.mkdir(parents=True,exist_ok=False)
with zipfile.ZipFile(base) as z:
 names=z.namelist(); assert len(names)==len(set(names)) and z.testzip() is None
 originals={}
 for f in z.infolist():
  p=PurePosixPath(f.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(f.external_attr>>16)
  if not f.is_dir(): originals[f.filename]=sha(z.read(f))
 for rel,h in pins['baseline'].items():assert originals[rel]==h,rel
 assert originals['project.yml']==pins['projectYmlUnchangedSHA']
 z.extractall(out)
subprocess.run(['patch','-t','-N','-F','0','-p1','-i',str(here/'Main.patch')],cwd=out,check=True)
for rel,digest in pins['overlay'].items():
 p=out/rel
 if rel not in pins['baseline']:
  assert rel not in originals,rel
  data=(here/'new'/rel).read_bytes()
  assert sha(data)==digest,rel
  p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
 assert sha(p.read_bytes())==digest,rel
actual={p.relative_to(out).as_posix():sha(p.read_bytes()) for p in out.rglob('*') if p.is_file()}
assert set(actual)==set(originals)|set(pins['overlay'])
assert all(actual[n]==h for n,h in originals.items() if n not in pins['overlay'])
assert actual['project.yml']==pins['projectYmlUnchangedSHA']
with zipfile.ZipFile(bundle,'w',zipfile.ZIP_DEFLATED) as z:
 for rel in sorted(actual):
  p=zipfile.ZipInfo(rel,(1980,1,1,0,0,0));p.create_system=3;p.external_attr=0o100644<<16;p.compress_type=zipfile.ZIP_DEFLATED
  z.writestr(p,(out/rel).read_bytes())
with zipfile.ZipFile(bundle) as z:assert z.testzip() is None
print('Exact 377 native updater/credits private validation source',sha(bundle.read_bytes()))
