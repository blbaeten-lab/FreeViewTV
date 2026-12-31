package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicBoolean;
public final class OriginalHevc4364R92Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 interface Action{void run()throws Exception;}
 static void reject(Action x,String why)throws Exception{try{x.run();throw new AssertionError("rejection expected");}catch(IOException e){check(e.getMessage().contains(why),"specific rejection: "+e.getMessage());}}
 public static void main(String[] args)throws Exception{
  byte[] ts=Files.readAllBytes(Path.of("tests/fixtures/hevc-r92-multigop.ts")),bad=Files.readAllBytes(Path.of("tests/fixtures/hevc-r92-bad-pts.ts"));
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var corrupt=new AtomicBoolean(false);
  server.createContext("/list",e->{byte[] m="#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:0.8,\nfull.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);e.sendResponseHeaders(200,m.length);e.getResponseBody().write(m);e.close();});
  server.createContext("/full.ts",e->{byte[] x=corrupt.get()?bad:ts;e.sendResponseHeaders(200,x.length);e.getResponseBody().write(x);e.close();});server.start();
  var books=OriginalAac4363R12PcmStreamTest.books();URI url=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");
  try(var legacy=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,books);
      var multi=OriginalLiveHevcAv.checkpointedMultiGop(1,1024*1024,0,books)){
    legacy.source(0,url,0);legacy.refresh(0);reject(()->legacy.next(0),"explicit opt-in");reject(()->legacy.next(0),"explicit opt-in");
    multi.source(0,url,0);multi.refresh(0);corrupt.set(true);reject(()->multi.next(0),"timestamp discontinuity");
    corrupt.set(false);var b=multi.next(0);check(b.video().sequence()==90&&b.video().video().size()==4,"same sequence retried and accepted");
    long last=-1;int i=0,pcm=0;var digest=MessageDigest.getInstance("SHA-256");
    for(var f:b.video().video()){
     check(f.ptsNs()>last&&f.frame().poc==i%2&&f.frame().width==1920&&f.frame().height==1080,"GOP POC/monotonic display time");
     for(int[] p:f.frame().planes()){byte[] bytes=new byte[p.length];for(int j=0;j<p.length;j++)bytes[j]=(byte)p[j];digest.update(bytes);}
     check(HexFormat.of().formatHex(digest.digest()).equals(OriginalHevc4364R91Test.YUV[i++]),"full-HD exact GOP reference");last=f.ptsNs();
    }
    for(var a:b.audio())for(short x:a.pcm()){check(x==0,"AAC independent silence");pcm++;}
    check(pcm==79872&&multi.next(0)==null,"complete AAC and video segment");
  }finally{server.stop(0);}
  try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-fullhd-multigop.ts")),null,true,true)){
   var batches=demo.decode(0);check(batches.size()==1&&batches.get(0).video().video().size()==4,"pinned actual multigop Android demo");
   int count=0;for(var frame:batches.get(0).video().video()){
    var d=MessageDigest.getInstance("SHA-256");
    for(int[] plane:frame.frame().planes()){byte[] bytes=new byte[plane.length];for(int j=0;j<plane.length;j++)bytes[j]=(byte)plane[j];d.update(bytes);}
    check(HexFormat.of().formatHex(d.digest()).equals(OriginalHevc4364R91Test.YUV[count++]),"pinned multigop demo");
   }
  }
  System.out.println("PASS R92: two independently decoded 1080p GOPs in one actual HLS segment, four exact distinct pictures and 79872 PCM samples; old strict route unchanged and cross-GOP PTS regression atomically retried.");
 }
}
