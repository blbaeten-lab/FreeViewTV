import pathlib as p,zipfile,hashlib,json,sys,re
P=p.Path
def sha(b):return hashlib.sha256(b).hexdigest()
def req(x,m):
 if not x:raise ValueError(m)
def read(z):
 with zipfile.ZipFile(z) as f:
  entries={}
  for n in f.namelist():
   if n.endswith('/'):continue
   req(n not in entries and not n.startswith('/') and '..' not in p.PurePosixPath(n).parts,'unsafe zip')
   entries[n]=f.read(n)
 return entries
def write(z,e):
 with zipfile.ZipFile(z,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=9) as f:
  for n,b in sorted(e.items()):
   zi=zipfile.ZipInfo(n,(1980,1,1,0,0,0));zi.external_attr=0o100644<<16;zi.compress_type=zipfile.ZIP_DEFLATED;f.writestr(zi,b,compresslevel=9)
def main(spec,a,v,am,vm,o):
 spec=json.loads(spec.read_text());o.mkdir(exist_ok=True,parents=True)
 common={};native={};modified={};marker=b'ELITE_PRIVATE_MODIFIED_RELINK_V1'
 for key,src,mod in [('arm64',a,am),('armv7',v,vm)]:
  s=spec[key];aar=src/s['aar'];req(sha(aar.read_bytes())==s['aar_sha256'],'wrong captured AAR')
  entries=read(aar);n={k:b for k,b in entries.items() if k.endswith('.so')};r={k:b for k,b in entries.items() if k not in n}
  req({k:sha(b) for k,b in n.items()}==s['native_sha256'],'wrong native bytes')
  rev='res/values/values.xml';m=re.compile(rb'(<string name="build_vlc_revision" translatable="false">)[a-f0-9]{10}(</string>)')
  req(len(m.findall(r[rev]))==1,'wrong revision resource')
  r[rev]=m.sub(rb'\g<1>tree-51cd6594e1\g<2>',r[rev])
  if common:req(common==r,'non-native entries differ after known revision normalization')
  else:common=r
  result=json.loads((mod/'modified-result.json').read_text());new=(mod/'modified-libvlc.so').read_bytes();name='jni/'+s['android_abi']+'/libvlc.so'
  req(result['abi']==key and result['original_direct_baseline_sha256']==sha(n[name]) and result['modified_native_sha256']==sha(new) and result['only_member_changed']=='core.o' and result['defined_dynamic_symbol_set_unchanged'] is True and new.count(marker)==1 and marker not in n[name],'modified artifact evidence mismatch')
  native.update(n);modified.update({**n,name:new})
 req(len(common)==44 and len(native)==6 and len(modified)==6,'AAR entry count mismatch')
 baseline={**common,**native};changed={**common,**modified}
 diff={k for k in baseline if baseline[k]!=changed[k]};req(diff=={'jni/arm64-v8a/libvlc.so','jni/armeabi-v7a/libvlc.so'},'wrong changed AAR entry set')
 write(o/'baseline-dual.aar',baseline);write(o/'modified-dual.aar',changed)
 req(read(o/'baseline-dual.aar')==baseline and read(o/'modified-dual.aar')==changed,'failed written AAR audit')
 (o/'replacement-manifest.json').write_text(json.dumps({'classification':'private modified source AAR replacement only; no runtime or legal clearance','changed_entries':sorted(diff),'baseline_aar_sha256':sha((o/'baseline-dual.aar').read_bytes()),'modified_aar_sha256':sha((o/'modified-dual.aar').read_bytes()),'baseline_native_sha256':{k:sha(b) for k,b in native.items()},'modified_native_sha256':{k:sha(b) for k,b in modified.items()}},indent=2)+'\n')
def apk_audit(aar,apk):
 a=read(aar);b=read(apk)
 aa={k[4:]:sha(v) for k,v in a.items() if k.endswith('.so')};bb={k[4:]:sha(v) for k,v in b.items() if k.endswith('.so')}
 req(aa==bb and len(aa)==6,'APK native payload differs from exact AAR')
 return {'apk_sha256':sha(apk.read_bytes()),'native_sha256':bb}
if __name__=='__main__':
 if sys.argv[1]=='merge':main(*map(P,sys.argv[2:]))
 elif sys.argv[1]=='audit':
  m=apk_audit(P(sys.argv[2]),P(sys.argv[3]));P(sys.argv[4]).write_text(json.dumps(m,indent=2)+'\n')
 elif sys.argv[1]=='apk-pair':
  ea,eb=read(P(sys.argv[2])),read(P(sys.argv[3]));req(set(ea)==set(eb),'APK entries differ');diff={k for k in ea if ea[k]!=eb[k]};req(diff=={'lib/arm64-v8a/libvlc.so','lib/armeabi-v7a/libvlc.so'},'unexpected non-native APK change '+str(diff));P(sys.argv[4]).write_text(json.dumps({'classification':'private unsigned APK replacement only; not installed or runtime verified','changed_entries':sorted(diff),'baseline_apk_sha256':sha(P(sys.argv[2]).read_bytes()),'modified_apk_sha256':sha(P(sys.argv[3]).read_bytes())},indent=2)+'\n')
 else:raise SystemExit('unknown')
