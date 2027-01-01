"""Apply version identity only to a tested series credits candidate; no release."""
from pathlib import Path
import hashlib,json,sys
root=Path(sys.argv[1]);pins=json.loads(Path(__file__).with_name('version-pins.json').read_text())
h=lambda b:hashlib.sha256(b).hexdigest()
for rel,spec in pins.items():
 p=root/rel;b=p.read_bytes()
 assert h(b)==spec['before'] and b.count(b'510')==spec['count'],rel
 out=b.replace(b'510',b'511');assert h(out)==spec['after'],rel
 p.write_bytes(out)
print('Applied exact Windows 511 package identity to already validated series credits source')
