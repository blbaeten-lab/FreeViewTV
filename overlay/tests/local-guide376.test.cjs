const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {JSDOM,VirtualConsole}=require('jsdom');
const idb=require('fake-indexeddb');
const web=path.resolve(__dirname,'../FreeViewElite/Web');
const virtualConsole=new VirtualConsole();
const errors=[];
virtualConsole.on('jsdomError',e=>errors.push(e.message));
const dom=new JSDOM(fs.readFileSync(path.join(web,'index.html'),'utf8'),{url:'https://elite.invalid/',runScripts:'outside-only',pretendToBeVisual:true,virtualConsole});
const w=dom.window,d=w.document;
Object.defineProperty(w,'indexedDB',{value:new idb.IDBFactory()});
w.IDBKeyRange=idb.IDBKeyRange;
w.TextDecoder=TextDecoder;w.TextEncoder=TextEncoder;
w.structuredClone=structuredClone;
const calls=[];
const guideUrl='https://guide.invalid/xmltv?sig=x%2By,c';
w.Date.now=()=>Date.UTC(2026,11,31,10,15);
w.fetch=async u=>{
 const url=String(u);calls.push(url);
 if(url!==guideUrl)throw new Error('No external network in synthetic test');
 return {ok:true,text:async()=>'<tv><channel id="synthetic"><display-name>Synthetic Channel</display-name></channel><programme channel="synthetic" start="20261231100000Z" stop="20261231110000Z"><title>Local file programme</title></programme></tv>'};
};
w.HTMLElement.prototype.scrollIntoView=function(){};
w.HTMLMediaElement.prototype.load=function(){};
w.HTMLMediaElement.prototype.pause=function(){};
w.HTMLMediaElement.prototype.play=function(){return Promise.resolve();};
w.HTMLDialogElement.prototype.showModal=function(){this.open=true;};
w.HTMLDialogElement.prototype.close=function(){this.open=false;};
w.matchMedia=()=>({matches:false,addListener(){},removeListener(){},addEventListener(){},removeEventListener(){}});
w.IntersectionObserver=class{observe(){} unobserve(){} disconnect(){}};
w.ResizeObserver=class{observe(){} unobserve(){} disconnect(){}};
const css=d.createElement('style');css.textContent=fs.readFileSync(path.join(web,'style.css'),'utf8');d.head.append(css);
const script=['guide.js','search-controller372.js','app268.js','sync.js'].map(n=>fs.readFileSync(path.join(web,n),'utf8')).join('\n;\n');
w.eval(script+';window.guide376=guide202;');
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(f,reason){for(let i=0;i<100;i++){if(f())return;await wait(30);}throw new Error(reason+'; '+d.getElementById('status')?.textContent+'; '+d.getElementById('pageInfo')?.textContent);}
const q=id=>d.getElementById(id);

(async()=>{
 await until(()=>d.querySelector('[data-mode="home"]').classList.contains('active'),'startup');
 const parsed=Array.from(w.guide376.header('#EXTM3U url-tvg="https://guide.invalid/one?sig=x%2By,c, https://guide.invalid/two" tvg-epg-url="/relative.xml" url-epg=http://insecure.invalid/guide x-tvg-url="https://user:pass@invalid.test/guide"','https://playlist.invalid/source/get.php'));
 assert.deepEqual(parsed,['https://guide.invalid/one?sig=x%2By,c','https://guide.invalid/two','https://playlist.invalid/relative.xml']);
 assert.deepEqual(Array.from(w.guide376.header('#EXTM3U url-tvg="/relative.xml"')),[]);

 q('addPlaylist311').click();
 const playlist=Buffer.from('#EXTM3U epg-url="'+guideUrl+'"\n#EXTINF:-1 tvg-id="synthetic" group-title="News",Synthetic Channel\nhttps://example.invalid/live/1.ts\n');
 const fakeFile={name:'local-guide.m3u',size:playlist.length,slice:(a,b)=>({arrayBuffer:async()=>Uint8Array.from(playlist.subarray(a,b)).buffer})};
 Object.defineProperty(q('file'),'files',{configurable:true,value:[fakeFile]});q('file').dispatchEvent(new w.Event('change',{bubbles:true}));
 await until(()=>/Verified 1 unique stream URLs saved/.test(q('importStatus203').textContent),'local file import');
 await until(()=>calls.includes(guideUrl),'local playlist absolute guide auto-fetch');
 assert.deepEqual(calls,[guideUrl]);
 d.querySelector('#nav [data-mode="live"]').click();
 await until(()=>[...d.querySelectorAll('.epgProgram277')].some(x=>x.textContent==='Local file programme'),'local file guide displays actual programme');
 const records=await new Promise((resolve,reject)=>{const r=w.indexedDB.open('freeview-elite-web',2);r.onsuccess=()=>{const db=r.result,t=db.transaction('catalog206','readonly'),q=t.objectStore('catalog206').getAll();t.oncomplete=()=>{db.close();resolve(q.result)};t.onerror=reject};r.onerror=reject});
 assert.equal(records.length,1);assert.equal(records[0].sourceURL,'');assert.deepEqual(records[0].guideUrls,[guideUrl]);
 assert.equal(records[0].count,1);
 console.log('PASS iOS 376: actual local playlist import preserves and automatically requests absolute XMLTV URL, signed comma query unchanged, guide displayed without additional playlist import.');
})().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>w.close());
