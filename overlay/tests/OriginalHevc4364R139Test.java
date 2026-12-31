package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;import java.net.*;import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R139Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int yuv=0,pixels=0,pcm=0;
  for(int d:new int[]{8,10}){
   byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r138-wrap-"+d+".yuv.gz")))){raw=in.readAllBytes();}
   byte[] ts=Files.readAllBytes(Path.of("tests/fixtures/hevc-r139-live-"+d+".ts"));
   var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
   server.createContext("/list",e->{byte[] b="#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:7\n#EXTINF:4.6,\nwrap.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,b.length);e.getResponseBody().write(b);e.close();});
   server.createContext("/wrap.ts",e->{e.sendResponseHeaders(200,ts.length);e.getResponseBody().write(ts);e.close();});server.start();
   try(var live=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
    URI uri=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");var p=new OriginalLivePresentation(0,4*1024*1024,false);
    for(int pass=0;pass<2;pass++){
     long now=pass*6000000L;if(pass!=0)p.reset(now);live.source(0,uri,now);live.refresh(0);var batch=live.next(0);check(batch!=null&&batch.video().sequence()==7&&batch.video().video().size()==23&&live.next(0)==null,"actual independent HLS batch");
     int n=0;long prev=-1;for(var f:batch.video().video()){check(f.frame().poc==n&& (prev<0||f.ptsNs()-prev==200000000L),"global absolute POC and PTS");prev=f.ptsNs();yuv+=OriginalHevc4364R117Test.exact(f.frame().planes(),raw,d,n++);}
     check(p.offer(batch,now),"admit wrapped HLS presentation");p.finish(now);p.play(now);int[] pics={0},samples={0};
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){} public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,d);}public void audio(long t,int rate,int c,short[] x){check(rate==48000&&c==2,"AAC format");for(short a:x){check(a==0,"exact silent AAC");samples[0]++;}}};
     while(p.queuedEvents()>0)check(p.pump(now+6000000L,8,sink)>0,"bounded presentation progress");check(p.ended(now+6000000L)&&pics[0]==23&&samples[0]==444416,"complete actual A/V counts "+pics[0]+":"+samples[0]);
     pixels+=pics[0]*4096;pcm+=samples[0];
    }
   }finally{server.stop(0);}
  }
  System.out.println("PASS R139: actual POC-wrapped loopback HLS Main/Main10 first/replay, "+yuv+" exact YUV, "+pixels+" exact ARGB, "+pcm+" exact silent AAC PCM, absolute POC/PTS order.");
 }
}
