"""Reconstruct exact inspected iOS377 privately and insert strictly local preview."""
from pathlib import Path,PurePosixPath
import hashlib,json,shutil,subprocess,sys
here=Path(__file__).resolve().parent
work=Path(sys.argv[1]).resolve();target=Path(sys.argv[2]).resolve()
assert not work.exists() and not target.exists()
work.mkdir(parents=True)
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def download(dest,url,digest=None):
 subprocess.run(['curl','-fLsS','--retry','2','--connect-timeout','20','--max-time','90',url,'-o',str(dest)],check=True)
 if digest:assert sha(dest)==digest,dest
 return dest
repo='https://raw.githubusercontent.com/blbaeten-lab/FreeViewTV/'
baseline=download(work/'ios371.zip',repo+'674a7f3e662bec29f42b6326799adcbf81458787/FreeViewElite-371-iPhone-Source.zip','dae1561854b79570b441fe8213852e08649bff670179c9ba67ac6bf534356838')
assembly=work/'assembly';(assembly/'tools').mkdir(parents=True)
script=download(assembly/'tools/assemble_ios372.py',repo+'767f710d6f15f828428ff01d9dd32b571d8b2782/tools/assemble_ios372.py','350c0af2c98b82c4af70b114852e5cba33d69eb12a368004a27df97704dcc358')
for r in json.loads((here/'ios377-overlay-pins.json').read_text()):
 relative=PurePosixPath(r['path']);assert not relative.is_absolute() and '..' not in relative.parts and relative.parts[0]=='overlay'
 f=assembly/relative;f.parent.mkdir(parents=True,exist_ok=True)
 download(f,repo+'767f710d6f15f828428ff01d9dd32b571d8b2782/'+r['path'])
 b=f.read_bytes();assert len(b)==r['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==r['git_blob_sha1'],r['path']
subprocess.run([sys.executable,str(script),str(baseline),str(target),str(work/'reconstructed-baseline.zip')],check=True)
def inv(p):return {f.relative_to(p).as_posix():sha(f) for f in sorted(p.rglob('*')) if f.is_file()}
before=json.loads((here/'baseline-member-sha.json').read_text());assert inv(target)==before,'Exact baseline mismatch'
shutil.copytree(target,work/'baseline')
web=target/'FreeViewElite/Web';index=web/'index.html';s=index.read_text()
marker='<section id="sportsSection286">';assert s.count(marker)==1
panel=(here/'membership-panel.html').read_text();s=s.replace(marker,panel+marker,1)
needle='<script defer="" src="sync.js?v=377"></script>';assert s.count(needle)==1;s=s.replace(needle,needle+'<script defer="" src="membership-preview377.js"></script>',1)
index.write_text(s);shutil.copy2(here/'membership-preview377.js',web/'membership-preview377.js')
shutil.copy2(here/'membership-preview377.test.cjs',target/'tests/membership-preview377.test.cjs')
assert inv(target)==json.loads((here/'expected-preview-members.json').read_text()),'Expected preview byte mismatch'
print('Exact baseline and preview member hashes passed; existing index only changed, two files added')
