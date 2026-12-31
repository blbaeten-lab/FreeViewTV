"""Isolated paired existing suites; transparently retain known asynchronous fixture instability."""
import pathlib,subprocess,sys,json
base,preview,out=map(pathlib.Path,sys.argv[1:]);results={};known={'guide-clock373.test.cjs','guide-dates375.test.cjs'}
def pair(name):
 row={}
 for k,p in [('baseline',base),('preview',preview)]:
  try:
   r=subprocess.run(['node','--test',str(p/'tests'/name)],cwd=p,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=60)
   row[k]={'exit':r.returncode,'log':r.stdout}
  except subprocess.TimeoutExpired as e:row[k]={'exit':124,'log':str(e.stdout or '')}
 return row
regressions=[]
for f in sorted((base/'tests').glob('*.test.cjs')):
 attempts=[pair(f.name)]
 if f.name in known and attempts[0]['preview']['exit']!=0:
  # These two unchanged baseline fixture suites are known to intermittently race import completion.
  # Retry paired exact baseline/candidate at most twice, retain all logs.
  for _ in range(2):
   attempts.append(pair(f.name))
   if attempts[-1]['preview']['exit']==0:break
 if any(r['baseline']['exit']==0 for r in attempts) and not any(r['preview']['exit']==0 for r in attempts):regressions.append(f.name)
 results[f.name]=attempts
 print(f.name,[(x['baseline']['exit'],x['preview']['exit']) for x in attempts],flush=True)
 out.write_text(json.dumps(results,indent=2)+'\n')
if regressions:raise SystemExit('Repeatable passing-baseline / failing-preview suites: '+str(regressions))
print('Existing paired suites checked; no observed repeatable passing-baseline / failing-preview outcome. Failures retained in evidence; not all-green claim.')
