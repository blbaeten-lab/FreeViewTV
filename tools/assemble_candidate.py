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
        else:
            result.writestr(entry, original.read(entry))
    for name, file in sorted(changes.items()):
        if not name.startswith(("app/src/main/", "tests/", "tools/")):
            raise SystemExit("unexpected overlay path: " + name)
        result.write(file, name)
        changed += 1
if changed == 0:
    raise SystemExit("no source changes")
with zipfile.ZipFile(OUTPUT) as result:
    if result.testzip() is not None:
        raise SystemExit("candidate ZIP integrity failure")
print(f"Packaged {changed} changed source files")
print("Candidate SHA-256:", hashlib.sha256(OUTPUT.read_bytes()).hexdigest())
