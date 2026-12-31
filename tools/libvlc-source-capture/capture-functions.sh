#!/usr/bin/env bash
# Sourced by build-arm64-source-capture.sh. Preserve immutable source and selected relink inputs.
readonly CORE=/source-core CONTRIB_SOURCE=/source-contrib RELINK=/relink-inputs
readonly MAX_CORE_BYTES=$((1024*1024*1024)) MAX_CONTRIB_BYTES=$((2*1024*1024*1024))
readonly MAX_RELINK_RAW=$((8*1024*1024*1024)) MAX_RELINK_BYTES=$((2*1024*1024*1024))
mkdir -p "$CORE" "$CONTRIB_SOURCE" "$RELINK"
file_size(){ stat -c %s "$1"; }
ensure_cap(){ test "$(file_size "$1")" -le "$2" || { rm -f "$1"; echo 'Capture exceeded artifact cap; archive withheld, do not claim completeness'; return 1; }; }
archive_git(){
  local key="$1" repo="$2" ref="$3" temp="$WORK/capture-$1.tar"
  git -C "$repo" archive "$ref" > "$temp"
  sha256sum "$temp" | awk '{print $1}' > "$EVIDENCE/source-$key-archive.sha256"
  gzip -1 -n -c "$temp" > "$CORE/$key.tar.gz"
  rm "$temp"
  ensure_cap "$CORE/$key.tar.gz" "$MAX_CORE_BYTES"
}
capture_core(){
  # Source trees are authoritative; exact prior patched tree, not generated rebased commit hash.
  python3 - "$WORK" "$EVIDENCE" <<'PY'
import json,subprocess,sys
from pathlib import Path
work,ev=map(Path,sys.argv[1:]); baseline=json.load(open('/validation/baseline-arm64.json'))
def git(p,*args):return subprocess.check_output(['git','-C',str(p),*args],text=True).strip()
refs={'android':(work,'HEAD'),'jni':(work/'libvlcjni','HEAD'),'vlc_base':(work/'libvlcjni/vlc','c9dde25a62c4612d71250c4eb845154e0ea9e13e'),'vlc_patched':(work/'libvlcjni/vlc','HEAD')}
trees={k:git(p,'rev-parse',ref+'^{tree}') for k,(p,ref) in refs.items()}
commits={k:git(p,'rev-parse',ref) for k,(p,ref) in refs.items()}
(ev/'source-tree-identity.json').write_text(json.dumps({'trees':trees,'commits':commits,'prior_trees_match':trees==baseline['trees']},indent=2)+'\n')
if trees!=baseline['trees']:raise SystemExit('Source tree differs from prior validated candidate')
# No silent missing submodules in the archive; git archive does not include submodule bodies.
for k,(p,ref) in refs.items():
 mode=git(p,'ls-tree','-r',ref)
 if any(line.startswith('160000 ') for line in mode.splitlines()):
  raise SystemExit('Gitlink present; corresponding source requires explicit submodule capture')
PY
  archive_git android "$WORK" HEAD
  archive_git jni "$WORK/libvlcjni" HEAD
  archive_git vlc_base "$WORK/libvlcjni/vlc" "$VLC_BASE"
  archive_git vlc_patched "$WORK/libvlcjni/vlc" HEAD
  git -C "$WORK/libvlcjni/vlc" diff --binary "$VLC_BASE" HEAD > "$CORE/vlc-base-to-patched.diff"
  git -C "$WORK/libvlcjni/vlc" format-patch --stdout "$VLC_BASE"..HEAD > "$CORE/vlc-20-applied-patches.mbox"
  tar -czf "$CORE/jni-original-patches.tar.gz" -C "$WORK/libvlcjni" libvlc/patches
  cp /validation/build-arm64-source-capture.sh /validation/capture-functions.sh /validation/compare-baseline.py /validation/audit-aar.py "$CORE/"
  cp /validation/baseline-arm64.json "$EVIDENCE/"
  cp /validation/vlc-android-arm64-build-image-{manifest,config}.json "$EVIDENCE/"
  cp "$WORK/gradle/wrapper/gradle-wrapper.properties" "$EVIDENCE/"
  sha256sum "$WORK/gradle/wrapper/gradle-wrapper.jar" "$WORK/gradle/wrapper/gradle-wrapper.properties" > "$EVIDENCE/gradle-wrapper.sha256"
  dpkg-query -W -f='${Package}\t${Version}\n' > "$EVIDENCE/host-packages.tsv"
}
capture_postbuild_sources(){
  local contrib="$WORK/libvlcjni/vlc/contrib" build="$WORK/libvlcjni/vlc/build-android-aarch64-linux-android" jni="$WORK/libvlcjni/libvlc"
  # Save tracked source modifications made by the build, if any; archives represent the verified checked-out trees.
  for label in android jni vlc; do
    case "$label" in android) repo="$WORK";; jni) repo="$WORK/libvlcjni";; vlc) repo="$WORK/libvlcjni/vlc";; esac
    git -C "$repo" status --porcelain --untracked-files=no > "$EVIDENCE/postbuild-$label-tracked-status.txt"
    git -C "$repo" diff --binary HEAD > "$CORE/postbuild-$label-tracked.diff"
  done
  # Preserve all exact downloaded source tarballs and git hash sidecars. Never recompress individual source tarballs.
  test -s "$EVIDENCE/contrib-downloads.sha256"
  test "$(find "$contrib/tarballs" -type l -print -quit)" = ""
  (cd "$contrib" && sha256sum -c "$EVIDENCE/contrib-downloads.sha256") > "$EVIDENCE/contrib-original-files-verified.txt"
  tar -cf "$CONTRIB_SOURCE/contrib-tarballs-exact.tar" -C "$contrib" tarballs
  ensure_cap "$CONTRIB_SOURCE/contrib-tarballs-exact.tar" "$MAX_CONTRIB_BYTES"
  python3 /validation/verify-source-tar.py "$CONTRIB_SOURCE/contrib-tarballs-exact.tar" "$EVIDENCE/contrib-downloads.sha256"
  cp "$EVIDENCE/contrib-downloads.sha256" "$CONTRIB_SOURCE/"
  # Copy package license notices as files, not only hashes. Paths remain relative and exact.
  (cd "$WORK/libvlcjni/vlc"; find contrib -type f \( -iname 'license*' -o -iname 'copying*' -o -iname 'notice*' -o -iname 'copyright*' \) -print0 | sort -z > "$EVIDENCE/contrib-notice-paths.nul")
  tar --null -czf "$CORE/contrib-notices.tar.gz" -C "$WORK/libvlcjni/vlc" -T "$EVIDENCE/contrib-notice-paths.nul"
  ensure_cap "$CORE/contrib-notices.tar.gz" "$MAX_CORE_BYTES"
  cp /validation/BUILD-RELINK-REVIEW.md /validation/verify-source-tar.py "$CORE/"
  for dir in "$CORE" "$CONTRIB_SOURCE"; do
    (cd "$dir"; find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS; sha256sum -c SHA256SUMS >/dev/null)
  done
}
capture_relink(){
  local contrib="$WORK/libvlcjni/vlc/contrib" build="$WORK/libvlcjni/vlc/build-android-aarch64-linux-android" jni="$WORK/libvlcjni/libvlc"
  # Include exact generated static modules/redefined symbols, native archives, JNI objects, headers,
  # package metadata, build flags, and any response file. This is a selected relink evidence set,
  # not a tested relink package or a redistribution entitlement.
  test -s "$build/lib/.libs/libvlc.a";test -s "$build/src/.libs/libvlccore.a";test -s "$build/compat/.libs/libcompat.a"
  test -s "$build/ndk/libvlcjni-modules.c";test -s "$build/ndk/libvlcjni-symbols.c"
  test -n "$(find "$build/install/lib/vlc/plugins" -name 'lib*plugin.a' -type f -print -quit)"
  test -n "$(find "$contrib/aarch64-linux-android/lib" -name '*.a' -type f -print -quit)"
  test -n "$(find "$jni/jni/obj" -name '*.o' -type f -print -quit)"
  (
    cd "$WORK"
    find libvlcjni/vlc/build-android-aarch64-linux-android libvlcjni/vlc/contrib/aarch64-linux-android libvlcjni/libvlc/jni -type f \
      \( -name '*.a' -o -name '*.o' -o -name '*.lo' -o -name '*.la' -o -name '*.h' -o -name '*.pc' -o -name '*.rsp' -o -name '*.cmd' -o -name '*.d' -o -name 'Android.mk' -o -name 'Application.mk' -o -name 'config.h' -o -name 'config.status' -o -name 'config.log' -o -name 'libvlcjni-modules.c' -o -name 'libvlcjni-symbols.c' -o -name 'dummy.cpp' \) \
      -print0 | sort -zu > "$EVIDENCE/relink-input-paths.nul"
  )
  python3 - "$WORK" "$EVIDENCE" "$MAX_RELINK_RAW" <<'PY'
import hashlib,json,sys,os
from pathlib import Path
work,ev=map(Path,sys.argv[1:3]);cap=int(sys.argv[3]);paths=(ev/'relink-input-paths.nul').read_bytes().split(b'\0')
rows=[];total=0
for raw in filter(None,paths):
 p=work/os.fsdecode(raw)
 if p.is_symlink() or not p.is_file():raise SystemExit('Unexpected relink input '+str(p))
 size=p.stat().st_size;total+=size
 with p.open('rb') as f:h=hashlib.file_digest(f,'sha256').hexdigest()
 rows.append({'path':os.fsdecode(raw),'size':size,'sha256':h})
(ev/'relink-input-inventory.json').write_text(json.dumps({'count':len(rows),'raw_bytes':total,'files':rows},indent=2)+'\n')
if not rows or total>cap:raise SystemExit('Relink evidence set exceeds approved raw cap or is empty; no archive')
PY
  tar --null -cf - -C "$WORK" -T "$EVIDENCE/relink-input-paths.nul" | gzip -1 -n > "$RELINK/selected-relink-inputs.tar.gz"
  ensure_cap "$RELINK/selected-relink-inputs.tar.gz" "$MAX_RELINK_BYTES"
  cp "$EVIDENCE/relink-input-inventory.json" "$RELINK/"
  # Reconstruct selected module and pkg-config link input evidence from the actual build.
  find "$build/install/lib/vlc/plugins" -name 'lib*plugin.a' -type f -print > "$EVIDENCE/redefined-vlc-module-paths.txt"
  (cd "$contrib/aarch64-linux-android/lib/pkgconfig"; PKG_CONFIG_PATH="$PWD" PKG_CONFIG_LIBDIR="$PWD" pkg-config --libs $(ls *.pc | sed -e 's/\.pc$//' | xargs)) > "$EVIDENCE/contrib-pkg-config-link-flags.txt"
  sha256sum "$build/ndk/libvlcjni-modules.c" "$build/ndk/libvlcjni-symbols.c" "$jni/jni/Android.mk" > "$EVIDENCE/generated-relink-source.sha256"
  (cd "$RELINK"; find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS; sha256sum -c SHA256SUMS >/dev/null)
  python3 - "$EVIDENCE" <<'PYMANIFEST'
from pathlib import Path
import hashlib,json,sys
out=Path(sys.argv[1]); rows=[]
for root in map(Path,('/source-core','/source-contrib','/relink-inputs')):
 for p in sorted(root.rglob('*')):
  if p.is_file():
   with p.open('rb') as f:h=hashlib.file_digest(f,'sha256').hexdigest()
   rows.append({'group':root.name,'name':str(p.relative_to(root)),'bytes':p.stat().st_size,'sha256':h})
(out/'source-bundle-manifest.json').write_text(json.dumps(rows,indent=2)+'\n')
PYMANIFEST
}
