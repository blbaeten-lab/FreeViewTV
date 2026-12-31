"""Narrow validation-candidate payload policy; not a license-clearance decision."""
from pathlib import Path, PurePosixPath
import zipfile


def is_virtual_keyboard(path):
    """Qt Virtual Keyboard's DLL, input plugin, bindings, QML and translations."""
    return any('virtualkeyboard' in part.casefold() for part in
               PurePosixPath(str(path).replace('\\', '/')).parts)


def verify_omitted(names):
    hits = sorted(str(name) for name in names if is_virtual_keyboard(name))
    if hits:
        raise ValueError('Qt Virtual Keyboard must not be in this validation payload: ' + ', '.join(hits))


def prune_virtual_keyboard(dist):
    """Remove only identified module paths from the just-built distribution."""
    root = Path(dist)
    paths = list(root.rglob('*'))
    matches = [p for p in paths if is_virtual_keyboard(p.relative_to(root))]
    if any(p.is_symlink() or getattr(p, 'is_junction', lambda: False)() for p in matches):
        raise ValueError('Linked Qt Virtual Keyboard entry')
    removed = []
    for path in sorted(matches, key=lambda p: len(p.parts), reverse=True):
        if path.is_file():
            path.unlink()
        elif path.is_dir():
            path.rmdir()  # all descendants of matching directories match too
        else:
            raise ValueError(f'Unexpected Qt Virtual Keyboard entry: {path}')
        removed.append(path.relative_to(root).as_posix())
    verify_omitted(p.relative_to(root) for p in root.rglob('*'))
    return sorted(removed)


def verify_archive_omitted(archive):
    with zipfile.ZipFile(archive) as z:
        verify_omitted(z.namelist())
