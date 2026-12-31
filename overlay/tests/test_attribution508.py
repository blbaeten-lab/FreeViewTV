from pathlib import Path
import shutil
import tempfile
import unittest
import zipfile
from attribution_payload import verify_notice_folder,verify_notice_archive,EXPECTED_ENTRY_COUNT

ROOT=Path(__file__).resolve().parents[1]/'attribution'
class Attribution508Tests(unittest.TestCase):
    def test_verified_actual_source_notice_bundle(self):
        m=verify_notice_folder(ROOT)
        self.assertEqual(len(m['entries']),EXPECTED_ENTRY_COUNT)
        self.assertIn('commercial notice review',m['status'])
        self.assertIn('No license or sale clearance',m['limitations'])
        self.assertTrue(any('FreeType Team' in e['scope'] for e in m['entries']))
        self.assertTrue(any('Standalone FFmpeg / Kvazaar' in e['group'] for e in m['entries']))
    def test_changed_or_missing_notice_and_manifest_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            dst=Path(temp)/'attribution';shutil.copytree(ROOT,dst)
            m=verify_notice_folder(dst);p=dst/m['entries'][0]['path'];original=p.read_bytes();p.write_bytes(original+b'x')
            with self.assertRaises(ValueError):verify_notice_folder(dst)
            p.write_bytes(original);p.unlink()
            with self.assertRaises(ValueError):verify_notice_folder(dst)
            p.write_bytes(original);(dst/'unexpected.txt').write_text('extra')
            with self.assertRaises(ValueError):verify_notice_folder(dst)
            (dst/'unexpected.txt').unlink();mf=dst/'manifest.json';mf.write_bytes(mf.read_bytes()+b' ')
            with self.assertRaises(ValueError):verify_notice_folder(dst)
    def test_exact_frozen_archive_validation(self):
        with tempfile.TemporaryDirectory() as temp:
            out=Path(temp)/'bundle.zip'
            def make(tamper=False,extra=False):
                with zipfile.ZipFile(out,'w') as z:
                    for p in ROOT.rglob('*'):
                        if p.is_file():
                            data=p.read_bytes()
                            if tamper and p.name=='01-01.txt':data+=b'changed'
                            z.writestr('EliteVision508/_internal/attribution/'+p.relative_to(ROOT).as_posix(),data)
                    if extra:z.writestr('EliteVision508/_internal/attribution/extra.txt','unexpected')
            make();self.assertEqual(len(verify_notice_archive(out,508)['entries']),EXPECTED_ENTRY_COUNT)
            make(tamper=True)
            with self.assertRaises(ValueError):verify_notice_archive(out,508)
            make(extra=True)
            with self.assertRaises(ValueError):verify_notice_archive(out,508)
    def test_access_wired_inside_existing_help_section(self):
        src=(ROOT.parent/'main.py').read_text()
        self.assertIn("action(layout,'Third-party notices',self.third_party_notices,False)",src)
        self.assertIn("show_attribution(self,asset('attribution'))",src)
        builder=(ROOT.parent/'build_windows.py').read_text()
        self.assertIn("verify_notice_folder(root / 'attribution')",builder)
        self.assertIn("verify_notice_archive(archive, CURRENT)",builder)
if __name__=='__main__':unittest.main()
