package com.freeview.tv.proprietary;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class OriginalHevc4364R83Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  byte[] a=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-0.ts")),b=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-1.ts"));
  byte[] video=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-video.yuv")),audio;
  try(var in=new java.util.zip.GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r83-audio.pcm.gz")))){audio=in.readAllBytes();}
  var s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  s.createContext("/list",e->{byte[] m=("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:20\n#EXTINF:0.8,\na.ts\n#EXTINF:0.8,\nb.ts\n#EXT-X-ENDLIST\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,m.length);e.getResponseBody().write(m);e.close();});
  s.createContext("/a.ts",e->{e.sendResponseHeaders(200,a.length);e.getResponseBody().write(a);e.close();});
  s.createContext("/b.ts",e->{e.sendResponseHeaders(200,b.length);e.getResponseBody().write(b);e.close();});
  s.start();
  try(var live=new OriginalLiveHevcAv(2,1024*1024,0,OriginalAac4363R12PcmStreamTest.books(),256)){
   URI url=URI.create("http://127.0.0.1:"+s.getAddress().getPort()+"/list");
   live.source(0,url,0);live.refresh(0);int count=0,offset=0,videoSamples=0;long priorV=-1,priorA=-1;long secondStart=-1;
   for(int seg=0;seg<2;seg++){
    var batch=live.next(0);check(batch.video().sequence()==20+seg&&batch.video().discontinuity()==(seg==0),"continuous media sequence");
    for(var f:batch.video().video()){
     check(f.ptsNs()>priorV,"continuous video pts");priorV=f.ptsNs();
     int[][] ref=OriginalHevc4364R72Test.planes(video,32,32,count++),actual=f.frame().planes();
     for(int k=0;k<3;k++){check(Arrays.equals(ref[k],actual[k]),"original video samples");videoSamples+=actual[k].length;}
    }
    if(seg==1)secondStart=batch.audio().get(0).ptsUs();
    for(var f:batch.audio()){
     check(f.ptsUs()>priorA,"continuous audio pts");if(priorA>=0)check(Math.abs(f.ptsUs()-priorA-21333)<=1,"AAC continuous sample clock");priorA=f.ptsUs();
     for(short sample:f.pcm()){check(offset+1<audio.length,"PCM bounds");int expected=(short)((audio[offset]&255)|((audio[offset+1]&255)<<8));offset+=2;check(sample==expected&&sample==0,"exact silent PCM");}
    }
   }
   check(count==8&&videoSamples==12288&&offset==audio.length&&live.next(0)==null,"full two-segment exact A/V");
   // Muted first segment still retains encoded history. Selecting slot at second segment
   // replays history silently and returns only due second-segment audio.
   live.source(1,url,1);live.refresh(1);var muted=live.next(1);check(muted.audio().isEmpty(),"muted first segment");
   live.selectAudio(1);var audible=live.next(1);check(audible.audio().get(0).ptsUs()==secondStart,"switch audio across boundary with replay");
   System.out.println("PASS R83: continuous two-segment HLS original HEVC/AAC; eight exact video pictures, "+offset/2+" exact silent PCM samples and audio selection across segment boundary (synthetic direct books; bounded replay).");
  }
  try(var limited=new OriginalLiveHevcAv(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books(),40)){
   URI url=URI.create("http://127.0.0.1:"+s.getAddress().getPort()+"/list");
   limited.source(0,url,0);limited.refresh(0);var first=limited.next(0);
   check(first.video().sequence()==20&&first.audio().size()<40,"first history fits");
   for(int attempt=0;attempt<2;attempt++){
    try{limited.next(0);throw new AssertionError("history cap must reject");}
    catch(java.io.IOException expected){check(expected.getMessage().contains("bounded replay"),"strict cap reason: "+expected);}
   }
   limited.source(0,url,0);limited.refresh(0);
   check(limited.next(0).audio().size()==first.audio().size(),"source reset recovers without partial commit");
  }finally{s.stop(0);}
 }
}
