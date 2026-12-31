"""Fail-closed isolated single-ABI LibVLC AAR payload audit. Not license clearance."""
import hashlib
import json
import re
import struct
import sys
import zipfile
from pathlib import Path, PurePosixPath

ABI = {
    "armeabi-v7a": {"class": 1, "machine": 40, "tuple": "arm-linux-androideabi", "arch": "arm"},
    "x86_64": {"class": 2, "machine": 62, "tuple": "x86_64-linux-android", "arch": "x86_64"},
}
NATIVE_LIBS = {"libvlc.so", "libvlcjni.so", "libc++_shared.so"}
GPL_CONFIG = re.compile(rb"(?<![A-Za-z0-9_-])--enable-gpl(?![A-Za-z0-9_-])", re.I)
GPL_LICENSE = re.compile(rb"lib(?:avcodec|avformat|avutil|swscale|swresample|postproc) license:\s*GPL\b", re.I)
LGPL_LICENSE = re.compile(rb"libavcodec license:\s*LGPL\b", re.I)
FFMPEG = re.compile(rb"FFmpeg version[ :]", re.I)
MAX_ENTRY = 256 * 1024 * 1024
MAX_TOTAL = 512 * 1024 * 1024


def sha(data):
    return hashlib.sha256(data).hexdigest()


def elf_identity(data):
    if len(data) < 52 or data[:4] != b"\x7fELF" or data[4] not in (1, 2) or data[5:7] != b"\x01\x01":
        raise ValueError("not little-endian ELF")
    cls = data[4]
    if len(data) < (52 if cls == 1 else 64):
        raise ValueError("truncated ELF header")
    etype, machine, version = struct.unpack_from("<HHI", data, 16)
    if etype != 3 or version != 1:
        raise ValueError("not shared-object ELF")
    flags = struct.unpack_from("<I", data, 36 if cls == 1 else 48)[0]
    return {"class": cls, "machine": machine, "type": etype, "flags": f"0x{flags:08x}"}


def audit(aar, out, expected_abi):
    if expected_abi not in ABI:
        raise ValueError("Unapproved validation ABI")
    spec = ABI[expected_abi]
    native = "jni/" + expected_abi + "/"
    expected = {native + n for n in NATIVE_LIBS}
    result = {"classification": "validation candidate; not legal clearance", "expected_abi": expected_abi,
              "expected_target_tuple": spec["tuple"], "native_entries": [], "elf_identities": {},
              "notice_filenames": [], "errors": []}
    evidence, inventory = [], []
    with zipfile.ZipFile(aar) as z:
        entries = [e for e in z.infolist() if not e.is_dir()]
        names = [e.filename for e in entries]
        if len(set(names)) != len(names):
            result["errors"].append("Duplicate ZIP entry names")
        if any(PurePosixPath(n).is_absolute() or ".." in PurePosixPath(n).parts or "\\" in n for n in names):
            result["errors"].append("Unsafe ZIP entry path")
        if sum(e.file_size for e in entries) > MAX_TOTAL or any(e.file_size > MAX_ENTRY or e.flag_bits & 1 for e in entries):
            result["errors"].append("Unexpected AAR size or encrypted entry")
        else:
            for entry in entries:
                n = entry.filename
                data = z.read(entry)
                inventory.append({"path": n, "size": len(data), "sha256": sha(data)})
                if re.search(r"license|copying|notice|copyright", n, re.I):
                    result["notice_filenames"].append(n)
                if n.lower().endswith(".so"):
                    result["native_entries"].append(n)
                    if n not in expected:
                        result["errors"].append("Unexpected native ABI or library path: " + n)
                    try:
                        ident = elf_identity(data)
                        result["elf_identities"][n] = ident
                        if ident["class"] != spec["class"] or ident["machine"] != spec["machine"]:
                            result["errors"].append("ELF class/machine does not match selected ABI: " + n)
                        if expected_abi == "armeabi-v7a" and int(ident["flags"], 16) & 0xFF000000 != 0x05000000:
                            result["errors"].append("ARM ELF does not identify EABI5: " + n)
                    except ValueError as exc:
                        result["errors"].append("Invalid ELF: " + n + ": " + str(exc))
                    if GPL_CONFIG.search(data) or GPL_LICENSE.search(data):
                        result["errors"].append("Embedded GPL-enabled FFmpeg configuration/license marker: " + n)
                    for string in re.findall(rb"[ -~]{12,}", data):
                        if (b"FFmpeg version" in string or b"--enable-gpl" in string or b"--disable-gpl" in string
                                or b"license: GPL" in string or b"license: LGPL" in string
                                or ("--host=" + spec["tuple"]).encode() in string
                                or ("--arch=" + spec["arch"]).encode() in string):
                            evidence.append(n + ": " + string.decode("ascii", "replace"))
                    if n == native + "libvlc.so":
                        if not LGPL_LICENSE.search(data):
                            result["errors"].append("No positive libavcodec LGPL license marker in bundled VLC")
                        if not FFMPEG.search(data):
                            result["errors"].append("No positive FFmpeg version marker in bundled VLC")
        missing = expected - set(result["native_entries"])
        if missing:
            result["errors"].append("Missing expected selected-ABI native files: " + ", ".join(sorted(missing)))
    (out / "archive-inventory.json").write_text(json.dumps(inventory, indent=2) + "\n")
    (out / "native-build-strings.txt").write_text("\n".join(dict.fromkeys(evidence)) + "\n")
    result["passed"] = not result["errors"]
    (out / "native-config-audit.json").write_text(json.dumps(result, indent=2) + "\n")
    return result


if __name__ == "__main__":
    if len(sys.argv) != 4:
        raise SystemExit("Usage: audit-native-aar.py AAR EVIDENCE_DIR ABI")
    result = audit(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3])
    print(json.dumps(result, indent=2))
    raise SystemExit(0 if result["passed"] else 1)
