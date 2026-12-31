#!/usr/bin/env python3
"""Apply exact reviewed optional Stripe test-only server and Android patch, verifying all paths and bytes."""
from pathlib import Path, PurePosixPath
import hashlib, json, subprocess, sys, tempfile, zipfile, stat

base=Path(sys.argv[1]); output=Path(sys.argv[2]); here=Path(__file__).resolve().parent
manifest=json.loads((here/'stripe-binding-fence-hashes.json').read_text())
expected={'licensing-server/stripe-sandbox.test.mjs', 'licensing-server/staging.mjs', 'licensing-server/stripe-reconciliation-preview.mjs', 'licensing-server/stripe-reconciliation-fence.mjs', 'licensing-server/stripe-binding-fence.test.mjs', 'licensing-server/sqlite-store.mjs', 'licensing-server/checkout.mjs', 'licensing-server/stripe-session-binding.mjs', 'licensing-server/stripe-sandbox.mjs'}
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
 subprocess.run(['patch','--batch','--forward','-p1','-i',str(here/'stripe-binding-fence.patch')],cwd=root,check=True)
 assert {p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()}==expected
 changes={}
 for item in manifest:
  data=(root/item['path']).read_bytes();assert digest(data)==item['after'],item['path'];changes[item['path']]=data
 with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED) as z:
  for entry in original.infolist():z.writestr(entry,changes.pop(entry.filename) if entry.filename in changes else original.read(entry))
  for name,data in sorted(changes.items()):
   info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.create_system=3;info.compress_type=zipfile.ZIP_DEFLATED;info.external_attr=0o100644<<16;z.writestr(info,data)
with zipfile.ZipFile(output) as z:assert z.testzip() is None
print('Verified nine optional Stripe durable-binding sandbox paths and output ZIP',digest(output.read_bytes()))
