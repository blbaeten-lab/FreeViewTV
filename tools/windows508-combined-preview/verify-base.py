from pathlib import Path
import json,hashlib,sys,subprocess
here=Path(__file__).resolve().parent;root=Path(sys.argv[1]);d=json.loads((here/'attribution-base-pins.json').read_text(encoding='utf-8'))
for n,h in d['files'].items():
 if len(sys.argv)>2:
  # Use Git object bytes, not potentially CRLF-converted Windows working-tree bytes.
  raw=subprocess.check_output(['git','show','HEAD:'+n],cwd=root)
  assert hashlib.sha256(raw).hexdigest()==h,'attribution base git object pin mismatch '+n
  f=Path(sys.argv[2])/n;f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(raw)
 else:
  f=root/n
  assert f.is_file() and hashlib.sha256(f.read_bytes()).hexdigest()==h,'attribution base pin mismatch '+n
print('Exact attribution base code/recipe pins verified')
