#!/usr/bin/env python3
"""Assemble a validated Windows 506 candidate from the approved Windows 502 source."""
from pathlib import Path, PurePosixPath
import hashlib
import stat
import sys
from zipfile import ZipFile, ZIP_DEFLATED
base,out=map(Path,sys.argv[1:3])
assert hashlib.sha256(base.read_bytes()).hexdigest()=='bf2875416b3c19f2542c3eae98df39d6f3b44a7c725e7c953157f49f84a767ab', 'baseline digest mismatch'
overlay=Path(__file__).resolve().parents[1]/'overlay'
changes={p.relative_to(overlay).as_posix():p for p in overlay.rglob('*') if p.is_file()}
with ZipFile(base) as original, ZipFile(out,'w',ZIP_DEFLATED) as result:
    assert original.testzip() is None
    seen=set()
    updated=0
    for entry in original.infolist():
        n=entry.filename
        path=PurePosixPath(n)
        assert not path.is_absolute() and '..' not in path.parts and n not in seen and not stat.S_ISLNK(entry.external_attr>>16)
        seen.add(n)
        data=original.read(n)
        if n in changes:
            replacement=changes.pop(n).read_bytes()
            assert replacement!=data,n
            data=replacement;updated+=1
        result.writestr(entry,data)
    for n,p in sorted(changes.items()):
        result.write(p,n);updated+=1
    assert updated==28,updated
with ZipFile(out) as z:assert z.testzip() is None
print('Windows 506 candidate SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
