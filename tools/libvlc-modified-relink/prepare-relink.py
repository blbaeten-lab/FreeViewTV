"""Verify and restore only captured exact inputs; no network, no release."""
import argparse,hashlib,json,os,pathlib,re,shutil,tarfile,zipfile
P=pathlib.Path
def sha(f):
 with f.open('rb') as i:return hashlib.file_digest(i,'sha256').hexdigest()
def require(x,m):
 if not x:raise ValueError(m)
def safe(s):
 n=pathlib.PurePosixPath(s);require(not n.is_absolute() and '..' not in n.parts and '\\' not in s,'unsafe path: '+s);return n
def verify_archive(p,records):
 require(set(x.name for x in p.iterdir())=={m['name'] for m in records},'artifact members mismatch '+str(p))
 for m in records:
  f=p/safe(m['name']);require(f.is_file() and f.stat().st_size==m['bytes'] and sha(f)==m['sha256'],'source file mismatch '+m['name'])
def extract_source(p,root):
 root.mkdir(parents=True,exist_ok=True)
 with tarfile.open(p,'r:gz') as t:
  for m in t:
   f=root/safe(m.name)
   if m.isdir():f.mkdir(parents=True,exist_ok=True);continue
   require(m.isfile() and not f.exists(),'unexpected source archive member '+m.name)
   f.parent.mkdir(parents=True,exist_ok=True)
   with f.open('xb') as o:shutil.copyfileobj(t.extractfile(m),o)
   f.chmod(m.mode & 0o777)
def stream_restore(archive,inventory,root,backup):
 idx={x['path']:x for x in inventory['files']}; require(len(idx)==inventory['count'],'duplicate inventory')
 seen=set();duplicates=[]; objects=[]
 with tarfile.open(archive,'r|gz') as t:
  for m in t:
   require(m.isfile() and m.name in idx and m.name not in seen,'unknown archive member '+m.name);seen.add(m.name);x=idx[m.name]
   p=root/safe(m.name);p.parent.mkdir(parents=True,exist_ok=True)
   require(m.size==x['size'],'size mismatch '+m.name)
   if p.exists(): # same source file may also occur in capture; never silently supersede
    data=t.extractfile(m).read();require(hashlib.sha256(data).hexdigest()==x['sha256'] and sha(p)==x['sha256'],'source/capture overlap differs '+m.name);duplicates.append(m.name)
   else:
    h=hashlib.sha256()
    with p.open('xb') as out:
     src=t.extractfile(m)
     while chunk:=src.read(1024*1024):h.update(chunk);out.write(chunk)
    require(h.hexdigest()==x['sha256'],'capture member SHA mismatch '+m.name);p.chmod(m.mode & 0o777)
   if '/libvlc/jni/obj/local/' in m.name and m.name.endswith('.o'):
    b=backup/safe(m.name);b.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(p,b);objects.append({'path':m.name,'sha256':x['sha256']})
 require(seen==set(idx),'missing capture archive members');require(len(objects)==12,'unexpected JNI object count')
 return duplicates,objects
def canonical_path(s,original,actual):
 require(s.startswith(original+'/'),'unexpected original absolute path '+s)
 return str(actual)+s[len(original):]
def report_setup(args):
 spec=json.loads(args.spec.read_text())[args.abi];root=args.root; out=args.out;out.mkdir(parents=True,exist_ok=True)
 require(not root.exists(),'fresh isolated root required')
 for name,digest in spec['evidence_sha256'].items():require(sha(args.evidence/name)==digest,'evidence changed '+name)
 require(sha(args.evidence/spec['aar'])==spec['aar_sha256'],'original AAR mismatch')
 m=json.loads((args.evidence/'source-bundle-manifest.json').read_text())
 verify_archive(args.core,[x for x in m if x['group']=='source-core']);verify_archive(args.relink,[x for x in m if x['group']=='relink-inputs']);verify_archive(args.contrib,[x for x in m if x['group']=='source-contrib'])
 extract_source(args.core/'jni.tar.gz',root/'libvlcjni');extract_source(args.core/'vlc_patched.tar.gz',root/'libvlcjni/vlc')
 inventory=json.loads((args.relink/'relink-input-inventory.json').read_text()); duplicates,objects=stream_restore(args.relink/'selected-relink-inputs.tar.gz',inventory,root,out/'captured-objects')
 build=root/'libvlcjni/vlc'/('build-android-'+spec['tuple']);contrib=root/'libvlcjni/vlc/contrib'/spec['tuple'];jni=root/'libvlcjni/libvlc/jni'
 modules=[canonical_path(s,spec['root'],root) for s in (args.evidence/'redefined-vlc-module-paths.txt').read_text().splitlines()]
 require(len(modules)==spec['plugins'] and len(set(modules))==len(modules) and all(P(s).is_file() for s in modules),'plugin archives missing')
 require(all((build/r).is_file() for r in ('lib/.libs/libvlc.a','src/.libs/libvlccore.a','compat/.libs/libcompat.a','ndk/libvlcjni-modules.c','ndk/libvlcjni-symbols.c','ndk/dummy.cpp')),'core/generated files missing')
 flags=(args.evidence/'contrib-pkg-config-link-flags.txt').read_text().strip().replace(spec['root'],str(root))
 # libpng alias was not captured because capture selected regular files; exact raw source and logs prove expected alias.
 with tarfile.open(args.contrib/'contrib-tarballs-exact.tar','r:') as t:
  import io
  b=t.extractfile('tarballs/libpng-1.6.50.tar.xz').read()
  require(hashlib.sha256(b).hexdigest()==spec['png_tar_sha256'],'PNG raw source mismatch')
  with tarfile.open(fileobj=io.BytesIO(b),mode='r:xz') as inner:
   source=inner.extractfile('libpng-1.6.50/CMakeLists.txt').read()
 require(b'create_symlink(libpng${CMAKE_STATIC_LIBRARY_SUFFIX} TARGET png_static)' in source and b'create_symlink' in source,'PNG alias source evidence missing')
 require(('-- Installing: '+spec['root']+'/libvlcjni/vlc/contrib/'+spec['tuple']+'/lib/libpng.a') in (args.evidence/'build.log').read_text(),'PNG alias install evidence missing')
 require((contrib/'lib/libpng16.a').is_file() and not (contrib/'lib/libpng.a').exists(),'unexpected PNG alias state')
 (contrib/'lib/libpng.a').symlink_to('libpng16.a')
 # Only verified reconstruction; unproven aliases or library paths stop.
 libraries=set(re.findall(r'(?<!\S)-l([^\s]+)',flags+' '+spec['vlc_ldflags']+' -ldl -lz -lm -llog -ljpeg'))
 resolved={l:str(contrib/'lib'/('lib'+l+'.a')) for l in libraries if (contrib/'lib'/('lib'+l+'.a')).is_file()}
 missing=sorted(libraries-set(resolved));require(set(missing)<=set(spec['ndk_system_libraries']),'unresolved contrib library: '+str(missing))
 # Capture original NDK warning order and compare module sequence and non-system flags.
 warning=next(s for s in (args.evidence/'build.log').read_text().splitlines() if 'non-system libraries in linker flags:' in s)
 logged=[canonical_path(s,spec['root'],root) for s in re.findall(r'[^ ]+lib[^ /]+_plugin\.a',warning)]
 require(logged==modules,'captured module list order mismatch')
 require((jni/'Android.mk').is_file(),'JNI Android.mk missing')
 # All captured dependency paths must be present before execution (toolchain paths checked in actual image).
 dependencies=set()
 for x in objects:
  depfile=root/(x['path']+'.d');require(depfile.is_file(),'captured dependency file missing')
  text=depfile.read_text()
  for dep in re.findall(r'(?<!\S)'+re.escape(spec['root'])+r'/[^\s\\:]+',text):
   path=P(canonical_path(dep,spec['root'],root));require(path.is_file(),'captured source/header dependency missing '+str(path));dependencies.add(str(path))
 require(len(dependencies)==18,'unexpected source/header dependency set')
 # Original debug mode is proven by captured object dirs and actual --enable-debug native configure, despite AAR release variant.
 require(all('/objs-debug/' in x['path'] for x in objects),'captured objects not original debug mode')
 cmd=[spec['ndk']+'/ndk-build','-C',str(jni.parent),'APP_STL=c++_shared','VLC_SRC_DIR='+str(root/'libvlcjni/vlc'),'VLC_BUILD_DIR='+str(build),'VLC_CONTRIB='+str(contrib),'VLC_CONTRIB_LDFLAGS='+flags,'VLC_MODULES='+' '.join(modules),'VLC_LDFLAGS='+spec['vlc_ldflags'],'VLC_BUILD_JNI=1','APP_BUILD_SCRIPT=jni/Android.mk','APP_PLATFORM=android-'+str(spec['api']),'APP_ABI='+spec['android_abi'],'NDK_PROJECT_PATH=jni','NDK_TOOLCHAIN_VERSION=clang','NDK_DEBUG=1','V=1','-j2']
 result={'classification':'exact input restoration; no native relink yet','abi':args.abi,'files_verified':len(inventory['files']),'source_overlap_equal':duplicates,'objects':objects,'source_header_dependencies':len(dependencies),'plugin_count':len(modules),'module_order_matches_actual_log':True,'png_alias_restored':str(contrib/'lib/libpng.a'),'png_alias_target_sha256':sha(contrib/'lib/libpng16.a'),'ndk_library_resolution_pending':missing,'native_command':cmd,'root':str(root),'jni':str(jni),'original_native_sha256':spec['native_sha256'],'toolchain':spec['ndk'],'root_matches_capture_path':str(root)==spec['root']}
 (out/'restored-inputs.json').write_text(json.dumps(result,indent=2)+'\n')
 print('verified all captured files and exact source, objects, plugin order:',args.abi,len(inventory['files']),len(modules),len(objects),flush=True)
if __name__=='__main__':
 p=argparse.ArgumentParser()
 p.add_argument('abi',choices=['arm64','armv7'])
 for n in ['spec','root','evidence','core','contrib','relink','out']:p.add_argument(n,type=P)
 report_setup(p.parse_args())
