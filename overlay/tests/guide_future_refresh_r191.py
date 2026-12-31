"""Compile and execute the exact MainActivity retention predicate against synthetic listings.
No Android SDK or network; extract rather than reimplement the branch under test."""
import pathlib,re,subprocess,tempfile,os,sys
root=pathlib.Path(sys.argv[1]) if len(sys.argv)>1 else pathlib.Path(__file__).resolve().parents[1]
src=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
ending='){'+'guideFailure372="Guide refresh found no matching or current listings'
i=src.index(ending)
j=src.rfind('if(', 0, i)
# old condition and revised condition both have no nested if.
condition=src[j+3:i]
java='''package com.freeview.tv;
import java.util.*;
public class GuideFutureBranchHarness {
 static class Preferences { String getString(String key,String fallback){return "same";} }
 static Preferences getPreferences(int ignored){return new Preferences();}
 static long guideSuccess372=10;
 static Map<String,List<Long>> guideEntries101=new HashMap<>();
 static List<Integer> sample414=Arrays.asList(1);
 static long guideLatestEndR192;
 static boolean retain(int matchedCurrent433,int currentTotal395,String url) {
  return '''+condition.replace('System.currentTimeMillis()','1000L')+''';
 }
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);}
 public static void main(String[] args) {
  guideEntries101.put("station",Arrays.asList(800L,999L));guideLatestEndR192=999;
  check(!retain(0,0,"same"),"matched future feed discarded because expired prior map is nonempty");
  guideLatestEndR192=1000;check(!retain(0,0,"same"),"exact expiry boundary must not retain");
  guideLatestEndR192=1001;check(retain(0,0,"same"),"preserve old still-usable listing");
  check(!retain(1,1,"same"),"matched current refresh not blocked");
  check(!retain(0,0,"different"),"other source follows existing path");
  guideSuccess372=0;check(!retain(0,0,"same"),"initial import not blocked");
  System.out.println("6 exact MainActivity branch assertions passed");
 }
}'''
with tempfile.TemporaryDirectory() as tmp:
 f=pathlib.Path(tmp)/'GuideFutureBranchHarness.java'; f.write_text(java)
 helper=root/'app/src/main/java/com/freeview/tv/GuideFutureRefreshR192.java'
 compiler=[os.environ.get('JAVAC','javac'),'-d',tmp,str(f)]
 if helper.exists():compiler.append(str(helper))
 subprocess.run(compiler,check=True)
 subprocess.run([os.environ.get('JAVA','java'),'-cp',tmp,'com.freeview.tv.GuideFutureBranchHarness'],check=True)
