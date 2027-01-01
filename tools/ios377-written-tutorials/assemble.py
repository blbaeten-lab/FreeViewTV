#!/usr/bin/env python3
"""Validate exact tutorial-only iPhone candidate, no signing or publishing."""
from pathlib import Path,PurePosixPath
import hashlib,json,stat,subprocess,sys,zipfile
base,out,bundle=map(Path,sys.argv[1:4]);here=Path(__file__).resolve().parent
pins=json.loads((here/'pins.json').read_text())
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())==pins['sourceSHA']
assert sha((here/'Main.patch').read_bytes())==pins['patchSHA']
out.mkdir(parents=True,exist_ok=False)
with zipfile.ZipFile(base) as z:
 names=z.namelist();assert len(names)==len(set(names)) and z.testzip() is None
 orig={}
 for f in z.infolist():
  p=PurePosixPath(f.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(f.external_attr>>16)
  if not f.is_dir():orig[f.filename]=sha(z.read(f))
 for rel,h in pins['baseline'].items():assert orig[rel]==h,rel
 assert orig['project.yml']==pins['unchangedProjectYml']
 assert orig['FreeViewElite/FreeViewElite.swift']==pins['unchangedNativeSwift']
 assert orig['FreeViewElite/NativeUpdatePolicy378.swift']==pins['unchangedNativePolicy']
 z.extractall(out)
subprocess.run(['patch','-t','-N','-F','0','-p1','-i',str(here/'Main.patch')],cwd=out,check=True)
for rel,digest in pins['overlay'].items():
 p=out/rel
 if rel not in pins['baseline']:
  assert rel not in orig
  data=(here/'new'/rel).read_bytes();assert sha(data)==digest,rel
  p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
 assert sha(p.read_bytes())==digest,rel
actual={p.relative_to(out).as_posix():sha(p.read_bytes()) for p in out.rglob('*') if p.is_file()}
assert set(actual)==set(orig)|set(pins['overlay'])
assert all(actual[n]==h for n,h in orig.items() if n not in pins['overlay'])
# Exact prior JS and CSS untouched prefix, as documented; all native and project bytes retained.
with zipfile.ZipFile(base) as z:
 for rel in ['FreeViewElite/Web/app268.js','FreeViewElite/Web/style.css']:
  assert (out/rel).read_bytes().startswith(z.read(rel))
with zipfile.ZipFile(bundle,'w',zipfile.ZIP_DEFLATED) as z:
 for rel in sorted(actual):
  item=zipfile.ZipInfo(rel,(1980,1,1,0,0,0));item.create_system=3;item.external_attr=0o100644<<16;item.compress_type=zipfile.ZIP_DEFLATED
  z.writestr(item,(out/rel).read_bytes())
with zipfile.ZipFile(bundle) as z:assert z.testzip() is None
print('Exact iPhone 377 written tutorial candidate source',sha(bundle.read_bytes()))
