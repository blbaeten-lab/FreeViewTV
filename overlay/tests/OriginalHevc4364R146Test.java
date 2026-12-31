package com.freeview.tv.proprietary;
import java.nio.file.*;
public final class OriginalHevc4364R146Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int d:new int[]{8,10}){
   String expected=d==8?"006512784b228227b4f0453f27847a0ea20c43eece1e147df9dc6b96fc60a2a3":"96e0aadeb86de687ad2330694162b13132af135708a5da610f7b396a57b9ae13";
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-fullhd-b"+d+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);pipe.play(0);int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(4,1920,1080);
    var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(f.width==1920&&f.height==1080&&t==n[0]++*200000000L,"exact full-HD display PTS and geometry");e.append(f.argb);}public void audio(long t,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"audio metadata");for(int x:a.samples){check(x==0,"silent audio");pcm[0]++;}}};
    while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"finite progress");
    check(n[0]==4&&pcm[0]==76800&&e.digest().equals(expected),"exact finite wide B bitmap and audio");
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-fullhd-b"+d+".ts")),null,true,false,0,false,false,false,false,false,false,false,d)){
    var p=new OriginalLivePresentation(0,64L*1024*1024,false);var list=demo.decode(0);check(list.size()==1&&p.offer(list.get(0),0),"pinned full-HD B HLS and bounded presentation");p.finish(0);p.play(0);
    int[] n={0},pcm={0};var e=new OriginalBitmapEvidence(4,1920,1080);
    var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){check(f.width==1920&&f.height==1080,"actual full-HD format");n[0]++;e.append(f.argb);}public void audio(long t,int rate,int c,short[] a){check(rate==48000&&c==2,"AAC metadata");for(short x:a){check(x==0,"silent audio");pcm[0]++;}}};
    while(p.queuedEvents()>0)check(p.pump(2000000,8,sink)>0,"bounded full-HD presentation");
    check(p.ended(2000000)&&n[0]==4&&pcm[0]==79872&&e.digest().equals(expected),"exact HLS wide B bitmap and audio");
   }
   byte[] bad=Files.readAllBytes(Path.of("app/src/main/assets/original-hls-fullhd-b"+d+".ts"));bad[bad.length-1]^=1;
   try(var badDemo=new OriginalSyntheticHlsDemo(new java.io.ByteArrayInputStream(bad),null,true,false,0,false,false,false,false,false,false,false,d)){throw new AssertionError("modified wide demo accepted");}catch(java.io.IOException ex){check(ex.getMessage().contains("SHA mismatch"),"exact wide asset SHA pin");}
  }
  System.out.println("PASS R146: explicit private full-HD Main/Main10 B MKV/HLS assets, four exact ordered 1080p bitmap digests each, exact 38,400/39,936 audio frames, malformed SHA rejected. Native emulator first/replay separately required.");
 }
}
