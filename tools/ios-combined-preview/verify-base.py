import pathlib,json,hashlib,sys
here=pathlib.Path(__file__).resolve().parent
root=pathlib.Path(sys.argv[1]);pins=json.loads((here/'attribution-base-pins.json').read_text())
for n,h in pins['files'].items():
 p=root/n
 assert p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==h,'Attribution base code pin mismatch: '+n
print('Exact successful attribution branch code pins verified')
