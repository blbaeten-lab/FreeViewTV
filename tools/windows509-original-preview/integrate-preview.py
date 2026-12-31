"""Apply only the private original-engine validation UI to exact combined Windows508."""
from pathlib import Path
import hashlib,json,sys
root=Path(sys.argv[1]);here=Path(__file__).resolve().parent
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
p=root/'main.py'
assert sha(p)=='5ee7cbacc3c009af6b9f674c421389ebe7aabe2fcd9d5274d15fdc6d503057f9','exact combined main.py required'
s=p.read_text(encoding='utf-8')
needle="action(layout,'Membership preview',self.membership_preview,False);standard(layout,['Back up library','Restore library'])"
assert s.count(needle)==1
s=s.replace(needle,"action(layout,'Membership preview',self.membership_preview,False);\n                if os.environ.get('ELITE_ORIGINAL_ENGINE_PRIVATE_VALIDATION')=='1':action(layout,'Original engine validation',self.original_engine_preview,False)\n                standard(layout,['Back up library','Restore library'])")
needle="    def membership_preview(self):"
assert s.count(needle)==1
s=s.replace(needle,"    def original_engine_preview(self):\n        from original_engine_preview_ui509 import show_original_engine_preview\n        show_original_engine_preview(self,asset('native-engine'))\n"+needle)
p.write_text(s,encoding='utf-8',newline='\n')
assert sha(p)=='b98f9be7812a27d3b6aedca7906c4892e0360d570c79f853c79ff0c1697f26e2'
for name,target in [('original_engine_preview509.py','original_engine_preview509.py'),('original_engine_preview_ui509.py','original_engine_preview_ui509.py'),('test_original_engine_preview509.py','tests/test_original_engine_preview509.py'),('probe_ui509.py','probe_ui509.py')]:
    dest=root/target;assert not dest.exists();data=(here/name).read_bytes();dest.write_bytes(data)
    print(target,sha(dest))
print('Exact original engine private UI only. Current release unchanged.')
