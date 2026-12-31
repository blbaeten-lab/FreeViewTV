import hashlib,json,pathlib,sys
root=pathlib.Path(__file__).resolve().parents[1]
p=json.loads((root/'source-pins.json').read_text())
for name,digest in p['files'].items():
 if hashlib.sha256((root/name).read_bytes()).hexdigest()!=digest:raise ValueError('source mismatch '+name)
if len(sys.argv)>1:
 if hashlib.sha256(pathlib.Path(sys.argv[1]).read_bytes()).hexdigest()!=p['input_sha256']:raise ValueError('procedural input SHA mismatch')
 print('Verified procedural input SHA256',p['input_sha256'])
if len(sys.argv)>2:
 print('Native Java oracle output SHA256 (recorded, not compared bitwise across libm)',hashlib.sha256(pathlib.Path(sys.argv[2]).read_bytes()).hexdigest())
print('Verified all',len(p['files']),'source pins')
