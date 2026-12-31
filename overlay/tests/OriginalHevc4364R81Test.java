package com.freeview.tv.proprietary;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

public final class OriginalHevc4364R81Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int verify(OriginalLiveHevc.Batch batch,byte[] ref,int w,int h,int frames){
  check(batch.video().size()==frames,"frame count");
  long pts=-1;int samples=0,i=0;
  for(var f:batch.video()){
   check(f.ptsNs()>pts&&f.frame().poc==i,"timestamp and display order");pts=f.ptsNs();
   int[][] expected=OriginalHevc4364R72Test.planes(ref,w,h,i++),actual=f.frame().planes();
   for(int k=0;k<3;k++){check(Arrays.equals(expected[k],actual[k]),"exact HLS HEVC YUV");samples+=actual[k].length;}
  }
  return samples;
 }
 public static void main(String[] args)throws Exception{
  byte[] p=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-motion.ts")),b=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-weighted-b.ts"));
  byte[] py=Files.readAllBytes(Path.of("tests/fixtures/hevc-r76-motion.yuv")),by=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-weighted-b.yuv"));
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var hits=new AtomicInteger();var bHits=new AtomicInteger();var cHits=new AtomicInteger();
  server.createContext("/list",e->{byte[] data=("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:7\n#EXTINF:0.8,\na.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:1,\nb.ts\n#EXTINF:0.8,\nc.ts\n#EXT-X-ENDLIST\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  // First MPEG-TS batch is valid transport but codec-rejected (existing AVC fixture).
  byte[] wrong=Files.readAllBytes(Path.of("tests/fixtures/native4227.ts"));
  server.createContext("/a.ts",e->{byte[] data=hits.incrementAndGet()==1?wrong:p;e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  byte[] badPts=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-bad-pts.ts"));
  server.createContext("/b.ts",e->{byte[] data=bHits.incrementAndGet()==1?badPts:b;e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  byte[] continuation=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-continuation.ts"));
  server.createContext("/c.ts",e->{byte[] data=cHits.incrementAndGet()==1?p:continuation;e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  server.start();
  try(var live=new OriginalLiveHevc(2,1024*1024,0)){
   URI url=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");
   live.source(0,url,0);live.refresh(0);
   try{live.next(0);throw new AssertionError("unsupported segment committed");}catch(java.io.IOException expected){check(expected.getMessage().contains("missing HEVC"),"codec validation retry");}
   var a=live.next(0);check(a.sequence()==7&&a.discontinuity()&&hits.get()==2,"same segment retried after decoder rejection");
   int samples=verify(a,py,32,32,4);
   try{live.next(0);throw new AssertionError("duplicate presentation timestamp accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("timestamp discontinuity"),"PTS rejection");}
   var c=live.next(0);check(c.sequence()==8&&c.discontinuity()&&bHits.get()==2,"discontinuity segment retried");
   samples+=verify(c,by,64,64,5);
   try{live.next(0);throw new AssertionError("unmarked timestamp regression accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("timestamp discontinuity"),"unmarked timestamp regression");}
   var d=live.next(0);
   check(d.sequence()==9&&!d.discontinuity()&&cHits.get()==2&&d.video().get(0).ptsNs()>c.video().get(c.video().size()-1).ptsNs(),"continuous segment and retry");
   samples+=verify(d,py,32,32,4);check(live.next(0)==null,"finite playlist ended");
   live.source(1,url,1);live.refresh(1);var other=live.next(1);
   check(other.sequence()==7,"independent slot starts from first segment");verify(other,py,32,32,4);
   System.out.println("PASS R81: real loopback HLS MPEG-TS with 13 original HEVC frames, "+samples+" exact samples; timestamped B order, atomic retry, discontinuity/continuation and second slot.");
  }finally{server.stop(0);}
 }
}
