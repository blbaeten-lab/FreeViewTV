import pathlib,hashlib,json,sys
source,app,out=map(pathlib.Path,sys.argv[1:])
def inventory(p):return {f.relative_to(p).as_posix():hashlib.sha256(f.read_bytes()).hexdigest() for f in sorted(p.rglob('*')) if f.is_file()}
expected=inventory(source/'FreeViewElite/Web');actual=inventory(app/'Web');assert expected==actual,'actual unsigned app bundled Web asset mismatch'
assert 'membership-preview377.js' in actual
out.write_text(json.dumps({'classification':'private offline iOS unsigned bundled Web asset verification, no purchase/runtime on iPhone','assets':actual},indent=2)+'\n')
print('Actual app Web resource byte identity verified:',len(actual),'files')
