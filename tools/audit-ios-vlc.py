"""Inspect exact unsigned iOS build native payload and pinned pod files; no legal clearance."""
from pathlib import Path
import hashlib,json,re,subprocess,sys,plistlib
app,pods,out=map(Path,sys.argv[1:]);out.mkdir(parents=True,exist_ok=True)
GPL_CONFIG=re.compile(rb"(?:^|[\s'\"])--enable-gpl(?:$|[\s'\"])",re.I)
GPL_LICENSE=re.compile(rb"lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*GPL\b",re.I)
LGPL_LICENSE=re.compile(rb"lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*LGPL\b",re.I)
def fileinfo(p,root,kind):
 b=p.read_bytes();magic=b[:4]
 if magic not in (b'\xcf\xfa\xed\xfe',b'\xce\xfa\xed\xfe',b'\xfe\xed\xfa\xcf',b'\xca\xfe\xba\xbe',b'\xca\xfe\xba\xbf',b'\xbe\xba\xfe\xca') and not b.startswith(b'!<arch>\n'):return None
 marks=[]
 for s in re.findall(rb'[ -~]{12,}',b):
  if GPL_CONFIG.search(s) or GPL_LICENSE.search(s) or LGPL_LICENSE.search(s) or b'FFmpeg version' in s or b'--disable-gpl' in s:
   marks.append(s[:4096].decode('ascii','replace'))
 idx=hashlib.sha256(b).hexdigest()
 result={'kind':kind,'path':p.relative_to(root).as_posix(),'size':len(b),'sha256':idx,'gpl_config':bool(GPL_CONFIG.search(b)),'gpl_ffmpeg_license':bool(GPL_LICENSE.search(b)),'positive_lgpl_ffmpeg_marker':bool(LGPL_LICENSE.search(b)),'version_marker':b'FFmpeg version' in b}
 if marks:(out/(kind+'-'+idx[:12]+'-markers.txt')).write_text('\n'.join(dict.fromkeys(marks))+'\n')
 for tool in (['file',str(p)],['lipo','-info',str(p)],['otool','-L',str(p)]):
  try:
   r=subprocess.run(tool,capture_output=True,text=True,timeout=60);(out/(kind+'-'+idx[:12]+'-'+tool[0]+'.txt')).write_text(r.stdout+r.stderr)
  except Exception as e:(out/(kind+'-'+idx[:12]+'-'+tool[0]+'.txt')).write_text(str(e))
 return result
plist=plistlib.loads((app/'Info.plist').read_bytes()); exe=app/plist['CFBundleExecutable']
assert exe.is_file() and plist['CFBundleVersion']=='377','unexpected app identity'
lock=pods.parent/'Podfile.lock'; text=lock.read_text();assert re.search(r'MobileVLCKit \(3\.6\.0\)',text),'wrong pinned pod';(out/'Podfile.lock').write_text(text)
records=[]
for p in [exe]+[x for x in (app/'Frameworks').rglob('*') if x.is_file() and (x.name=='MobileVLCKit' or x.suffix=='.dylib')]:
 v=fileinfo(p,app,'final-app')
 if v:records.append(v)
for p in pods.rglob('MobileVLCKit'):
 if p.is_file():
  v=fileinfo(p,pods,'pod')
  if v:records.append(v)
for p in pods.rglob('*'):
 if p.is_file() and (p.name.lower().startswith(('license','copying','notice')) or ('MobileVLCKit' in p.name and p.suffix in ('.podspec','.json'))):
  try:
   b=p.read_bytes()
   if len(b)<2*1024*1024:
    dest=out/'pod-notices'/p.relative_to(pods);dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(b)
  except OSError:pass
assert records and any(x['kind']=='final-app' for x in records),'actual app native payload missing'
final=[x for x in records if x['kind']=='final-app']
if any(x['gpl_config'] or x['gpl_ffmpeg_license'] for x in final): status='GPL_FFMPEG_MARKERS_IN_FINAL_NATIVE_PAYLOAD'
elif any(x['positive_lgpl_ffmpeg_marker'] for x in final):status='LGPL_MARKER_OBSERVED_NOT_LEGAL_CLEARANCE'
else:status='INCONCLUSIVE_FINAL_NATIVE_LICENSE_MARKERS'
result={'classification':'artifact-only technical evidence; not a release, no legal clearance','pod_version':'MobileVLCKit 3.6.0','app_version':plist['CFBundleVersion'],'status':status,'native_records':records}
(out/'ios-native-license-evidence.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
