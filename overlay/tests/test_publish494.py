import tempfile, unittest
from pathlib import Path
from unittest.mock import patch, Mock
import publish_windows as p
class Publish494(unittest.TestCase):
    def test_public_manifest_waits_for_propagation(self):
        read=Mock(side_effect=[OSError(),p.CURRENT-1,p.CURRENT]); sleep=Mock()
        p.verify_public_manifest(read,sleep)
        self.assertEqual(sleep.call_count,2)
    def test_public_manifest_never_reports_stale_success(self):
        with self.assertRaisesRegex(ValueError,'public updater URL'):
            p.verify_public_manifest(lambda:p.CURRENT-1, lambda _:None)
    def test_newer_public_manifest_refused(self):
        with self.assertRaises(RuntimeError):p.verify_public_manifest(lambda:p.CURRENT+1,lambda _:None)
    def test_exact_validated_marker_used_for_multiple_candidates(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d)
            for name in ('a','b'):
                folder=root/'release'/f'{p.CURRENT}-{name}';folder.mkdir(parents=True);(folder/'windows-update.json').touch()
            (root/'last-validated-release.txt').write_text(str(folder))
            with patch.object(p,'validate') as validate:
                self.assertEqual(p.choose_folder(root),folder.resolve());validate.assert_called_once_with(folder.resolve())
            (root/'last-validated-release.txt').write_text(str(root/'outside'))
            with self.assertRaises(ValueError):p.choose_folder(root)
