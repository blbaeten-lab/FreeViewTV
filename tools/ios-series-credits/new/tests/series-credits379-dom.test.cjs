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
w.fetch=async()=>{network.push('fetch');throw new Error('No network allowed in synthetic UI test');};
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


(async()=>{
 await until(()=>d.querySelector('[data-mode="home"]').classList.contains('active'),'startup');
 q('addPlaylist311').click();
 const playlist=Buffer.from([
 '#EXTM3U',
 '#EXTINF:-1 group-title="Series" series-id="demo" series-name="A Demo Series" series-cast="Alex Example, Alex Example" series-director="Blair Sample" tvg-cast="Casey Episode",A Demo Series S01E01',
 'https://example.invalid/series/1.mp4',
 '#EXTINF:-1 group-title="Series" series-id="demo" series-name="A Demo Series" tvg-cast="Dana Episode" director="Unknown",A Demo Series S01E02',
 'https://example.invalid/series/2.mp4',
 '#EXTINF:-1 group-title="Series" series-id="none" series-name="B No Credits" tvg-cast="N/A,https://example.invalid",B No Credits S01E01',
 'https://example.invalid/series/3.mp4',
 '#EXTINF:-1 group-title="Series" series-id="episodeonly" series-name="C Episode Only" actors="Morgan Example",C Episode Only S01E01',
 'https://example.invalid/series/4.mp4',
 '#EXTINF:-1 group-title="Movies" cast="Movie Actor" series-cast="Wrong Role",D Movie',
 'https://example.invalid/movie/5.mp4',
 '#EXTINF:-1 group-title="Live" cast="Live Actor" series-cast="Wrong Role",E Live',
 'https://example.invalid/live/6.m3u8',
 ].join('\n')+'\n');
 const fakeFile={name:'synthetic-credits.m3u',size:playlist.length,slice:(a,b)=>({arrayBuffer:async()=>Uint8Array.from(playlist.subarray(a,b)).buffer})};
 Object.defineProperty(q('file'),'files',{configurable:true,value:[fakeFile]});q('file').dispatchEvent(new w.Event('change',{bubbles:true}));
 await until(()=>/Verified 6 unique stream URLs saved/.test(q('importStatus203').textContent),'synthetic import');
 d.querySelector('#nav [data-mode="series"]').click();
 await until(()=>names().length===3,'series display');
 const tile=text=>[...d.querySelectorAll('#items .tile')].find(x=>x.querySelector('.name').textContent===text);
 const first=tile('A Demo Series');first.focus();
 await until(()=>q('heroTitle').textContent==='A Demo Series','series hero');
 assert.equal(q('heroCredits378').textContent,'Cast: Alex Example\nDirector: Blair Sample');
 assert.equal(q('heroCredits378').hidden,false);
 q('heroFavorite200').click();assert.equal(q('heroFavorite200').getAttribute('aria-pressed'),'true');
 first.click();await until(()=>q('episodeRows196').querySelectorAll('.episode196').length===2,'two episode rows');
 assert.equal(q('seriesCredits379').textContent,'Cast: Alex Example\nDirector: Blair Sample');
 assert.equal(q('seriesCredits379').hidden,false);
 assert.deepEqual([...q('episodeRows196').querySelectorAll('.episodeCredits379')].map(el=>el.textContent),['Episode cast: Casey Episode','Episode cast: Dana Episode']);
 assert.equal(q('seriesInfo280').textContent,'Series');
 q('episodeClose196').click();
 const none=tile('B No Credits');none.focus();assert.equal(q('heroCredits378').hidden,true);
 none.click();await until(()=>q('episodeRows196').querySelectorAll('.episode196').length===1,'missing cast episode');
 assert.equal(q('seriesCredits379').hidden,true);assert.equal(q('episodeRows196').querySelectorAll('.episodeCredits379').length,0);
 q('episodeClose196').click();
 const episodeOnly=tile('C Episode Only');episodeOnly.focus();
 assert.equal(q('heroCredits378').textContent,'Episode cast: Morgan Example');
 episodeOnly.click();await until(()=>q('episodeRows196').querySelectorAll('.episode196').length===1,'episode only');
 assert.equal(q('seriesCredits379').hidden,true);assert.equal(q('episodeRows196').querySelector('.episodeCredits379').textContent,'Episode cast: Morgan Example');
 q('episodeRows196').querySelector('.episode196').click();
 assert.equal(messages.at(-1).title,'C Episode Only S01E01');assert.equal(messages.at(-1).type,'series');
 d.querySelector('#nav [data-mode="movies"]').click();await until(()=>names().length===1,'movie library');
 tile('D Movie').focus();assert.equal(q('heroCredits378').textContent,'Cast: Movie Actor');
 q('liveLayout343').value='gallery';q('liveLayout343').dispatchEvent(new w.Event('change',{bubbles:true}));d.querySelector('#nav [data-mode="live"]').click();await until(()=>names().length===1,'live library');tile('E Live').focus();assert.equal(q('heroCredits378').hidden,true);
 d.querySelector('#nav [data-mode="series"]').click();await until(()=>names().length===3,'return to series');tile('A Demo Series').focus();assert.equal(q('heroFavorite200').getAttribute('aria-pressed'),'true');
 q('search').value='no matching series';q('search').dispatchEvent(new w.Event('input',{bubbles:true}));await until(()=>/No matching titles/.test(q('pageInfo').textContent),'empty search');assert.equal(q('heroCredits378').hidden,true);
 assert.deepEqual(network,[]);assert.equal(w.location.href,'file:///Elite.app/Web/index.html');
 console.log('PASS actual bundled series credits: explicit show vs episode scope, missing/unsafe hidden, episode selection, movie/live separation, favorites and search reset, no network.');
})().catch(e=>{console.error(e);console.error(errors.slice(0,5));process.exitCode=1;}).finally(()=>{w.close();storageDOM.window.close()});
