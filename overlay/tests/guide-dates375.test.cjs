const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path');
const {JSDOM}=require('jsdom');
const idb=require('fake-indexeddb');
const web=path.resolve(__dirname,'../FreeViewElite/Web');
const dom=new JSDOM(fs.readFileSync(path.join(web,'index.html'),'utf8'),{url:'https://elite.invalid/',runScripts:'outside-only',pretendToBeVisual:true});
const w=dom.window,d=w.document,q=id=>d.getElementById(id);
Object.defineProperty(w,'indexedDB',{value:new idb.IDBFactory()});w.Date.now=()=>Date.UTC(2026,11,31,10,15);
w.liveLayout343=()=> 'guide';w.sources=[];w.setInterval=()=>1;
w.render=()=>{q('items').replaceChildren();w.guide375.paint(q('items'),[{name:'Test channel',tvgId:'test'}],()=>{},()=>{});};
w.eval(fs.readFileSync(path.join(web,'guide.js'),'utf8')+';window.guide375=guide202;');
const wait=ms=>new Promise(r=>setTimeout(r,ms));
const xml='<tv><channel id="test"><display-name>Test channel</display-name></channel>'+
 '<programme channel="test" start="202612311000 +0000"><title>First missing stop</title></programme>'+
 '<programme channel="test" start="20261231100000Z"><title>Simultaneous listing</title></programme>'+
 '<programme channel="test" start="2026-12-31T10:30:00+00:00" stop="202612311100 UTC"><title>Second</title></programme>'+
 '<programme channel="test" start="20261231110000Z" stop="bad"><title>Invalid explicit stop</title></programme>'+
 '<programme channel="test" start="20261231113000Z"><title>Trailing without reasonable end</title></programme>'+
 '<programme channel="test" start="20270102120000Z" stop="20270102130000Z"><title>Far later</title></programme>'+
 '<programme channel="test" start="20261232103000Z" stop="20270101110000Z"><title>Invalid calendar day</title></programme></tv>';
(async()=>{
 await wait(20);d.body.dataset.screen='live';w.guide375.active('live');
 const date=w.guide375.date,expected=Date.UTC(2026,11,31,10,0);
 for(const value of ['20261231100000 +0000','202612311000 +0000','20261231100000Z','2026-12-31T04:00:00-06:00','20261231140000 +0400','20261231100000 GMT','20261231100000','2026-12-31 10:00:00.123 UTC','202612311500 +05','20261231103000 +00:30'])assert.equal(date(value),expected,value);
 for(const value of ['20261232100000Z','20260229100000Z','20261231106000Z','20261231240000Z','20261231100000 +2460','2026-1231T10:00:00Z','20261231T100000Z','nonsense',''])assert.ok(Number.isNaN(date(value)),value);
 const f=q('epgFile202');Object.defineProperty(f,'files',{configurable:true,value:[{text:async()=>xml}]});
 f.dispatchEvent(new w.Event('change'));await wait(30);
 const cells=[...q('items').querySelectorAll('.epgCell202')];
 assert.deepEqual(cells.map(c=>c.querySelector('.epgProgram277').textContent),['First missing stop','Simultaneous listing','Second']);
 assert.equal(Number(cells[0].dataset.stop),Date.UTC(2026,11,31,10,30));assert.equal(cells[0].dataset.stop,cells[1].dataset.stop);
 assert.ok(cells[0].classList.contains('epgCurrent277'));assert.ok(cells[2].classList.contains('epgFuture373'));
 console.log('PASS iOS 375: compact/minute/ISO/timezone compatibility, strict calendar validation, bounded missing-stop inference and invalid explicit-stop exclusion.');
})().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>w.close());
