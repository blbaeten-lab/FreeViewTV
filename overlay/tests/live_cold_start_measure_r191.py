"""Deterministic DB-row count model executes actual baseline/revised offer predicate.
No network/provider/device timing claim; simulated first row is in automatic cooldown."""
from pathlib import Path
import subprocess,tempfile,sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
here=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
new='if(hintsR192.reserve(ColdLive3665.offer('
old='if(!offered3665&&ColdLive3665.offer('
pos=s.index(new if new in s else old)
end=s.index('{',pos)
condition=s[pos+3:end-1]
# UI no-op on first row (current session quarantine), accept second. The rest of the page is still read.
java='''package com.freeview.tv;
public class ColdReadMeasure {
 static class Ch {String url="https://example.test/channel.ts",group="News";}
 public static void main(String[] args) {
  boolean offered3665=false;ColdLiveHintsR192 hintsR192=new ColdLiveHintsR192();
  String k="live",q="",cat="TV Guide";int offset=0;boolean tail3302=false;Ch ch=new Ch();
  int preparedAt=500,posts=0;
  for(int i=0;i<500;i++){
   if('''+condition+'''){posts++;offered3665=true;boolean eligible=i!=0;
    if('''+('hintsR192.claim(true,eligible)' if new in s else 'eligible')+'''){preparedAt=i+1;}
   }
  }
  System.out.println("synthetic cursor rows until eligible preparation="+preparedAt+" (500 row page), posted="+posts);
  if(preparedAt!=2)throw new AssertionError("first quarantined candidate must not delay next eligible candidate until final bind");
 }
}'''
with tempfile.TemporaryDirectory() as work:
 f=Path(work)/'ColdReadMeasure.java';f.write_text(java)
 source=root/'app/src/main/java'
 # Isolated patch directory doesn't copy unchanged sources; optional actual baseline supplies dependency path.
 if len(sys.argv)>2: source=str(source)+':'+str(Path(sys.argv[2])/'app/src/main/java')
 subprocess.run(['javac','-sourcepath',str(source),'-d',work,str(f),str(here/'app/src/main/java/com/freeview/tv/ColdLiveHintsR192.java')],check=True)
 subprocess.run(['java','-cp',work,'com.freeview.tv.ColdReadMeasure'],check=True)
