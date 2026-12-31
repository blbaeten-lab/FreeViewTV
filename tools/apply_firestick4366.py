#!/usr/bin/env python3
"""Apply verified Firestick usability code to exact signed-release source baseline; validation only."""
from pathlib import Path,PurePosixPath
import hashlib,json,os,stat,subprocess,sys,tempfile,zipfile
base,out=map(Path,sys.argv[1:3]);here=Path(__file__).resolve().parent
pins=json.loads((here/'firestick-ui/pins.json').read_text(encoding='utf-8'))
def sha(d):return hashlib.sha256(d).hexdigest()
main='app/src/main/java/com/freeview/tv/MainActivity.java';gradle='app/build.gradle'
changes={}
with zipfile.ZipFile(base) as z:
 names=z.namelist();assert z.testzip() is None and len(names)==len(set(names))
 data=z.read(main);assert sha(data)==pins['main_before']
 patch=here/'firestick-ui/MainActivity.patch';assert sha(patch.read_bytes())==pins['patch_sha256']
 reference=os.environ.get('ELITE_FIRESTICK_REFERENCE_MAIN')
 if reference:
  p=Path(reference);p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
 with tempfile.TemporaryDirectory() as d:
  p=Path(d)/'MainActivity.java';p.write_bytes(data)
  subprocess.run(['patch','--batch','--forward','--fuzz=0',str(p),'-i',str(patch)],check=True)
  changes[main]=p.read_bytes()
 assert sha(changes[main])==pins['main_after']
 g=z.read(gradle);assert sha(g)==pins['gradle_before']
 s=g.decode();assert s.count('versionCode 4365')==1 and s.count("versionName '4365.0'")==1
 changes[gradle]=s.replace('versionCode 4365','versionCode 4366').replace("versionName '4365.0'","versionName '4366.0'").encode()
 assert sha(changes[gradle])==pins['gradle_after']
 for rel,record in pins['files'].items():
  old=z.read(rel) if rel in names else None
  assert (sha(old) if old is not None else None)==record['before'],rel
  data=(here.parent/'overlay'/rel).read_bytes();assert sha(data)==record['after'],rel
  changes[rel]=data
 # The older exact source assertion needs the new live-Spotlight branch.
 parity='tests/PosterOriginParity4365Test.java';record=pins['poster_parity_test']
 assert sha(z.read(parity))==record['before']
 changes[parity]=(here/'firestick-ui/PosterOriginParity4365Test.java').read_bytes()
 assert sha(changes[parity])==record['after']
 expected=set(changes)
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as dest:
  for item in z.infolist():
   p=PurePosixPath(item.filename);assert not p.is_absolute() and '..' not in p.parts and not stat.S_ISLNK(item.external_attr>>16)
   dest.writestr(item,changes.pop(item.filename) if item.filename in changes else z.read(item))
  for rel,data in sorted(changes.items()):
   item=zipfile.ZipInfo(rel,(1980,1,1,0,0,0));item.create_system=3;item.compress_type=zipfile.ZIP_DEFLATED;item.external_attr=0o100644<<16;dest.writestr(item,data)
with zipfile.ZipFile(base) as original,zipfile.ZipFile(out) as candidate:
 assert candidate.testzip() is None
 assert all(original.read(x)==candidate.read(x) for x in original.namelist() if x not in expected)
 for x in ('audio-r183-20.mkv','audio-r183-24.mkv','audio-r183-20.pcm','audio-r183-24.pcm'):assert not any(n.endswith('/'+x) for n in candidate.namelist())
print('4366 validation only. Stable 4365 unaffected, exact 42 code-file changes and version, source SHA',sha(out.read_bytes()))
