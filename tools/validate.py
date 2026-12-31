#!/usr/bin/env python3
"""Build one native shared library; all tests link to it, never compile module C into runners."""
import hashlib,json,os,pathlib,platform,re,subprocess,sys
P=pathlib.Path
root=P(__file__).resolve().parents[1]
os.chdir(root)
work=root/'work'
evidence=work/'evidence'
evidence.mkdir(parents=True,exist_ok=True)
meta=json.loads((root/'module-expectations.json').read_text())
pins=json.loads((root/'source-pins.json').read_text())
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
for rel,digest in pins.items():
    if sha(root/rel)!=digest:raise RuntimeError('source mismatch '+rel)
for name,m in meta.items():
    original=root/'modules'/name/'original-source-pins.json'
    if sha(original)!=m['source_pins_sha256']:raise RuntimeError('original module manifest mismatch '+name)
    old=json.loads(original.read_text())
    for rel,digest in old['files'].items():
        if rel.startswith(('src/','include/')) and not rel.endswith('module.modulemap'):dest=root/rel
        elif rel.startswith(('tests/','reference-java/','swift/')):dest=root/'modules'/name/rel
        else:continue
        if sha(dest)!=digest:raise RuntimeError('original byte identity mismatch '+name+'/'+rel)
def run(args,label,cwd=root):
    a=[str(x) for x in args]
    proc=subprocess.run(a,cwd=cwd,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,encoding='utf-8',errors='replace')
    (evidence/(label+'.txt')).write_text('$ '+' '.join(a)+'\n'+proc.stdout,encoding='utf-8')
    if proc.returncode:print(proc.stdout,flush=True);raise RuntimeError(label+' failed')
    print(label+': '+proc.stdout.strip()[-750:],flush=True)
    return proc.stdout
def require(b,reason):
    if not b:raise RuntimeError(reason)
system=platform.system()
win=system=='Windows'; mac=system=='Darwin'
require(win or mac or system=='Linux','unsupported platform')
reuse='--reuse-local-vectors' in sys.argv
if reuse and system!='Linux':raise RuntimeError('local fixture reuse is Linux-only')
if win:
    run(['where','cl'],'msvc-path')
    run(['where','dumpbin'],'dumpbin-path')
else:
    run(['clang' if mac else 'cc','--version'],'compiler-version')
    if mac:run(['swift','--version'],'swift-version')
java_home=os.environ.get('JAVA_HOME')
java=P(java_home)/'bin'/('java.exe' if win else 'java') if java_home else 'java'
javac=P(java_home)/'bin'/('javac.exe' if win else 'javac') if java_home else 'javac'
for name,m in meta.items():
    d=root/'modules'/name; classes=work/('classes-'+name);classes.mkdir(exist_ok=True)
    j=sorted((d/'reference-java').glob('*.java'))+sorted((d/'tests').glob('*.java'))
    vector=work/(name+'.vectors')
    if not reuse:
        run([javac,'-d',classes,*j],name+'-javac')
        run([java,'-Xmx512m','-ea','-cp',classes,m.get('java_package','com.freeview.tv.proprietary')+'.'+m['generator'],vector],name+'-java')
    require(sha(vector)==m['vector_sha256'],name+' exact vector hash')
    (evidence/(name+'-vector-sha.txt')).write_text(sha(vector)+'\n')
exports=set(re.findall(r'^    (elite_\w+)$',(root/'elite_original_engine.def').read_text(),re.M))
require(len(exports)==43,'export contract')
src=sorted((root/'src').glob('*.c'))
include=root/'include'
def validate_build(tag,ubsan=False):
    b=work/tag;b.mkdir(exist_ok=True)
    lib=b/('elite_original_engine.dll' if win else 'libelite_original_engine.dylib' if mac else 'libelite_original_engine.so')
    compiler='clang' if mac else 'cc'
    flags=['-std=c11','-Wall','-Wextra','-Werror','-pedantic','-I'+str(include)]
    if not mac:flags+=['-Wconversion','-Wsign-conversion']
    flags+=['-O1','-g','-fsanitize=undefined','-fno-sanitize-recover=all'] if ubsan else ['-O2']
    if win:
        run(['cl','/nologo','/TC','/std:c11','/O2','/W4','/WX','/LD','/I'+str(include),*src,'/link','/DEF:'+str(root/'elite_original_engine.def'),'/OUT:'+str(lib),'/IMPLIB:'+str(b/'elite_original_engine.lib')],tag+'-dll-build',b)
        exp=run(['dumpbin','/exports',lib],tag+'-exports',b)
        got=set(re.findall(r'\b(elite_(?:hevc|cabac|mkv|ts|flac|audio|aac)_\w+)\b',exp))
    else:
        format_flags=['-dynamiclib','-Wl,-install_name,@rpath/libelite_original_engine.dylib'] if mac else ['-shared','-Wl,-soname,libelite_original_engine.so']
        run([compiler,*flags,'-fPIC',*format_flags,*src,'-o',lib],tag+'-shared-build',b)
        exp=run(['nm','-gU' if mac else '-D','--defined-only',lib] if not mac else ['nm','-gU',lib],tag+'-exports',b)
        got=set(re.findall(r'\b_?(elite_(?:hevc|cabac|mkv|ts|flac|audio|aac)_\w+)\b',exp))
    require(got==exports,'export set mismatch '+str(got^exports))
    (evidence/(tag+'-library-sha.txt')).write_text(sha(lib)+'\n')
    def link_test(source,label,vector=None,swift=False):
        exe=b/(label+('.exe' if win else ''))
        if win:
            run(['cl','/nologo','/TC','/std:c11','/O2','/W4','/WX','/I'+str(include),source,'/Fe:'+str(exe),'/link',str(b/'elite_original_engine.lib')],tag+'-'+label+'-build',b)
            dep=run(['dumpbin','/dependents',exe],tag+'-'+label+'-dependency',b)
        elif swift:
            run(['swiftc','-O','-I',include,source,'-L',b,'-lelite_original_engine','-Xlinker','-rpath','-Xlinker','@loader_path','-o',exe],tag+'-'+label+'-build',b)
            dep=run(['otool','-L',exe],tag+'-'+label+'-dependency',b)
        else:
            rpath='@loader_path' if mac else '$ORIGIN'
            run([compiler,*flags,source,'-L'+str(b),'-lelite_original_engine','-Wl,-rpath,'+rpath,'-o',exe],tag+'-'+label+'-build',b)
            dep=run(['otool','-L',exe] if mac else ['ldd',exe],tag+'-'+label+'-dependency',b)
        require((lib.name.lower() in dep.lower()) if win else (lib.name in dep), label+' must dynamically depend on exact shared library')
        if not win and not mac:require(str(lib) in dep,label+' wrong loaded shared path')
        out=run([exe,*([vector] if vector else [])],tag+'-'+label+'-result',b)
        return out
    out=link_test(root/'tests/engine_link.c','unified',work/'flac.vectors')
    require('five video math modules, 8/10 bit, 32 reconstructed output samples' in out and '32 exact signed PCM samples through each Matroska and TS PES route' in out and 'AAC synthetic-prefix symbols -7,42; PCM/G711 and distinct WAV/ACM IMA outputs' in out,'cross-module gate')
    if win:require(str(lib).lower() in out.lower(),'actual loaded DLL path not exact')
    for name,m in meta.items():
        out=link_test(root/'modules'/name/'tests/reference_runner.c',name+'-c',work/(name+'.vectors'))
        require('output FNV1a64='+m['fnv'] in out and m['exact_count'] in out,name+' C exact output')
        if mac:
            out=link_test(root/'modules'/name/'swift'/m['swift'],name+'-swift',work/(name+'.vectors'),True)
            require('output FNV1a64='+m['fnv'] in out and m['exact_count'] in out,name+' Swift exact output')
    if mac:
        out=link_test(root/'swift/SwiftEngineLink.swift','unified-swift',work/'flac.vectors',swift=True)
        require('five video math modules, 8/10 bit, 32 reconstructed output samples' in out and '32 exact signed PCM samples through each Matroska and TS PES route' in out and 'AAC synthetic-prefix symbols -7,42; PCM/G711 and distinct WAV/ACM IMA outputs' in out,'Swift cross-module gate')
    print('PASS '+tag+' one shared library, 43 exports, all ten exact reference runners linked')
validate_build('native')
if system=='Linux':validate_build('ubsan',True)
