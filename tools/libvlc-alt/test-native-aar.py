"""Local synthetic structural/marker regression; optionally reject actual existing Maven inputs."""
import importlib.util
import io
import json
import struct
import sys
import tempfile
import unittest
import warnings
import zipfile
from pathlib import Path

DIR = Path(__file__).parent
SPEC = importlib.util.spec_from_file_location("native_audit", DIR / "audit-native-aar.py")
audit_mod = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(audit_mod)
ORIGINAL = Path(sys.argv.pop(1)) if len(sys.argv) > 1 else None


def elf(abi, body=b""):
    spec = audit_mod.ABI[abi]
    cls = spec["class"]
    buf = bytearray(52 if cls == 1 else 64)
    buf[:7] = b"\x7fELF" + bytes((cls, 1, 1))
    struct.pack_into("<HHI", buf, 16, 3, spec["machine"], 1)
    struct.pack_into("<I", buf, 36 if cls == 1 else 48, 0x05000200 if cls == 1 else 0)
    return bytes(buf) + body


class AuditTests(unittest.TestCase):
    def candidate(self, abi, changes=None, duplicate=False):
        p = "jni/" + abi + "/"
        data = {p+n: elf(abi, b"\0FFmpeg version n4.4.5\0libavcodec license: LGPL version 2.1 or later\0--disable-gpl\0" if n=="libvlc.so" else b"") for n in audit_mod.NATIVE_LIBS}
        for name, value in (changes or {}).items():
            if value is None:
                data.pop(name, None)
            else:
                data[name] = value
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as z:
            for n,v in data.items():z.writestr(n,v)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore")
                    z.writestr(p+"libvlc.so",data[p+"libvlc.so"])
        return buf.getvalue()

    def run_audit(self, data, abi):
        with tempfile.TemporaryDirectory() as work:
            p = Path(work); aar = p/"input.aar";aar.write_bytes(data)
            result=audit_mod.audit(aar,p,abi)
            self.assertEqual(json.loads((p/"native-config-audit.json").read_text()),result)
            self.assertTrue((p/"archive-inventory.json").exists())
            self.assertTrue((p/"native-build-strings.txt").exists())
            return result

    def test_two_exact_abi_synthetic_good(self):
        for abi in audit_mod.ABI:
            with self.subTest(abi=abi):
                result=self.run_audit(self.candidate(abi),abi)
                self.assertTrue(result["passed"]);self.assertEqual(len(result["elf_identities"]),3)

    def test_mislabeled_machine_and_class(self):
        for abi,other in (("armeabi-v7a","x86_64"),("x86_64","armeabi-v7a")):
            result=self.run_audit(self.candidate(abi,{"jni/"+abi+"/libvlcjni.so":elf(other)}),abi)
            self.assertFalse(result["passed"]);self.assertTrue(any("class/machine" in e for e in result["errors"]))

    def test_wrong_endian_nonshared_or_missing_eabi(self):
        for offset,value in [(5,2),(16,2),(39,4)]:
            data=bytearray(elf("armeabi-v7a"));data[offset]=value
            result=self.run_audit(self.candidate("armeabi-v7a",{"jni/armeabi-v7a/libvlcjni.so":bytes(data)}),"armeabi-v7a")
            self.assertFalse(result["passed"])

    def test_gpl_config_and_license_fail_even_nul_delimited(self):
        for abi in audit_mod.ABI:
            for marker in (b"\0--enable-gpl\0",b"libavcodec license: GPL version 3",b"libavformat license: GPL"):
                result=self.run_audit(self.candidate(abi,{"jni/"+abi+"/libvlcjni.so":elf(abi,marker)}),abi)
                self.assertFalse(result["passed"]);self.assertTrue(any("GPL-enabled" in e for e in result["errors"]))

    def test_missing_positive_markers_fail(self):
        for marker in (b"FFmpeg version n4.4.5",b"libavcodec license: LGPL",b""):
            abi="x86_64"; result=self.run_audit(self.candidate(abi,{"jni/"+abi+"/libvlc.so":elf(abi,marker)}),abi)
            self.assertFalse(result["passed"])

    def test_foreign_abi_extra_missing_duplicate_and_path_traversal_fail(self):
        abi="armeabi-v7a"
        for change in ({"jni/x86_64/libvlc.so":elf("x86_64")},{"jni/"+abi+"/unknown.so":elf(abi)},{"jni/"+abi+"/libvlcjni.so":None},{"../unsafe":b"bad"}):
            self.assertFalse(self.run_audit(self.candidate(abi,change),abi)["passed"])
        self.assertFalse(self.run_audit(self.candidate(abi,duplicate=True),abi)["passed"])

    @unittest.skipUnless(ORIGINAL and ORIGINAL.is_file(),"Original AAR path optional")
    def test_actual_original_maven_native_subset_rejected(self):
        with zipfile.ZipFile(ORIGINAL) as src:
            for abi in audit_mod.ABI:
                buf=io.BytesIO()
                with zipfile.ZipFile(buf,"w") as dst:
                    for n in audit_mod.NATIVE_LIBS:
                        p="jni/"+abi+"/"+n
                        dst.writestr(p,src.read(p))
                result=self.run_audit(buf.getvalue(),abi)
                self.assertFalse(result["passed"])
                self.assertTrue(any("GPL-enabled" in e for e in result["errors"]))
                self.assertEqual(len(result["elf_identities"]),3)

if __name__=="__main__":unittest.main(verbosity=2)
