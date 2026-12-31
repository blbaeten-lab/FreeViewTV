"""Fail-closed APK/AAR native configuration audit. Not license clearance."""
import hashlib
import json
import re
import sys
import zipfile
from pathlib import Path

NATIVE = "jni/arm64-v8a/"
EXPECTED = {NATIVE + x for x in ("libvlc.so", "libvlcjni.so", "libc++_shared.so")}
GPL_CONFIG = re.compile(rb"(?:^|[\s'\"])--enable-gpl(?:$|[\s'\"])", re.I)
GPL_LICENSE = re.compile(rb"lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*GPL\b", re.I)
LGPL_LICENSE = re.compile(rb"libavcodec license:\s*LGPL\b", re.I)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def audit(aar, out):
    result = {"classification": "validation candidate; not legal clearance", "expected_abi": "arm64-v8a", "native_entries": [], "notice_filenames": [], "errors": []}
    evidence = []
    with zipfile.ZipFile(aar) as z:
        names = [n for n in z.namelist() if not n.endswith("/")]
        if len(set(names)) != len(names):
            result["errors"].append("Duplicate ZIP entry names")
        inventory = []
        for n in names:
            b = z.read(n)
            inventory.append({"path": n, "size": len(b), "sha256": sha(b)})
            if re.search(r"license|copying|notice|copyright", n, re.I):
                result["notice_filenames"].append(n)
            if n.endswith(".so"):
                result["native_entries"].append(n)
                if not n.startswith(NATIVE):
                    result["errors"].append("Unexpected native ABI or native path: " + n)
                if b[:4] != b"\x7fELF":
                    result["errors"].append("Invalid ELF: " + n)
                if GPL_CONFIG.search(b) or GPL_LICENSE.search(b):
                    result["errors"].append("Embedded GPL-enabled FFmpeg configuration/license marker: " + n)
                for s in re.findall(rb"[ -~]{12,}", b):
                    if (b"FFmpeg version" in s or b"--enable-gpl" in s or b"--disable-gpl" in s
                            or b"license: GPL" in s or b"license: LGPL" in s
                            or b"--host=aarch64-linux-android" in s or b"--arch=aarch64" in s):
                        evidence.append(n + ": " + s.decode("ascii", "replace"))
        missing = EXPECTED - set(result["native_entries"])
        if missing:
            result["errors"].append("Missing expected ARM64 native files: " + ", ".join(sorted(missing)))
        if NATIVE + "libvlc.so" in names:
            vlc = z.read(NATIVE + "libvlc.so")
            if not LGPL_LICENSE.search(vlc):
                result["errors"].append("No positive libavcodec LGPL license marker in bundled VLC; manual inspection required")
            if b"FFmpeg version" not in vlc:
                result["errors"].append("No positive FFmpeg version marker in bundled VLC")
        (out / "archive-inventory.json").write_text(json.dumps(inventory, indent=2) + "\n")
    (out / "native-build-strings.txt").write_text("\n".join(dict.fromkeys(evidence)) + "\n")
    result["passed"] = not result["errors"]
    (out / "native-config-audit.json").write_text(json.dumps(result, indent=2) + "\n")
    return result

if __name__ == "__main__":
    result = audit(Path(sys.argv[1]), Path(sys.argv[2]))
    print(json.dumps(result, indent=2))
    raise SystemExit(0 if result["passed"] else 1)
