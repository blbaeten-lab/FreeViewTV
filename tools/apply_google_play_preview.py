#!/usr/bin/env python3
"""Add only unconnected synthetic Google purchase review adapter and its tests."""
from pathlib import Path,PurePosixPath
import hashlib,stat,sys,zipfile,json
base,out=map(Path,sys.argv[1:]);here=Path(__file__).resolve().parent/'google-play-preview'
pins=json.loads((here/'pins.json').read_text())
assert set(pins)=={'licensing-server/google-play-purchase-preview.mjs','licensing-server/google-play-purchase-preview.test.mjs'}
def sha(d):return hashlib.sha256(d).hexdigest()
changes={}
for path,digest in pins.items():
 data=(here/Path(path).name).read_bytes();assert sha(data)==digest;changes[path]=data
with zipfile.ZipFile(base) as src,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as dest:
 assert src.testzip() is None
 names=src.namelist();assert len(names)==len(set(names)) and not set(names)&set(pins)
 for e in src.infolist():
  p=PurePosixPath(e.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(e.external_attr>>16)
  dest.writestr(e,src.read(e))
 for path,data in sorted(changes.items()):
  e=zipfile.ZipInfo(path,(1980,1,1,0,0,0));e.create_system=3;e.compress_type=zipfile.ZIP_DEFLATED;e.external_attr=0o100644<<16;dest.writestr(e,data)
with zipfile.ZipFile(base) as a,zipfile.ZipFile(out) as b:
 assert b.testzip() is None and set(b.namelist())-set(a.namelist())==set(pins)
 assert all(a.read(x)==b.read(x) for x in a.namelist())
print('Exact two test-only Google purchase review files added; all prior source bytes unchanged; SHA',sha(out.read_bytes()))
