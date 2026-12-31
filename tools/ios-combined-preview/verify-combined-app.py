"""Verify exact bundled app resource bytes against the source validation manifest."""
from pathlib import Path
import hashlib,json,sys,plistlib
source,app,baseline,output=map(Path,sys.argv[1:5])
web=source/'FreeViewElite/Web';bundled=app/'Web'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
old=json.loads(baseline.read_text())
new_files={p.relative_to(source).as_posix():sha(p) for p in source.rglob('*') if p.is_file() and 'node_modules' not in p.parts}
changed={k for k,v in old.items() if new_files.get(k)!=v}
assert changed=={'FreeViewElite/Web/index.html'},changed
extra=set(new_files)-set(old)
assert extra and {k for k in extra if not k.startswith('FreeViewElite/Web/ThirdParty/')}=={'FreeViewElite/Web/membership-preview377.js','tests/membership-preview377.test.cjs'}
assert len(extra)==110
expected=json.loads((Path(__file__).resolve().parent/'expected-combined-source-members.json').read_text())
assert new_files==expected,'exact combined source mismatch'
assert {p.relative_to(web).as_posix():sha(p) for p in web.rglob('*') if p.is_file()}=={p.relative_to(bundled).as_posix():sha(p) for p in bundled.rglob('*') if p.is_file()},'actual bundled entire Web mismatch'
tp=bundled/'ThirdParty'
source_tp=web/'ThirdParty'
assert {p.relative_to(tp).as_posix() for p in tp.rglob('*') if p.is_file()}=={p.relative_to(source_tp).as_posix() for p in source_tp.rglob('*') if p.is_file()}
for p in source_tp.rglob('*'):
    if p.is_file():assert sha(p)==sha(tp/p.relative_to(source_tp)),p
assert sha(web/'index.html')==sha(bundled/'index.html')
assert sha(web/'THIRD-PARTY-268.txt')==sha(bundled/'THIRD-PARTY-268.txt')
index=json.loads((tp/'source-provenance.json').read_text())
data_text=(tp/'notices-data.js').read_text()
prefix='window.EliteAttributionData = '
assert data_text.startswith(prefix) and data_text.endswith(';\n')
display_data=json.loads(data_text[len(prefix):-2])
display_index={**{k:v for k,v in display_data.items() if k!='entries'},'entries':[{**{k:v for k,v in e.items() if k!='notices'},'notices':[{k:v for k,v in n.items() if k!='text'} for n in e['notices']]} for e in display_data['entries']]}
assert display_index==index,'Displayed provenance differs from bundled index'
assert len(index['entries'])==47
expected=0
for row,display_row in zip(index['entries'],display_data['entries']):
    assert row['source'].startswith('https://') and len(row['sha256'])==64
    for n,display_n in zip(row['notices'],display_row['notices']):
        path=tp/n['resource']
        assert path.is_file() and path.resolve().is_relative_to(tp.resolve()) and sha(path)==n['sha256'],path
        raw=path.read_bytes()
        try:text=raw.decode('utf-8')
        except UnicodeDecodeError:text=raw.decode('latin1')
        assert display_n['text']==text,'Displayed notice text differs from exact bundled source: '+str(path)
        expected+=1
assert expected==104,expected
assert not list(app.rglob('*.sofa'))
framework=app/'Frameworks/MobileVLCKit.framework/MobileVLCKit'
assert sha(framework)=='30cccf640458a4133c3c66a5c610b4173d2b5d09d3668a98c088af976bfc510d',sha(framework)
assert plistlib.loads((app/'Info.plist').read_bytes())['CFBundleVersion']=='377'
result={'classification':'private unsigned validation; no commercial clearance','unchanged_baseline_member_count':len(old)-1,'changed_source_members':sorted(changed),'new_resource_members':len(extra),'bundled_notice_count':expected,'bundled_entry_count':len(index['entries']),'framework_sha256':sha(framework),'web_index_sha256':sha(bundled/'index.html'),'bundled_provenance_sha256':sha(tp/'source-provenance.json'),'membership_js_sha256':sha(bundled/'membership-preview377.js'),'native_notice_files':[{p.relative_to(app).as_posix():sha(p)} for p in sorted(tp.rglob('*')) if p.is_file()]}
output.write_text(json.dumps(result,indent=2))
print('Exact final unsigned app resource inventory: 47 entries, 104 notice texts, membership preview and all Web bytes verified; existing framework unchanged.')
