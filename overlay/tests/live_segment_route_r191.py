"""Extract production missing-HTTP route verbatim; run with synthetic player/session stubs."""
from pathlib import Path
import subprocess,tempfile,sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
here=Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/freeview/tv/MainActivity.java').read_text(encoding='utf-8')
i=s.index('if(!media(current)&&LiveUnavailable3620.missing(httpStatus3620(e)))')
j=s.index('if(Offline1569.stopError',i)
route=s[i:j]
java='''package com.freeview.tv;
public class SegmentRouteHarness {
 static class androidx {static class media3 {static class common {static class MediaItem {LocalConfiguration localConfiguration=new LocalConfiguration();static class LocalConfiguration{String mimeType="application/x-mpegURL";}}}}}
 static class Ch {String url="https://example.test/live/master.m3u8";}
 static class Owner {androidx.media3.common.MediaItem getCurrentMediaItem(){return new androidx.media3.common.MediaItem();}boolean getPlayWhenReady(){return true;}int getPlaybackSuppressionReason(){return 0;}}
 static class Error {int code;String uri;Error(int c,String u){code=c;uri=u;}}
 final Owner owner134=new Owner();final Ch current=new Ch();
 boolean homeOpen=false,homePrebuffer3405=false,recoveryPending117=false,foreground110=true;
 Object multiDialog=null,personalDialog400=null;int retries=0,reconnects=0,terminals=0;
 final LiveSegmentRetryR192 segmentRetryR192=new LiveSegmentRetryR192();
 int httpStatus3620(Error e){return e.code;}String failedLiveRequestR192(Error e){return e.uri;}
 boolean media(Ch c){return false;}int recoveryLimit112(){return 3;}
 void recoverLive110(String reason){reconnects++;recoveryPending117=true;retries++;}
 void showLiveUnavailable3620(Owner owner,Ch title,int code){terminals++;}
 void route(Error e){'''+route+'''}
 public static void main(String[] args){
  String segment="https://example.test/live/001.ts";
  SegmentRouteHarness p=new SegmentRouteHarness();p.segmentRetryR192.playing();p.route(new Error(404,segment));
  System.out.println("post-play HLS segment404 reconnects="+p.reconnects+" terminals="+p.terminals);
  if(p.reconnects!=1||p.terminals!=0)throw new AssertionError("missing HLS segment immediately terminal");
  p.recoveryPending117=false;p.route(new Error(404,segment));assert p.reconnects==1&&p.terminals==1;
  SegmentRouteHarness root=new SegmentRouteHarness();root.segmentRetryR192.playing();root.route(new Error(404,root.current.url));assert root.reconnects==0&&root.terminals==1;
  SegmentRouteHarness gone=new SegmentRouteHarness();gone.segmentRetryR192.playing();gone.route(new Error(410,segment));assert gone.reconnects==0&&gone.terminals==1;
  SegmentRouteHarness startup=new SegmentRouteHarness();startup.route(new Error(404,segment));assert startup.reconnects==0&&startup.terminals==1;
  System.out.println("5 exact missing-error route checks passed");
 }
}'''
with tempfile.TemporaryDirectory() as work:
 f=Path(work)/'SegmentRouteHarness.java';f.write_text(java)
 source=root/'app/src/main/java'
 if len(sys.argv)>2: source=str(source)+':'+str(Path(sys.argv[2])/'app/src/main/java')
 subprocess.run(['javac','-sourcepath',str(source),'-d',work,str(f),str(here/'app/src/main/java/com/freeview/tv/LiveSegmentRetryR192.java')],check=True)
 subprocess.run(['java','-ea','-cp',work,'com.freeview.tv.SegmentRouteHarness'],check=True)
