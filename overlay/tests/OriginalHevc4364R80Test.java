package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class OriginalHevc4364R80Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception {
  byte[] yuv=Files.readAllBytes(Path.of("tests/fixtures/hevc-r76-motion.yuv"));
  byte[] pcm=Files.readAllBytes(Path.of("tests/fixtures/hevc-r80-audio.pcm"));
  check(pcm.length==153600&&java.util.stream.IntStream.range(0,pcm.length).anyMatch(i->pcm[i]!=0),"nonzero synthetic reference audio");
  try(MediaInput in=MediaInput.file(new File("tests/fixtures/hevc-r80-motion-flac.mkv"))){
   var d=new MatroskaDemuxer(in);
   try{new OriginalMediaPipeline(d,0);throw new AssertionError("HEVC research mode enabled by default");}catch(IOException expected){}
   var p=new OriginalMediaPipeline(d,0,null,true);
   int[] video={0},audio={0};long[] last={-1};
   var sink=new OriginalMediaPipeline.Sink(){
    public void video(long pts,OriginalMjpeg.Frame f){
     check(pts>=last[0],"video order");last[0]=pts;int i=video[0]++;
     check(f.width==32&&f.height==32,"dimensions");
     check(Arrays.equals(f.argb,OriginalVideoDecoder.i420(Arrays.copyOfRange(yuv,i*1536,(i+1)*1536),32,32,false)),"exact original video pixels");
    }
    public void audio(long pts,OriginalFlac.Audio a){
     check(pts>=last[0]&&a.rate==48000&&a.channels==2,"audio timing/format");last[0]=pts;
     for(int x:a.samples){int i=audio[0]++*2;check(i+1<pcm.length&&x==(short)((pcm[i]&255)|((pcm[i+1]&255)<<8)),"exact synthetic PCM");}
    }
   };
   p.play(0);p.pump(0,1,sink);p.pause(1);check(p.pump(1000000,64,sink)==0,"pause");
   p.play(1000000);while(!p.ended())check(p.pump(3000000,3,sink)>0||p.ended(),"bounded playback");
   check(video[0]==4&&audio[0]==pcm.length/2,"full video/audio packet count");
   check(p.seekUs(0,3000001)==0,"seek anchor");
   video[0]=audio[0]=0;last[0]=-1;
   while(!p.ended())check(p.pump(6000000,2,sink)>0||p.ended(),"seek replay");
   check(video[0]==4&&audio[0]==pcm.length/2,"complete replay");
   p.seekUs(0,6000001);
   try{p.pump(7000000,1,new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){throw new IllegalStateException("sink");}public void audio(long t,OriginalFlac.Audio a){throw new IllegalStateException("sink");}});throw new AssertionError("sink problem accepted");}catch(IOException expected){}
   try{p.pump(7000000,1,sink);throw new AssertionError("failed pump accepted");}catch(IOException expected){}
   p.seekUs(0,7000001);video[0]=audio[0]=0;last[0]=-1;
   while(!p.ended())check(p.pump(9000000,7,sink)>0||p.ended(),"recovery replay");
   check(video[0]==4&&audio[0]==pcm.length/2,"complete recovery replay");
   var t=d.tracks.get(0);var packet=new OriginalHevcPacketDecoder(t.codecPrivate,false);packet.decode(d.read(t.samples.get(0)),0);
   try{packet.decode(new byte[]{0},1);throw new AssertionError("malformed packet accepted");}catch(IOException expected){}
   try{packet.decode(d.read(t.samples.get(1)),200000);throw new AssertionError("decoder accepted after failure");}catch(IOException expected){}
   packet.reset();check(packet.decode(d.read(t.samples.get(0)),0).width==32,"packet reset");
  }
  System.out.println("PASS R80: original HEVC+FLAC Matroska playback, four exact moving video frames and "+pcm.length/2+" independent synthetic PCM samples per pass; pause, seek and recovery.");
 }
}
