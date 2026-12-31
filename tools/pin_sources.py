from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[1]
files=[p for a in ('include','src','tests','swift','tools','modules','.github') for p in (root/a).rglob('*') if p.is_file() and '__pycache__' not in p.parts]+[root/'module-expectations.json',root/'elite_original_engine.def',root/'README-PRIVATE-VALIDATION.md']
(root/'source-pins.json').write_text(json.dumps({str(p.relative_to(root)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)},indent=2)+'\n')
