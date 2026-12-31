"""Run exact extracted baseline/candidate series grouping and cover methods.
No Android SDK/network/playlist/music; synthetic Channel rows only."""
from pathlib import Path
import sys,subprocess,tempfile,os
base=Path(sys.argv[1]);candidate=Path(sys.argv[2]);java_home=Path(os.environ['JAVA_HOME'])
rel='app/src/main/java/com/freeview/tv/'
old=(base/rel/'MainActivity.java').read_text();new=(candidate/rel/'MainActivity.java').read_text()
def method(s,signature):
 start=s.index(signature);brace=s.index('{',start);level=1;i=brace+1
 while level:
  if s[i]=='{':level+=1
  elif s[i]=='}':level-=1
  i+=1
 return s[start:i]
def klass(s,name):
 fields=['final java.util.regex.Pattern episodePattern125=', 'final IdentityHashMap<Channel,ArrayList<Channel>> grouped125=']
 text=''.join(f+s.split(f,1)[1].split(';',1)[0]+';\n' for f in fields)
 if name=='Candidate':text+='final SeriesCoverMemory4191 seriesCoverMemory4191=new SeriesCoverMemory4191(256);\n'
 methods=['String seriesName125(', 'String seriesKey125(', 'void groupPage125(', 'String posterAddress4188(', 'String seriesCover3338(']
 return 'static class '+name+' {ArrayList<Channel> visible=new ArrayList<>();ArrayList<Saved58> saved58=new ArrayList<>();'+text+'\n'.join(method(s,m) for m in methods)+'}\n'
# Verify policy sits before cache lookup/network scheduling, not just a disconnected test helper.
r0=method(old,'void refreshPosters403(');r1=method(new,'void refreshPosters403(')
assert 'PosterBinding4191.current' not in r0
assert r1.index('PosterBinding4191.current')<r1.index('validArtwork3635(url403)')<r1.index('fetchLogo(url403)')
assert 'visible.get(position4191)' in r1 and 'library.getFirstVisiblePosition()' in r1
assert 'if(playlistChanged3973){seriesCoverMemory4191.clear();' in new
assert 'for(Channel head:heads.values())seriesCover3338(head);' in method(new,'void groupPage125(')
header='''package com.freeview.tv;
import java.util.*;
public class PosterSearch4191Test {
 static class Channel {String name,url,group,source125,provider,logo;Channel(String name,String url,String group,String source,String provider,String logo){this.name=name;this.url=url;this.group=group;this.source125=source;this.provider=provider;this.logo=logo;}}
 static class Saved58 {String id,url;Saved58(String id,String url){this.id=id;this.url=url;}}
 static Channel episode(String name,String source,String provider,String group,String cover){return new Channel(name,"https://video.invalid/"+name.replace(" ","_"),group,source,provider,cover);}
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
'''
body=''' public static void main(String[] args){
  String one="https://cover.invalid/one.jpg",two="https://cover.invalid/two.jpg";
  Channel missing=episode("Example Show S01E01","sourceA","providerA","Drama","");
  Channel sibling=episode("Example Show S01E02","sourceA","providerA","Drama",one);
  Baseline baseline=new Baseline();baseline.visible.add(missing);baseline.visible.add(sibling);baseline.groupPage125();
  check(baseline.visible.size()==1&&baseline.seriesCover3338(baseline.visible.get(0)).equals(one),"baseline initial cover");
  baseline.visible.clear();baseline.visible.add(episode("Example Show S01E01","sourceA","providerA","Drama",""));baseline.groupPage125();
  check(baseline.seriesCover3338(baseline.visible.get(0)).isEmpty(),"baseline reproduces search poster loss");
  Candidate c=new Candidate();c.visible.add(missing);c.visible.add(sibling);c.groupPage125();
  check(c.visible.size()==1&&c.seriesCover3338(c.visible.get(0)).equals(one),"candidate first bind");
  c.visible.clear();c.visible.add(episode("Example Show S01E01","sourceA","providerA","Drama",""));c.groupPage125();
  check(c.seriesCover3338(c.visible.get(0)).equals(one),"candidate retains known same-series cover after search");
  c.visible.clear();c.visible.add(episode("Example Show S01E03","sourceA","providerA","Drama",two));c.groupPage125();
  check(c.seriesCover3338(c.visible.get(0)).equals(two),"new current cover wins");
  c.visible.clear();c.visible.add(episode("Example Show S01E04","sourceA","providerA","Drama",""));c.groupPage125();
  check(c.seriesCover3338(c.visible.get(0)).equals(two),"latest same-series cover retained");
  for(Channel other:new Channel[]{episode("Example Show S01E01","sourceB","providerA","Drama",""),episode("Example Show S01E01","sourceA","providerB","Drama",""),episode("Example Show S01E01","sourceA","providerA","Kids",""),episode("Different Show S01E01","sourceA","providerA","Drama","")}){
   c.visible.clear();c.visible.add(other);c.groupPage125();check(c.seriesCover3338(c.visible.get(0)).isEmpty(),"no cross-source/provider/group/title cover");
  }
  c.seriesCoverMemory4191.clear();c.visible.clear();c.visible.add(missing);c.groupPage125();check(c.seriesCover3338(missing).isEmpty(),"playlist refresh clears previous cover");
  SeriesCoverMemory4191 lru=new SeriesCoverMemory4191(2);lru.remember("a",one);lru.remember("b",two);check(lru.fallback("a").equals(one),"recent key");lru.remember("c",one);check(lru.fallback("b").isEmpty()&&lru.fallback("a").equals(one),"bounded eviction");lru.remember("bad","file:///x");check(lru.fallback("bad").isEmpty(),"invalid URL blocked");
  // Old movie or series child still attached after search replaced visible list:
  // old fetch path accepted any nonempty tag; new check demands current data position+tag.
  check(PosterBinding4191.position(0,0,1)==0&&!PosterBinding4191.current(one,two),"old movie/series tag cannot start stale artwork work");
  check(PosterBinding4191.position(10,2,11)==-1,"old child outside new page rejected");
  check(PosterBinding4191.position(10,2,20)==12&&PosterBinding4191.current(two,two),"new child exact mapping allowed");
  System.out.println("PASS baseline reproducible series cover loss after search; candidate retains same-series cover, isolates source/provider/group/title, clears on refresh, bounded memory; stale movie/series child artwork demand rejected.");
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
 d=Path(tmp);test=d/'PosterSearch4191Test.java';test.write_text(header+klass(old,'Baseline')+klass(new,'Candidate')+body)
 sources=[test,base/rel/'PosterUrl4092.java',candidate/rel/'SeriesCoverMemory4191.java',candidate/rel/'PosterBinding4191.java']
 subprocess.run([str(java_home/'bin/javac'),'-d',str(d),*map(str,sources)],check=True)
 subprocess.run([str(java_home/'bin/java'),'-ea','-cp',str(d),'com.freeview.tv.PosterSearch4191Test'],check=True)
