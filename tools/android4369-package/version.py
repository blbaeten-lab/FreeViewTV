"""Set package identity for exact validated consolidated Android source only."""
from pathlib import Path
import hashlib,json,sys
root=Path(sys.argv[1]);p=root/'app/build.gradle';pins=json.loads(Path(__file__).with_name('pins.json').read_text())
b=p.read_bytes();h=lambda d:hashlib.sha256(d).hexdigest()
assert h(b)==pins['before'] and b.count(b'versionCode 4368')==1 and b.count(b"versionName '4368.0'")==1
out=b.replace(b'versionCode 4368',b'versionCode 4369').replace(b"versionName '4368.0'",b"versionName '4369.0'")
assert h(out)==pins['after'];p.write_bytes(out)
