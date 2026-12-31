package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R133Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int depth:new int[]{8,10}){
   byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r133-b-live-"+depth+".yuv.gz")))){raw=in.readAllBytes();}
   String sha=depth==8?"63ad4741b1ca3ab9664a504b151dc0745f69a2cf03beedb0231e0095754d113b":"770d080601a4ff01af47613a80cb76b6dcacd4e4867467df2066638466a48a52";
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-b-reorder"+depth+".ts")),null,false,false,depth,true,true,false,false,false,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*5000000;if(pass!=0)p.reset(now);var batch=demo.decode(now);check(batch.size()==1,"one actual B reordered batch");long previous=-1;for(var f:batch.get(0).video().video()){check(previous<0||f.ptsNs()-previous==200000000L,"exact display PTS progression");previous=f.ptsNs();}
     check(p.offer(batch.get(0),now),"admit complete B video and AAC");p.finish(now);p.play(now);int[] pics={0},audio={0};var e=new OriginalBitmapEvidence(9);
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);e.append(f.argb);}public void audio(long t,int rate,int c,short[] pcm){check(rate==48000&&c==2,"AAC format");for(short v:pcm){check(v==0,"synthetic silent audio");audio[0]++;}}};
     while(p.queuedEvents()>0)check(p.pump(now+4000000,8,sink)>0,"bounded B live presentation progress");
     check(p.ended(now+4000000)&&pics[0]==9&&audio[0]==176128&&e.digest().equals(sha),"complete nine-frame B display and silent AAC exact digest");
    }
   }
   try{new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-combined"+depth+".ts")),null,false,false,depth,true,true,false,false,false,true);throw new AssertionError("wrong B profile accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("SHA mismatch"),"wrong profile rejected");}
  }
  System.out.println("PASS R133: actual nine-frame weighted filtered B pyramid HLS Main/Main10 first/replay with exact timestamp order, 147456 independent ARGB pixels, 704512 exact silent AAC PCM samples, digest.");
 }
}
