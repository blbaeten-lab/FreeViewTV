"""Insert exact offline membership UI into verified private Windows508 attribution source."""
from pathlib import Path
import hashlib,json,shutil,sys
root=Path(sys.argv[1]);here=Path(__file__).resolve().parent
def inv(d):return {p.relative_to(d).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in d.rglob('*') if p.is_file() and '__pycache__' not in p.parts}
assert inv(root)==json.loads((here/'attribution-candidate-member-sha.json').read_text(encoding='utf-8')),'Exact attribution source input mismatch'
p=root/'main.py';s=p.read_text(encoding='utf-8')
needle="action(layout,'Tutorials',self.tutorials);action(layout,'Third-party notices',self.third_party_notices,False);"
assert s.count(needle)==1;s=s.replace(needle,needle+"action(layout,'Membership preview',self.membership_preview,False);")
needle="            elif name=='Network':note(layout,'Use your device VPN app for encrypted connections.')"
assert s.count(needle)==1;s=s.replace(needle,"            elif name=='Account & License':\n                action(layout,'Membership preview',self.membership_preview,False)\n                note(layout,'Private offline preview only; no actual membership or purchase is enabled.')\n"+needle)
needle="    def clean_update_downloads(self):"
assert s.count(needle)==1;s=s.replace(needle,"    def membership_preview(self):\n        from membership_preview_ui508 import show_membership_preview\n        show_membership_preview(self)\n"+needle)
p.write_text(s,encoding='utf-8',newline='\n')
p=root/'smoke.py';s=p.read_text(encoding='utf-8');needle="                print('Private notice attribution: actual Settings UI and '+str(len(manifest['entries']))+' complete verified texts displayed.',flush=True)\n"
assert s.count(needle)==1;s=s.replace(needle,needle+(here/'smoke-membership.inc').read_text(encoding='utf-8'),1);p.write_text(s,encoding='utf-8',newline='\n')
for n in ('membership_preview508.py','membership_preview_ui508.py'):(root/n).write_text((here/n).read_text(encoding='utf-8'),encoding='utf-8',newline='\n')
(root/'tests/test_membership_preview508.py').write_text((here/'test_membership_preview508.py').read_text(encoding='utf-8'),encoding='utf-8',newline='\n')
assert inv(root)==json.loads((here/'combined-member-sha.json').read_text(encoding='utf-8')),'Exact combined source output mismatch'
print('Exact 391-file private combined source verified; original notice resources and builder unchanged')
