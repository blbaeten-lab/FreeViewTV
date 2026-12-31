package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class OriginalHevc4364R87Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  Path a=Path.of("app/src/main/assets/original-hls-0.ts"),b=Path.of("app/src/main/assets/original-hls-1.ts");
  byte[] x=Files.readAllBytes(a);x[100]^=1;
  try(var bad=new OriginalSyntheticHlsDemo(new ByteArrayInputStream(x),Files.newInputStream(b))){throw new AssertionError("Modified demo accepted");}catch(IOException expected){}
  try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(a),Files.newInputStream(b))){
   for(int pass=0;pass<2;pass++){
    var batches=demo.decode(0);var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(var batch:batches)check(p.offer(batch,0),"actual pinned loopback decoded batch");
    p.finish(0);p.play(0);int[] frames={0},samples={0},resets={0};
    byte[] ref=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-video.yuv"));
    var sink=new OriginalLivePresentation.Sink(){
     public void discontinuity(long t){resets[0]++;}
     public void video(long t,OriginalMjpeg.Frame f){int i=frames[0]++;check(Arrays.equals(f.argb,OriginalVideoDecoder.i420(Arrays.copyOfRange(ref,i*1536,(i+1)*1536),32,32,false)),"exact RGB");}
     public void audio(long t,int r,int c,short[] pcm){check(r==48000&&c==2,"format");for(short s:pcm){check(s==0,"synthetic silence only");samples[0]++;}}
    };
    while(p.queuedEvents()>0)p.pump(3000000,7,sink);
    check(frames[0]==8&&samples[0]==155648&&resets[0]==1&&p.ended(3000000),"complete pinned demo");
   }
  }
  String main=Files.readString(Path.of("app/src/main/java/com/freeview/tv/MainActivity.java"));check(main.contains("if(i==6)trial.putExtra(com.freeview.tv.proprietary.OriginalOutputActivity.EXPERIMENT_HLS_DEMO,true)"),"explicit HLS demo menu");
  String output=Files.readString(Path.of("app/src/main/java/com/freeview/tv/proprietary/OriginalOutputActivity.java"));check(output.contains("pending.tryAcquire(750,java.util.concurrent.TimeUnit.MILLISECONDS)")&&output.contains("if(hlsDemo){runLiveDemo();return;}")&&output.contains("fullHdDemo?\"original-hls-fullhd-0.ts\":\"original-hls-0.ts\""),"local demo only");
  System.out.println("PASS R87: exact pinned loopback synthetic HLS demo twice, eight moving frames and 77824 silent audio frames per pass; corrupt asset rejected, explicit local-only Android route.");
 }
}
