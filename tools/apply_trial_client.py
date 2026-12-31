#!/usr/bin/env python3
"""Apply exact reviewed sandbox-only Android client patch, verifying all paths and bytes."""
from pathlib import Path, PurePosixPath
import hashlib, json, subprocess, sys, tempfile, zipfile, stat

base=Path(sys.argv[1]); output=Path(sys.argv[2]); here=Path(__file__).resolve().parent
manifest=json.loads((here/'trial-client-hashes.json').read_text())
expected={
 'app/src/main/java/com/freeview/tv/AccountTransport3865.java',
 'app/src/main/java/com/freeview/tv/MainActivity.java',
 'app/src/main/java/com/freeview/tv/MembershipDisplay3903.java',
 'app/src/main/java/com/freeview/tv/SandboxMembershipPolicy.java',
 'app/src/main/java/com/freeview/tv/SandboxMembershipUi.java',
 'app/src/main/res/values/account_staging.xml',
 'tests/SandboxMembershipPolicyTest.java',
}
assert len(manifest)==len(expected) and {x['path'] for x in manifest}==expected
digest=lambda b:hashlib.sha256(b).hexdigest()
with tempfile.TemporaryDirectory() as td,zipfile.ZipFile(base) as original:
 root=Path(td); names=set(original.namelist());assert original.testzip() is None
 for entry in original.infolist():
  path=PurePosixPath(entry.filename)
  assert not path.is_absolute() and '..' not in path.parts and not stat.S_ISLNK(entry.external_attr>>16)
 assert len(names)==len(original.infolist())
 for item in manifest:
  p=root/item['path'];p.parent.mkdir(parents=True,exist_ok=True)
  if item['before'] is None:assert item['path'] not in names
  else:
   before=original.read(item['path']);assert digest(before)==item['before'],item['path'];p.write_bytes(before)
 subprocess.run(['patch','--batch','--forward','-p1','-i',str(here/'trial-client.patch')],cwd=root,check=True)
 assert {p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()}==expected
 changes={}
 for item in manifest:
  data=(root/item['path']).read_bytes();assert digest(data)==item['after'],item['path'];changes[item['path']]=data
 with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED) as z:
  for entry in original.infolist():z.writestr(entry,changes.pop(entry.filename) if entry.filename in changes else original.read(entry))
  for name,data in sorted(changes.items()):
   info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.create_system=3;info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o100644<<16;z.writestr(info,data)
with zipfile.ZipFile(output) as z:assert z.testzip() is None
print('Verified seven sandbox-only Android paths and output ZIP',digest(output.read_bytes()))
