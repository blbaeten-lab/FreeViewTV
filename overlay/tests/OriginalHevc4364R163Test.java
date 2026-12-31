package com.freeview.tv.proprietary;
import java.nio.file.*;
public final class OriginalHevc4364R163Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int d:new int[]{8,10}){
   String expected=d==8?"b41133268495c81d3f324eed3814f1fe1d9dbd56d7b410b47090f93f8752d4c6":"3e745e2bd97ede87ab547804d4498ae34fdd82d106fbf5f6702a439ee33eed90";
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-temporal-layers"+d+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);pipe.play(0);int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(9,64,64);
    var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(f.width==64&&f.height==64&&t==n[0]++*200000000L,"exact wavefront display PTS and geometry");e.append(f.argb);}public void audio(long t,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"audio metadata");for(int x:a.samples){check(x==0,"silent audio");pcm[0]++;}}};
    while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"finite progress");
    check(n[0]==9&&pcm[0]==172800&&e.digest().equals(expected),"exact finite wavefront B bitmap and audio");
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-temporal-layers"+d+".ts")),null,false,false,d,true,true,false,false,false,true,false,0,0,true)){
    var p=new OriginalLivePresentation(0,2L*1024*1024,false);var list=demo.decode(0);check(list.size()==1&&p.offer(list.get(0),0),"pinned wavefront B HLS and bounded presentation");p.finish(0);p.play(0);
    int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(9,64,64);
    var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){check(f.width==64&&f.height==64,"actual wavefront format");n[0]++;e.append(f.argb);}public void audio(long t,int rate,int c,short[] a){check(rate==48000&&c==2,"AAC metadata");for(short x:a){check(x==0,"silent audio");pcm[0]++;}}};
    while(p.queuedEvents()>0)check(p.pump(2000000,8,sink)>0,"bounded wavefront presentation");
    check(p.ended(2000000)&&n[0]==9&&pcm[0]==176128&&e.digest().equals(expected),"exact HLS wavefront B bitmap and audio");
   }
   byte[] bad=Files.readAllBytes(Path.of("app/src/main/assets/original-hls-temporal-layers"+d+".ts"));bad[bad.length-1]^=1;
   try(var badDemo=new OriginalSyntheticHlsDemo(new java.io.ByteArrayInputStream(bad),null,false,false,d,true,true,false,false,false,true,false,0,0,true)){throw new AssertionError("modified wavefront demo accepted");}catch(java.io.IOException ex){check(ex.getMessage().contains("SHA mismatch"),"exact wavefront asset SHA pin");}
  }
  System.out.println("PASS R163: explicit private two-temporal-layer Main/Main10 hierarchical B MKV/HLS assets, nine exact ordered 64x64 bitmap digests each, exact 86,400/88,064 audio frames, malformed SHA rejected. Native emulator first/replay separately required.");
 }
}
