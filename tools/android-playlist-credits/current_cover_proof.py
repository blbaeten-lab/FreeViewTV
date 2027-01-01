"""Exercise actual extracted 4368 and candidate group/cover methods, no device/network."""
from pathlib import Path
import sys,subprocess,tempfile
base,candidate=map(Path,sys.argv[1:3])
rel='app/src/main/java/com/freeview/tv'
old=(base/rel/'MainActivity.java').read_text()
new=(candidate/rel/'MainActivity.java').read_text()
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
 text+='final SeriesCoverMemory4191 seriesCoverMemory4191=new SeriesCoverMemory4191(256);\n'
 methods=['String seriesName125(', 'String seriesKey125(', 'void groupPage125(', 'String posterAddress4188(', 'String seriesCover3338(']
 return 'static class '+name+' {ArrayList<Channel> visible=new ArrayList<>();ArrayList<Saved58> saved58=new ArrayList<>();'+text+'\n'.join(method(s,m) for m in methods)+'}\n'
header='''package com.freeview.tv;
import java.util.*;
public class CurrentCoverProof {
 static class Channel {String name,url,group,source125,provider,logo;Channel(String name,String url,String group,String source,String provider,String logo){this.name=name;this.url=url;this.group=group;this.source125=source;this.provider=provider;this.logo=logo;}}
 static class Saved58 {String id,url;Saved58(String id,String url){this.id=id;this.url=url;}}
 static Channel ep(String name,String source,String cover){return new Channel(name,"https://video.invalid/"+name.replace(" ","_"),"Drama",source,"Test",cover);}
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
'''
body=''' public static void main(String[] args){
 String first="https://cover.invalid/old.jpg",next="https://cover.invalid/current.jpg";
 Baseline b=new Baseline();
 b.visible.add(ep("Example Series S01E01","a",""));b.visible.add(ep("Example Series S01E02","a",first));b.groupPage125();
 check(b.seriesCover3338(b.visible.get(0)).equals(first),"baseline initial sibling");
 b.visible.clear();b.visible.add(ep("Example Series S01E03","a",""));b.visible.add(ep("Example Series S01E04","a",next));b.groupPage125();
 check(b.seriesCover3338(b.visible.get(0)).equals(first),"baseline reproduces stale remembered artwork");
 Candidate c=new Candidate();
 c.visible.add(ep("Example Series S01E01","a",""));c.visible.add(ep("Example Series S01E02","a",first));c.groupPage125();
 check(c.seriesCover3338(c.visible.get(0)).equals(first),"initial sibling");
 c.visible.clear();c.visible.add(ep("Example Series S01E03","a",""));c.visible.add(ep("Example Series S01E04","a",next));c.groupPage125();
 check(c.seriesCover3338(c.visible.get(0)).equals(next),"currently available sibling wins over stale remembered cover");
 c.visible.clear();c.visible.add(ep("Example Series S01E05","a",""));c.groupPage125();
 check(c.seriesCover3338(c.visible.get(0)).equals(next),"no-art search still retains latest same-series cover");
 c.visible.clear();c.visible.add(ep("Example Series S01E05","b",""));c.groupPage125();
 check(c.seriesCover3338(c.visible.get(0)).isEmpty(),"other source never inherits cover");
 c.seriesCoverMemory4191.clear();c.visible.clear();c.visible.add(ep("Example Series S01E05","a",""));c.groupPage125();
 check(c.seriesCover3338(c.visible.get(0)).isEmpty(),"playlist refresh clears old cover");
 System.out.println("PASS exact 4368 stale sibling cover reproduced; new page cover wins once at grouping, old-art fallback and source isolation preserved");
 }
}
'''
with tempfile.TemporaryDirectory() as temporary:
 p=Path(temporary);test=p/'CurrentCoverProof.java';test.write_text(header+klass(old,'Baseline')+klass(new,'Candidate')+body)
 subprocess.run(['javac','-d',str(p),str(test),str(base/rel/'PosterUrl4092.java'),str(base/rel/'SeriesCoverMemory4191.java')],check=True)
 subprocess.run(['java','-ea','-cp',str(p),'com.freeview.tv.CurrentCoverProof'],check=True)
