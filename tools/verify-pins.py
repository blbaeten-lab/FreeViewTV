import hashlib,json,pathlib,sys
root=pathlib.Path(__file__).resolve().parents[1]
p=json.loads((root/'source-pins.json').read_text())
for name,digest in p['files'].items():
 data=(root/name).read_bytes()
 if hashlib.sha256(data).hexdigest()!=digest:raise ValueError('source pin mismatch: '+name)
if len(sys.argv)>1:
 path=pathlib.Path(sys.argv[1])
 if hashlib.sha256(path.read_bytes()).hexdigest()!=p['vector_sha256']:raise ValueError('Java vector SHA mismatch')
 print('Verified deterministic Java vector SHA256',p['vector_sha256'])
print('Verified all',len(p['files']),'source pins')
