"""Add exact offline membership preview to already verified private attribution source."""
from pathlib import Path
import hashlib,json,shutil,sys
here=Path(__file__).resolve().parent;root=Path(sys.argv[1]);inv=lambda d:{f.relative_to(d).as_posix():hashlib.sha256(f.read_bytes()).hexdigest() for f in sorted(d.rglob('*')) if f.is_file()}
old=json.loads((here/'attribution-member-sha.json').read_text());assert inv(root)==old,'Exact privately assembled attribution source mismatch'
f=root/'FreeViewElite/Web/index.html';s=f.read_text()
marker='<section id="sportsSection286">';assert s.count(marker)==1;s=s.replace(marker,(here/'membership-panel.html').read_text()+marker,1)
needle='<script defer="" src="sync.js?v=377"></script>';assert s.count(needle)==1;s=s.replace(needle,needle+'<script defer="" src="membership-preview377.js"></script>',1)
f.write_text(s);shutil.copyfile(here/'membership-preview377.js',root/'FreeViewElite/Web/membership-preview377.js');shutil.copyfile(here/'membership-preview377.test.cjs',root/'tests/membership-preview377.test.cjs')
expected=json.loads((here/'expected-combined-source-members.json').read_text())
assert inv(root)==expected and [k for k in old if old[k]!=expected[k]]==['FreeViewElite/Web/index.html']
assert set(expected)-set(old)=={'FreeViewElite/Web/membership-preview377.js','tests/membership-preview377.test.cjs'}
print('Combined exact member inventory; original attribution resources unchanged; only Settings+script insertion and isolated preview/test')
