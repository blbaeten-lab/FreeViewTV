"""Exact tested source candidates only; no production packaging or signing."""
from pathlib import Path, PurePosixPath
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo
import sys, hashlib, json, re, struct

ABIS={
    "arm64-v8a":("arm64","b5344a18c596d9a622e46445063f80b04c11cb0dc5fa3bce50f570ff34a22bdd",2,183,"d3656180a4fe79425cab3e4d87debf1071bb3f8d"),
    "armeabi-v7a":("armv7","9d45ea863794e8c7dcde724adb5f58e0b2c2e1be2deeee2ac45f1dd7873771b8",1,40,"c86fff3ad8bc4f3236a066d0aa5d586324f1bbba"),
    "x86_64":("x86_64","cfeab50e2a40b6ab06bd2eef2c02a23edf257935bb812432db6719503f435e4d",2,62,"e72e106f22e2850a6c1ded0848722504ab8de54f")
}
TREE="51cd6594e1e0fde1173801b1b0e1ce0df9dd216c"
JNI="965e8648717076654f463ae64ee1d008d7ff282d"
ANDROID="c85e5c1fd74c8e4182eaef56349976c96cebdc76"
VLC_BASE="c9dde25a62c4612d71250c4eb845154e0ea9e13e"
NATIVE={"libc++_shared.so","libvlc.so","libvlcjni.so"}
REV="res/values/values.xml"
ORIG="    implementation 'org.videolan.android:libvlc-all:3.6.5'"
NEW="""    implementation files('libs/libvlc-dual-arm-validated.aar')
    implementation 'androidx.annotation:annotation:1.7.1'
    implementation 'androidx.legacy:legacy-support-v4:1.0.0'"""
GPL_FLAG=re.compile(rb"(?<![A-Za-z0-9_-])--enable-gpl(?![A-Za-z0-9_-])",re.I)
GPL_MARKER=re.compile(rb"lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*GPL\b",re.I)

def require(condition,message):
    if not condition: raise ValueError(message)
def sha(b):return hashlib.sha256(b).hexdigest()
def read_zip(path):
    result={}
    with ZipFile(path) as z:
        for item in z.infolist():
            if item.is_dir():continue
            n=item.filename
            require(n not in result and not PurePosixPath(n).is_absolute() and ".." not in PurePosixPath(n).parts and "\\" not in n,"unsafe/duplicate ZIP path")
            require(not item.flag_bits&1 and item.file_size<=256*1024*1024,"unexpected ZIP entry")
            result[n]=z.read(item)
    return result
def native_payload(entries,base,abis):
    expected={base+abi+"/"+n for abi in abis for n in NATIVE}
    actual={n:b for n,b in entries.items() if n.lower().endswith(".so")}
    require(set(actual)==expected,"unexpected/missing native entries")
    for n,b in actual.items():
        abi=n.split("/")[1]
        _,_,cls,machine,_=ABIS[abi]
        require(len(b)>64 and b[:4]==b"\x7fELF" and b[4]==cls and b[5:7]==b"\x01\x01" and struct.unpack_from("<HHI",b,16)==(3,machine,1),"wrong ELF identity "+n)
        if abi=="armeabi-v7a":require(struct.unpack_from("<I",b,36)[0]&0xff000000==0x05000000,"wrong ARM EABI")
        require(not GPL_FLAG.search(b) and not GPL_MARKER.search(b),"GPL payload marker "+n)
        if n.endswith("/libvlc.so"):require(b"libavcodec license: LGPL" in b and b"FFmpeg version" in b,"missing actual positive LGPL/FFmpeg marker")
    return actual
def verify_aar(path,abi):
    require(sha(path.read_bytes())==ABIS[abi][1],"unexpected source AAR SHA")
    entries=read_zip(path);native=native_payload(entries,"jni/",[abi])
    return entries,native
def from_artifact(directory,abi):
    label,_,_,_,commit=ABIS[abi]
    gate=(directory/"native-gate.txt").read_text().splitlines()
    require(gate==["exit=0","gate=artifact-only-build-passed-physical-and-legal-review-outstanding"],"native source gate not passed")
    audit=json.loads((directory/"native-config-audit.json").read_text())
    require(audit["passed"] is True and audit["expected_abi"]==abi and not audit["errors"],"native audit not passed")
    lines=(directory/"pinned-commits.txt").read_text().splitlines()
    require(lines[:8]==["Android "+ANDROID,"JNI "+JNI,"962235e79cbaafe88055d38eba089a4f73117667","VLC base "+VLC_BASE,"dbf99e117748beefa8a65bf55faff6528751a41d","Patched VLC",commit,TREE],"source pin mismatch")
    path=directory/f"LibVLC-3.6.5-{label}-license-l-VALIDATION-CANDIDATE.aar"
    entries,native=verify_aar(path,abi)
    return path,entries,native
def neutralize_revision(data,commit):
    marker=f'<string name="build_vlc_revision" translatable="false">{commit[:10]}</string>'.encode()
    require(data.count(marker)==1,"unexpected build revision resource")
    return data.replace(marker,b'<string name="build_vlc_revision" translatable="false">tree-51cd6594e1</string>')
def assemble_dual(a_dir,v_dir,dest,evidence):
    a,ae,an=from_artifact(a_dir,"arm64-v8a");v,ve,vn=from_artifact(v_dir,"armeabi-v7a")
    am={k:b for k,b in ae.items() if k not in an};vm={k:b for k,b in ve.items() if k not in vn}
    require(set(am)==set(vm) and len(am)==44,"non-native entry set differs")
    differences=[k for k in am if am[k]!=vm[k]]
    require(differences==[REV],"unproven non-native difference: "+str(differences))
    ar=neutralize_revision(am[REV],ABIS["arm64-v8a"][4]);vr=neutralize_revision(vm[REV],ABIS["armeabi-v7a"][4])
    require(ar==vr,"non-native resource beyond proven revision differs")
    am[REV]=ar
    merged={**am,**an,**vn}
    require(len(merged)==50,"duplicate or missing class/resource/native entries")
    dest.parent.mkdir(parents=True,exist_ok=True)
    with ZipFile(dest,"w",ZIP_DEFLATED,compresslevel=9) as z:
        for n,b in sorted(merged.items()):
            info=ZipInfo(n,(1980,1,1,0,0,0));info.compress_type=ZIP_DEFLATED;info.external_attr=0o100644<<16
            z.writestr(info,b,compresslevel=9)
    require(read_zip(dest)==merged,"assembled AAR content differs")
    native_payload(merged,"jni/",["arm64-v8a","armeabi-v7a"])
    data={"classification":"isolated dual ARM validation only; no license/device clearance","aar_sha256":sha(dest.read_bytes()),"patched_vlc_tree":TREE,
          "non_native_count":len(am),"proof":"43 identical non-native entries; one resource differs only by generated rebase commit, normalized to explicitly labeled common tree",
          "revision_resource_sha256":sha(ar),"inputs":{abi:{"aar_sha256":ABIS[abi][1],"patched_commit":ABIS[abi][4]} for abi in ["arm64-v8a","armeabi-v7a"]},
          "native_sha256":{n:sha(b) for n,b in {**an,**vn}.items()},"passed":True}
    evidence.write_text(json.dumps(data,indent=2)+"\n");print(json.dumps(data,indent=2));return data
def prepare(source,aar):
    g=source/"app/build.gradle";s=g.read_text()
    old="ndk { abiFilters 'armeabi-v7a', 'arm64-v8a' }"
    require(s.count(ORIG)==1 and s.count(old)==1 and "versionCode 4365" in s,"stable 4365 baseline mismatch")
    s=s.replace(ORIG,NEW)
    require("org.videolan.android:libvlc-all" not in s,"Maven LibVLC remains")
    g.write_text(s)
    dest=source/"app/libs/libvlc-dual-arm-validated.aar";dest.parent.mkdir(exist_ok=True)
    dest.write_bytes(aar.read_bytes())
def audit_apk(aar,apk,evidence,abis):
    original=read_zip(aar);expected=native_payload(original,"jni/",abis)
    actual=native_payload(read_zip(apk),"lib/",abis)
    require({n.removeprefix("jni/"):b for n,b in expected.items()}=={n.removeprefix("lib/"):b for n,b in actual.items()},"APK native bytes do not exactly match AAR")
    data={"classification":"isolated APK validation only","aar_sha256":sha(aar.read_bytes()),"apk_sha256":sha(apk.read_bytes()),"native_sha256":{n:sha(b) for n,b in actual.items()},"passed":True}
    evidence.write_text(json.dumps(data,indent=2)+"\n");print(json.dumps(data,indent=2))
if __name__=="__main__":
    cmd=sys.argv[1];args=list(map(Path,sys.argv[2:]))
    if cmd=="merge":assemble_dual(*args)
    elif cmd=="prepare":prepare(*args)
    elif cmd=="audit-arm":audit_apk(*args,["arm64-v8a","armeabi-v7a"])
    elif cmd=="prepare-x86":
        directory,dest=args
        path,_,_=from_artifact(directory,"x86_64");dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(path.read_bytes())
    elif cmd=="audit-x86":
        verify_aar(args[0],"x86_64");audit_apk(*args,["x86_64"])
    else:raise SystemExit("unknown validation command")
