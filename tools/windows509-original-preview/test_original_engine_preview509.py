import hashlib,os,pathlib,tempfile,unittest
from original_engine_preview509 import OriginalEngine,synthetic_flac,library_name

class OriginalEnginePreviewTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.folder=pathlib.Path(__file__).resolve().parents[1]/'native-engine'
        if not (cls.folder/library_name()).exists():raise unittest.SkipTest('Private native engine binary absent; no default route')
        cls.engine=OriginalEngine(cls.folder)
    def test_exact_native_chain_and_replay(self):
        r=self.engine.exact_preview()
        self.assertEqual((r['packets'],r['samples'],r['pcm_samples'],r['transform_samples']),(2,32,16,32))
        self.assertEqual(r['digest'],'9edd9443572a2b40eccba5f1484c0dacd7bd239b3a50b32db096adb04fa7aa50')
    def test_malformed_crc_and_container(self):
        media,_=synthetic_flac()
        mutated=media[:-1]+bytes([media[-1]^1])
        with self.assertRaises(ValueError):self.engine.finite_flac(mutated)
        for bad in (b'',b'bad',media[:9],bytes(65537)):
            with self.assertRaises(ValueError):self.engine.finite_flac(bad)
    def test_wrong_pin_fails_before_load(self):
        with tempfile.TemporaryDirectory() as d:
            root=pathlib.Path(d);(root/library_name()).write_bytes(b'not a library');(root/'engine.sha256').write_text('0'*64)
            with self.assertRaises(ValueError):OriginalEngine(root)
if __name__=='__main__':unittest.main()
