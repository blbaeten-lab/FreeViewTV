'use strict';
const guide202=(()=>{
const step=1800000,slots=48,span=slots*step;let start=Math.floor(Date.now()/step)*step, enabled=true;
let manual=null,legacy=null,scoped=new Map(),generationSource=new Map(),sourceIds=new Set(),loadedCache=false,refreshAgain=null,sourceSignature='';
const el=id=>document.getElementById(id), norm=s=>String(s||'').trim().toLowerCase(), loose=s=>norm(s).replace(/^(?:us|usa|uk|ca)\s*[:|]\s*/,'').replace(/\s+(?:hd|fhd|uhd|4k)$/,'').replace(/[^a-z0-9]/g,'');
const hints=new Map();let busy=false,lastAttempt=0,epoch=0;const pending=new Map();let seq=0;
function guideUrl(value,base){
 try{const u=new URL(String(value||'').trim(),base||undefined);if(u.protocol==='https:'&&!u.username&&!u.password&&!u.hash&&u.href.length<=4096)return u.href}catch{}
 return '';
}
function header(line,base){
 if(!/^#EXTM3U\b/i.test(line))return [];
 const urls=[];
 for(const m of line.matchAll(/(?:^|\s)(?:url-tvg|x-tvg-url|tvg-url|epg-url|tvg-epg-url|url-epg)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s]+))/gi)){
  for(const part of (m[1]??m[2]??m[3]??'').split(/,(?=\s*(?:https?:\/\/|\/|\.{1,2}\/))/i)){
   const url=guideUrl(part,base);if(url&&!urls.includes(url)&&urls.length<16)urls.push(url);
  }
 }
 if(base&&urls.length){hints.set(base,urls);try{localStorage.setItem('elite-epg-hints276',JSON.stringify([...hints]))}catch{}}
 return urls;
}
function candidates(src){
 const out=[];
 for(const item of src){
  for(const h of Array.isArray(item.guideUrls)?item.guideUrls.slice(0,16):[]){const url=guideUrl(h);if(url)out.push(url)}
  const base=item.sourceURL;if(!base)continue;
  try{
   const u=new URL(base);
   for(const h of hints.get(base)||[]){const url=guideUrl(h);if(url)out.push(url)}
   if(u.protocol==='https:'&&/\/(?:get|player_api|xmltv)\.php$/i.test(u.pathname)&&u.searchParams.has('username')&&u.searchParams.has('password')){
    u.pathname=u.pathname.replace(/[^/]+$/,'xmltv.php');const q=new URLSearchParams();for(const k of ['username','password'])q.set(k,u.searchParams.get(k));u.search=q.toString();u.hash='';
    const url=guideUrl(u.href);if(url)out.push(url);
   }
  }catch{}
 }
 return [...new Set(out)];
}
window.eliteGuideReply276=(id,xml,error)=>{const p=pending.get(id);if(!p)return;pending.delete(id);clearTimeout(p.timer);error?p.reject(Error(error)):p.resolve(xml)};
async function download(url){const u=new URL(url);if(u.protocol!=='https:')throw Error('HTTPS required');const bridge=window.webkit?.messageHandlers?.eliteGuideFetch;if(bridge)return new Promise((resolve,reject)=>{const id=String(++seq),timer=setTimeout(()=>{pending.delete(id);reject(Error('Guide request timed out'))},95000);pending.set(id,{resolve,reject,timer});bridge.postMessage({id,url:u.href})});const r=await fetch(u,{credentials:'omit',cache:'no-store',referrerPolicy:'no-referrer'});if(!r.ok)throw Error('HTTP '+r.status);return r.text()}
function cacheDB(){return new Promise((resolve,reject)=>{const r=indexedDB.open('elite-guide276',1);r.onupgradeneeded=()=>r.result.createObjectStore('guide');r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error)})}
async function cache(value){const db=await cacheDB();try{return await new Promise((resolve,reject)=>{const t=db.transaction('guide',value===undefined?'readonly':'readwrite'),o=t.objectStore('guide'),r=value===undefined?o.get('latest'):value===null?o.delete('latest'):o.put(value,'latest');t.oncomplete=()=>resolve(r.result);t.onerror=()=>reject(t.error)})}finally{db.close()}}
function savedSnapshot(){return {version:2,manual:manual?{xml:manual.xml,time:manual.time}:null,legacy:legacy?{xml:legacy.xml,time:legacy.time}:null,providers:[...scoped].filter(([id])=>sourceIds.has(id)).map(([id,g])=>({id,xml:g.xml,time:g.time}))}}
function decodeSaved(record){if(!record?.xml)return null;try{return {...parse(record.xml),xml:record.xml,time:Number(record.time)||0}}catch{return null}}
async function restoreCache(ticket){
 if(loadedCache)return;
 const saved=await cache().catch(()=>null);
 if(ticket!==epoch||loadedCache)return;
 loadedCache=true;
 if(saved?.version===2){
  manual=decodeSaved(saved.manual);legacy=decodeSaved(saved.legacy);
  for(const record of saved.providers||[]){const guide=decodeSaved(record);if(guide&&typeof record.id==='string')scoped.set(record.id,guide)}
 }else legacy=decodeSaved(saved);
 if(guideCount())render();
}
function activeGuides(){return [manual,legacy,...[...scoped].filter(([id])=>sourceIds.has(id)).map(([,g])=>g)].filter(Boolean)}
function guideCount(){return activeGuides().reduce((n,g)=>n+g.count,0)}
async function refresh(src,force=false){
 const current=Array.isArray(src)?src.filter(item=>typeof item.id==='string'&&item.id):[];
 const sig=JSON.stringify(current.map(item=>[item.id,item.generation||'']).sort());
 const changed=sig!==sourceSignature;
 sourceSignature=sig;sourceIds=new Set(current.map(item=>item.id));generationSource=new Map(current.filter(item=>item.generation).map(item=>[item.generation,item.id]));
 if(busy){if(changed||force)refreshAgain={src:current,force:true};return}
 if(!force&&!changed&&Date.now()-lastAttempt<300000)return;
 busy=true;lastAttempt=Date.now();const ticket=epoch;
 try{
  await restoreCache(ticket);if(ticket!==epoch)return;
  let success=0,failed=0,attempted=0;const shared=new Map();
  for(const item of current){
   if(ticket!==epoch)return;
   const urls=candidates([item]);if(!urls.length)continue;
   const old=scoped.get(item.id);
   if(!force&&old&&Date.now()-old.time<86400000){success++;continue}
   attempted++;let found=false;
   el('epgStatus202').textContent='Finding provider program guides…';
   for(const url of urls){
    try{
     let guide=shared.get(url);
     if(!guide){const xml=await download(url);guide={...parse(xml),xml,time:Date.now()};shared.set(url,guide)}
     if(ticket!==epoch)return;
     scoped.set(item.id,guide);success++;found=true;break;
    }catch{if(ticket!==epoch)return;}
   }
   if(!found)failed++;
  }
  if(ticket!==epoch)return;
  for(const id of [...scoped.keys()])if(!sourceIds.has(id))scoped.delete(id);
  if(success||guideCount()){
   el('epgStatus202').textContent='Loaded '+guideCount().toLocaleString()+' programs from '+success+' automatic guide'+(success===1?'':'s')+(failed?' · '+failed+' unavailable (saved guide retained when available).':'.');
   render();await cache(savedSnapshot()).catch(()=>{});
  }else el('epgStatus202').textContent=attempted?'Automatic guide unavailable. Check provider XMLTV access or load a guide manually.':'No automatic guide URL found. Enter your provider XMLTV URL.';
 }finally{busy=false;const next=refreshAgain;refreshAgain=null;if(next&&ticket===epoch)refresh(next.src,next.force).catch(()=>{})}
}
try{for(const [k,v] of JSON.parse(localStorage.getItem('elite-epg-hints276')||'[]'))hints.set(k,v)}catch{}
function date(s){
 // XMLTV compact (minute/second precision) and common ISO-like timestamps.
 const value=String(s||'').trim().replace(/\u00a0/g,' ');
 const m=value.match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*(?:([+-])(\d{2})(?::?(\d{2}))?|Z|UTC|GMT)?$/i)||value.match(/^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2})(?:\.\d+)?)?\s*(?:([+-])(\d{2})(?::?(\d{2}))?|Z|UTC|GMT)?$/i);
 if(!m)return NaN;
 const year=+m[1],month=+m[2],day=+m[3],hour=+m[4],minute=+m[5],second=+(m[6]||0),zh=+(m[8]||0),zm=+(m[9]||0);
 if(year<1||month<1||month>12||day<1||day>31||hour>23||minute>59||second>59||zh>23||zm>59)return NaN;
 const t=new Date(0);t.setUTCFullYear(year,month-1,day);t.setUTCHours(hour,minute,second,0);
 if(t.getUTCFullYear()!==year||t.getUTCMonth()!==month-1||t.getUTCDate()!==day||t.getUTCHours()!==hour||t.getUTCMinutes()!==minute||t.getUTCSeconds()!==second)return NaN;
 return t.getTime()-(m[7]==='-'?-1:1)*(zh*60+zm)*60000;
}
function parse(xml){const doc=new DOMParser().parseFromString(xml,'application/xml');if(doc.querySelector('parsererror')||doc.documentElement.localName!=='tv')throw Error('Invalid XMLTV file');const c=new Map(),n=new Map(),p=new Map();const addName=(key,id)=>{if(!key)return;if(n.has(key)&&n.get(key)!==id)n.set(key,null);else n.set(key,id)};for(const ch of doc.querySelectorAll('channel')){const id=ch.getAttribute('id');if(!id)continue;c.set(id,ch.querySelector('display-name')?.textContent||id);for(const label of ch.querySelectorAll('display-name')){addName(norm(label.textContent),id);addName(loose(label.textContent),id);}}let count=0;for(const item of doc.querySelectorAll('programme')){const id=item.getAttribute('channel'),a=date(item.getAttribute('start')||''),stop=(item.getAttribute('stop')||'').trim(),b=stop?date(stop):null;if(!id||!Number.isFinite(a)||(stop&&(!Number.isFinite(b)||b<=a)))continue;const v={a,b,title:item.querySelector('title')?.textContent||'Untitled program',desc:item.querySelector('desc')?.textContent||'',categories:Array.from(item.querySelectorAll('category'),x=>x.textContent)};if(!p.has(id))p.set(id,[]);p.get(id).push(v);}
for(const [id,list] of p){
 list.sort((a,b)=>a.a-b.a);
 let last=null,next=null;
 for(let i=list.length-1;i>=0;i--){
  const row=list[i];if(last!==null&&row.a<last)next=last;last=row.a;
  if(row.b===null&&next!==null&&next>row.a&&next-row.a<=86400000)row.b=next;
 }
 const valid=list.filter(row=>Number.isFinite(row.b)&&row.b>row.a);
 if(valid.length){p.set(id,valid);count+=valid.length}else p.delete(id);
}
if(!count)throw Error('No valid timed programs found');
return {channels:c,names:n,programs:p,count};}
function loadManual(xml){manual={...parse(xml),xml,time:Date.now()};legacy=null;el('epgStatus202').textContent=`Loaded ${manual.count.toLocaleString()} manual guide programs.`;render();}
function match(guide,e){if(!guide)return [];const id=(e.tvgId&&(guide.channels.has(e.tvgId)||guide.programs.has(e.tvgId)))?e.tvgId:(guide.names.get(norm(e.name))||guide.names.get(loose(e.name)));return guide.programs.get(id)||[];}
function forEntry(e){const id=generationSource.get(e.generation),specific=scoped.get(id);const matched=match(specific,e);if(matched.length)return matched;const global=match(manual,e);if(global.length)return global;return match(legacy,e);}
function sports(){const now=Date.now(),out=[],seen=new Set();for(const guide of activeGuides())for(const [id,list] of guide.programs){for(const p of list){if(p.b<=now||p.a>=now+86400000)continue;const category=(p.categories||[]).join(' ');if(!/sport|football|basketball|baseball|hockey|soccer|tennis|golf|wrestling|motorsport|cricket|rugby/i.test(category)&&!/\b(NFL|NBA|NHL|MLB|WNBA|UFC|NASCAR|SportsCenter|football|basketball|baseball|hockey|soccer|tennis|golf|rugby)\b/i.test(p.title))continue;const channel=guide.channels.get(id)||id,key=JSON.stringify([channel,p.a,p.b,p.title]);if(!seen.has(key)){seen.add(key);out.push({id,channel,...p})}}}return out.sort((a,b)=>a.a-b.a||a.channel.localeCompare(b.channel)).slice(0,500)}
function active(mode){enabled=liveLayout343()==='guide';el('epgRefresh277').hidden=mode!=='live';el('epgTools202').hidden=mode!=='live';el('epgToggle202').hidden=true;for(const id of ['epgBack202','epgNow202','epgNext202'])el(id).hidden=!enabled;el('epgDate202').hidden=!enabled;el('epgHint275').hidden=!enabled;return mode==='live'&&enabled;}
function node(tag,cls,text){const e=document.createElement(tag);e.className=cls;if(text)e.textContent=text;return e;}
const clock=t=>new Date(t).toLocaleTimeString(undefined,{hour:'numeric',minute:'2-digit'});
function updateCellState(cell,now){
const a=Number(cell.dataset.start),b=Number(cell.dataset.stop);
cell.classList.toggle('epgCurrent277',a<=now&&now<b);
cell.classList.toggle('epgPast373',b<=now);
cell.classList.toggle('epgFuture373',a>now);
}
function updateClock(now=Date.now()){
const root=el('items');
if(!root.classList.contains('epg202')||!enabled||document.body.dataset.screen!=='live')return;
if(now<start||now>=start+span){
start=Math.floor(now/step)*step;root.scrollLeft=0;render();return;
}
for(const cell of root.querySelectorAll('.epgCell202'))updateCellState(cell,now);
for(const line of root.querySelectorAll('.epgNowLine275'))line.style.left=100*(now-start)/span+'%';
}
function paint(root,entries,play,preview){const now=Date.now();if(now<start||now>=start+span)start=Math.floor(now/step)*step;root.className='epg202';el('epgDate202').textContent=new Date(start).toLocaleDateString(undefined,{weekday:'short',month:'short',day:'numeric'});const sheet=node('div','epgSheet202'),head=node('div','epgRow202 epgHead202'),times=node('div','epgTimes202');head.append(node('div','epgChannel202','CHANNEL'));for(let i=0;i<slots;i++)times.append(node('span','',new Date(start+i*step).toLocaleTimeString(undefined,{hour:'numeric',minute:'2-digit'})));head.append(times);sheet.append(head);for(const e of entries){const row=node('div','epgRow202'),ch=node('button','epgChannel202'),track=node('div','epgTrack202');ch.type='button';ch.title=e.name;ch.setAttribute('aria-label','Play '+e.name);const logo=node('span','epgLogo277','TV');if(e.logo&&e.logo.startsWith('https:')){const img=node('img','');img.alt='';img.loading='lazy';img.referrerPolicy='no-referrer';img.src=e.logo;img.onload=()=>logo.classList.add('hasLogo277');img.onerror=()=>img.remove();logo.append(img)}ch.append(logo,node('span','epgName277',e.name));ch.onclick=()=>{preview(e);play(e)};ch.onfocus=()=>preview(e);row.append(ch,track);const list=forEntry(e).filter(p=>p.b>start&&p.a<start+span);if(!list.length)track.append(node('span','epgEmpty202',guideCount()?'No schedule available':'Load XMLTV in Settings'));if(now>=start&&now<start+span){const marker=node('span','epgNowLine275');marker.style.left=100*(now-start)/span+'%';track.append(marker);}for(const p of list){const b=node('button','epgCell202');b.dataset.start=String(p.a);b.dataset.stop=String(p.b);updateCellState(b,now);b.append(node('span','epgProgram277',p.title),node('small','epgTime277',clock(p.a)+' – '+clock(p.b)));b.setAttribute('aria-label',e.name+', '+p.title+', '+clock(p.a)+' to '+clock(p.b));b.style.left=100*(Math.max(p.a,start)-start)/span+'%';b.style.width=100*(Math.min(p.b,start+span)-Math.max(p.a,start))/span+'%';b.title=p.title+' · '+clock(p.a)+' – '+clock(p.b)+(p.desc?' · '+p.desc:'');b.onclick=()=>{preview(e);el('heroDesc').textContent=clock(p.a)+' – '+clock(p.b)+' · '+p.title+(p.desc?' · '+p.desc:'');const tapped=Date.now();updateCellState(b,tapped);if(p.a<=tapped&&tapped<p.b)play(e);else if(tapped<p.a&&window.eliteOfferReminder286)window.eliteOfferReminder286(e.name,p);};track.append(b);}sheet.append(row);}root.append(sheet);el('epgSummary277').textContent=guideCount()?'Tap a current program to watch · future programs show details': 'Program schedule not loaded · refresh guide';}
function scrollGuide(direction){const root=el('items');if(!root.classList.contains('epg202'))return;const slot=parseFloat(getComputedStyle(root).getPropertyValue('--epg-slot'))||112;root.scrollBy({left:direction*slot*2,behavior:'smooth'});}
function updateDate(){const root=el('items');if(!root.classList.contains('epg202'))return;const slot=parseFloat(getComputedStyle(root).getPropertyValue('--epg-slot'))||112;el('epgDate202').textContent=new Date(start+Math.floor(root.scrollLeft/slot)*step).toLocaleDateString(undefined,{weekday:'short',month:'short',day:'numeric'});}
function init(){el('epgRefresh277').onclick=()=>refresh(sources,true);const status=el('epgStatus202');new MutationObserver(()=>{el('epgSummary277').textContent=status.textContent}).observe(status,{childList:true,characterData:true,subtree:true});el('epgAuto276').onclick=()=>refresh(sources,true);setInterval(()=>refresh(sources),3600000);setInterval(()=>updateClock(),30000);document.addEventListener('visibilitychange',()=>{if(!document.hidden)updateClock()});el('items').addEventListener('scroll',updateDate,{passive:true});el('epgBack202').onclick=()=>{scrollGuide(-1)};el('epgNext202').onclick=()=>{scrollGuide(1)};el('epgNow202').onclick=()=>{const next=Math.floor(Date.now()/step)*step;el('items').scrollLeft=0;if(next!==start){start=next;render()}else updateDate()};el('epgClear202').onclick=()=>{epoch++;el('epgFile202').value='';manual=null;legacy=null;scoped.clear();loadedCache=true;refreshAgain=null;cache(null).catch(()=>{});el('epgStatus202').textContent='Guide cleared.';render()};el('epgForm202').onsubmit=async e=>{e.preventDefault();const ticket=++epoch;try{await restoreCache(ticket);if(ticket!==epoch)return;const xml=await download(el('epgUrl202').value);if(ticket!==epoch)return;loadManual(xml);await cache(savedSnapshot()).catch(()=>{});}catch(err){if(ticket===epoch)el('epgStatus202').textContent='Guide import failed: '+err.message}};el('epgFile202').onchange=async e=>{const f=e.target.files[0];if(!f)return;const ticket=++epoch;try{await restoreCache(ticket);if(ticket!==epoch)return;const xml=await f.text();if(ticket!==epoch)return;loadManual(xml);await cache(savedSnapshot()).catch(()=>{})}catch(err){if(ticket===epoch)el('epgStatus202').textContent='Guide import failed: '+err.message}finally{if(ticket===epoch)e.target.value=''}};}
if(typeof document!=='undefined')document.addEventListener('DOMContentLoaded',init);return {active,paint,date,header,refresh,sports};})();if(typeof module!=='undefined')module.exports=guide202;
