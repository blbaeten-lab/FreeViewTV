"""Apply narrow pinned code-only overlay to reconstructed exact 511 and stage existing native test fixtures."""
import sys,json,hashlib,zipfile
from pathlib import Path
root=Path(sys.argv[1]); old=Path(sys.argv[2]); here=Path(__file__).resolve().parent
sha=lambda b:hashlib.sha256(b).hexdigest()
assert sha(old.read_bytes())=='95536d9c6017168b68db926e5317adf111681b42ef4d7240f89d47d9bbf984fd'
assert sha((root/'core.py').read_bytes())=='86bf8402d19acf25ee67062b6f5141ff840b9f45ec0a7264b5166c5320de5ed8'
assert sha((root/'main.py').read_bytes())=='a8756f2afb4208b7b5a6dd0acba3d0844740d446f8340f66a685e8b0b719fe55'
assert sha((root/'update_policy.py').read_bytes())=='ae9f1fe6711b9ef60951d69d9679a5b25db22e38b871074e567509d5db4f5ba6'
pins=json.loads((here/'pins.json').read_text(encoding='utf-8'))
before={p.relative_to(root).as_posix():sha(p.read_bytes()) for p in root.rglob('*') if p.is_file()}
updates={}
with zipfile.ZipFile(old) as z:
 for n,p in pins['files'].items():
  assert before.get(n)==p['before'],n
  # Source is exact historical 508 member where available, no dependence on Git EOL.
  if n!='build_windows.py':
   data=z.read(n)
  else:
   data=(here/'overlay'/n).read_bytes().replace(b'\r\n',b'\n')
  assert sha(data)==p['after'],n
  updates[n]=data
 for n,h in pins['native_fixtures_from_exact508_source_only'].items():
  assert n not in before,n
  data=z.read(n);assert sha(data)==h,n; updates[n]=data
for n,b in updates.items():
 p=root/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
after={p.relative_to(root).as_posix():sha(p.read_bytes()) for p in root.rglob('*') if p.is_file()}
assert after=={**before,**{n:sha(b) for n,b in updates.items()}}
print('Exact Windows511 provenance and scope verified; independent previous portable runtime policy staged for private validation.')
