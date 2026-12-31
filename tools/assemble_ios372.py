#!/usr/bin/env python3
"""Reproduce the inspected 372 source from the public, immutable 371 archive."""
from pathlib import Path, PurePosixPath
import hashlib
import json
import shutil
import stat
import sys
from zipfile import ZipFile, ZIP_DEFLATED

source, target, out = map(Path, sys.argv[1:4])
if hashlib.sha256(source.read_bytes()).hexdigest() != 'dae1561854b79570b441fe8213852e08649bff670179c9ba67ac6bf534356838':
    raise SystemExit('iPhone 371 baseline mismatch')
with ZipFile(source) as z:
    if z.testzip() is not None: raise SystemExit('source ZIP corrupt')
    seen=set()
    for f in z.infolist():
        p=PurePosixPath(f.filename)
        if p.is_absolute() or '..' in p.parts or f.filename in seen or stat.S_ISLNK(f.external_attr >> 16): raise SystemExit('unsafe source entry')
        seen.add(f.filename)
    z.extractall(target)
web=target/'FreeViewElite/Web'
def change(text,old,new,expected=1):
    if text.count(old)!=expected: raise SystemExit('source anchor mismatch: '+old[:65])
    return text.replace(old,new)
p=web/'app268.js'
s=p.read_text()
s=change(s,'let searchTimer=null,viewPage=0;','let viewPage=0;')
s=change(s,'const PAGE_SIZE=60;', '''const PAGE_SIZE=60;
const searchController372=EliteSearch372.create({
  delay:220,
  setTimer:(fn,ms)=>setTimeout(fn,ms),
  clearTimer:id=>clearTimeout(id),
  isBrowse:()=>['live','movies','series'].includes(mode),
  invalidateActive:()=>{++renderTicket206;autoBusy208=false;more208=false;},
  pending:()=>{$('pageInfo').textContent='Searching…';},
  render:()=>render()
});''')
s=change(s,'async function render(append=false){if(append&&autoBusy208)return;','async function render(append=false){if(!append)searchController372.cancel();if(append&&autoBusy208)return;')
s=change(s,'if(mode===b.dataset.mode)return;mode=b.dataset.mode;','if(mode===b.dataset.mode)return;searchController372.cancel();mode=b.dataset.mode;')
s=change(s,"$('search').oninput=()=>{clearTimeout(searchTimer);++renderTicket206;autoBusy208=false;more208=false;$('pageInfo').textContent='Tap Search or press Enter';};","$('search').oninput=e=>searchController372.input(e.isComposing);$('search').addEventListener('compositionend',()=>searchController372.input(false));")
s=s.replace('clearTimeout(searchTimer);','searchController372.cancel();')
s=change(s,"function submitSearch265(){searchController372.cancel();$('search').blur();if($('search').value.trim())$('category').value='';render();}","function submitSearch265(){$('search').blur();searchController372.submit();}")
s=change(s,"$('clear187').addEventListener('click',()=>render());","")
if 'searchTimer' in s or 'Tap Search or press Enter' in s: raise SystemExit('old search controller retained')
p.write_text(s)
p=web/'index.html';s=p.read_text()
s=s.replace('Elite Vision 371','Elite Vision 373').replace('?v=371','?v=373')
s=change(s,'<button data-mode="series">Series</button>','<button data-mode="series">TV Series</button>')
s=change(s,'<strong>Series</strong></button>','<strong>TV Series</strong></button>')
s=change(s,'<script defer="" src="app268.js?v=373"></script>','<script defer="" src="search-controller372.js?v=373"></script><script defer="" src="app268.js?v=373"></script>')
s=s.replace('layoutSettings359','layoutSettings343').replace('liveLayout359','liveLayout343').replace('Build 335 · iPhone','Build 373 · iPhone')
if s.count('id="liveLayout343"')!=1:raise SystemExit('layout selector wiring')
p.write_text(s)
p=web/'style.css';p.write_text(p.read_text()+'''\n/* 372: Keep Home minimal; settings remain reachable from each library section. */\nbody[data-screen="home"] #settings311{display:none!important}\nbody[data-screen="home"] header{justify-content:flex-start}\n''')
p=web/'sw.js';s=p.read_text().replace('elite-web-371','elite-web-373').replace('?v=371','?v=373');s=change(s,"'./app268.js?v=373',","'./search-controller372.js?v=373','./app268.js?v=373',");p.write_text(s)
(web/'version.json').write_text('{"version":373}\n')
p=target/'project.yml';s=change(p.read_text(),"CURRENT_PROJECT_VERSION: '371'","CURRENT_PROJECT_VERSION: '373'");s=change(s,'INFOPLIST_KEY_CFBundleDisplayName: FreeView Elite','INFOPLIST_KEY_CFBundleDisplayName: Elite Vision');p.write_text(s)
p=web/'manifest.json';m=json.loads(p.read_text());m['name']=m['short_name']='Elite Vision';p.write_text(json.dumps(m)+'\n')
p=web/'style.css';p.write_text(p.read_text()+'\n/* 373 guide: readable schedule boundaries; the current programme is distinct from past and future. */\n.epgCell202.epgPast373{background:#172333;border-color:#344458;color:#b9c5d3}\n.epgCell202.epgFuture373{border-color:#9aaaba;background:#24364a;color:#f4f7fb}\n.epgCell202.epgCurrent277{background:#315f86;border-color:#d6eafd;color:#fff;box-shadow:inset 0 0 0 1px #cfe8ff}\n')
overlay=Path(__file__).resolve().parents[1]/'overlay'
shutil.copytree(overlay,target,dirs_exist_ok=True)
with ZipFile(out,'w',ZIP_DEFLATED) as z:
    for f in sorted(target.rglob('*')):
        if f.is_file(): z.write(f,f.relative_to(target).as_posix())
with ZipFile(out) as z:
    if z.testzip() is not None: raise SystemExit('candidate integrity')
print('iOS 373 source archive assembled; SHA256',hashlib.sha256(out.read_bytes()).hexdigest())
