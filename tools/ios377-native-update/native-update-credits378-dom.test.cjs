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
// JSDOM treats file URLs as opaque; WKWebView provides persistent local storage.
// Use a real DOM Storage object from a separate synthetic origin to model it.
const storageDOM=new JSDOM('',{url:'https://storage.invalid/'});
Object.defineProperty(w,'localStorage',{value:storageDOM.window.localStorage});
Object.defineProperty(w,'sessionStorage',{value:storageDOM.window.sessionStorage});
const nativeMessages=[],network=[];
w.eliteNativeBuild377='274';
w.webkit={messageHandlers:{eliteNativeUpdate:{postMessage:msg=>nativeMessages.push(msg)}}};

Object.defineProperty(w,'indexedDB',{value:new idb.IDBFactory()});
w.IDBKeyRange=idb.IDBKeyRange;
w.TextDecoder=TextDecoder;w.TextEncoder=TextEncoder;
w.structuredClone=structuredClone;
w.fetch=async()=>{network.push('fetch');throw new Error('No network allowed in synthetic UI test');};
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
w.eval(script);
const wait=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function until(f,reason){for(let i=0;i<100;i++){if(f())return;await wait(30);}throw new Error(reason+'; '+d.getElementById('status')?.textContent+'; '+d.getElementById('pageInfo')?.textContent);}
const q=id=>d.getElementById(id);
const names=()=>[...d.querySelectorAll('#items .tile .name')].map(el=>el.textContent);


(async()=>{
 await until(()=>d.querySelector('[data-mode="home"]').classList.contains('active'),'startup');
 q('addPlaylist311').click();
 assert.equal(d.body.dataset.screen,'settings');
 assert.equal(q('installedBuild377').textContent,'Installed build 274 · iPhone');
 assert.equal(q('update233').textContent,'Open TestFlight');q('update233').click();
 await until(()=>nativeMessages.length===1,'native click');
 assert.deepEqual(nativeMessages,['openTestFlight']);
 assert.equal(w.location.href,'file:///Elite.app/Web/index.html');
 w.eliteNativeUpdateReply377(false);assert.match(q('status').textContent,/Could not open TestFlight automatically/);
 w.eliteNativeUpdateReply377(true);assert.match(q('status').textContent,/Install an available Elite Vision update/);
 const playlist=Buffer.from('#EXTM3U\n'+
 '#EXTINF:-1 group-title="Movies" tvg-description="A synthetic film synopsis" tvg-cast="Alex Sample, Blair Test" director="Casey Example",A Film With Credits\nhttps://example.invalid/movie/1.mp4\n'+
 '#EXTINF:-1 group-title="Movies" tvg-description="No credit metadata here",B Film Without Credits\nhttps://example.invalid/movie/2.mp4\n'+
 '#EXTINF:-1 group-title="Movies" actors="N/A,https://invalid.example,Alex Sample,alex sample" director="unknown",C Filtered Film\nhttps://example.invalid/movie/3.mp4\n'+
 '#EXTINF:-1 group-title="Series" tvg-cast="Wrong Series Cast" director="Wrong Director" tvg-description="Series synopsis",Example S01E01\nhttps://example.invalid/series/4.mp4\n');
 const fakeFile={name:'synthetic-credits.m3u',size:playlist.length,slice:(a,b)=>({arrayBuffer:async()=>Uint8Array.from(playlist.subarray(a,b)).buffer})};
 Object.defineProperty(q('file'),'files',{configurable:true,value:[fakeFile]});q('file').dispatchEvent(new w.Event('change',{bubbles:true}));
 await until(()=>/Verified 4 unique stream URLs saved/.test(q('importStatus203').textContent),'synthetic import');
 d.querySelector('#nav [data-mode="movies"]').click();await until(()=>names().length===3,'movie library');
 const select=async name=>{const tile=[...d.querySelectorAll('#items .tile')].find(x=>x.querySelector('.name').textContent===name);assert.ok(tile,name);tile.focus();await until(()=>q('heroTitle').textContent===name,name)};
 await select('A Film With Credits');
 assert.equal(q('heroCredits378').hidden,false);
 assert.equal(w.getComputedStyle(q('heroCredits378')).display==='none',false);
 assert.equal(q('heroCredits378').textContent,'Cast: Alex Sample, Blair Test\nDirector: Casey Example');
 assert.equal(q('heroDesc').textContent,'A synthetic film synopsis');
 for(const id of ['watch188','heroFavorite200','hide201'])assert.equal(q(id).hidden,false,id);
 assert.equal(q('watch188').textContent,'Play movie');
 await select('B Film Without Credits');assert.equal(q('heroCredits378').hidden,true);assert.equal(q('heroCredits378').textContent,'');assert.equal(q('heroDesc').textContent,'No credit metadata here');
 await select('C Filtered Film');assert.equal(q('heroCredits378').textContent,'Cast: Alex Sample');
 q('search').value='not a real title';q('search').dispatchEvent(new w.InputEvent('input',{bubbles:true}));
 await until(()=>names().length===0,'empty search');await wait(300);assert.equal(q('heroCredits378').hidden,true);assert.equal(q('heroCredits378').textContent,'');
 q('clear187').click();await until(()=>names().length===3,'clear search');
 await select('A Film With Credits');d.querySelector('#nav [data-mode="series"]').click();
 await until(()=>names().length===1&&d.body.dataset.screen==='series','series library');const series=d.querySelector('#items .tile');series.focus();await until(()=>/Example/.test(q('heroTitle').textContent),'series selection');
 assert.equal(q('heroCredits378').hidden,true);assert.equal(q('heroCredits378').textContent,'');assert.equal(q('watch188').textContent,'Choose episode');
 assert.deepEqual(network,[],'no extra metadata or updater request');
 assert.equal(w.location.href,'file:///Elite.app/Web/index.html');
 console.log('PASS actual bundled app: native file URL updater click, build 274, bridge replies, preserved library; 4-title local M3U, visible labeled cast/director, synopsis/actions preserved, missing/filtered/series/empty-search stale reset; zero fetches or reloads.');
})().catch(e=>{console.error(e);console.error(errors.slice(0,5));process.exitCode=1;}).finally(()=>{w.close();storageDOM.window.close()});
