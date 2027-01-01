"""Apply only the validated Android 4368 source plus a code-only explicit M3U credit change."""
import hashlib,json,sys,subprocess
from pathlib import Path
out,base,prior=map(Path,sys.argv[1:4]);h=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
here=Path(__file__).resolve().parent;pins=json.loads((here/'pins.json').read_text())
assert h(base)==pins['baseSourceSHA']
subprocess.run([sys.executable,str(prior),str(base),str(out)],check=True)
orig={p.relative_to(out).as_posix():h(p) for p in out.rglob('*') if p.is_file()}
for name,digest in pins['baseline'].items():assert orig[name]==digest,name
assert orig['app/build.gradle']==pins['unchangedGradle']
assert h(here/'Main.patch')==pins['overlaySHA']
subprocess.run(['patch','-t','-N','-F','0','-p1','-i',str(here/'Main.patch')],cwd=out,check=True)
for name,digest in pins['new'].items():
 assert name not in orig
 p=out/name;d=here/'new'/name;assert h(d)==digest;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(d.read_bytes())
actual={p.relative_to(out).as_posix():h(p) for p in out.rglob('*') if p.is_file()}
assert set(actual)==set(orig)|set(pins['new'])
assert all(actual[name]==digest for name,digest in orig.items() if name not in pins['after'])
assert all(actual[name]==digest for name,digest in pins['after'].items())
print('Verified exact 4368 source, only three existing code files and one new source test changed. No version bump.')
