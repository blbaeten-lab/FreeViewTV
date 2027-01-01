const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const web=path.join(__dirname,'../FreeViewElite/Web'),source=fs.readFileSync(path.join(web,'app268.js'),'utf8');
const update=source.slice(source.indexOf('// Native iPhone builds'),source.indexOf('// 234:'));
function harness({protocol='file:',build='377',bridge=true,importing=false,writeBusy=false,server=377,throws=false}={}){
 const status=[],messages=[],locations=[],requests=[],nodes={installedBuild377:{textContent:''},update233:{textContent:'Check update'}};
 const window={eliteNativeBuild377:build,webkit:bridge?{messageHandlers:{eliteNativeUpdate:{postMessage(msg){if(throws)throw Error('bridge failed');messages.push(msg)}}}}:undefined};
 const c={window,location:{protocol,href:protocol==='file:'?'file:///Elite.app/Web/index.html':'https://elite.invalid/index.html',replace:url=>locations.push(url)},document:{documentElement:{dataset:{webBuild:'377'}}},$:id=>nodes[id],status:s=>status.push(s),importing203:importing,writeBusy206:writeBusy,URL,Date,Number,String,navigator:{},fetch:async url=>{requests.push(url.href);return {ok:true,json:async()=>({version:server})}}};
 vm.runInNewContext(update,c);
 return {nodes,window,status,messages,locations,requests,click:()=>nodes.update233.onclick()};
}
(async()=>{
 for(const build of ['274','377','641']){
  const h=harness({build});assert.equal(h.nodes.installedBuild377.textContent,'Installed build '+build+' · iPhone');assert.equal(h.nodes.update233.textContent,'Open TestFlight');await h.click();assert.deepEqual(h.messages,['openTestFlight']);assert.equal(h.requests.length,0);assert.equal(h.locations.length,0);h.window.eliteNativeUpdateReply377(true);assert.match(h.status.at(-1),/Install an available/);h.window.eliteNativeUpdateReply377(false);assert.match(h.status.at(-1),/Could not open/);
 }
 for(const h of [harness({bridge:false}),harness({throws:true}),harness({build:'bad'})]){
  await h.click();assert.equal(h.requests.length,0);assert.equal(h.locations.length,0);
 }
 assert.equal(harness({build:'bad'}).nodes.installedBuild377.textContent,'Installed iPhone build unavailable');
 for(const h of [harness({importing:true}),harness({writeBusy:true})]){await h.click();assert.equal(h.messages.length,0);assert.match(h.status.at(-1),/Finish the current database operation/)}
 const current=harness({protocol:'https:',bridge:false});await current.click();assert.equal(current.locations.length,0);assert.match(current.status.at(-1),/Web build 377 is current/);
 const newer=harness({protocol:'https:',bridge:false,server:378});await newer.click();assert.match(newer.locations[0],/build=378/);
 const older=harness({protocol:'https:',bridge:false,server:376});await older.click();assert.equal(older.locations.length,0);assert.match(older.status.at(-1),/older web build 376/);
 console.log('Native 274/377/641, absent/failing bridge, import guard, true/false reply and hosted current/newer/older paths passed');
 const fn=source.slice(source.indexOf('function cleanMovieCredits378'),source.indexOf('function parseEntry278'));
 const context={safeURL:x=>x};vm.createContext(context);vm.runInContext(fn,context);
 const entry=context.parseMeta278('#EXTINF:-1 tvg-cast="Alex Sample, Blair Test" director="Casey Sample",Demo movie','https://elite.invalid');
 assert.equal(context.movieCredits378({...entry,type:'movies'}),'Cast: Alex Sample, Blair Test\nDirector: Casey Sample');
 assert.equal(context.movieCredits378({...entry,type:'series'}),'');
 assert.equal(context.movieCredits378({type:'movies',cast:'N/A,https://bad.invalid,Alex Sample,alex sample',director:'<script>bad</script>'}),'Cast: Alex Sample');
 assert.equal(context.movieCredits378({type:'movies',cast:'x'.repeat(5000)}),'');
 assert.equal(context.movieCredits378({type:'movies'}),'');
 assert.match(source,/\$\('heroCredits378'\)\.hidden=!credits/);assert.match(source,/\$\('heroCredits378'\)\.hidden=true/);
 console.log('M3U explicitly provided cast/director, bounded and stale-reset source checks passed; no metadata request');
})().catch(e=>{console.error(e);process.exitCode=1});
