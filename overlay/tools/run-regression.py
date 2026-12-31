"""Bounded parallel standalone Java regression, with ordered results."""
import concurrent.futures
import hashlib
import tempfile
import shutil
import os
from pathlib import Path
import re
import subprocess
import sys


def run_suite(source, classes, timeout):
    package = re.search(r'^package ([\w.]+);', source.read_text(encoding='utf-8'), re.M)
    name = source.stem
    qualified = f'{package.group(1)}.{name}' if package else name
    try:
        result = subprocess.run(['java', '-ea', '-cp', classes, qualified],
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                text=True, timeout=timeout)
        return name, result.returncode == 0, result.stdout.strip()
    except subprocess.TimeoutExpired:
        return name, False, f'Timed out after {timeout}s'
    except OSError as exc:
        return name, False, str(exc)


REFERENCE = {'AacPacketReferenceComparison', 'AacReferenceComparison', 'MkvSeekReference4364R13', 'NonSilentMp4Reference'}

def reference_suite(name, classes, timeout, manifest, digest):
    java = ['java', '-ea', '-cp', classes, 'com.freeview.tv.proprietary.' + name, manifest, digest]
    fixtures = sorted(Path('tests/fixtures/r12-rates').glob('*.aac')) + sorted(Path('tests/fixtures/r13-surround').glob('surround*.aac'))
    if name in {'AacPacketReferenceComparison', 'AacReferenceComparison'} and (not fixtures or not all(p.is_file() and p.stat().st_size > 0 for p in fixtures)):
        return False, 'Required AAC reference fixtures are missing or empty'
    with tempfile.TemporaryDirectory() as work:
        if name == 'AacPacketReferenceComparison':
            cmd = java + [str(p) for p in fixtures]
        elif name == 'AacReferenceComparison':
            cmd = [sys.executable, 'tools/compare-aac-reference.py', manifest, digest] + [str(p) for p in fixtures]
        elif name == 'NonSilentMp4Reference':
            pcm = str(Path(work) / 'reference.pcm')
            subprocess.run(['ffmpeg', '-v', 'error', '-ignore_editlist', '1', '-i', 'tests/fixtures/r10-avc-chord.mp4', '-map', '0:a:0', '-f', 's16le', '-acodec', 'pcm_s16le', '-y', pcm], check=True, timeout=timeout)
            cmd = java + [pcm]
        else:
            cmd = java
        r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=timeout)
        return r.returncode == 0, r.stdout.strip()

def main():
    workers = max(1, min(8, int(os.environ.get('ELITE_TEST_JOBS', '4'))))
    timeout = max(1, int(os.environ.get('ELITE_TEST_TIMEOUT', '60')))
    sources = sorted(Path('tests').glob('*.java'))
    if not sources:
        print('FAIL: no standalone Java suites found')
        return 1
    manifest = os.environ.get('ELITE_AAC_MANIFEST', '')
    digest = os.environ.get('ELITE_AAC_SHA256', '')
    required = os.environ.get('ELITE_REQUIRE_REFERENCE', '0') == '1'
    if manifest or digest:
        if not manifest or not re.fullmatch('[0-9a-fA-F]{64}', digest) or not Path(manifest).is_file() or not shutil.which('ffmpeg'):
            print('FAIL: reference lane requires reviewed manifest, SHA256 and FFmpeg')
            return 1
        manifest = str(Path(manifest).resolve())
        if hashlib.sha256(Path(manifest).read_bytes()).hexdigest() != digest.lower():
            print('FAIL: reference manifest digest mismatch')
            return 1
    refs = [p for p in sources if p.stem in REFERENCE]
    if {p.stem for p in refs} != REFERENCE:
        print('FAIL: expected reference utilities missing')
        return 1
    sources = [p for p in sources if p.stem not in REFERENCE]
    passed = failed = deferred = 0
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as executor:
        for name, ok, output in executor.map(lambda p: run_suite(p, sys.argv[1], timeout), sources):
            status = 'PASS' if ok else 'FAIL'
            print(f'{name}: {status} {output}', flush=True)
            passed += int(ok)
            failed += int(not ok)
    for source in refs:
        name = source.stem
        if not manifest:
            print(f'{name}: DEFERRED external reviewed AAC manifest and digest required', flush=True)
            deferred += 1
            continue
        try:
            ok, output = reference_suite(name, sys.argv[1], max(timeout, 600), manifest, digest)
        except (OSError, subprocess.SubprocessError) as exc:
            ok, output = False, str(exc)
        print(f'{name}: {"PASS" if ok else "FAIL"} {output}', flush=True)
        passed += int(ok)
        failed += int(not ok)
    print(f'Summary: {passed} passed, {failed} failed, {deferred} deferred', flush=True)
    return int(failed != 0 or (required and deferred != 0))


if __name__ == '__main__':
    sys.exit(main())
