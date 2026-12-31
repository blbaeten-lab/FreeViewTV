package com.freeview.tv.proprietary;
import java.nio.file.*;
public final class OriginalHevc4364R116Test{
 static final String SHA8="943992115f2d1a2167096c4153ae74d2f1b5acf7032acb4e58c7a41a1b57a4b5",SHA10="83333bce53cc5aed9292f6225b59ea227c9d961086cb8465f2b394151a7d6a99";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int depth:new int[]{8,10}){
   String expected=depth==8?SHA8:SHA10;
   var e=new OriginalBitmapEvidence();check(e.digest().equals("incomplete"),"no evidence yet");
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-moving"+depth+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);pipe.play(0);
    var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame f){e.append(f.argb);}public void audio(long pts,OriginalFlac.Audio a){}};
    while(!pipe.ended())check(pipe.pump(4000000,4,sink)>0||pipe.ended(),"finite progress");
    check(e.digest().equals(expected),"exact independent entire bitmap sequence "+depth);
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-moving"+depth+".ts")),null,false,false,depth,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);check(p.offer(demo.decode(0).get(0),0),"HLS admission");p.finish(0);p.play(0);var evidence=new OriginalBitmapEvidence();
    var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){evidence.append(f.argb);}public void audio(long t,int rate,int c,short[] pcm){}};
    while(p.queuedEvents()>0)p.pump(4000000,6,sink);check(evidence.digest().equals(expected),"exact independent HLS bitmap sequence "+depth);
   }
  }
  var invalid=new OriginalBitmapEvidence();try{invalid.append(new int[4096]);throw new AssertionError("transparent evidence accepted");}catch(IllegalArgumentException expected){}
  int[] solid=new int[4096];java.util.Arrays.fill(solid,0xff000000);for(int i=0;i<3;i++)invalid.append(solid);check(!invalid.digest().equals(SHA8),"substituted solid cannot pass");
  try{invalid.append(solid);throw new AssertionError("extra frame accepted");}catch(IllegalArgumentException expected){}
  System.out.println("PASS R116: bounded ordered bitmap digest matches independent ARGB references for all moving Main/Main10 file/HLS pictures. Rejects missing, extra or non-opaque evidence.");
 }
}
