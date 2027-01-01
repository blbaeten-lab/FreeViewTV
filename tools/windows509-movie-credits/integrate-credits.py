#!/usr/bin/env python3
"""Apply only verified Windows cast/director parity changes to exact 509 source."""
from pathlib import Path
import hashlib,sys
base=Path(sys.argv[1]);here=Path(__file__).resolve().parent/'overlay'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert sha(base/'core.py')=='0177c5fb8e3247a44298b031ebc2b3a7b3c8c0123aaeb74166e58de2afc72ee0'
assert sha(base/'main.py')=='b98f9be7812a27d3b6aedca7906c4892e0360d570c79f853c79ff0c1697f26e2'
pins={'core.py':'0af1a9479f6bdc8fe499dcd67908da807934ecf37428417b3f764796a1004ef2','tests/credits_ui_probe509.py':'9682b8766c18d2cb48c81a02e7e729b3c8ca80eba3a1215a9fc77c9bf2553adf','tests/test_movie_credits509.py':'991b28bb510df8efd6de90273f1eabfd31457c0cb3a765a6593b1134ad8f719b'}
for rel,h in pins.items():
 dest=base/rel; src=here/rel
 assert sha(src)==h,rel
 if rel!='core.py':assert not dest.exists(),rel
 dest.write_bytes(src.read_bytes())
 assert sha(dest)==h,rel
assert sha(base/'main.py')=='b98f9be7812a27d3b6aedca7906c4892e0360d570c79f853c79ff0c1697f26e2'
print('Exact Windows 509 main preserved; movie credits core and tests verified.')
