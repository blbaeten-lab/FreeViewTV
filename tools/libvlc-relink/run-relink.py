"""Rebuild only JNI with captured static archives, then attempt actual object-only relink.
No candidate distribution. Reports exact match vs relink-only vs blocked."""
import argparse,hashlib,json,os,pathlib,re,shutil,subprocess,time
P=pathlib.Path
def sha(f):
 with f.open('rb') as i:return hashlib.file_digest(i,'sha256').hexdigest()
def req(x,m):
 if not x:raise ValueError(m)
def run(cmd,log,env):
 with log.open('w') as f:
  p=subprocess.run(cmd,stdout=f,stderr=subprocess.STDOUT,env=env,check=False)
 req(p.returncode==0,'command failed; see '+str(log))
def has_compile(log):
 return bool(re.search(r'\bCompile(?:\+\+)?\s*:|(?:clang(?:\+\+)?|clang-[0-9]+)[^\n]*\s-c\s',log,re.M))
def get_output(jni,abi):
 # original NDK_PROJECT_PATH=jni places the installed output under jni/libs/ABI
 candidates=[jni/'libs'/abi,jni.parent/'libs'/abi]
 good=[p for p in candidates if all((p/n).is_file() for n in ('libvlc.so','libvlcjni.so','libc++_shared.so'))]
 req(len(good)==1,'cannot uniquely identify installed NDK output')
 return good[0]
def collect_outputs(folder,out,abi,expected):
 out.mkdir(exist_ok=True,parents=True);data={}
 for n in ['libvlc.so','libvlcjni.so','libc++_shared.so']:
  p=folder/n; d=sha(p); req(p.stat().st_size>64 and p.open('rb').read(4)==b'\x7fELF','invalid ELF')
  shutil.copyfile(p,out/n);data[n]={'sha256':d,'matches_capture':d==expected['jni/'+abi+'/'+n]}
 return data
def capture_toolchain(spec,result,out):
 ndk=P(spec['ndk']);tool=ndk/'toolchains/llvm/prebuilt/linux-x86_64';clang=tool/'bin/clang'
 req(sha(ndk/'source.properties')==spec['ndk_source_properties_sha256'],'NDK source.properties mismatch')
 req(sha(clang)==spec['clang_sha256'],'exact clang SHA mismatch')
 notices=out/'ndk-notice-candidates';notices.mkdir()
 index=[]
 for p in ndk.rglob('*'):
  if p.is_symlink() or not p.is_file():continue
  if not re.match(r'^(NOTICE|LICENSE|COPYING|COPYRIGHT|AndroidVersion\.txt|clang_source_info\.md)([._-].*)?$',p.name,re.I):continue
  if p.stat().st_size>32*1024*1024:continue
  dest=notices/p.relative_to(ndk);dest.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(p,dest);index.append({'path':str(p.relative_to(ndk)),'sha256':sha(p),'bytes':p.stat().st_size})
 (out/'ndk-notice-manifest.json').write_text(json.dumps({'classification':'exact installed NDK notice candidates; applicability/source completeness unreviewed','revision':spec['ndk_version'],'files':index},indent=2)+'\n')
 # Driver lookup is supporting evidence, not proof of selected archive member linkage. Link verbose trace separately.
 abi=spec['android_abi'];prefix='aarch64-linux-android' if abi=='arm64-v8a' else 'armv7a-linux-androideabi';driver=tool/'bin'/(prefix+str(spec['api'])+'-clang++')
 lookup={}
 for lib in ['libc++_shared.so','libandroid_support.a','libgcc.a','libatomic.a','libunwind.a','libclang_rt.builtins-aarch64-android.a','libclang_rt.builtins-arm-android.a']:
  x=subprocess.run([str(driver),'-print-file-name='+lib],capture_output=True,text=True,check=True).stdout.strip();p=P(x)
  lookup[lib]={'driver_lookup':x,'sha256':sha(p) if p.is_absolute() and p.is_file() else None}
 (out/'ndk-runtime-lookup.json').write_text(json.dumps(lookup,indent=2)+'\n')
 return tool
def main(args):
 out=args.out;spec=json.loads(args.spec.read_text())[args.abi];r=json.loads((out/'restored-inputs.json').read_text());req(r['root_matches_capture_path'],'actual relink requires original captured absolute paths')
 root=P(r['root']);jni=P(r['jni']);abi=spec['android_abi'];tool=capture_toolchain(spec,r,out)
 cmd=r['native_command'];env=os.environ.copy();env['ANDROID_NDK']=spec['ndk'];env['PATH']=str(tool/'bin')+':'+env.get('PATH','')
 req(not any(p.exists() for p in [jni/'libs'/abi/'libvlc.so',jni.parent/'libs'/abi/'libvlc.so']),'restored archive unexpectedly includes final shared library')
 # Stage 1: no source modifications. Recompile JNI translation units only against exact captured libvlc/plugin/contrib archives.
 run(cmd+['-B','-n'],out/'ndk-dry-run.txt',env)
 run(cmd+['-B'],out/'jni-recompile-and-link.txt',env)
 outputs=get_output(jni,abi);first=collect_outputs(outputs,out/'jni-recompile-output',abi,r['original_native_sha256'])
 (out/'jni-recompile-result.json').write_text(json.dumps(first,indent=2)+'\n')
 obj_comparison=[]
 # Copy original exact .o bytes back; preserve the newly generated dependency state and commands.
 for x in r['objects']:
  p=root/x['path'];req(p.is_file(),'NDK did not produce expected original path '+x['path'])
  obj_comparison.append({'path':x['path'],'recompiled_sha256':sha(p),'captured_sha256':x['sha256'],'same':sha(p)==x['sha256']})
  src=out/'captured-objects'/x['path'];req(sha(src)==x['sha256'],'backup object corrupted')
  shutil.copyfile(src,p);os.utime(p,None)
 # Remove exactly the installed and unstripped outputs; no input archive changed.
 for n in ('libvlc.so','libvlcjni.so'):
  (outputs/n).unlink()
  p=jni/'obj/local'/abi/n;req(p.is_file(),'expected NDK unstripped output missing');p.unlink()
 # Stage 2: object-only relink. Require a dry-run that does not contain compilation actions.
 run(cmd+['-n'],out/'object-only-dry-run.txt',env)
 dry=(out/'object-only-dry-run.txt').read_text()
 req(not has_compile(dry),'NDK wants to recompile captured objects; no-change relink not proven')
 run(cmd,out/'object-only-link.txt',env)
 actual_log=(out/'object-only-link.txt').read_text()
 req(not has_compile(actual_log),'unexpected compiler step during object-only relink')
 for x in r['objects']:req(sha(root/x['path'])==x['sha256'],'captured object changed during link')
 second=collect_outputs(get_output(jni,abi),out/'object-only-output',abi,r['original_native_sha256'])
 summary={'classification':'private native relink experiment; no APK or commercial clearance','abi':args.abi,'jni_recompile':first,'jni_object_compare':obj_comparison,'object_only_relink':second,'object_only_no_compilation':True,'all_original_objects_preserved':True,'all_original_shared_bytes_match':all(x['matches_capture'] for x in second.values()),'outcome':'EXACT_CAPTURE_NATIVE_BYTES_MATCH' if all(x['matches_capture'] for x in second.values()) else 'OBJECT_ONLY_RELINK_SUCCEEDED_BYTES_DIFFER'}
 (out/'relink-result.json').write_text(json.dumps(summary,indent=2)+'\n')
 print(summary['outcome'])
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('abi');p.add_argument('spec',type=P);p.add_argument('out',type=P);main(p.parse_args())
