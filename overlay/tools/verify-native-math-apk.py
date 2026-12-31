#!/usr/bin/env python3
"""Validate the original kernel's exact two Android native members."""
from pathlib import Path
from zipfile import ZipFile
import hashlib
import struct
import sys
root=Path(__file__).resolve().parents[1]
abis={"armeabi-v7a":(1,40),"arm64-v8a":(2,183)}
with ZipFile(sys.argv[1]) as apk:
    names=[n for n in apk.namelist() if n.endswith("/libeliteoriginalmath.so")]
    expected={f"lib/{abi}/libeliteoriginalmath.so" for abi in abis}
    if set(names)!=expected or len(names)!=len(expected):
        raise SystemExit("unexpected original native APK inventory")
    for abi,(elf_class,machine) in abis.items():
        path=f"lib/{abi}/libeliteoriginalmath.so"
        actual=apk.read(path)
        source=(root/"app/src/main/jniLibs"/abi/"libeliteoriginalmath.so").read_bytes()
        if actual!=source or len(actual)<64 or actual[:5]!=b"\x7fELF"+bytes([elf_class]) or actual[5]!=1 or struct.unpack_from("<H",actual,18)[0]!=machine:
            raise SystemExit(f"original kernel {abi} mismatch")
        print(f"{abi} exact original kernel APK bytes sha256 {hashlib.sha256(actual).hexdigest()}")
