const assert = require('node:assert/strict');
const {create} = require('../FreeViewElite/Web/search-controller372.js');
let next=0, renders=0, invalidations=0, pendingMessages=0, browse=true;
const timers = new Map();
const ctl = create({
  isBrowse:()=>browse,
  invalidateActive:()=>invalidations++,
  pending:()=>pendingMessages++,
  render:()=>renders++,
  setTimer:(fn,delay)=>{ assert.equal(delay,220); const id=++next;timers.set(id,fn);return id; },
  clearTimer:id=>timers.delete(id)
});
function flush() {
  const work=[...timers.values()];timers.clear();for(const fn of work)fn();
}
for(let i=0;i<15;i++)ctl.input();
assert.equal(timers.size,1);assert.equal(invalidations,15);assert.equal(renders,0);
flush();assert.equal(renders,1);
ctl.input();const stale=[...timers.values()][0];ctl.input();stale();assert.equal(renders,1);flush();assert.equal(renders,2);
ctl.input();ctl.submit();assert.equal(timers.size,0);assert.equal(renders,3);flush();assert.equal(renders,3);
ctl.input(true);assert.equal(timers.size,0);flush();assert.equal(renders,3);
ctl.input();flush();assert.equal(renders,4);
ctl.input();browse=false;flush();assert.equal(renders,4);
ctl.input();ctl.submit();assert.equal(timers.size,0);assert.equal(renders,4);
browse=true;ctl.input();ctl.cancel();flush();assert.equal(renders,4);
const fs=require('node:fs'),path=require('node:path');
const base=path.join(__dirname,'../FreeViewElite/Web/');
const app=fs.readFileSync(base+'app268.js','utf8');
assert.ok(app.includes("searchController372.input(e.isComposing)"));
assert.ok(app.includes("searchController372.cancel();mode=b.dataset.mode"));
assert.ok(app.includes("function submitSearch265(){$('search').blur();searchController372.submit();}"));
assert.ok(!app.includes("Tap Search or press Enter"));
const html=fs.readFileSync(base+'index.html','utf8');
assert.ok(html.indexOf('search-controller372.js')<html.indexOf('app268.js'));
assert.ok(html.includes('TV Series'));
assert.ok(fs.readFileSync(base+'style.css','utf8').includes('body[data-screen="home"] #settings311{display:none!important}'));
assert.ok(fs.readFileSync(base+'sw.js','utf8').includes('search-controller372.js?v='+JSON.parse(fs.readFileSync(base+'version.json','utf8')).version));
const version=JSON.parse(fs.readFileSync(base+'version.json','utf8')).version;
const project=fs.readFileSync(path.join(__dirname,'../project.yml'),'utf8');
assert.equal(version,Number(project.match(/CURRENT_PROJECT_VERSION: '([0-9]+)'/)[1]));
assert.ok(html.includes('Elite Vision '+version));
console.log('PASS: debounce, stale work cancellation, explicit submit, IME, navigation, and versioned UI wiring.');
