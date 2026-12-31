"""Reconstruct exact validation-only source and notice resources privately from pinned public source inputs.
Do not check out or publish generated raw notice resources. No application updater is modified."""
from pathlib import Path,PurePosixPath
import concurrent.futures,copy,hashlib,json,shutil,subprocess,sys,tarfile
tools=Path(__file__).resolve().parent
work=Path(sys.argv[1]).resolve();target=Path(sys.argv[2]).resolve()
cache=Path(sys.argv[3]).resolve() if len(sys.argv)>3 else None
assert not work.exists() and not target.exists(), 'expected fresh private source directories'
work.mkdir(parents=True);download=work/'official-source-archives';download.mkdir()
sha=lambda p,algo='sha256':hashlib.file_digest(p.open('rb'),algo).hexdigest()
def download_exact(dest,url,digest,sha512=None):
    assert url.startswith('https://') and dest.name==Path(dest.name).name
    if cache:
        for p in (cache/dest.name,cache/'component-source-archives'/dest.name,cache.parent/dest.name):
            if p.is_file() and sha(p)==digest:
                shutil.copy2(p,dest);break
    if not dest.exists():
        subprocess.run(['curl','-fLsS','--retry','2','--connect-timeout','20','--max-time','180',url,'-o',str(dest)],check=True)
    assert sha(dest)==digest,('source SHA256 mismatch',dest.name)
    if sha512:assert sha(dest,'sha512')==sha512,('source SHA512 mismatch',dest.name)
    return dest

# Immutable publicly authorized baseline and exact historical attribution-free 377 assembly script+overlay.
repo='https://raw.githubusercontent.com/blbaeten-lab/FreeViewTV/'
baseline=download_exact(work/'ios371.zip',repo+'674a7f3e662bec29f42b6326799adcbf81458787/FreeViewElite-371-iPhone-Source.zip','dae1561854b79570b441fe8213852e08649bff670179c9ba67ac6bf534356838')
assembly=work/'assembly';(assembly/'tools').mkdir(parents=True)
script=download_exact(assembly/'tools/assemble_ios372.py',repo+'767f710d6f15f828428ff01d9dd32b571d8b2782/tools/assemble_ios372.py','350c0af2c98b82c4af70b114852e5cba33d69eb12a368004a27df97704dcc358')
for r in json.loads((tools/'ios377-overlay-pins.json').read_text()):
    relative=PurePosixPath(r['path'])
    assert not relative.is_absolute() and '..' not in relative.parts and relative.parts[0]=='overlay'
    p=assembly/relative;p.parent.mkdir(parents=True,exist_ok=True)
    subprocess.run(['curl','-fLsS','--retry','2','--max-time','30',repo+'767f710d6f15f828428ff01d9dd32b571d8b2782/'+r['path'],'-o',str(p)],check=True)
    b=p.read_bytes()
    assert len(b)==r['bytes'] and hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==r['git_blob_sha1'],r['path']
subprocess.run([sys.executable,str(script),str(baseline),str(target),str(work/'reconstructed-baseline.zip')],check=True)
def inventory(p):
    return {f.relative_to(p).as_posix():sha(f) for f in sorted(p.rglob('*')) if f.is_file()}
base_manifest=json.loads((tools/'baseline-member-sha.json').read_text())
assert inventory(target)==base_manifest,'Exact 377 baseline member mismatch'
web=target/'FreeViewElite/Web';tp=web/'ThirdParty';tp.mkdir()
shutil.copy2(web/'index.html',work/'baseline-index.html')
# Only index wiring changes; exact visible settings path retained.
index=web/'index.html';s=index.read_text()
needle='<h2>Privacy &amp; release checks</h2>'
new='''<section aria-labelledby="eliteAttributionHeading377"><h2 id="eliteAttributionHeading377">Third-party software</h2><p>View the bundled open-source notices and verified source references offline.</p><details id="eliteAttribution377"><summary>Open-source notices &amp; source references</summary><p id="eliteAttributionStatus377" role="status" aria-live="polite">Open to load the local attribution inventory.</p><div id="eliteAttributionContent377"></div></details></section>'''+needle
assert s.count(needle)==1;s=s.replace(needle,new)
needle='<link href="style.css?v=377" rel="stylesheet"/>'
assert s.count(needle)==1;s=s.replace(needle,needle+'<link href="ThirdParty/attribution.css" rel="stylesheet"/>')
needle='<script defer="" src="sync.js?v=377"></script>'
assert s.count(needle)==1;s=s.replace(needle,needle+'<script defer="" src="ThirdParty/attribution.js"></script>')
index.write_text(s)
for n in ('attribution.js','attribution.css'):shutil.copy2(tools/'attribution-ui'/n,tp/n)
# Official source archives only. Sanitized recipe stores URLs, hashes and notice member names, not text.
recipe=json.loads((tools/'attribution-source-recipe.json').read_text())
archives=recipe['archive_recipes'];metadata=recipe['source_index_metadata']
assert len(archives)==len(metadata['entries'])==47 and len({r['archive_filename'] for r in archives})==47
with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
    futures=[pool.submit(download_exact,download/r['archive_filename'],r['url'],r['sha256'],r['sha512']) for r in archives]
    for f in futures:print('Verified official source archive:',f.result().name,flush=True)
display=copy.deepcopy(metadata);count=0
for r in archives:
    e=display['entries'][r['entry_index']]
    assert len(e['notices'])==len(r['notices'])
    # Archive contents never extracted wholesale; only exact pinned notice text members.
    with tarfile.open(download/r['archive_filename']) as tar:
        members={m.name:m for m in tar.getmembers() if m.isfile()}
        for n,pin in zip(e['notices'],r['notices']):
            assert n['resource']==pin['resource'] and n['sha256']==pin['sha256']
            rel=PurePosixPath(pin['resource'])
            assert not rel.is_absolute() and '..' not in rel.parts and rel.parts[0]=='notices'
            if pin['root_member']:
                matches=[m for name,m in members.items() if len(PurePosixPath(name).parts)==2 and PurePosixPath(name).name==pin['member']]
                assert len(matches)==1,(r['archive_filename'],pin['member'])
                member=matches[0]
            else:member=members[pin['member']]
            assert member.size<2*1024*1024
            raw=tar.extractfile(member).read()
            if pin['extract_header']:
                start=raw.index(b'/*');end=raw.index(b'*/',start)+2
                raw=raw[start:end]+b'\n'
            assert hashlib.sha256(raw).hexdigest()==pin['sha256'],(r['archive_filename'],pin['member'])
            path=tp/rel;path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(raw)
            try:text=raw.decode('utf-8')
            except UnicodeDecodeError:text=raw.decode('latin1')
            n['text']=text;count+=1
assert count==104
(tp/'notices-data.js').write_text('window.EliteAttributionData = '+json.dumps(display,ensure_ascii=True,separators=(',',':'))+';\n',encoding='utf-8')
(tp/'source-provenance.json').write_text(json.dumps(metadata,indent=2,ensure_ascii=True)+'\n')
expected=json.loads((tools/'expected-final-source-members.json').read_text())
observed=inventory(target)
assert observed==expected,{'missing':list(set(expected)-set(observed)),'extra':list(set(observed)-set(expected)),'changed':[n for n in expected if n in observed and expected[n]!=observed[n]]}
print('Exact generated private final source tree verified:',len(observed),'members; 104 notice texts; 47 source entries; 47 unchanged baseline files, one existing index change, 108 new resources.',flush=True)
