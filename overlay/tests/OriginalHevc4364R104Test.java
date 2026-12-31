package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;import java.io.IOException;
public final class OriginalHevc4364R104Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] raw(int d)throws Exception{try(var f=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r102-nxn"+d+".yuv.gz")))){return f.readAllBytes();}}
 public static void main(String[] args)throws Exception{
  var batches=new ArrayList<OriginalLiveHevcAv.Batch>();
  for(int depth:new int[]{8,10}){
   byte[] raw=raw(depth);
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-complex"+depth+".ts")),null,false,false,depth)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){
     long now=pass*5000000L;
     if(pass!=0)p.reset(now);
     var list=demo.decode(now);check(list.size()==1,"single actual synthetic HLS segment");var batch=list.get(0);
     if(pass==0)batches.add(batch);
     check(p.offer(batch,now),"actual complex batch");p.finish(now);p.play(now);
     int[] pics={0},audio={0},reset={0};
     var sink=new OriginalLivePresentation.Sink(){
      public void discontinuity(long t){reset[0]++;}
      public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);}
      public void audio(long t,int r,int c,short[] pcm){check(r==48000&&c==2,"AAC format");for(short v:pcm){check(v==0,"synthetic silence");audio[0]++;}}
     };
     while(p.queuedEvents()>0)p.pump(now+4000000,6,sink);
     check(p.ended(now+4000000)&&pics[0]==3&&audio[0]==61440&&reset[0]==1,"exact HLS first/replay output");
    }
   }
  }
  // Depth changes must require an explicit discontinuity, even at equal geometry.
  var p=new OriginalLivePresentation(0,2*1024*1024,false);var a=batches.get(0);var b=batches.get(1);check(p.offer(a,0),"first Main8");
  long before=p.queuedBytes();int count=p.queuedEvents();
  var frames=new ArrayList<OriginalLiveHevc.TimedFrame>();for(var f:b.video().video())frames.add(new OriginalLiveHevc.TimedFrame(f.ptsNs()+1000000000L,f.frame()));
  var aud=new ArrayList<OriginalLiveHevcAv.Audio>();for(var f:b.audio())aud.add(new OriginalLiveHevcAv.Audio(f.ptsUs()+1000000L,f.sampleRate(),f.channels(),f.pcm()));
  try{p.offer(new OriginalLiveHevcAv.Batch(new OriginalLiveHevc.Batch(a.video().sequence()+1,false,b.video().durationUs(),frames),aud),0);throw new AssertionError("unmarked depth change accepted");}
  catch(IOException expected){check(expected.getMessage().contains("video format changed"),"specific depth rejection");}
  check(p.queuedBytes()==before&&p.queuedEvents()==count,"depth rejection atomic");
  check(p.offer(new OriginalLiveHevcAv.Batch(new OriginalLiveHevc.Batch(a.video().sequence()+1,true,b.video().durationUs(),b.video().video()),b.audio()),0),"explicit depth discontinuity accepted");
  System.out.println("PASS R104: actual pinned Main/Main10 HLS first/replay, 49152 exact ARGB pixels, 245760 exact silent PCM samples; depth transitions require explicit discontinuity and rejection is atomic.");
 }
}
