package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;import java.net.*;import java.nio.file.*;import java.security.*;import java.util.*;
public final class OriginalHevc4364R143Test{
 static final int W=1280,H=720;
 static final String[][] RGB={
 {"cb15c4e623d801330389690f917301cb82916c1e68134fda9e3b7a9b27b21dae","430d598583f6fb74c1515c7fe354de73096d0cc5fbcd1c145888075667149575","79ad1113223ce0acf9ff703169a4e410d48d5dd0a9bea82ec21469b1f7551fbc","2d612866681d97905ee3288f80e6a4a080241a2e28073447f0ed9fc437f9901b","e46562821b332fa6b57401062987a8141c81764be63a5ba73a735e8d8a051bc8"},
 {"52aa7161eb4c2383efe752dee6d2a481acdc7b33006f9cc30443de3c2cfde0b7","0ccbb0b786108a1a72831f47792bc552d6fa16d79c47fc62c510a39640d66461","5ae90e9b3b9d84f1d7d447cd6691bb561078c2dadd4d9e5248a9407839399339","a3b132b2d022cea2a6507ba6272d67be75c6ff7877c2cce109a1f000fe73be5c","b7eec88e9fc389331492844c0e55a9b40466bbaf3baeba98ae1596275802cede"}};
 static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 static int clip(int n){return Math.max(0,Math.min(255,n));}
 static int expect(int l,int u,int v,int d,boolean bt){
  int s=1<<(d-8);l=298*(l-16*s)+128*s;u-=128*s;v-=128*s;
  return 0xff000000|clip(Math.floorDiv(l+(bt?459:409)*v,256*s))<<16|clip(Math.floorDiv(l-(bt?55:100)*u-(bt?136:208)*v,256*s))<<8|clip(Math.floorDiv(l+(bt?541:516)*u,256*s));
 }
 static void rgb(OriginalMjpeg.Frame f,int index,int d,MessageDigest sha){
  check(f.width==W&&f.height==H&&index<5,"actual 720p output geometry");byte[] bytes=new byte[f.argb.length*4];for(int i=0;i<f.argb.length;i++){int x=f.argb[i];bytes[4*i]=(byte)(x>>>24);bytes[4*i+1]=(byte)(x>>>16);bytes[4*i+2]=(byte)(x>>>8);bytes[4*i+3]=(byte)x;}
  check(HexFormat.of().formatHex(sha.digest(bytes)).equals(RGB[d==8?0:1][index]),"independent 720p RGB digest "+d+" "+index);
 }
 public static void main(String[] args)throws Exception{
  Random r=new Random(4364143L);int scalar=0;
  for(int d:new int[]{8,10})for(boolean bt:new boolean[]{false,true})for(int w=1;w<=17;w++)for(int h=1;h<=15;h++){
   int cw=(w+1)/2,cs=cw*((h+1)/2);int[][] p={new int[w*h],new int[cs],new int[cs]};for(int[] a:p)for(int i=0;i<a.length;i++)a[i]=r.nextInt(1<<d);
   int[] out=OriginalVideoDecoder.i420IntPlanes(p,w,h,d,bt);for(int y=0;y<h;y++)for(int x=0;x<w;x++){int i=y*w+x,c=y/2*cw+x/2;check(out[i]==expect(p[0][i],p[1][c],p[2][c],d,bt),"independent exact shared chroma int RGB");scalar++;}
   p[0][0]=1<<d;try{OriginalVideoDecoder.i420IntPlanes(p,w,h,d,bt);throw new AssertionError("invalid int sample accepted");}catch(IllegalArgumentException expected){}
  }
  int picsTotal=0,sampleTotal=0;MessageDigest sha=MessageDigest.getInstance("SHA-256");
  for(int d:new int[]{8,10}){
   try(var input=MediaInput.file(Path.of("tests/fixtures/hevc-r143-b720-"+d+".mkv").toFile())){
    var p=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    for(int pass=0;pass<2;pass++){long now=pass*3000000L;if(pass!=0)check(p.seekUs(0,now)==0,"exact finite rewind");p.play(now);int[] n={0},a={0};
     var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(t==n[0]*200000000L,"finite display PTS");rgb(f,n[0]++,d,sha);}public void audio(long t,OriginalFlac.Audio x){check(x.rate==48000&&x.channels==2,"FLAC metadata");for(int v:x.samples){check(v==0,"synthetic silence");a[0]++;}}};
     while(!p.ended())check(p.pump(now+2000000L,8,sink)>0||p.ended(),"bounded finite decode progress");
     check(n[0]==5&&a[0]==96000,"finite 720p output count");picsTotal+=n[0];sampleTotal+=a[0];
    }
   }
   byte[] ts=Files.readAllBytes(Path.of("tests/fixtures/hevc-r143-b720-"+d+".ts"));var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
   server.createContext("/list",e->{byte[] b="#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\nwide.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);e.sendResponseHeaders(200,b.length);e.getResponseBody().write(b);e.close();});
   server.createContext("/wide.ts",e->{e.sendResponseHeaders(200,ts.length);e.getResponseBody().write(ts);e.close();});server.start();
   try(var live=OriginalLiveHevcAv.checkpointed(1,2*1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
    URI uri=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list");var p=new OriginalLivePresentation(0,48L*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*3000000L;if(pass!=0)p.reset(now);live.source(0,uri,now);live.refresh(0);var batch=live.next(0);check(batch.video().video().size()==5&&live.next(0)==null&&p.offer(batch,now),"actual bounded 720p HLS");p.finish(now);p.play(now);int[] n={0},a={0};
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){rgb(f,n[0]++,d,sha);}public void audio(long t,int rate,int c,short[] x){check(rate==48000&&c==2,"AAC metadata");for(short v:x){check(v==0,"silent AAC");a[0]++;}}};
     while(p.queuedEvents()>0)check(p.pump(now+2000000L,8,sink)>0,"bounded live presentation progress");check(p.ended(now+2000000L)&&n[0]==5&&a[0]==98304,"complete live 720p A/V");picsTotal+=n[0];sampleTotal+=a[0];
    }
   }finally{server.stop(0);}
  }
  System.out.println("PASS R143: "+scalar+" scalar direct plane RGB comparisons, "+picsTotal+" actual 720p Main/Main10 MKV/HLS rendered images, "+((long)picsTotal*W*H)+" independent exact ARGB pixels, "+sampleTotal+" exact silent PCM samples; first/replay, no realtime acceptance.");
 }
}
