"""Exact same-run source-captured candidates only; no production packaging or signing."""
from pathlib import Path, PurePosixPath
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo
import sys, hashlib, json, re, struct

ABIS={
    "arm64-v8a":("arm64","fc1421eb412475c82b5f80bc79e4e45ded25a2b36d1e2bb2906a77f79b8925b2",2,183,"d937e1b5461fea458d8069b4b4bc7f17dae5c113"),
    "armeabi-v7a":("armv7","1163bbc1dd2cab3e8e61ddbe0c7bf936bccec04e6f299a472982c3328f027377",1,40,"3824181dc6a5bf6d76db19e5b9644de987b37bd6"),
}
EVIDENCE_PINS={'arm64-v8a': {'source-bundle-manifest.json': '9f65f2523c1396c70f196b1d54f468eb6cff2bad23cdf1907ff44e853d10c2b6', 'contrib-downloads.sha256': 'ee614db14bf2de23b055d43983eec64bdae906fb72f3d1a88f0fdc8837f68060', 'source-tree-identity.json': 'b9258ccb68fb44ac0c7e9b07f358ef231f0f2d799261cce56e670945c56b9912', 'baseline-comparison.json': '0ec3a5cdcc92593d5d3755ee915818bd9d864bd2788261a54162763b2c98ecca', 'native-config-audit.json': 'ea113d1b91808a757ec2f1746d1ed4d7afc87aab0f970751712bd8dba0bf6d82', 'pinned-commits.txt': '345ac8347d2551bfbe70175cdac81f7775eb48934026e5b2ea33ffd5dc4d9f0b', 'native-gate.txt': '9dc21155ca8a0a0f78c4baaf07b4a986ab151fd00be6b503cce0f05d4b541057', 'native-build-strings.txt': '3bcad7780c30bd9261c1425478d4e677d8d946b850daca480d776fc3ac456786'}, 'armeabi-v7a': {'source-bundle-manifest.json': '20c74761db499cb3068c8718e0150597a9f2aabbd2deec1ccfba18fb7dadfee0', 'contrib-downloads.sha256': '1de3dc4a498e11cc54e0e3502db941d5ee2ee3d0bc5e5acbb6cba9bb284ce688', 'source-tree-identity.json': '1531f2aac4b590609f998dfc78c8301a05609701420dc6c32bca5855cf77d1a0', 'baseline-comparison.json': '7bc632a09170fbca3bb70b174a11e175276b8977846f7b5c4d39771682ec7f72', 'native-config-audit.json': 'a1747c6803ca6a138119f226aadfb70d8b6cdc70078e30237e4dfb3ca137b80f', 'pinned-commits.txt': '012811b1ef8275f8044173094536fb3d9d1a765550f5e5f78aaa941e637dbdd5', 'native-gate.txt': '9dc21155ca8a0a0f78c4baaf07b4a986ab151fd00be6b503cce0f05d4b541057', 'native-build-strings.txt': '53baecff678fcafc55ff1e7483e653007231d5cf6769ebde38b529930d249061'}}
CAPTURED_NATIVE_SHA={'arm64-v8a/libc++_shared.so': 'ab4e6c71b96b851de45a8a9bd86369e7dbc2130a44b3b4520564be94847910f2', 'arm64-v8a/libvlc.so': '267b15cf79e740d02dd249c34ae4e2f00b4daf5bad7e04d3d80ac1f39837cbf3', 'arm64-v8a/libvlcjni.so': '2d869a2d53a1b78f291fc0e4f1f2c3d558ad5c1b19b0b6f357a59ee1a458cec9', 'armeabi-v7a/libc++_shared.so': '092a44574c247982e265743acb1227e11a2f079a765814fef1b627dbfb2b79d5', 'armeabi-v7a/libvlc.so': 'bb0c329db9e9b3f1d1e3ea69342bc8d295b643fe80823e55c2d939a9724f9169', 'armeabi-v7a/libvlcjni.so': 'a92de01f33f14f38f928a1761a20a05d395046a8ec2b28d14eeda58823bfb473'}
TREE="51cd6594e1e0fde1173801b1b0e1ce0df9dd216c"
JNI="965e8648717076654f463ae64ee1d008d7ff282d"
ANDROID="c85e5c1fd74c8e4182eaef56349976c96cebdc76"
VLC_BASE="c9dde25a62c4612d71250c4eb845154e0ea9e13e"
NATIVE={"libc++_shared.so","libvlc.so","libvlcjni.so"}
REV="res/values/values.xml"
ORIG="    implementation 'org.videolan.android:libvlc-all:3.6.5'"
NEW="""    implementation files('libs/libvlc-dual-arm-captured.aar')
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
        require(sha(b)==CAPTURED_NATIVE_SHA[n.split("/",1)[1]],"native payload not exact source-captured SHA "+n)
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
    for name,digest in EVIDENCE_PINS[abi].items():require(sha((directory/name).read_bytes())==digest,"source evidence SHA mismatch "+name)
    gate=(directory/"native-gate.txt").read_text().splitlines()
    require(gate==["exit=0","gate=source-capture-complete-comparison-recorded-review-outstanding"],"native source gate not passed")
    audit=json.loads((directory/"native-config-audit.json").read_text())
    require(audit["passed"] is True and audit["expected_abi"]==abi and not audit["errors"],"native audit not passed")
    lines=(directory/"pinned-commits.txt").read_text().splitlines()
    require(lines[:8]==["Android "+ANDROID,"JNI "+JNI,"962235e79cbaafe88055d38eba089a4f73117667","VLC base "+VLC_BASE,"dbf99e117748beefa8a65bf55faff6528751a41d","Patched VLC",commit,TREE],"source pin mismatch")
    comparison=json.loads((directory/"baseline-comparison.json").read_text())
    require(comparison["rebuilt_aar_sha256"]==ABIS[abi][1] and comparison["source_tree_and_contrib_bytes_match"] is True and comparison["aar_byte_identical"] is False and comparison["outcome"]=="NATIVE_BYTES_DIFFER","source capture comparison mismatch")
    require(comparison["native_entries"]["changed"]==[f"jni/{abi}/libvlc.so"],"unexpected prior native comparison")
    tree=json.loads((directory/"source-tree-identity.json").read_text())
    require(tree["trees"]=={"android":"88fd9e3cdebee83ccee9deecb3451aa1e03d751e","jni":"962235e79cbaafe88055d38eba089a4f73117667","vlc_base":"dbf99e117748beefa8a65bf55faff6528751a41d","vlc_patched":TREE} and tree["commits"]=={"android":ANDROID,"jni":JNI,"vlc_base":VLC_BASE,"vlc_patched":commit} and tree["prior_trees_match"] is True,"same-run source tree identity mismatch")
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
    data={"classification":"isolated exact source-captured dual ARM validation only; no license/device clearance","aar_sha256":sha(dest.read_bytes()),"patched_vlc_tree":TREE,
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
    dest=source/"app/libs/libvlc-dual-arm-captured.aar";dest.parent.mkdir(exist_ok=True)
    dest.write_bytes(aar.read_bytes())
def audit_apk(aar,apk,evidence,abis):
    original=read_zip(aar);expected=native_payload(original,"jni/",abis)
    actual=native_payload(read_zip(apk),"lib/",abis)
    require({n.removeprefix("jni/"):b for n,b in expected.items()}=={n.removeprefix("lib/"):b for n,b in actual.items()},"APK native bytes do not exactly match AAR")
    data={"classification":"isolated source-captured APK validation only","aar_sha256":sha(aar.read_bytes()),"apk_sha256":sha(apk.read_bytes()),"native_sha256":{n:sha(b) for n,b in actual.items()},"passed":True}
    evidence.write_text(json.dumps(data,indent=2)+"\n");print(json.dumps(data,indent=2))
if __name__=="__main__":
    cmd=sys.argv[1];args=list(map(Path,sys.argv[2:]))
    if cmd=="merge":assemble_dual(*args)
    elif cmd=="prepare":prepare(*args)
    elif cmd=="audit-arm":audit_apk(*args,["arm64-v8a","armeabi-v7a"])
    else:raise SystemExit("unknown validation command")
