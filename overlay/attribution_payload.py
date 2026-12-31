"""Private validation attribution bundle; checks only notice resources, not replaceable libraries."""
from pathlib import Path
import hashlib
import json
import zipfile

EXPECTED_MANIFEST_SHA256 = 'e3efc947fec38ee69ac3c616aecd70d5db394b08348dd1086baee0e7e8404f8c'
EXPECTED_ENTRY_COUNT = 77

def digest(data):
    return hashlib.sha256(data).hexdigest()

def manifest_bytes(data):
    if digest(data) != EXPECTED_MANIFEST_SHA256:
        raise ValueError('Attribution manifest checksum mismatch')
    manifest=json.loads(data)
    if manifest.get('format') != 1 or len(manifest.get('entries',[])) != EXPECTED_ENTRY_COUNT:
        raise ValueError('Attribution manifest inventory mismatch')
    paths=[e.get('path') for e in manifest['entries']]
    if len(set(paths)) != len(paths) or any(not isinstance(p,str) or not p.startswith('notices/') or Path(p).parent.as_posix()!='notices' or not p.endswith('.txt') or '\\' in p for p in paths):
        raise ValueError('Invalid attribution resource paths')
    return manifest

def checked_bytes(entry,data):
    if len(data) != entry['size'] or digest(data) != entry['sha256']:
        raise ValueError('Attribution notice checksum mismatch: '+entry['path'])
    return data

def verify_notice_folder(folder):
    folder=Path(folder)
    mf=folder/'manifest.json'
    if not mf.is_file() or mf.is_symlink():
        raise ValueError('Attribution manifest missing')
    manifest=manifest_bytes(mf.read_bytes())
    expected={e['path'] for e in manifest['entries']} | {'manifest.json'}
    actual={p.relative_to(folder).as_posix() for p in folder.rglob('*') if p.is_file()}
    if actual != expected:raise ValueError('Attribution folder inventory mismatch')
    for entry in manifest['entries']:
        path=folder/entry['path']
        if path.is_symlink() or path.parent.is_symlink():raise ValueError('Unexpected notice symlink')
        checked_bytes(entry,path.read_bytes())
    return manifest

def verify_notice_archive(archive, version):
    prefix=f'EliteVision{version}/_internal/attribution/'
    with zipfile.ZipFile(archive) as z:
        files=[n for n in z.namelist() if n.startswith(prefix) and not n.endswith('/')]
        if len(set(files)) != len(files):raise ValueError('Duplicate packaged attribution entries')
        manifest=manifest_bytes(z.read(prefix+'manifest.json'))
        expected={prefix+e['path'] for e in manifest['entries']}|{prefix+'manifest.json'}
        if set(files)!=expected:raise ValueError('Packaged attribution inventory mismatch')
        for entry in manifest['entries']:checked_bytes(entry,z.read(prefix+entry['path']))
    return manifest
