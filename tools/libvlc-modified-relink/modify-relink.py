"""One benign source-level LibVLC modification, replay actual proven link command.
No production changes or automatic install. All other original archive member bytes preserved."""
import argparse,hashlib,json,os,pathlib,re,shlex,shutil,subprocess,difflib,zipfile
from collections import Counter
P=pathlib.Path
def sha(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def req(x,m):
 if not x:raise ValueError(m)
def cmd_run(cmd,cwd,log):
 with log.open('w') as f:
  f.write(shlex.join([str(x) for x in cmd])+'\n');f.flush()
  subprocess.run(cmd,cwd=cwd,stdout=f,stderr=subprocess.STDOUT,check=True)
def config_var(path,name):
 # config.status uses quoted chunks across backslash-newline. No shell evaluation.
 s=path.read_text().replace('\\\n','')
 m=re.search(r'^S\["'+re.escape(name)+r'"\]=((?:"[^"\n]*")+)$',s,re.M)
 req(m is not None,'missing captured config substitution '+name)
 return ''.join(re.findall(r'"([^"\n]*)"',m.group(1)))
def member_hashes(ar,archive):
 names=subprocess.check_output([str(ar),'t',str(archive)],text=True).splitlines()
 req(len(names)==len(set(names)),'duplicate libvlc.a members')
 return {n:hashlib.sha256(subprocess.check_output([str(ar),'p',str(archive),n])).hexdigest() for n in names}
def exports(nm,obj):
 rows=subprocess.check_output([str(nm),'-g','--defined-only',str(obj)],text=True).splitlines()
 return sorted((l.split()[-2],l.split()[-1]) for l in rows if len(l.split())>=3)
def replay_link(log,tool,abi,kind):
 content=log.read_text().splitlines()
 rows=[l for l in content if l.startswith(str(tool/'bin')+'/') and '-Wl,-soname,'+kind in l and ' -shared ' in l]
 req(len(rows)==1,'original proven link command not unique: '+kind);cmd=shlex.split(rows[0])
 req(cmd[0] in [str(tool/'bin/clang'),str(tool/'bin/clang++')] and cmd[-2]=='-o' and cmd[-1]==f'jni/obj/local/{abi}/{kind}','unexpected link executable/output')
 strip=[l for l in content if l.startswith(str(tool/'bin')+'/') and '--strip-unneeded' in l and l.split()[-1]==f'jni/libs/{abi}/{kind}']
 req(len(strip)==1,'captured strip command missing');strip=shlex.split(strip[0])
 req(P(strip[0]).name in ('llvm-strip','arm-linux-androideabi-strip'),'wrong strip executable')
 return cmd,strip
def run(args):
 s=json.loads(args.spec.read_text())[args.abi];out=args.out;out.mkdir(exist_ok=True,parents=True)
 r=json.loads((out/'restored-inputs.json').read_text());root=P(r['root']);req(r['root_matches_capture_path'],'must use actual capture paths')
 proven=args.proven
 req(sha(proven/'object-only-link.txt')==s['proven_relink_log_sha256'] and sha(proven/'relink-result.json')==s['proven_relink_result_sha256'],'proof artifact changed')
 result=json.loads((proven/'relink-result.json').read_text());req(result['outcome']=='EXACT_CAPTURE_NATIVE_BYTES_MATCH' and result['all_original_objects_preserved'] and result['object_only_no_compilation'],'original no-change proof failed')
 ndk=P(s['ndk']);tool=ndk/'toolchains/llvm/prebuilt/linux-x86_64'
 req(sha(ndk/'source.properties')==s['ndk_source_properties_sha256'] and sha(tool/'bin/clang')==s['clang_sha256'],'wrong NDK executable')
 abi=s['android_abi'];vlc=root/'libvlcjni/vlc';build=vlc/('build-android-'+s['tuple']);jni=root/'libvlcjni/libvlc';archive=build/'lib/.libs/libvlc.a';core=build/'lib/core.o';src=vlc/'lib/core.c'
 req(sha(src)==s['core_source_sha256'],'source core.c changed before patch')
 ar=tool/'bin'/('llvm-ar' if args.abi=='arm64' else 'arm-linux-androideabi-ar')
 nm=tool/'bin'/('llvm-nm' if args.abi=='arm64' else 'arm-linux-androideabi-nm')
 before=member_hashes(ar,archive);req(before['core.o']==sha(core),'captured core member mismatch')
 original_native=s['native_sha256'][f'jni/{abi}/libvlc.so']
 cmd,strip=replay_link(proven/'object-only-link.txt',tool,abi,'libvlc.so')
 # ARMv7's exact direct command references the unstripped NDK runtime copy, which is not in selected relink capture.
 if args.abi=='armv7':
  stage1=proven/'jni-recompile-and-link.txt';req(sha(stage1)==s['proven_recompile_log_sha256'],'proven initial command log changed')
  expected=f'jni/obj/local/{abi}/libc++_shared.so'
  rows=[shlex.split(l) for l in stage1.read_text().splitlines() if l.startswith('cp -f ') and l.endswith(' '+expected)]
  req(len(rows)==1 and len(rows[0])==4 and rows[0][2].startswith(str(ndk)+'/') and rows[0][2].endswith('/libc++_shared.so'),'runtime copy command not proved')
  shutil.copyfile(rows[0][2],jni/expected)
 # Reproduce exact actual proven baseline first without source changes using the actual command, not NDK dry-run guess.
 installed=jni/f'jni/libs/{abi}/libvlc.so';installed.parent.mkdir(parents=True,exist_ok=True)
 cmd_run(cmd,jni,out/'direct-baseline-link.txt')
 shutil.copyfile(jni/cmd[-1],installed);cmd_run(strip,jni,out/'direct-baseline-strip.txt')
 req(sha(installed)==original_native,'direct actual-command baseline did not match captured AAR')
 # Restore generated revision file missing from regular-file evidence using exact original captured object string + exact Makefile rule.
 old=src.read_text();version=s['revision'];req(version.encode() in core.read_bytes(),'captured revision marker mismatch')
 revision=vlc/'src/revision.c';req(not revision.exists(),'unexpected revision file present')
 rules=(vlc/'src/Makefile.am').read_text();req('const char psz_vlc_changeset[]' in rules,'revision generation rule not found')
 revision.write_text(f'const char psz_vlc_changeset[] = "{version}";\n')
 (out/'reconstructed-revision.c').write_bytes(revision.read_bytes())
 marker=s['marker'];needle='return VERSION_MESSAGE;';req(old.count(needle)==1 and marker not in old,'wrong version source')
 new=old.replace(needle,'return VERSION_MESSAGE " '+marker+'";')
 src.write_text(new);(out/'core-version-modification.diff').write_text(''.join(difflib.unified_diff(old.splitlines(keepends=True),new.splitlines(keepends=True),fromfile='a/lib/core.c',tofile='b/lib/core.c')))
 # Reconstruct known configuration flags from actual source capture; not original verbose compile, explicitly a new modified object.
 config=build/'config.status';flags=config_var(config,'CFLAGS');cpp=config_var(config,'CPPFLAGS').replace('$(top_srcdir)','../..').replace('$(top_builddir)','..')
 cc=config_var(config,'CC');req(cc.startswith(str(tool/'bin')+'/') and cc.endswith('-clang'),'wrong compiler')
 args_compile=[cc,'-DHAVE_CONFIG_H','-I.','-I../../lib','-I..']+shlex.split(cpp)+shlex.split(flags)+['-c','../../lib/core.c','-o','modified-core.o']
 cmd_run(args_compile,build/'lib',out/'modified-core-compile.txt')
 modified=build/'lib/modified-core.o';req(modified.is_file() and marker.encode() in modified.read_bytes() and sha(modified)!=sha(core),'modified object absent or unchanged')
 req(exports(nm,core)==exports(nm,modified),'modified core public/global defined symbol set differs')
 # Replace exactly one static archive member with source-recompiled object, preserving member byte identity and order for all others.
 shutil.copyfile(modified,core);cmd_run([str(ar),'r',str(archive),str(core)],build/'lib',out/'archive-replace.txt')
 after=member_hashes(ar,archive);req(list(before)==list(after) and {k for k in before if before[k]!=after[k]}=={'core.o'} and after['core.o']==sha(modified),'unexpected libvlc.a member changes')
 cmd_run(cmd,jni,out/'modified-direct-link.txt')
 shutil.copyfile(jni/cmd[-1],installed);cmd_run(strip,jni,out/'modified-direct-strip.txt')
 data=installed.read_bytes();req(sha(installed)!=original_native and data.count(marker.encode())==1 and b'libavcodec license: LGPL' in data,'modified library marker/native bytes wrong')
 # ABI function export set unchanged on final shared library (not a functional runtime test).
 with zipfile.ZipFile(args.evidence/s['aar']) as z:
  orig=out/'baseline-libvlc.so';orig.write_bytes(z.read(f'jni/{abi}/libvlc.so'))
 def dyn(p):
  rows=subprocess.check_output([str(nm),'-D','-g','--defined-only',str(p)],text=True).splitlines()
  return sorted((l.split()[-2],l.split()[-1]) for l in rows if len(l.split())>=3)
 req(dyn(orig)==dyn(installed),'modified shared library export set differs')
 shutil.copyfile(installed,out/'modified-libvlc.so')
 (out/'modified-result.json').write_text(json.dumps({'classification':'private source-modified native relink; no APK install or legal clearance','abi':args.abi,'original_direct_baseline_sha256':original_native,'modified_native_sha256':sha(installed),'marker':marker,'modified_source_sha256':sha(src),'original_source_sha256':s['core_source_sha256'],'original_archive_members':before,'modified_archive_members':after,'only_member_changed':'core.o','defined_dynamic_symbol_set_unchanged':True,'original_link_command_sha256':s['proven_relink_log_sha256']},indent=2)+'\n')
 print('MODIFIED_SOURCE_RELINK_PASSED',args.abi,sha(installed))
if __name__=='__main__':
 p=argparse.ArgumentParser();p.add_argument('abi');p.add_argument('spec',type=P);p.add_argument('out',type=P);p.add_argument('proven',type=P);p.add_argument('evidence',type=P);run(p.parse_args())
