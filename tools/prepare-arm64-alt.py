"""Artifact-only Android candidate from exact validated ARM64 libvlc; no public release."""
from pathlib import Path
from zipfile import ZipFile
import sys, hashlib, json, re
SHA='b5344a18c596d9a622e46445063f80b04c11cb0dc5fa3bce50f570ff34a22bdd'
ORIG="    implementation 'org.videolan.android:libvlc-all:3.6.5'"
NEW="""    implementation files('libs/libvlc-arm64-validated.aar')
    implementation 'androidx.annotation:annotation:1.7.1'
    implementation 'androidx.legacy:legacy-support-v4:1.0.0'"""
def sha(b): return hashlib.sha256(b).hexdigest()
def extract(p, prefix):
    with ZipFile(p) as z:
        names=[n for n in z.namelist() if n.endswith('.so')]
        assert len(names)==len(set(names)), 'duplicate entries'
        assert set(names)=={prefix+n for n in ('libc++_shared.so','libvlc.so','libvlcjni.so')}, names
        return {n.removeprefix(prefix):z.read(n) for n in names}
def verify(aar):
    assert sha(aar.read_bytes())==SHA, 'unexpected AAR SHA'
    libs=extract(aar,'jni/arm64-v8a/')
    for b in libs.values():
        assert b[:4]==b'\x7fELF' and b[4]==2 and b[5]==1 and int.from_bytes(b[18:20],'little')==183, 'wrong ELF architecture'
        assert not re.search(rb"(?:^|[\s'\"])--enable-gpl(?:$|[\s'\"])",b,re.I)
        assert not re.search(rb'lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*GPL\b',b,re.I)
    assert b'libavcodec license: LGPL' in libs['libvlc.so']
    return libs
def prepare(source,aar):
    verify(aar)
    g=source/'app/build.gradle'
    s=g.read_text()
    old="ndk { abiFilters 'armeabi-v7a', 'arm64-v8a' }"
    assert s.count(ORIG)==1 and s.count(old)==1, 'baseline gradle mismatch'
    s=s.replace(ORIG,NEW).replace(old,"ndk { abiFilters 'arm64-v8a' }")
    assert 'org.videolan.android:libvlc-all' not in s
    g.write_text(s)
    dest=source/'app/libs/libvlc-arm64-validated.aar';dest.parent.mkdir(exist_ok=True)
    dest.write_bytes(aar.read_bytes())
def audit(aar,apk,out):
    expected=verify(aar); actual=extract(apk,'lib/arm64-v8a/')
    assert expected==actual, 'APK native libraries are not byte-identical to checked AAR'
    payload={'classification':'arm64-only unsigned verification candidate; not license or device acceptance','aar_sha256':SHA,'apk_sha256':sha(apk.read_bytes()),'native_matches':{n:sha(x) for n,x in actual.items()},'passed':True}
    out.write_text(json.dumps(payload,indent=2)+'\n')
    print(json.dumps(payload,indent=2))
if __name__=='__main__':
    mode=sys.argv[1]
    if mode=='prepare': prepare(*map(Path,sys.argv[2:]))
    elif mode=='audit': audit(*map(Path,sys.argv[2:]))
    else: raise SystemExit('expected prepare or audit')
