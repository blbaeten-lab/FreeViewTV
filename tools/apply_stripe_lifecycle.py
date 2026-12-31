#!/usr/bin/env python3
"""Apply the two exact reviewed test-only Checkout lifecycle files."""
from pathlib import Path,PurePosixPath
import hashlib,stat,sys,zipfile
base,out=map(Path,sys.argv[1:]);here=Path(__file__).resolve().parent/'stripe-lifecycle'
old='4be2668889b606bde2cd0158354d3736300055d332f8c8f3bd2b5466aecc093c'
pins={'stripe-financial-preview.mjs':'9d83e0fff4a72745c75170ab05fc213d1c065d075abad97a8d02c4da8ed8bc30','stripe-checkout-lifecycle.test.mjs':'8634c3df12b4338eed100e47471a8aee29803dfda85fbfb08e6a6aa651bc78d7'}
def sha(data):return hashlib.sha256(data).hexdigest()
data={f:(here/f).read_bytes() for f in pins}
assert all(sha(data[k])==v for k,v in pins.items())
with zipfile.ZipFile(base) as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as o:
 assert z.testzip() is None and len(z.namelist())==len(set(z.namelist()))
 original='licensing-server/stripe-financial-preview.mjs'
 added='licensing-server/stripe-checkout-lifecycle.test.mjs'
 assert sha(z.read(original))==old and added not in z.namelist()
 for e in z.infolist():
  p=PurePosixPath(e.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(e.external_attr>>16)
  o.writestr(e,data['stripe-financial-preview.mjs'] if e.filename==original else z.read(e))
 e=zipfile.ZipInfo(added,(1980,1,1,0,0,0));e.create_system=3;e.compress_type=zipfile.ZIP_DEFLATED;e.external_attr=0o100644<<16
 o.writestr(e,data['stripe-checkout-lifecycle.test.mjs'])
with zipfile.ZipFile(out) as z:assert z.testzip() is None
print('Verified two test-only lifecycle files; source ZIP SHA256',sha(out.read_bytes()))
