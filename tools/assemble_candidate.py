#!/usr/bin/env python3
"""Produce the exact experimental candidate by applying reviewed source overlays."""
from pathlib import Path, PurePosixPath
import hashlib
import stat
import sys
import zipfile

BASE_SHA = "8516caafb33426ac502d78c52c28c2fc70f9dfd97cb51f0b619e083c70f657c6"
BASE = Path(sys.argv[1])
OUTPUT = Path(sys.argv[2])
OVERLAY = Path(__file__).resolve().parents[1] / "overlay"

MAIN_ACTIVITY = "app/src/main/java/com/freeview/tv/MainActivity.java"
MAIN_BEFORE = "bdbe1add9ecc52a4fc71501d2619bceb1f1a185539e95fea9513b6098a69a0d7"
MAIN_AFTER = "b09cc2ee9791334a857a70f6313f21aa24301c21f781b63d11f4167012cc7b94"
MAIN_OLD = '  new AlertDialog.Builder(this).setTitle("Offline video player").setItems(new String[]{"Standard player","Native player (experimental)","Original MJPEG/FLAC (experimental)","Original player demo"},(d,i)->{if(i==0)offlineVideo1335(source);else if(i==1)openOfflineNative4217(source);else {stopPlayback();Intent trial=new Intent(this,com.freeview.tv.proprietary.OriginalOutputActivity.class);if(i==2)trial.setData(source).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(trial);}}).setNegativeButton("Cancel",null).show();'
MAIN_NEW = '  new AlertDialog.Builder(this).setTitle("Offline video player").setItems(new String[]{"Standard player","Native player (experimental)","Original MJPEG/FLAC (experimental)","Original player demo","Original HEVC/FLAC (experimental)","Original HEVC/FLAC demo","Original HLS demo"},(d,i)->{if(i==0)offlineVideo1335(source);else if(i==1)openOfflineNative4217(source);else {stopPlayback();Intent trial=new Intent(this,com.freeview.tv.proprietary.OriginalOutputActivity.class);if(i==2||i==4)trial.setData(source).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);if(i==4||i==5)trial.putExtra(com.freeview.tv.proprietary.OriginalOutputActivity.EXPERIMENT_HEVC,true);if(i==6)trial.putExtra(com.freeview.tv.proprietary.OriginalOutputActivity.EXPERIMENT_HLS_DEMO,true);if(i==5||i==6)trial.putExtra(com.freeview.tv.proprietary.OriginalOutputActivity.EXPERIMENT_FULL_HD_DEMO,true);startActivity(trial);}}).setNegativeButton("Cancel",null).show();'

def patch_main_activity(data):
    if hashlib.sha256(data).hexdigest() != MAIN_BEFORE or data.count(MAIN_OLD.encode()) != 1:
        raise SystemExit("unexpected baseline MainActivity for exact R85 offline menu patch")
    patched = data.replace(MAIN_OLD.encode(), MAIN_NEW.encode(), 1)
    if hashlib.sha256(patched).hexdigest() != MAIN_AFTER:
        raise SystemExit("R85 MainActivity patch hash mismatch")
    # The R191 MainActivity is the exact already verified experimental base.
    import json, os, subprocess, tempfile
    folder = Path(__file__).resolve().parent / "firestick-ui"
    pins = json.loads((folder / "pins.json").read_text(encoding="utf-8"))
    patch = folder / "MainActivity.patch"
    if hashlib.sha256(patched).hexdigest() != pins["baseline_main_sha256"] or hashlib.sha256(patch.read_bytes()).hexdigest() != pins["patch_sha256"]:
        raise SystemExit("Firestick UI baseline or code patch mismatch")
    reference = os.environ.get("ELITE_FIRESTICK_REFERENCE_MAIN")
    if reference:
        p = Path(reference)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_bytes(patched)
    with tempfile.TemporaryDirectory() as directory:
        file = Path(directory) / "MainActivity.java"
        file.write_bytes(patched)
        subprocess.run(["patch", "--batch", "--forward", "--fuzz=0", str(file), "-i", str(patch)], check=True)
        patched = file.read_bytes()
    if hashlib.sha256(patched).hexdigest() != pins["candidate_main_sha256"]:
        raise SystemExit("exact Firestick UI output mismatch")
    for rel, digest in pins["code_files"].items():
        file = OVERLAY / rel
        if not file.is_file() or hashlib.sha256(file.read_bytes()).hexdigest() != digest:
            raise SystemExit("exact Firestick UI code file mismatch: " + rel)
    return patched

if hashlib.sha256(BASE.read_bytes()).hexdigest() != BASE_SHA:
    raise SystemExit("baseline SHA-256 mismatch")
changes = {p.relative_to(OVERLAY).as_posix(): p for p in OVERLAY.rglob("*") if p.is_file()}
if not changes:
    raise SystemExit("empty overlay")
with zipfile.ZipFile(BASE) as original, zipfile.ZipFile(OUTPUT, "w", zipfile.ZIP_DEFLATED) as result:
    if original.testzip() is not None:
        raise SystemExit("baseline ZIP integrity failure")
    seen = set()
    changed = 0
    for entry in original.infolist():
        name = entry.filename
        safe = PurePosixPath(name)
        if safe.is_absolute() or ".." in safe.parts or name in seen or stat.S_ISLNK(entry.external_attr >> 16):
            raise SystemExit("unsafe or duplicate baseline entry")
        seen.add(name)
        if name in changes:
            data = changes.pop(name).read_bytes()
            if data == original.read(entry):
                raise SystemExit("unchanged overlay: " + name)
            result.writestr(entry, data)
            changed += 1
        elif name == MAIN_ACTIVITY:
            result.writestr(entry, patch_main_activity(original.read(entry)))
            changed += 1
        else:
            result.writestr(entry, original.read(entry))
    for name, file in sorted(changes.items()):
        if not name.startswith(("app/src/main/", "tests/", "tools/")):
            raise SystemExit("unexpected overlay path: " + name)
        # GitHub archives and local checkout mtimes differ. Normalize new entries
        # so the identical reviewed source produces identical ZIP bytes on the
        # same compression implementation, independent of filesystem timestamps.
        info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
        info.create_system = 3
        info.compress_type = zipfile.ZIP_DEFLATED
        info.external_attr = (0o100755 if file.stat().st_mode & 0o111 else 0o100644) << 16
        result.writestr(info, file.read_bytes())
        changed += 1
if changed == 0:
    raise SystemExit("no source changes")
with zipfile.ZipFile(OUTPUT) as result:
    if result.testzip() is not None:
        raise SystemExit("candidate ZIP integrity failure")
print(f"Packaged {changed} changed source files")
print("Candidate SHA-256:", hashlib.sha256(OUTPUT.read_bytes()).hexdigest())
