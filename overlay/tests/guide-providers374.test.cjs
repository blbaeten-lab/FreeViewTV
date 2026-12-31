const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {JSDOM}=require('jsdom');
const idb=require('fake-indexeddb');
const web=path.resolve(__dirname,'../FreeViewElite/Web');
const db=new idb.IDBFactory();
const fixture=(name,id='shared')=>'<tv><channel id="'+id+'"><display-name>News</display-name></channel><programme channel="'+id+'" start="20261231100000 +0000" stop="20261231110000 +0000"><title>'+name+'</title><category>Sports</category></programme></tv>';
const playlist=(id,gen)=>({id,generation:gen,sourceURL:'https://'+id+'.invalid/get.php?username=synthetic&password=synthetic'});
const A=playlist('alpha','ga'),B=playlist('beta','gb'),C=playlist('gamma','gc');
const entries=[{name:'Alpha channel',tvgId:'shared',generation:'ga'},{name:'Beta channel',tvgId:'shared',generation:'gb'},{name:'Gamma channel',tvgId:'shared',generation:'gc'}];
const wait=ms=>new Promise(r=>setTimeout(r,ms));
let requests=[],failed=new Set(),response={alpha:fixture('Alpha programme'),beta:fixture('Beta programme'),gamma:fixture('Gamma programme')};
async function open(){
 const dom=new JSDOM(fs.readFileSync(path.join(web,'index.html'),'utf8'),{url:'https://elite.invalid/',runScripts:'outside-only',pretendToBeVisual:true});
 const w=dom.window,d=w.document;
 Object.defineProperty(w,'indexedDB',{value:db});w.Date.now=()=>Date.UTC(2026,11,31,10,15);w.liveLayout343=()=> 'guide';w.sources=[A,B,C];
 w.fetch=async url=>{const id=new URL(url).hostname.split('.')[0];requests.push(id);if(failed.has(id))throw Error('Synthetic guide unavailable');return {ok:true,text:async()=>response[id]};};
 w.setInterval=()=>1;
 const q=id=>d.getElementById(id);
 w.render=()=>{q('items').replaceChildren();w.guide374.paint(q('items'),entries,()=>{},()=>{});};
 w.eval(fs.readFileSync(path.join(web,'guide.js'),'utf8')+';window.guide374=guide202;');
 await wait(15);d.body.dataset.screen='live';w.guide374.active('live');
 const names=()=>[...d.querySelectorAll('#items .epgRow202:not(.epgHead202)')].map(row=>row.querySelector('.epgProgram277')?.textContent||null);
 return {dom,w,q,names,guide:w.guide374};
}
(async()=>{
 let x=await open();
 await x.guide.refresh([A,B],true);
 // Same XMLTV ID from separate providers must not cross-wire schedules.
 assert.deepEqual(requests,['alpha','beta']);
 assert.deepEqual(x.names(),['Alpha programme','Beta programme',null]);
 assert.equal(x.guide.sports().length,2);
 // Adding a third playlist immediately bypasses the general retry throttle.
 requests=[];await x.guide.refresh([A,B,C]);
 assert.deepEqual(requests,['gamma']);
 assert.deepEqual(x.names(),['Alpha programme','Beta programme','Gamma programme']);
 // A provider outage does not discard its last successfully cached guide.
 response.alpha=fixture('Alpha updated');failed.add('beta');requests=[];
 await x.guide.refresh([A,B,C],true);
 assert.deepEqual(x.names(),['Alpha updated','Beta programme','Gamma programme']);
 assert.match(x.q('epgStatus202').textContent,/1 unavailable/);
 x.w.close();
 // Reload cached provider-specific guide: no network needed for fresh entries.
 requests=[];x=await open();await x.guide.refresh([A,B,C]);
 assert.deepEqual(requests,[]);
 assert.deepEqual(x.names(),['Alpha updated','Beta programme','Gamma programme']);
 // Explicit manual guide supplements entries with no provider match.
 const f=x.q('epgFile202');Object.defineProperty(f,'files',{configurable:true,value:[{text:async()=>fixture('Manual programme','manual')}]});
 f.dispatchEvent(new x.w.Event('change'));await wait(25);
 entries.push({name:'Manual channel',tvgId:'manual',generation:'local'});
 x.w.render();assert.deepEqual(x.names(),['Alpha updated','Beta programme','Gamma programme','Manual programme']);
 // Removing a source must remove its associated guide; no leaking to similarly named channels.
 await x.guide.refresh([A,C]);assert.deepEqual(x.names(),['Alpha updated',null,'Gamma programme','Manual programme']);
 x.q('epgClear202').click();await wait(25);assert.deepEqual(x.names(),[null,null,null,null]);x.w.close();
 // A pre-374 cache might be a manually imported file; retain it as fallback.
 await new Promise((resolve,reject)=>{const r=db.open('elite-guide276',1);r.onsuccess=()=>{const d=r.result,t=d.transaction('guide','readwrite');t.objectStore('guide').put({xml:fixture('Legacy manual','manual'),time:Date.UTC(2026,11,31,10,0)},'latest');t.oncomplete=()=>{d.close();resolve()};t.onerror=reject;};r.onerror=reject;});
 x=await open();requests=[];await x.guide.refresh([A,C],true);
 assert.deepEqual(x.names(),['Alpha updated',null,'Gamma programme','Legacy manual']);
 x.w.close();
 console.log('PASS iOS 374: provider-scoped duplicate IDs, added playlists, partial failure cache retention, offline restoration, manual/legacy fallback and deletion.');
})().catch(e=>{console.error(e);process.exitCode=1});
