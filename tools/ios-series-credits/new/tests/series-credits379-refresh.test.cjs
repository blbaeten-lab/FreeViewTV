const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {JSDOM,VirtualConsole}=require('jsdom');
const idb=require('fake-indexeddb');
const web=process.env.ELITE_WEB_ROOT||path.resolve(__dirname,'../FreeViewElite/Web');
const virtualConsole=new VirtualConsole();
const errors=[];
virtualConsole.on('jsdomError',e=>errors.push(e.message));
const dom=new JSDOM(fs.readFileSync(path.join(web,'index.html'),'utf8'),{url:'file:///Elite.app/Web/index.html',runScripts:'outside-only',pretendToBeVisual:true,virtualConsole});
const w=dom.window,d=w.document;
const storageDOM=new JSDOM('',{url:'https://storage.invalid/'});
Object.defineProperty(w,'localStorage',{value:storageDOM.window.localStorage});
Object.defineProperty(w,'sessionStorage',{value:storageDOM.window.sessionStorage});
const messages=[],network=[];w.eliteNativeBuild377='377';
w.webkit={messageHandlers:{eliteNativeUpdate:{postMessage:msg=>messages.push(msg)},eliteNativePlay:{postMessage:msg=>messages.push(msg)}}};

Object.defineProperty(w,'indexedDB',{value:new idb.IDBFactory()});
w.IDBKeyRange=idb.IDBKeyRange;
w.TextDecoder=TextDecoder;w.TextEncoder=TextEncoder;
w.structuredClone=structuredClone;
const provider='https://playlist.invalid/synthetic.m3u';
let supplied='';
w.fetch=async u=>{const url=String(u);network.push(url);if(url!==provider)throw new Error('Unexpected network');const bytes=Buffer.from(supplied);const stream=new ReadableStream({start(c){c.enqueue(Uint8Array.from(bytes));c.close();}});return {ok:true,url:provider,headers:{get:k=>k==='content-length'?String(bytes.length):k==='content-encoding'?'identity':null},body:stream};};
w.HTMLElement.prototype.scrollIntoView=function(){};
w.HTMLMediaElement.prototype.load=function(){};
w.HTMLMediaElement.prototype.pause=function(){};
w.HTMLMediaElement.prototype.play=function(){return Promise.resolve();};
w.HTMLDialogElement.prototype.showModal=function(){this.open=true;};
w.HTMLDialogElement.prototype.close=function(){this.open=false;this.dispatchEvent(new w.Event('close'));};
w.matchMedia=()=>({matches:false,addListener(){},removeListener(){},addEventListener(){},removeEventListener(){}});
w.IntersectionObserver=class{observe(){} unobserve(){} disconnect(){}};
w.ResizeObserver=class{observe(){} unobserve(){} disconnect(){}};
const css=d.createElement('style');css.textContent=fs.readFileSync(path.join(web,'style.css'),'utf8');d.head.append(css);
const script=['guide.js','search-controller372.js','app268.js','sync.js'].map(n=>fs.readFileSync(path.join(web,n),'utf8')).join('\n;\n');
w.eval(script);
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(f,reason){for(let i=0;i<100;i++){if(f())return;await wait(30);}throw new Error(reason+'; '+d.getElementById('status')?.textContent+'; '+d.getElementById('pageInfo')?.textContent);}
const q=id=>d.getElementById(id);
const names=()=>[...d.querySelectorAll('#items .tile .name')].map(el=>el.textContent);



const record=()=>new Promise((resolve,reject)=>{const r=w.indexedDB.open('freeview-elite-web',2);r.onerror=reject;r.onsuccess=()=>{const db=r.result,t=db.transaction(['catalog206','entries206','views206'],'readonly'),catalog=t.objectStore('catalog206').getAll(),entries=t.objectStore('entries206').getAll(),views=t.objectStore('views206').getAll();t.oncomplete=()=>{db.close();resolve({catalog:catalog.result,entries:entries.result,views:views.result})};t.onerror=reject}});
const body=(a,b,c,d)=>['#EXTM3U',
 '#EXTINF:-1 group-title="Series" series-id="test" series-name="Test Series" tvg-description="Original show synopsis" '+a+',Test Series S01E01','https://example.invalid/series/1.mp4',
 '#EXTINF:-1 group-title="Series" series-id="test" series-name="Test Series" '+b+',Test Series S01E02','https://example.invalid/series/2.mp4',
 '#EXTINF:-1 group-title="Movies" tvg-description="Original movie synopsis" '+c+',Test Movie','https://example.invalid/movie/3.mp4',
 '#EXTINF:-1 group-title="Movies" '+d+',Other Movie','https://example.invalid/movie/4.mp4'
 ].join('\n')+'\n';
(async()=>{
 await until(()=>d.querySelector('[data-mode="home"]').classList.contains('active'),'startup');
 q('addPlaylist311').click();supplied=body('','','cast="Original Actor"','');
 q('method203').value='url';q('method203').dispatchEvent(new w.Event('change',{bubbles:true}));q('url').value=provider;q('name203').value='Synthetic provider';q('urlForm').dispatchEvent(new w.Event('submit',{bubbles:true,cancelable:true}));
 await until(()=>/Verified 4 unique stream URLs saved/.test(q('importStatus203').textContent),'initial URL import');
 let old=await record();assert.equal(old.entries.length,4);assert.equal(old.views.length,3);assert.equal(old.catalog.length,1);
 const oldId=old.catalog[0].id,oldGen=old.catalog[0].generation;
 d.querySelector('#nav [data-mode="series"]').click();await until(()=>names().length===1,'series loaded');
 d.querySelector('#items .tile').focus();assert.equal(q('heroCredits378').hidden,true);q('heroFavorite200').click();
 assert.equal(q('heroFavorite200').getAttribute('aria-pressed'),'true');
 d.querySelector('#nav [data-mode="settings"]').click();
 supplied=body('series-cast="Show Actor" cast="Episode One"','cast="Episode Two"','cast="Replacement Actor" director="New Director"','cast="Other Actor"').replace('Original show synopsis','Replacement synopsis').replace('Original movie synopsis','Replacement movie synopsis');
 const refresh=[...q('sources').querySelectorAll('button')].find(x=>x.textContent==='Refresh playlist (add missing)');
 assert.ok(refresh);refresh.click();
 await until(()=>network.length===2&&/Source update completed/.test(q('auditResult211').textContent),'normal refresh');
 const now=await record();assert.equal(now.catalog[0].id,oldId);assert.equal(now.catalog[0].generation,oldGen);assert.equal(now.catalog[0].count,4);assert.equal(now.entries.length,4);assert.equal(now.views.length,3);
 const row=(rows,url)=>rows.find(e=>e.url.endsWith(url));
 assert.equal(row(now.entries,'series/1.mp4').description,'Original show synopsis');
 assert.equal(row(now.entries,'series/1.mp4').seriesCast,'Show Actor');
 assert.equal(row(now.entries,'series/2.mp4').cast,'Episode Two');
 assert.equal(row(now.entries,'movie/3.mp4').description,'Original movie synopsis');
 assert.equal(row(now.entries,'movie/3.mp4').cast,'Original Actor');
 assert.equal(row(now.entries,'movie/3.mp4').director,'New Director');
 assert.equal(row(now.views,'movie/4.mp4').cast,'Other Actor');
 d.querySelector('#nav [data-mode="series"]').click();await until(()=>names().length===1,'series after refresh');
 d.querySelector('#items .tile').focus();assert.equal(q('heroCredits378').textContent,'Cast: Show Actor');assert.equal(q('heroFavorite200').getAttribute('aria-pressed'),'true');
 d.querySelector('#items .tile').click();await until(()=>q('episodeRows196').querySelectorAll('.episode196').length===2,'episodes after refresh');
 assert.deepEqual([...q('episodeRows196').querySelectorAll('.episodeCredits379')].map(el=>el.textContent),['Episode cast: Episode One','Episode cast: Episode Two']);
 assert.deepEqual(network,[provider,provider]);
 console.log('PASS ordinary provider refresh fills only missing explicit credits with same generation, IDs, counts, synopsis, existing credits and favorites; no additional fetch.');
})().catch(e=>{console.error(e);console.error(errors.slice(0,5));process.exitCode=1;}).finally(()=>{w.close();storageDOM.window.close()});
