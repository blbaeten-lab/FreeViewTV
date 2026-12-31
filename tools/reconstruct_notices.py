"""Reconstruct selected upstream notice bytes privately on runner; no raw notice assets in source control."""
import argparse,hashlib,json,pathlib,tarfile,urllib.request,zipfile
P=pathlib.Path
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def checked(e,b):
 if len(b)!=e['size'] or hashlib.sha256(b).hexdigest()!=e['sha256']:
  raise ValueError('Notice byte mismatch: '+e['source'])
 return b
args=argparse.ArgumentParser();args.add_argument('--cache',type=P,required=True);args.add_argument('--native',type=P,required=True);args.add_argument('--out',type=P,required=True);args.add_argument('--find-cache',type=P)
a=args.parse_args();r=json.loads(P(__file__).with_name('notice-recipe.json').read_text(encoding='utf-8'));a.cache.mkdir(parents=True,exist_ok=True)
if a.out.exists():raise ValueError('Expected a fresh attribution output')
a.out.mkdir(parents=True);(a.out/'notices').mkdir()
if sha(a.native)!=r['native508_inner_sha256']:raise ValueError('Native 508 artifact hash mismatch')
m=r['final_manifest'];handled=set()
def write(e,b):
 if e['path'] in handled:raise ValueError('Repeated resource')
 (a.out/e['path']).write_bytes(checked(e,b));handled.add(e['path'])
for prefix,archive in r['official_archives'].items():
 name=archive['filename'];p=a.cache/name
 if not p.exists() and a.find_cache:
  found=list(a.find_cache.rglob(name))
  if len(found)==1:p=found[0]
 if not p.exists():
  print('Downloading official source archive',name,flush=True)
  with urllib.request.urlopen(archive['url'],timeout=180) as response,p.open('wb') as f:
   while chunk:=response.read(1024*1024):f.write(chunk)
 if sha(p)!=archive['sha256']:raise ValueError('Official source archive SHA mismatch '+name)
 wanted={e['source']:e for e in m['entries'] if e['source'].startswith(prefix+'/')}
 with tarfile.open(p,'r|*') as t:
  for item in t:
   if item.name in wanted:
    if not item.isfile():raise ValueError('Unexpected non-file source notice')
    e=wanted.pop(item.name);write(e,t.extractfile(item).read())
    if not wanted:break
 if wanted:raise ValueError('Missing source files: '+','.join(wanted))
 print('Verified source and selected notices:',name,flush=True)
with zipfile.ZipFile(a.native) as z:
 for e in m['entries']:
  if e['source'].startswith('Windows508 native commercial_media/'):
   write(e,z.read('EliteVision508/_internal/'+e['source'].split(' ',2)[2]))
raw=(json.dumps(m,indent=2,ensure_ascii=False)+'\n').encode()
if hashlib.sha256(raw).hexdigest()!=r['manifest_sha256'] or len(handled)!=len(m['entries']):raise ValueError('Reconstructed final manifest or inventory mismatch')
(a.out/'manifest.json').write_bytes(raw)
print('Verified all',len(handled),'actual selected notice resources; manifest SHA256',r['manifest_sha256'])
