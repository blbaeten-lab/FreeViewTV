"""Run exact extracted media selection/Back decision prefix and header return helper with synthetic UI stubs.
No Android/device claim. R191 fails both editing-selection and hidden child visibility scenarios."""
from pathlib import Path
import subprocess,tempfile,sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
def method(marker):
 i=s.index(marker);a=s.index('{',i);depth=1;j=a+1
 while depth:
  if s[j]=='{':depth+=1
  elif s[j]=='}':depth-=1
  j+=1
 return s[i:j]
# No stub invocation invented for baseline: exact extracted code at the entrance to poster details.
i=s.index(' void showTitle124(Channel c,Runnable episodeBack4042){')
j=s.index('  boolean grouped=',i)
selection=s[i:j]+' }'
i=s.index(' @Override public void onBackPressed(){')
j=s.index('else if(!homeOpen&&section.equals("TV Guide")',i)
back=s[i:j].replace('@Override','')+'}'
settle=method(' void settleMediaSearchR192()') if ' void settleMediaSearchR192()' in s else ''
restore=method(' void restoreMediaSearchHeaderR192()') if ' void restoreMediaSearchHeaderR192()' in s else ''
actual_layout=s[s.index(' void updateMediaLayout132()'):s.index(' void updateMediaLayout132()')+2000]
header_call='restoreMediaSearchHeaderR192();' if 'if(show){restoreMediaSearchHeaderR192();' in actual_layout else ''
java='''package com.freeview.tv;
public class MediaSearchReturnHarness {
 static class android {static class view {static class inputmethod {static class InputMethodManager {void hideSoftInputFromWindow(Object token,int flags){}}}static class WindowManager {static class LayoutParams {static final int FLAG_FULLSCREEN=1,FLAG_ALT_FOCUSABLE_IM=2,FLAG_NOT_FOCUSABLE=4,SOFT_INPUT_STATE_ALWAYS_HIDDEN=8;}}}}
 static class Window {void setFlags(int flags,int mask){}void setSoftInputMode(int mode){}}
 static class View {static final int VISIBLE=0,GONE=8;int visibility=VISIBLE;boolean focusable,soft=true;String text="Die Hard",hint="";int getVisibility(){return visibility;}void setVisibility(int v){visibility=v;}void setFocusable(boolean v){focusable=v;}void setShowSoftInputOnFocus(boolean v){soft=v;}void clearFocus(){} Object getWindowToken(){return null;}void setHint(String h){hint=h;}}
 static class Channel {}
 static final int INPUT_METHOD_SERVICE=1;
 boolean editingSearch462=true,full=false,homeOpen=false,multiGuide3625=false;
 int searchWindow462=1,page74=2,selected=7,cancelled=0,stopped=0,returned=0,rendered=0;
 String section="Free Movies",query="Die Hard",category="Free Movies";
 View settingsPage=null,searchBox=new View();
 Object getSystemService(int x){return new android.view.inputmethod.InputMethodManager();}
 Window getWindow(){return new Window();}
 boolean mediaSection61(){return section.equals("Free Movies")||section.equals("Free Series");}
 boolean allowed(Channel c){return true;}boolean isDestroyed(){return false;}boolean isFinishing(){return false;}
 void settingsBack436(){}void closeSearch462(boolean submit){cancelled++;editingSearch462=false;query="";}void cancelMultiGuideAndResume3642(){}void focusMultiGuide3626(){}
 void returnLiveGuide4188(){returned++;}void toggle(){full=!full;}void stopPlayback(){stopped++;}
 '''+selection+back+settle+restore+'''
 void layoutReturn(){'''+header_call+'''}
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] a){
  for(String section:new String[]{"Free Movies","Free Series"}){
   MediaSearchReturnHarness x=new MediaSearchReturnHarness();x.section=section;x.category=section;x.showTitle124(new Channel(),null);x.full=true;
   x.onBackPressed();System.out.println(section+": editing="+x.editingSearch462+" cancel="+x.cancelled+" full="+x.full+" stop="+x.stopped+" query="+x.query);
   check(!x.full&&x.cancelled==0&&x.stopped==1&&x.query.equals("Die Hard"),"Back canceled search rather than returning to results");
   check(x.page74==2&&x.selected==7&&x.rendered==0&&x.category.equals(section),"selection/query/page mutated");
   x.searchBox.visibility=View.GONE;x.layoutReturn();check(x.searchBox.visibility==View.VISIBLE&&x.searchBox.focusable&&!x.searchBox.soft&&x.searchBox.text.equals("Die Hard"),"media search field not restored");
   check(x.searchBox.hint.equals(section.equals("Free Movies")?"Search movies":"Search series"),"incorrect search placeholder");
   x.full=true;x.searchBox.visibility=View.GONE;x.layoutReturn();check(x.searchBox.visibility==View.GONE,"fullscreen hidden search resurrected");
   x.full=false;x.settingsPage=new View();x.layoutReturn();check(x.searchBox.visibility==View.GONE,"settings search resurrected");
  }
  MediaSearchReturnHarness live=new MediaSearchReturnHarness();live.section="TV Guide";live.showTitle124(new Channel(),null);check(live.editingSearch462,"media selection altered live search");
  System.out.println("13 exact media search selection, Back, header and scope checks passed");
 }
}'''
with tempfile.TemporaryDirectory() as tmp:
 f=Path(tmp)/'MediaSearchReturnHarness.java';f.write_text(java)
 subprocess.run(['javac','-d',tmp,str(f)],check=True)
 subprocess.run(['java','-cp',tmp,'com.freeview.tv.MediaSearchReturnHarness'],check=True)
