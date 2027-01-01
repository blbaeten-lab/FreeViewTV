"""Stage only already native-verified movie credits and 510 version labels onto exact stable505."""
from pathlib import Path
import hashlib,json,sys
base=Path(sys.argv[1]);here=Path(__file__).resolve().parent.parent/'verified509'
sha=lambda b:hashlib.sha256(b).hexdigest()
pins={
 'core.py':'8b21ce87a346a8be599e0a0be7cfb42ced70d13312ead5144489381bac687908',
 'main.py':'a8756f2afb4208b7b5a6dd0acba3d0844740d446f8340f66a685e8b0b719fe55',
 'update_policy.py':'f5c202972c3db4f4fed105e5e23f03fd7495dc68847777a4ab6f23b39f46ce52',
 'Install.ps1':'7dfdffcbe152e6646fb1271200fa0cfe0bef3de2a048dd7121044fd91d526a37',
 'Uninstall.ps1':'da5d18c5dd59283e48fbb5d4475dc86e816ae6b7fd2fde7d09311521394feeb7',
 'Build-And-Publish.cmd':'f92c5a9242f4e2ca74e228c2446a43a5cd2f3bff44ed63c291617b4847e9a799',
 'tests/test_release_candidate441.py':'a73481d3d0cfc3c22c015146c979fb4201326819f2e75099fce09689bdec4ee0'}
before={p.relative_to(base).as_posix():sha(p.read_bytes()) for p in base.rglob('*') if p.is_file() and '__pycache__' not in p.parts}
for n,h in pins.items():assert before[n]==h,n
old=(base/'core.py').read_bytes();assert sha(old.replace(b'\r\n',b'\n'))=='0177c5fb8e3247a44298b031ebc2b3a7b3c8c0123aaeb74166e58de2afc72ee0'
new=(here/'core.py').read_bytes().replace(b'\r\n',b'\n');assert sha(new)=='0af1a9479f6bdc8fe499dcd67908da807934ecf37428417b3f764796a1004ef2'
# Native 505 core matches previous 509 source after EOL normalization, so the exact already-reviewed code is safe to transplant. Keep original CRLF style.
(base/'core.py').write_bytes(new.replace(b'\n',b'\r\n'))
for n,h in {'tests/credits_ui_probe509.py':'9682b8766c18d2cb48c81a02e7e729b3c8ca80eba3a1215a9fc77c9bf2553adf','tests/test_movie_credits509.py':'991b28bb510df8efd6de90273f1eabfd31457c0cb3a765a6593b1134ad8f719b'}.items():
 b=(here/n).read_bytes().replace(b'\r\n',b'\n');assert sha(b)==h and not (base/n).exists()
 (base/n).write_bytes(b)
def change(n, pairs):
 p=base/n;b=p.read_bytes()
 for a,z,count in pairs:
  a=a.encode();z=z.encode();assert b.count(a)==count,(n,a,b.count(a));b=b.replace(a,z)
 p.write_bytes(b)
change('update_policy.py',[('CURRENT=505','CURRENT=510',1)])
change('Install.ps1',[('EliteVision505','EliteVision510',4),("Join-Path $base '505'","Join-Path $base '510'",1),('-gt 505','-gt 510',1)])
change('Uninstall.ps1',[('EliteVision505','EliteVision510',1),("Programs\\EliteVision\\505","Programs\\EliteVision\\510",1)])
change('Build-And-Publish.cmd',[('Windows 505 to','Windows 510 to',1)])
change('tests/test_release_candidate441.py',[('self.assertEqual(CURRENT,505)','self.assertEqual(CURRENT,510)',1)])
# Scope is exact. No new APK, binary, media, website, updater manifest or provider config.
after={p.relative_to(base).as_posix():sha(p.read_bytes()) for p in base.rglob('*') if p.is_file() and '__pycache__' not in p.parts}
changed={n for n in after if before.get(n)!=after[n]}
assert changed=={'core.py','update_policy.py','Install.ps1','Uninstall.ps1','Build-And-Publish.cmd','tests/test_release_candidate441.py','tests/credits_ui_probe509.py','tests/test_movie_credits509.py'},changed
assert set(before)<=set(after) and after['main.py']==before['main.py']
result={n:{'before':before.get(n),'after':after[n]} for n in sorted(changed)}
assert result==json.loads(Path(__file__).with_name('pins.json').read_text(encoding='utf-8')),'Exact output pin mismatch'
print(json.dumps(result,indent=2))
