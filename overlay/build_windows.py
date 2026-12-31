"""Create a fresh, locally validated Windows candidate; never publish automatically."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

from package_release import package_release
from commercial_package_policy import prune_virtual_keyboard, verify_archive_omitted
from media_encoder import verify_media_folder
from media_payload_gate import verify_distribution_media, verify_zip_media
from attribution_payload import verify_notice_folder,verify_notice_archive
from release_archive import verify_release_payload
from tutorial_catalog import LESSONS
from update_policy import CURRENT, checksum

SHOTS = ('01-home', '02-live-guide', '03-movies', '04-series', '05-multiscreen',
         '06-settings', '07-movie-details', '08-series-details', '09-fullscreen-controls')


def sha256(path):
    with Path(path).open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def verify_tutorial_inventory(source, bundled):
    """Each expected Windows lesson must be present and byte-identical in the distribution."""
    source, bundled = Path(source), Path(bundled)
    expected = {name for _, name in LESSONS}
    for folder in (source, bundled):
        found = {p.name for p in folder.glob('*.mp4')}
        if found != expected:
            raise ValueError(f'Tutorial inventory mismatch in {folder}: missing {sorted(expected-found)}, unexpected {sorted(found-expected)}')
        for name in expected:
            path = folder / name
            if not path.is_file() or path.is_symlink() or path.stat().st_size < 1024:
                raise ValueError(f'Invalid tutorial: {path}')
    for name in expected:
        if sha256(source / name) != sha256(bundled / name):
            raise ValueError(f'Packaged tutorial differs: {name}')
    return len(expected)


def verify_smoke_evidence(folder):
    folder = Path(folder)
    for name in SHOTS:
        path = folder / (name + '.png')
        if not path.is_file() or path.stat().st_size < 100:
            raise ValueError(f'Missing visual smoke evidence: {name}')
        with path.open('rb') as stream:
            if stream.read(8) != b'\x89PNG\r\n\x1a\n':
                raise ValueError(f'Invalid visual smoke evidence: {name}')
    timings = folder / 'playback-timings.txt'
    if not timings.is_file() or not timings.read_text(encoding='utf-8').strip():
        raise ValueError('Missing playback timing evidence')


def write_checksum(archive):
    archive = Path(archive)
    sidecar = archive.with_name(archive.name + '.sha256')
    digest = sha256(archive)
    sidecar.write_text(f'{digest}  {archive.name}\n', encoding='ascii')
    if checksum(sidecar.read_bytes(), archive.name) != sha256(archive):
        raise ValueError('Release checksum verification failed')
    return sidecar


def run_step(name, arguments, cwd, logs, timeout, env=None):
    log = logs / (name + '.log')
    print(f'{name}: running (log: {log})', flush=True)
    started = time.monotonic()
    with log.open('w', encoding='utf-8') as out:
        try:
            subprocess.run([str(x) for x in arguments], cwd=cwd, env=env, stdout=out,
                           stderr=subprocess.STDOUT, timeout=timeout, check=True)
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
            raise RuntimeError(f'{name} failed; see {log}') from exc
    print(f'{name}: passed in {time.monotonic()-started:.1f}s', flush=True)


def build(root):
    root = Path(root).resolve()
    if sys.platform != 'win32':
        raise RuntimeError('The Windows executable must be built and tested on Windows.')
    if sys.version_info[:2] != (3, 12):
        raise RuntimeError('Use Python 3.12 for the Windows release build.')
    evidence = root / 'build-checks'
    evidence.mkdir(exist_ok=True)
    run = Path(tempfile.mkdtemp(prefix=f'{CURRENT}-', dir=evidence))
    print(f'Fresh build workspace: {run}', flush=True)
    logs = run / 'logs'; logs.mkdir()
    dist = run / 'dist'; work = run / 'work'; spec = run / 'spec'; spec.mkdir()
    release_dir = root / 'release'; release_dir.mkdir(exist_ok=True)
    py = sys.executable
    env = dict(os.environ, PYTHONUNBUFFERED='1', PYTHONUTF8='1')
    verify_media_folder(root / 'commercial_media')
    verify_notice_folder(root / 'attribution')
    run_step('01-unit-tests', [py, '-m', 'unittest', 'discover', '-s', 'tests', '-v'], root, logs, 600, env)
    run_step('02-generate-tutorials', [py, 'generate_tutorials.py'], root, logs, 1800, env)
    source_shots = run / 'source-visuals'
    source_env = dict(env, ELITE_SMOKE_SCREENSHOTS=str(source_shots))
    run_step('03-source-smoke', [py, 'smoke.py'], root, logs, 300, source_env)
    verify_smoke_evidence(source_shots)
    name = f'EliteVision{CURRENT}'
    run_step('04-compile', [py, '-m', 'PyInstaller', '--noconfirm', '--clean', '--windowed', '--onedir',
             '--distpath', dist, '--workpath', work, '--specpath', spec, '--name', name,
             '--add-data', f'{root / "elite_icon.png"};.', '--add-data', f'{root / "smoke_video.mp4"};.',
             '--add-data', f'{root / "smoke_hls"};smoke_hls', '--add-data', f'{root / "tutorials"};tutorials',
             '--add-data', f'{root / "commercial_media"};commercial_media', '--add-data', f'{root / "attribution"};attribution', '--exclude-module', 'imageio_ffmpeg', '--collect-all', 'PySide6.QtMultimedia',
             '--collect-all', 'PySide6.QtMultimediaWidgets', '--exclude-module', 'PySide6.QtVirtualKeyboard', root / 'launcher.py'], root, logs, 1800, env)
    exe = dist / name / (name + '.exe')
    if not exe.is_file() or exe.stat().st_size == 0:
        raise ValueError('Missing compiled executable')
    removed = prune_virtual_keyboard(dist)
    (logs / '04-commercial-payload.log').write_text('Pruned only Qt Virtual Keyboard module paths:\n' + '\n'.join(removed) + '\n', encoding='utf-8')
    verify_distribution_media(dist)
    verify_notice_folder(dist / name / '_internal' / 'attribution')
    verify_tutorial_inventory(root / 'tutorials', dist / name / '_internal' / 'tutorials')
    for file in ('Install.ps1', 'Uninstall.ps1', 'Install.cmd', 'README.md'):
        shutil.copy2(root / file, dist / file)
    packaged_shots = run / 'packaged-visuals'
    smoke_log = logs / '05-packaged-smoke-detail.log'
    packaged_env = dict(env, ELITE_SMOKE_SCREENSHOTS=str(packaged_shots), ELITE_SMOKE_LOG=str(smoke_log))
    run_step('05-packaged-smoke', [exe, '--smoke-test'], exe.parent, logs, 300, packaged_env)
    verify_smoke_evidence(packaged_shots)
    if not smoke_log.is_file() or 'Smoke test passed' not in smoke_log.read_text(encoding='utf-8'):
        raise ValueError('Packaged smoke test did not record a successful result')
    # Keep the candidate archive and checksum together; expose neither before all gates pass.
    staging = run / 'validated-output'; staging.mkdir()
    archive = staging / f'EliteVision-{CURRENT}-Windows-x64.zip'
    package_release(dist, archive, CURRENT)
    verify_release_payload(archive, CURRENT)
    verify_archive_omitted(archive)
    verify_zip_media(archive)
    verify_notice_archive(archive, CURRENT)
    write_checksum(archive)
    (staging / "VALIDATION-ONLY.txt").write_text("Private validation candidate; do not publish, install as stable, or use update index. Unsupported static or dynamic HDR metadata retains original.\n", encoding="utf-8")
    final = release_dir / run.name
    staging.rename(final)
    print(f'Candidate passed build gates: {final}\nEvidence: {run}', flush=True)
    print('Native update handoff and real-device acceptance remain separate manual tests.', flush=True)
    return final


if __name__ == '__main__':
    build(Path(__file__).resolve().parent)
