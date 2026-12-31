import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import subprocess
from build_windows import verify_tutorial_inventory, verify_smoke_evidence, write_checksum, run_step, SHOTS
from tutorial_catalog import LESSONS
from update_policy import checksum

class ReleaseCandidate462(unittest.TestCase):
    def tutorial_fixture(self, root):
        source=root/'source'; bundled=root/'bundle';source.mkdir();bundled.mkdir()
        for _,name in LESSONS:
            data=(name.encode()*200)
            (source/name).write_bytes(data);(bundled/name).write_bytes(data)
        return source,bundled

    def test_all_tutorials_match(self):
        with tempfile.TemporaryDirectory() as d:
            self.assertEqual(verify_tutorial_inventory(*self.tutorial_fixture(Path(d))),12)

    def test_missing_and_old_tutorials_fail(self):
        with tempfile.TemporaryDirectory() as d:
            source,bundle=self.tutorial_fixture(Path(d));name=LESSONS[0][1]
            (bundle/name).unlink()
            with self.assertRaisesRegex(ValueError,'missing'):verify_tutorial_inventory(source,bundle)
            (bundle/name).write_bytes((source/name).read_bytes());(bundle/'lesson_00.mp4').write_bytes(b'x'*2000)
            with self.assertRaisesRegex(ValueError,'unexpected'):verify_tutorial_inventory(source,bundle)

    def test_changed_or_tiny_tutorial_fails(self):
        with tempfile.TemporaryDirectory() as d:
            source,bundle=self.tutorial_fixture(Path(d));name=LESSONS[0][1]
            (bundle/name).write_bytes(b'x'*2048)
            with self.assertRaisesRegex(ValueError,'differs'):verify_tutorial_inventory(source,bundle)
            (bundle/name).write_bytes(b'x')
            with self.assertRaisesRegex(ValueError,'Invalid tutorial'):verify_tutorial_inventory(source,bundle)

    def test_visual_evidence_required(self):
        with tempfile.TemporaryDirectory() as d:
            folder=Path(d)
            with self.assertRaisesRegex(ValueError,'Missing visual'):verify_smoke_evidence(folder)
            for name in SHOTS:(folder/(name+'.png')).write_bytes(b'\x89PNG\r\n\x1a\n'+b'x'*128)
            with self.assertRaisesRegex(ValueError,'timing'):verify_smoke_evidence(folder)
            (folder/'playback-timings.txt').write_text('HLS: 1.0 seconds')
            verify_smoke_evidence(folder)
            (folder/(SHOTS[0]+'.png')).write_bytes(b'x'*200)
            with self.assertRaisesRegex(ValueError,'Invalid visual'):verify_smoke_evidence(folder)

    def test_checksum_matches_updater_format(self):
        with tempfile.TemporaryDirectory() as d:
            archive=Path(d)/'EliteVision-462-Windows-x64.zip';archive.write_bytes(b'test artifact')
            sidecar=write_checksum(archive)
            self.assertEqual(checksum(sidecar.read_bytes(),archive.name),hashlib.sha256(archive.read_bytes()).hexdigest())

    def test_failed_and_timed_out_steps_stop(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            for exc in (subprocess.CalledProcessError(1,['test']),subprocess.TimeoutExpired(['test'],2)):
                with patch('build_windows.subprocess.run',side_effect=exc) as call:
                    with self.assertRaisesRegex(RuntimeError,'test failed'):run_step('test',['test'],root,root,2)
                    self.assertEqual(call.call_args.kwargs['timeout'],2)

    def test_version_consistency(self):
        from update_policy import CURRENT
        self.assertEqual(CURRENT,503)
        for name in ('Install.ps1','Uninstall.ps1','main.py'):
            self.assertIn('CURRENT' if name=='main.py' else str(CURRENT),Path(name).read_text(encoding='utf-8'))
