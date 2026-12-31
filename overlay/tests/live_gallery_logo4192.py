"""Verify exact baseline callback wiring and run candidate in-place logo method
with deterministic fake Android view/cache objects; no SDK, network or media."""
from pathlib import Path
import sys,subprocess,tempfile,os
base=Path(sys.argv[1]);candidate=Path(sys.argv[2]);jdk=Path(os.environ['JAVA_HOME']);rel='app/src/main/java/com/freeview/tv/'
old=(base/rel/'MainActivity.java').read_text();new=(candidate/rel/'MainActivity.java').read_text()
def method(s,signature):
 start=s.index(signature);brace=s.index('{',start);level=1;i=brace+1
 while level:
  if s[i]=='{':level+=1
  elif s[i]=='}':level-=1
  i+=1
 return s[start:i]
old_callback=method(old,'void refreshGuideLogos3302(')
assert 'list==null||!list.isShown()' in old_callback and 'library' not in old_callback
old_near=old.split('final Runnable nearbyArtwork3304=',1)[1].split('void scheduleNearby3304()',1)[0]
assert 'AbsListView target=mediaSection61()?library:list;' in old_near
assert 'if(list==null||!list.isShown())return;refreshGuideLogos3302();' in method(old,'void resumeLiveArt3395(')
assert 'liveGallery293()?library:list' in method(new,'void resumeLiveArt3395(')
assert 'if(liveGallery293()){refreshLiveGalleryLogos4192();return;}' in method(new,'void refreshGuideLogos3302(')
assert 'AbsListView target=mediaSection61()||liveGallery293()?library:list;' in new
assert 'tile.setTag(c.logo==null?"":c.logo);tile.setOrientation(1)' in new
assert 'liveGallery293()?c.logo:posterAddress4188(c)' in new # preserve exact 4365 provider-origin poster repair
body=method(new,'void refreshLiveGalleryLogos4192(')
assert 'notifyDataSetChanged' not in body and 'setSelection' not in body
src='''package com.freeview.tv;
import java.util.*;
public class LiveGalleryLogo4192Test {
 static class android { static class graphics { static class Bitmap { boolean recycled; boolean isRecycled(){return recycled;} } } }
 static class View {Object tag;ViewGroup.LayoutParams params=new ViewGroup.LayoutParams();boolean shown=true;Object getTag(){return tag;}ViewGroup.LayoutParams getLayoutParams(){return params;}boolean isShown(){return shown;}}
 static class ViewGroup extends View {static class LayoutParams {}}
 static class LinearLayout extends ViewGroup {ArrayList<View> children=new ArrayList<>();int getChildCount(){return children.size();}View getChildAt(int i){return children.get(i);}void removeViewAt(int i){children.remove(i);}void addView(View v,int i,LayoutParams p){v.params=p;children.add(i,v);}}
 static class ImageView extends View {enum ScaleType{FIT_CENTER}android.graphics.Bitmap bitmap;ImageView(Object p){}void setScaleType(ScaleType s){}void setImageBitmap(android.graphics.Bitmap b){bitmap=b;}}
 static class Grid extends LinearLayout {int first=0,selected=0;int getFirstVisiblePosition(){return first;}int getSelectedItemPosition(){return selected;}}
 static class Channel {String logo;Channel(String s){logo=s;}}
 static class Harness {
  Grid library=new Grid();boolean foreground110=true,homeOpen=false,full=false,gallery=true;Object multiDialog=null,personalDialog400=null;View settingsPage=null;
  ArrayList<Channel> visible=new ArrayList<>();HashMap<String,android.graphics.Bitmap> cache=new HashMap<>();ArrayList<String> fetched=new ArrayList<>();
  boolean liveGallery293(){return gallery;}boolean isDestroyed(){return false;}boolean isFinishing(){return false;}
  android.graphics.Bitmap validArtwork3635(String s){return cache.get(s);}void fetchLogo(String s){fetched.add(s);}
 '''+body+'''
 }
 static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);}
 static LinearLayout tile(String url,boolean already){LinearLayout t=new LinearLayout();t.tag=url;t.children.add(already?new ImageView(t):new View());t.children.add(new View());t.children.add(new View());return t;}
 public static void main(String[] args){
  Harness a=new Harness();a.library.first=10;a.library.selected=10;
  for(int i=0;i<10;i++)a.visible.add(new Channel("unused"));
  a.visible.add(new Channel("a"));a.visible.add(new Channel("new"));a.visible.add(new Channel("missing"));a.visible.add(new Channel("existing"));
  LinearLayout good=tile("a",false),stale=tile("old",false),missing=tile("missing",false),existing=tile("existing",true),outside=tile("outside",false);
  a.library.children.addAll(List.of(good,stale,missing,existing,outside));
  View prev=good.getChildAt(0),name=good.getChildAt(1),progress=good.getChildAt(2),old=stale.getChildAt(0),present=existing.getChildAt(0);
  var bitmap=new android.graphics.Bitmap();a.cache.put("a",bitmap);a.cache.put("old",bitmap);a.cache.put("outside",bitmap);
  a.refreshLiveGalleryLogos4192();
  check(good.getChildAt(0) instanceof ImageView&&((ImageView)good.getChildAt(0)).bitmap==bitmap,"cache hit replaces placeholder in place");
  check(good.getChildAt(0).params==prev.params&&good.getChildAt(1)==name&&good.getChildAt(2)==progress&&good.getChildCount()==3,"layout/text/progress preserved");
  check(stale.getChildAt(0)==old&&existing.getChildAt(0)==present&&!(outside.getChildAt(0) instanceof ImageView),"stale/outside/existing untouched");
  check(a.fetched.equals(List.of("missing")),"only current cache miss requests logo");
  a.cache.put("missing",bitmap);a.refreshLiveGalleryLogos4192();check(missing.getChildAt(0) instanceof ImageView&&a.fetched.size()==1,"next completion fills exactly missing row");
  a.gallery=false;a.refreshLiveGalleryLogos4192();check(a.fetched.size()==1,"non-gallery no work");
  System.out.println("PASS baseline hidden guide list cannot refresh Spotlight logos; candidate actual in-place callback updates current GridView placeholders, preserves layout/text/progress, rejects stale/outside rows, and only requests current cache misses.");
 }
}
'''
with tempfile.TemporaryDirectory() as tmp:
 d=Path(tmp);p=d/'LiveGalleryLogo4192Test.java';p.write_text(src)
 subprocess.run([str(jdk/'bin/javac'),'-d',str(d),str(p),str(candidate/rel/'LiveGalleryLogo4192.java'),str(base/rel/'PosterPriority3963.java')],check=True)
 subprocess.run([str(jdk/'bin/java'),'-ea','-cp',str(d),'com.freeview.tv.LiveGalleryLogo4192Test'],check=True)
