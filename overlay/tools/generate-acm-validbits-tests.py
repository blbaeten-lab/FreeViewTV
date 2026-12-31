#!/usr/bin/env python3
"""Generate local non-musical, synthetic valid-bit PCM test fixtures.
No network or fetched media. Files are local regression inputs, not artifacts.
"""
import pathlib,random,subprocess,sys,tempfile,shutil
root=pathlib.Path(__file__).resolve().parents[1]
dest=root/'tests/fixtures'
ff=shutil.which('ffmpeg')
if not ff:raise SystemExit('ffmpeg is required to generate local synthetic ACM valid-bit fixtures')
def run(*args):subprocess.run([ff,'-v','error','-y',*map(str,args)],check=True)
with tempfile.TemporaryDirectory() as d:
 work=pathlib.Path(d)
 for container,valid in [(24,20),(32,24)]:
  rng=random.Random(183000+valid)
  b=bytearray()
  # Deterministic independent test samples; deliberately not a melody/music work.
  for i in range(4800):
   for _ in range(2):
    v=rng.randrange(-(1<<(valid-2)),1<<(valid-2))<<(container-valid)
    b.extend(v.to_bytes(container//8,'little',signed=True))
  raw=work/'source.raw';raw.write_bytes(b)
  base=work/'base.mkv'
  run('-f','lavfi','-i','testsrc2=size=32x32:rate=5','-f',f's{container}le','-ar',8000,'-ac',2,'-i',raw,'-t','0.6','-c:v','mjpeg','-threads:v',1,'-c:a','copy',base)
  run('-i',base,'-map','0:a:0','-c:a','pcm_s16le','-f','s16le',dest/f'audio-r183-{valid}.pcm')
  subprocess.run([sys.executable,str(root/'tools/wrap-synthetic-acm-r183.py'),'ext',str(base),str(dest/f'audio-r183-{valid}.mkv'),str(container),'2','1','1',str(valid)],check=True)
print('Generated two local synthetic valid-bit ACM fixtures; no external media or publication.')
