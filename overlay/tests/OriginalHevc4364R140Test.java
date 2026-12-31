package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;import java.net.*;import java.nio.file.*;import java.util.concurrent.atomic.AtomicInteger;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R140Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int yuv=0,pcm=0;
  for(int d:new int[]{8,10}){
   byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r138-wrap-"+d+".yuv.gz")))){raw=in.readAllBytes();}
   byte[] good=Files.readAllBytes(Path.of("tests/fixtures/hevc-r140-dup-"+d+".ts")),bad=Files.readAllBytes(Path.of("tests/fixtures/hevc-r140-conflict-"+d+".ts"));
   var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);var hits=new AtomicInteger();
   server.createContext("/list",e->{byte[] b="#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:7\n#EXTINF:4.6,\ndup.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,b.length);e.getResponseBody().write(b);e.close();});
   server.createContext("/dup.ts",e->{byte[] ts=hits.incrementAndGet()==1?bad:good;e.sendResponseHeaders(200,ts.length);e.getResponseBody().write(ts);e.close();});server.start();
   try(var live=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
    URI uri=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");live.source(0,uri,0);live.refresh(0);
    try{live.next(0);throw new AssertionError("conflicting SPS accepted");}catch(java.io.IOException ex){check(ex.getMessage().contains("conflicting duplicate SPS"),"real conflict rejection "+ex);}
    var batch=live.next(0);check(batch.video().sequence()==7&&hits.get()==2&&batch.video().video().size()==23,"same rejected segment retried");
    int n=0;long prev=-1;for(var f:batch.video().video()){check(f.frame().poc==n&&(prev<0||f.ptsNs()-prev==200000000L),"correct accepted duplicate timestamps");prev=f.ptsNs();yuv+=OriginalHevc4364R117Test.exact(f.frame().planes(),raw,d,n++);}
    for(var audio:batch.audio()){check(audio.sampleRate()==48000&&audio.channels()==2,"audio metadata");for(short x:audio.pcm()){check(x==0,"exact silent audio");pcm++;}}
    check(live.next(0)==null,"segment committed only once on successful retry");
   }finally{server.stop(0);}
  }
  check(pcm==888832,"full audio count");System.out.println("PASS R140: real duplicate SPS/PPS HLS accepted when identical; conflict rejected and same segment retried, "+yuv+" exact YUV, "+pcm+" exact silent PCM.");
 }
}
