package com.freeview.tv.proprietary;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

public final class OriginalHevc4364R82Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int verify(OriginalLiveHevcAv.Batch batch,byte[] reference)throws Exception{
  int offset=0;long previous=-1;for(var a:batch.audio()){
   check(a.sampleRate()==48000&&a.channels()==2&&a.ptsUs()>previous,"actual AAC timestamps and config");previous=a.ptsUs();
   for(short sample:a.pcm()){
    check(offset+1<reference.length,"audio size");
    int expected=(short)((reference[offset]&255)|((reference[offset+1]&255)<<8));offset+=2;
    check(sample==expected&&sample==0,"exact independent silent sample");
   }
  }
  check(offset==reference.length,"all audio samples");
  long videoStart=batch.video().video().get(0).ptsNs()/1000,audioStart=batch.audio().get(0).ptsUs();
  check(Math.abs(videoStart-audioStart)<500000,"actual first A/V PTS relationship");
  return offset/2;
 }
 public static void main(String[] args)throws Exception{
  byte[] p=Files.readAllBytes(Path.of("tests/fixtures/hevc-r82-motion-aac.ts")),b=Files.readAllBytes(Path.of("tests/fixtures/hevc-r82-weighted-aac.ts"));
  byte[] py=Files.readAllBytes(Path.of("tests/fixtures/hevc-r76-motion.yuv")),by=Files.readAllBytes(Path.of("tests/fixtures/hevc-r81-weighted-b.yuv"));
  byte[] pa=Files.readAllBytes(Path.of("tests/fixtures/hevc-r82-motion-audio.pcm")),ba=Files.readAllBytes(Path.of("tests/fixtures/hevc-r82-weighted-audio.pcm"));
  byte[] continuation=Files.readAllBytes(Path.of("tests/fixtures/hevc-r82-continuation-aac.ts"));
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/list",e->{byte[] data=("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:7\n#EXTINF:0.8,\na.ts\n#EXT-X-DISCONTINUITY\n#EXTINF:1,\nb.ts\n#EXTINF:0.8,\nc.ts\n#EXT-X-ENDLIST\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  server.createContext("/a.ts",e->{e.sendResponseHeaders(200,p.length);e.getResponseBody().write(p);e.close();});
  server.createContext("/b.ts",e->{e.sendResponseHeaders(200,b.length);e.getResponseBody().write(b);e.close();});
  server.createContext("/c.ts",e->{e.sendResponseHeaders(200,continuation.length);e.getResponseBody().write(continuation);e.close();});
  server.start();
  try(var live=new OriginalLiveHevcAv(2,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
   URI url=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");
   live.source(0,url,0);live.refresh(0);var a=live.next(0);
   check(a.video().sequence()==7&&a.video().discontinuity(),"first A/V batch");
   int video=OriginalHevc4364R81Test.verify(a.video(),py,32,32,4),audio=verify(a,pa);
   var c=live.next(0);check(c.video().sequence()==8&&c.video().discontinuity(),"reset/discontinuity batch");
   video+=OriginalHevc4364R81Test.verify(c.video(),by,64,64,5);audio+=verify(c,ba);
   try{live.next(0);throw new AssertionError("continuous unsupported audio accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("continuous AAC history"),"explicit AAC continuity guard");}
   live.source(1,url,0);live.refresh(1);var muted=live.next(1);check(muted.audio().isEmpty()&&muted.video().video().size()==4,"unselected audio suppressed");live.selectAudio(1);var audible=live.next(1);check(!audible.audio().isEmpty()&&audible.video().discontinuity(),"audio switch on reset");
   System.out.println("PASS R82: real HEVC + silent AAC HLS, "+video+" exact YUV samples, "+audio+" exact PCM samples, A/V PTS and discontinuity, audio slot isolation. Synthetic AAC books test only.");
  }finally{server.stop(0);}
 }
}
