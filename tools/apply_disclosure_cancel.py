#!/usr/bin/env python3
from pathlib import Path,PurePosixPath
import hashlib,stat,subprocess,sys,tempfile,zipfile
base,out=map(Path,sys.argv[1:]);here=Path(__file__).resolve().parent
rows=[line.split('\t') for line in (here/'disclosure-cancel-pins.tsv').read_text(encoding='utf-8').splitlines()]
expected={'licensing-server/trial-catalog.mjs','licensing-server/trial-consent-management.test.mjs','app/src/main/java/com/freeview/tv/SandboxMembershipUi.java','app/src/main/java/com/freeview/tv/SandboxMembershipPolicy.java','tests/SandboxMembershipPolicyTest.java'}
assert len(rows)==len(expected) and {r[0] for r in rows}==expected
def sha(data):return hashlib.sha256(data).hexdigest()
with tempfile.TemporaryDirectory() as d,zipfile.ZipFile(base) as z:
 root=Path(d);names=set(z.namelist());assert z.testzip() is None and len(names)==len(z.namelist())
 for e in z.infolist():
  p=PurePosixPath(e.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(e.external_attr>>16)
 for path,b,a in rows:
  f=root/path;f.parent.mkdir(parents=True,exist_ok=True)
  if b=='NEW':assert path not in names
  else:
   data=z.read(path);assert sha(data)==b,path;f.write_bytes(data)
 subprocess.run(['patch','--batch','--forward','-p1','-i',str(here/'disclosure-cancel.patch')],cwd=root,check=True)
 assert {p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()}==expected
 changes={}
 for path,b,a in rows:
  data=(root/path).read_bytes();assert sha(data)==a,path;changes[path]=data
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as o:
  for e in z.infolist():o.writestr(e,changes.pop(e.filename) if e.filename in changes else z.read(e))
  for path,data in sorted(changes.items()):
   e=zipfile.ZipInfo(path,(1980,1,1,0,0,0));e.create_system=3;e.compress_type=zipfile.ZIP_DEFLATED;e.external_attr=0o100644<<16;o.writestr(e,data)
with zipfile.ZipFile(out) as z:assert z.testzip() is None
print('Exact five test-only disclosure/cancel paths verified; source ZIP',sha(out.read_bytes()))
