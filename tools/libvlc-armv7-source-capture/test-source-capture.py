"""Local comparison/source-tar regression; optional actual previous artifact cross-check."""
import hashlib
import importlib.util
import io
import json
import subprocess
import sys
import tarfile
import tempfile
import unittest
import zipfile
from pathlib import Path

HERE=Path(__file__).parent
SPEC=importlib.util.spec_from_file_location("compare",HERE/"compare-baseline.py")
compare=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(compare)
PRIOR=Path(sys.argv.pop(1)) if len(sys.argv)>1 else None


def baseline_inputs(work, payload):
    ev=work/"evidence";ev.mkdir()
    (ev/"source-tree-identity.json").write_text(json.dumps({"trees":payload["trees"]}))
    for key,value in payload["archive_tar_sha256"].items():
        (ev/("source-"+key+"-archive.sha256")).write_text(value+"\n")
    (ev/"contrib-downloads.sha256").write_text("".join(v+"  "+k+"\n" for k,v in payload["contrib_downloads"].items()))
    return ev


class CaptureTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory();self.work=Path(self.temp.name)
        self.baseline=HERE/"baseline-armv7.json"
        self.data=json.loads(self.baseline.read_text())
        self.ev=baseline_inputs(self.work,self.data)

    def tearDown(self):
        self.temp.cleanup()

    @unittest.skipUnless(PRIOR and PRIOR.is_file(),"Actual prior artifact path optional")
    def test_actual_prior_artifact_exact_rehash(self):
        self.assertEqual(compare.file_sha(PRIOR),self.data["artifact_zip_sha256"])
        aar=self.work/"old.aar"
        with zipfile.ZipFile(PRIOR) as z:
            aar.write_bytes(z.read("LibVLC-3.6.5-armv7-license-l-VALIDATION-CANDIDATE.aar"))
        result=compare.compare(self.baseline,aar,self.ev)
        self.assertEqual(result["outcome"],"AAR_BYTES_MATCH_FOR_THIS_REBUILD")
        self.assertTrue(result["native_entries"]["matches"])
        self.assertTrue(result["all_aar_entries"]["matches"])

    @unittest.skipUnless(PRIOR and PRIOR.is_file(),"Actual prior artifact path optional")
    def test_rezip_vs_native_change_and_source_mismatch(self):
        with zipfile.ZipFile(PRIOR) as z:
            original=z.read("LibVLC-3.6.5-armv7-license-l-VALIDATION-CANDIDATE.aar")
        aar=self.work/"rezip.aar"
        with zipfile.ZipFile(io.BytesIO(original)) as src,zipfile.ZipFile(aar,"w") as out:
            for e in src.infolist():
                if not e.is_dir():out.writestr(e.filename,src.read(e))
        result=compare.compare(self.baseline,aar,self.ev)
        self.assertEqual(result["outcome"],"NATIVE_BYTES_MATCH_AAR_BYTES_DIFFER")
        self.assertTrue(result["all_aar_entries"]["matches"])
        with zipfile.ZipFile(io.BytesIO(original)) as src,zipfile.ZipFile(aar,"w") as out:
            for e in src.infolist():
                if not e.is_dir():
                    data=src.read(e)
                    if e.filename=="jni/armeabi-v7a/libvlc.so":data+=b"x"
                    out.writestr(e.filename,data)
        result=compare.compare(self.baseline,aar,self.ev)
        self.assertEqual(result["outcome"],"NATIVE_BYTES_DIFFER")
        self.assertEqual(result["native_entries"]["changed"],["jni/armeabi-v7a/libvlc.so"])
        (self.ev/"contrib-downloads.sha256").write_text("a"*64+"  tarballs/new.tar.gz\n")
        result=compare.compare(self.baseline,aar,self.ev)
        self.assertEqual(result["outcome"],"SOURCE_INPUTS_DIFFER")
        self.assertFalse(result["source_tree_and_contrib_bytes_match"])

    def test_exact_contrib_raw_tar_verification(self):
        folder=self.work/"tree";(folder/"tarballs").mkdir(parents=True)
        payloads={"tarballs/.gitignore":b"ignore","tarballs/source.tar.xz":b"compressed bytes"}
        manifest=self.work/"downloads.sha256"
        for name,data in payloads.items():(folder/name).write_bytes(data)
        manifest.write_text("".join(hashlib.sha256(v).hexdigest()+"  "+k+"\n" for k,v in payloads.items()))
        tar=self.work/"contrib.tar"
        with tarfile.open(tar,"w") as out:out.add(folder/"tarballs",arcname="tarballs")
        result=subprocess.run([sys.executable,str(HERE/"verify-source-tar.py"),str(tar),str(manifest)],capture_output=True,text=True)
        self.assertEqual(result.returncode,0,result.stderr)
        manifest.write_text("0"*64+"  tarballs/source.tar.xz\n")
        result=subprocess.run([sys.executable,str(HERE/"verify-source-tar.py"),str(tar),str(manifest)],capture_output=True,text=True)
        self.assertNotEqual(result.returncode,0)

    def test_patched_archive_metadata_difference_not_tree_mismatch(self):
        base={"x":"a"};after={"x":"b"}
        self.assertFalse(compare.compare_map(base,after)["matches"])
        self.assertEqual(compare.compare_map(base,after)["changed"],["x"])

if __name__=="__main__":unittest.main(verbosity=2)
