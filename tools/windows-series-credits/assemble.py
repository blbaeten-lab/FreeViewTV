"""Assemble an isolated exact 510-based series credits source validation; no package or release."""
import hashlib,json,stat,sys,zipfile
from pathlib import Path,PurePosixPath
base,out=map(Path,sys.argv[1:3]);here=Path(__file__).resolve().parent
pins=json.loads((here/'pins.json').read_text(encoding='utf-8'))
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(base.read_bytes())==pins['sourceSHA']
out.mkdir(parents=True,exist_ok=False)
with zipfile.ZipFile(base) as z:
 names=z.namelist();assert len(names)==len(set(names)) and z.testzip() is None
 orig={}
 for f in z.infolist():
  p=PurePosixPath(f.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(f.external_attr>>16)
  if not f.is_dir():orig[f.filename]=sha(z.read(f))
 assert orig['core.py']==pins['baselineCore'] and orig['main.py']==pins['unchangedMain']
 z.extractall(out)
core=(here/'core-normalized.py').read_bytes()
assert sha(core)==pins['normalizedCore'] and b'\r' not in core
crlf=core.replace(b'\n',b'\r\n');assert sha(crlf)==pins['candidateCore']
(out/'core.py').write_bytes(crlf)
for rel,h in pins['new'].items():
 assert rel not in orig
 data=(here/'new'/rel).read_bytes();assert sha(data)==h
 p=out/rel;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
actual={p.relative_to(out).as_posix():sha(p.read_bytes()) for p in out.rglob('*') if p.is_file()}
assert set(actual)==set(orig)|set(pins['new'])
assert all(actual[name]==h for name,h in orig.items() if name!='core.py')
assert actual['core.py']==pins['candidateCore']
print('Verified exact native stable Windows 510 source and series credits-only overlay')
