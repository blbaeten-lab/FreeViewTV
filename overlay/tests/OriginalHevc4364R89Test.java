package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

public final class OriginalHevc4364R89Test {
 static final int W=1920,H=1080;
 static final String[] YUV={"14925c199337962903c2f1c52771b227caff4f495ca9b5947aa00c76f0172dc8","44b2d5294045b0cbd174832bedad2b159ed88962ed855a416970f129784a8c16"};
 static final String[] ARGB={"de1ec2e4453e9086e7eb51d07497c543d2264c7904133fe03229afc444794e38","e6c89c46f5a795e1451ef91fddb3112dadd67b0a438ff39156969c943fd99e59"};
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] file(String n)throws Exception{return Files.readAllBytes(Path.of("tests/fixtures",n));}
 static String hex(MessageDigest digest){return HexFormat.of().formatHex(digest.digest());}
 static void visible(OriginalHevcDisplayQueue.Frame f,int i,MessageDigest digest){
  check(f.width==W&&f.height==H&&f.depth==8&&f.poc==i,"visible geometry/POC");
  int[][] src=f.planes();for(int[] plane:src){byte[] bytes=new byte[plane.length];for(int j=0;j<plane.length;j++)bytes[j]=(byte)plane[j];digest.update(bytes);}
  check(hex(digest).equals(YUV[i]),"full HD independent visible YUV");
 }
 static void rgb(OriginalMjpeg.Frame f,int i,MessageDigest digest){
  check(f.width==W&&f.height==H,"full HD output geometry");
  byte[] data=new byte[f.argb.length*4];for(int j=0;j<f.argb.length;j++){int x=f.argb[j],at=j*4;data[at]=(byte)(x>>>24);data[at+1]=(byte)(x>>>16);data[at+2]=(byte)(x>>>8);data[at+3]=(byte)x;}
  digest.update(data);check(hex(digest).equals(ARGB[i]),"full HD independent RGB");
 }
 public static void main(String[] args)throws Exception{
  var digest=MessageDigest.getInstance("SHA-256");
  byte[] hevc=file("hevc-r89-full.hevc");
  var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] count={0};
  for(int off=0;off<hevc.length;off+=317)stream.push(hevc,off,Math.min(317,hevc.length-off),f->visible(f,count[0]++,digest));
  stream.finish(f->visible(f,count[0]++,digest));check(count[0]==2,"both complete full HD raw pictures");
  // Crop a coded snapshot and verify all three planes are copied without changing coded storage.
  var q=new OriginalHevcDisplayQueue(32,32,8,0,8192);int[][] raw={new int[1024],new int[256],new int[256]};
  for(int p=0;p<3;p++)for(int i=0;i<raw[p].length;i++)raw[p][i]=(p*21+i)&255;
  var coded=q.offer(0,raw).get(0);var cropped=coded.cropped(2,4,28,24);check(coded.width==32&&coded.height==32&&cropped.width==28&&cropped.height==24,"coded reference geometry preserved");
  var cp=cropped.planes();for(int p=0;p<3;p++){int s=p==0?1:2,w=28/s,h=24/s;for(int y=0;y<h;y++)for(int x=0;x<w;x++)check(cp[p][y*w+x]==raw[p][(y+4/s)*(32/s)+x+2/s],"top/left crop exact");}
  try{coded.cropped(1,0,28,24);throw new AssertionError("odd crop accepted");}catch(IllegalArgumentException expected){}
  // Actual finite Matroska with FLAC audio through original packet decoder.
  try(var in=MediaInput.file(Path.of("tests/fixtures/hevc-r89-full-flac.mkv").toFile())){
   var p=new OriginalMediaPipeline(new MatroskaDemuxer(in),0,null,true);int[] video={0},audio={0};p.play(0);
   var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){rgb(f,video[0]++,digest);}public void audio(long t,OriginalFlac.Audio a){check(a.rate==48000&&a.channels==2,"FLAC metadata");for(int s:a.samples){check(s==0,"FLAC silence");audio[0]++;}}};
   while(!p.ended())check(p.pump(2000000,4,sink)>0||p.ended(),"finite decoding advances");
   check(video[0]==2&&audio[0]==38400,"complete original 1080p file A/V");
  }
  // Actual loopback HLS MPEG-TS and selected AAC. No standard/nonzero AAC claim.
  byte[] ts=file("hevc-r89-full-aac.ts");
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/list",e->{byte[] m="#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:0.4,\nfull.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);e.sendResponseHeaders(200,m.length);e.getResponseBody().write(m);e.close();});
  server.createContext("/full.ts",e->{e.sendResponseHeaders(200,ts.length);e.getResponseBody().write(ts);e.close();});server.start();
  try(var s=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
   s.source(0,URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list"),0);s.refresh(0);var b=s.next(0);check(b.video().video().size()==2&&s.next(0)==null,"actual 1080p HLS");
   for(int i=0;i<2;i++)visible(b.video().video().get(i).frame(),i,digest);
   var p=new OriginalLivePresentation(0,48L*1024*1024,false);check(p.offer(b,0),"bounded full HD queue");p.finish(0);p.play(0);int[] video={0},audio={0};
   var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){rgb(f,video[0]++,digest);}public void audio(long t,int r,int c,short[] pcm){check(r==48000&&c==2,"AAC metadata");for(short x:pcm){check(x==0,"AAC exact silence");audio[0]++;}}};
   while(p.queuedEvents()>0)p.pump(2000000,4,sink);
   check(p.ended(2000000)&&video[0]==2&&audio[0]==40960,"complete original 1080p HLS A/V");
  }finally{server.stop(0);}
  System.out.println("PASS R89: original 1920x1080 conformance-window HEVC, two exact full-HD moving raw pictures and exact original MKV/HLS RGB and synthetic FLAC/AAC samples.");
 }
}
