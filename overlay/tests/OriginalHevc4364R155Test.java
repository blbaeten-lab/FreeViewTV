package com.freeview.tv.proprietary;
import java.nio.file.*;
public final class OriginalHevc4364R155Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int d:new int[]{8,10}){
   String expected=d==8?"c3c2098a3eef839b456dc02c0f7f58e02671696396c22c671ec27a00a243041c":"aa939e62d1349e3403ba3e19d41a0cf4506cc382977702ba164581e3b529e14e";
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-wavefront"+d+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);pipe.play(0);int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(5,256,192);
    var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(f.width==256&&f.height==192&&t==n[0]++*200000000L,"exact wavefront display PTS and geometry");e.append(f.argb);}public void audio(long t,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"audio metadata");for(int x:a.samples){check(x==0,"silent audio");pcm[0]++;}}};
    while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"finite progress");
    check(n[0]==5&&pcm[0]==96000&&e.digest().equals(expected),"exact finite wavefront B bitmap and audio");
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-wavefront"+d+".ts")),null,false,false,0,false,false,false,false,false,false,false,0,d)){
    var p=new OriginalLivePresentation(0,2L*1024*1024,false);var list=demo.decode(0);check(list.size()==1&&p.offer(list.get(0),0),"pinned wavefront B HLS and bounded presentation");p.finish(0);p.play(0);
    int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(5,256,192);
    var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){check(f.width==256&&f.height==192,"actual wavefront format");n[0]++;e.append(f.argb);}public void audio(long t,int rate,int c,short[] a){check(rate==48000&&c==2,"AAC metadata");for(short x:a){check(x==0,"silent audio");pcm[0]++;}}};
    while(p.queuedEvents()>0)check(p.pump(2000000,8,sink)>0,"bounded wavefront presentation");
    check(p.ended(2000000)&&n[0]==5&&pcm[0]==98304&&e.digest().equals(expected),"exact HLS wavefront B bitmap and audio");
   }
   byte[] bad=Files.readAllBytes(Path.of("app/src/main/assets/original-hls-wavefront"+d+".ts"));bad[bad.length-1]^=1;
   try(var badDemo=new OriginalSyntheticHlsDemo(new java.io.ByteArrayInputStream(bad),null,false,false,0,false,false,false,false,false,false,false,0,d)){throw new AssertionError("modified wavefront demo accepted");}catch(java.io.IOException ex){check(ex.getMessage().contains("SHA mismatch"),"exact wavefront asset SHA pin");}
  }
  System.out.println("PASS R155: explicit private adaptive wavefront Main/Main10 B MKV/HLS assets, five exact ordered 256x192 bitmap digests each, exact 48,000/49,152 audio frames, malformed SHA rejected. Native emulator first/replay separately required.");
 }
}
