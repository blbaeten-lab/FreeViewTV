"""One-time commercial promotion of the exact validated Windows 503 artifact."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import base64, hashlib, json, os, re, subprocess, sys, tempfile, time, urllib.request

repo='blbaeten-lab/FreeViewTV'
tag='windows-503'
build_run='52970006176'
build_sha='4f1d30a143ed2f47c72faec5d0d4fc024c9e01d0'
upgrade_run='52971326595'
upgrade_sha='94ba8d3882c3d05af7ce70428fdcc43e8231b44e'
runtime_digest='d11b1dd2a136d4e406aebff1b9e7b9aacd1914919db432da5cfac1d464a6ea69'
root=Path(sys.argv[1]).resolve()
assert os.environ.get('GITHUB_REPOSITORY')==repo
assert os.environ.get('GITHUB_REF')=='refs/heads/dot/elite-win503-publish-20261231'
def gh(*args, data=None, check=True):
    p=subprocess.run(['gh',*args],input=data,text=True,capture_output=True,timeout=600)
    if p.returncode:
        if check:raise RuntimeError('GitHub operation failed: '+p.stderr.strip()[:700])
        return p
    return p.stdout
def one(pattern):
    found=list(root.rglob(pattern))
    if len(found)!=1:raise ValueError('Expected one artifact '+pattern)
    return found[0]
def verify_run(run,sha):
    result=json.loads(gh('run','view',run,'--repo',repo,'--json','status,conclusion,headSha'))
    if result!={'status':'completed','conclusion':'success','headSha':sha}:raise RuntimeError('Required CI gate did not pass for exact commit '+run)
verify_run(build_run,build_sha)
verify_run(upgrade_run,upgrade_sha)
archive=one('EliteVision-503-Windows-x64.zip')
sidecar=one('EliteVision-503-Windows-x64.zip.sha256')
source=one('EliteVision-503-Windows-Project.zip')
with archive.open('rb') as f:actual=hashlib.file_digest(f,'sha256').hexdigest()
if actual!=runtime_digest or sidecar.read_text().strip().split()[0].lower()!=runtime_digest:raise ValueError('Artifact differs from native upgrade-tested digest')
endpoint='repos/'+repo+'/contents/windows-update.json'
def snapshot():
    x=json.loads(gh('api','--method','GET',endpoint+'?ref=main','-H','Accept: application/vnd.github+json'))
    if x.get('type')!='file' or x.get('path')!='windows-update.json' or not re.fullmatch('[0-9a-f]{40}',x.get('sha','')):raise ValueError('Manifest identity mismatch')
    return x,json.loads(base64.b64decode(x['content']))
def manifest(version):
    stem=f'EliteVision-{version}-Windows-x64.zip'
    base=f'https://github.com/{repo}/releases/download/windows-{version}/'
    return {'schema':1,'platform':'windows-x64','version':version,'archive':base+stem,'checksum':base+stem+'.sha256'}
previous,prior=snapshot()
if prior!=manifest(502):raise RuntimeError('Current public baseline changed; refusing promotion')
if json.loads(gh('repo','view',repo,'--json','visibility')).get('visibility')!='PUBLIC':raise RuntimeError('Repository access changed')
with tempfile.TemporaryDirectory() as tmp:
    # Check the existing project's strict release payload validator without running the app or publisher.
    d=Path(tmp)
    with ZipFile(source) as z:
        if z.testzip() is not None:raise ValueError('Source artifact corrupted')
        for name in ('release_archive.py','update_policy.py','update_manifest.py'):
            (d/name).write_bytes(z.read(name))
    sys.path.insert(0,tmp)
    from release_archive import verify_release_payload
    from update_policy import CURRENT
    if CURRENT!=503:raise ValueError('Candidate source version mismatch')
    verify_release_payload(archive,503)
# No overwriting any other release; this was checked from the verified repository before the job.
exists=gh('api',f'repos/{repo}/releases/tags/{tag}',check=False)
if isinstance(exists,str):raise RuntimeError('Windows 503 tag is already published; inspect rather than overwrite')
if 'HTTP 404' not in exists.stderr:raise RuntimeError('Release lookup failed: '+exists.stderr[:500])
notes='Fixes recording of valid extensionless and redirected HLS media URLs. Windows native compilation, all 557 automated tests, source/packaged/installed synthetic playback smoke, 502-to-503 install, data preservation, reinstall and downgrade refusal passed. Actual provider recording and physical-device testing remain separate.'
gh('release','create',tag,str(archive),str(sidecar),'--repo',repo,'--target',build_sha,
   '--title','Elite Vision Windows 503','--notes',notes,'--latest=false')
release=json.loads(gh('release','view',tag,'--repo',repo,'--json','isDraft,isPrerelease,tagName'))
if release!={'isDraft':False,'isPrerelease':False,'tagName':tag}:raise RuntimeError('Release status mismatch')
target=manifest(503)
for local,url in ((archive,target['archive']),(sidecar,target['checksum'])):
    digest=hashlib.sha256();count=0
    with urllib.request.urlopen(urllib.request.Request(url,headers={'User-Agent':'EliteVisionWindows/503','Accept-Encoding':'identity'}),timeout=60) as response:
        while data:=response.read(256*1024):
            count+=len(data)
            if count>local.stat().st_size:raise ValueError('Remote response too large')
            digest.update(data)
    with local.open('rb') as f:
        if count!=local.stat().st_size or digest.digest()!=hashlib.file_digest(f,'sha256').digest():raise ValueError('Public asset verification failed')
    print('Anonymous release asset verified:',local.name,flush=True)
fresh,current=snapshot()
if fresh['sha']!=previous['sha'] or current!=manifest(502):raise RuntimeError('Production manifest changed during promotion; release left unadvertised')
request={'message':'Publish verified Elite Vision Windows 503 update index','content':base64.b64encode((json.dumps(target,indent=2)+'\n').encode()).decode(),'sha':fresh['sha'],'branch':'main'}
gh('api','--method','PUT',endpoint,'--input','-',data=json.dumps(request))
_,committed=snapshot()
if committed!=target:raise RuntimeError('Main manifest verification failed')
public='https://raw.githubusercontent.com/'+repo+'/main/windows-update.json'
for attempt in range(13):
    try:
        with urllib.request.urlopen(urllib.request.Request(public,headers={'User-Agent':'EliteVisionWindows/503','Cache-Control':'no-cache'}),timeout=30) as response:
            if json.load(response)==target:
                print('COMMERCIAL WINDOWS 503 PUBLISHED; anonymous runtime and updater manifest verified.',flush=True)
                break
    except (OSError,ValueError):pass
    if attempt==12:raise RuntimeError('Public update index not yet confirmed; do not rerun release creation')
    time.sleep(10)
