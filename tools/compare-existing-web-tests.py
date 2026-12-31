"""Run same unchanged baseline and attribution source tests sequentially; gate no new regressions."""
import json,os,subprocess,sys,tempfile,shutil,hashlib
from pathlib import Path
candidate,old_index,baseline_manifest,output=map(Path,sys.argv[1:5])
manifest=json.loads(baseline_manifest.read_text())
with tempfile.TemporaryDirectory() as d:
    baseline=Path(d)/'baseline'
    shutil.copytree(candidate,baseline)
    shutil.rmtree(baseline/'FreeViewElite/Web/ThirdParty')
    shutil.copy2(old_index,baseline/'FreeViewElite/Web/index.html')
    assert {p.relative_to(baseline).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in baseline.rglob('*') if p.is_file()}==manifest
    files=sorted(p.relative_to(baseline).as_posix() for p in (baseline/'tests').glob('*.test.cjs'))
    results={}
    for name in files:
        out={}
        for label,root in [('baseline',baseline),('attribution',candidate)]:
            try:
                r=subprocess.run(['node','--test',name],cwd=root,env=os.environ,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=60)
                out[label]={'status':'pass' if r.returncode==0 else 'fail','output':r.stdout}
            except subprocess.TimeoutExpired as e:
                out[label]={'status':'timeout','output':(e.stdout or b'').decode(errors='replace') if isinstance(e.stdout,bytes) else e.stdout or ''}
        results[name]=out
        print(name,out['baseline']['status'],out['attribution']['status'],flush=True)
        output.write_text(json.dumps(results,indent=2))
    regressions=[n for n,v in results.items() if v['baseline']['status']=='pass' and v['attribution']['status']!='pass']
    assert not regressions,regressions
    print('Existing exact-baseline comparisons: no new passing-to-failing regression; pre-existing failures/timeouts retained as evidence.')
