package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
public final class OriginalHevc4364R90Test {
 static final String[] RGB={"de1ec2e4453e9086e7eb51d07497c543d2264c7904133fe03229afc444794e38","e6c89c46f5a795e1451ef91fddb3112dadd67b0a438ff39156969c943fd99e59","de1ec2e4453e9086e7eb51d07497c543d2264c7904133fe03229afc444794e38","e6c89c46f5a795e1451ef91fddb3112dadd67b0a438ff39156969c943fd99e59"};
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static void rgb(OriginalMjpeg.Frame f,int i,MessageDigest digest){
  check(f.width==1920&&f.height==1080,"real full-HD presentation geometry");
  byte[] data=new byte[f.argb.length*4];for(int j=0;j<f.argb.length;j++){int x=f.argb[j],at=j*4;data[at]=(byte)(x>>>24);data[at+1]=(byte)(x>>>16);data[at+2]=(byte)(x>>>8);data[at+3]=(byte)x;}
  digest.update(data);check(HexFormat.of().formatHex(digest.digest()).equals(RGB[i]),"independent full-HD RGB digest");
 }
 public static void main(String[] args)throws Exception{
  var digest=MessageDigest.getInstance("SHA-256");var base=Path.of("app/src/main/assets");
  try(var source=new OriginalSyntheticHlsDemo(Files.newInputStream(base.resolve("original-hls-fullhd-0.ts")),Files.newInputStream(base.resolve("original-hls-fullhd-1.ts")),true)){
   var b=source.decode(0);check(b.size()==2&&b.get(0).video().discontinuity()&&!b.get(1).video().discontinuity(),"actual continuous full-HD segments");
   var p=new OriginalLivePresentation(0,64L*1024*1024,false);
   for(var batch:b)check(p.offer(batch,0),"full-HD queue capacity");
   p.finish(0);p.play(0);int[] pics={0},audio={0};
   var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){rgb(f,pics[0]++,digest);}public void audio(long t,int r,int c,short[] data){check(r==48000&&c==2,"AAC metadata");for(short x:data){check(x==0,"synthetic silence");audio[0]++;}}};
   while(p.queuedEvents()>0)p.pump(4000000,4,sink);
   check(pics[0]==4&&audio[0]==79872&&p.ended(4000000),"full-HD continuous HLS exact");
  }
  try(var in=MediaInput.file(base.resolve("original-hevc-fullhd-demo.mkv").toFile())){
   var p=new OriginalMediaPipeline(new MatroskaDemuxer(in),0,null,true);int[] pics={0},audio={0};p.play(0);
   var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){rgb(f,pics[0]++,digest);}public void audio(long t,OriginalFlac.Audio a){check(a.rate==48000&&a.channels==2,"FLAC metadata");for(int x:a.samples){check(x==0,"synthetic silence");audio[0]++;}}};
   while(!p.ended())check(p.pump(4000000,3,sink)>0||p.ended(),"finite progress");
   check(pics[0]==4&&audio[0]==76800,"full-HD finite exact");
  }
  System.out.println("PASS R90: 4 full-HD original pictures and 39936 audio frames in continuous HLS, 4 full-HD original pictures and 38400 audio frames in finite file; independently computed RGB matched.");
 }
}
