"""Verify exact raw file paths and hashes of captured contrib tar against build inventory."""
import hashlib
import sys
import tarfile
from pathlib import Path

path, manifest = map(Path, sys.argv[1:])
expected = {}
for line in manifest.read_text().splitlines():
    digest, name = line.split(None, 1)
    if name in expected or not name.startswith("tarballs/"):
        raise SystemExit("invalid expected contrib inventory")
    expected[name] = digest
actual = {}
with tarfile.open(path, "r:") as archive:
    for member in archive:
        if member.isdir():
            continue
        if not member.isfile() or member.name in actual:
            raise SystemExit("unexpected member in source tar")
        with archive.extractfile(member) as stream:
            actual[member.name] = hashlib.file_digest(stream, "sha256").hexdigest()
if actual != expected:
    raise SystemExit("source tar content does not match exact contrib file inventory")
print(f"Verified {len(actual)} exact contrib files in source archive")
