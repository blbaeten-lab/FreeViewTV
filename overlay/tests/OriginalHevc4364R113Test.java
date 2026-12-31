package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.security.MessageDigest;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R113Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] raw(int depth)throws Exception{try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r112-nxn"+depth+".yuv.gz")))){return in.readAllBytes();}}
 static void unique(byte[] raw,int d)throws Exception{int len=6144*(d==10?2:1);var set=new HashSet<String>();for(int i=0;i<3;i++)set.add(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Arrays.copyOfRange(raw,i*len,(i+1)*len))));check(set.size()>1,"actual changing source pictures");}
 public static void main(String[] args)throws Exception{
  for(int depth:new int[]{8,10}){
   byte[] raw=raw(depth);unique(raw,depth);
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-moving"+depth+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);int[] pics={0},audio={0};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);}public void audio(long pts,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"FLAC format");for(int v:a.samples){check(v==0,"silent synthetic FLAC");audio[0]++;}}};
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)check(pipe.seekUs(0,now)==0,"actual rewind");pipe.play(now);pics[0]=audio[0]=0;while(!pipe.ended())check(pipe.pump(now+4000000,4,sink)>0||pipe.ended(),"finite progress");check(pics[0]==3&&audio[0]==57600,"finite moving first/replay counts");}
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-moving"+depth+".ts")),null,false,false,depth,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)p.reset(now);var list=demo.decode(now);check(list.size()==1&&p.offer(list.get(0),now),"actual moving HLS batch");p.finish(now);p.play(now);int[] pics={0},audio={0};
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);}public void audio(long t,int r,int c,short[] pcm){check(r==48000&&c==2,"AAC format");for(short v:pcm){check(v==0,"silent synthetic AAC");audio[0]++;}}};
     while(p.queuedEvents()>0)p.pump(now+4000000,6,sink);check(p.ended(now+4000000)&&pics[0]==3&&audio[0]==61440,"actual moving HLS first/replay");
    }
   }
   try{new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-complex"+depth+".ts")),null,false,false,depth,true);throw new AssertionError("unapproved profile bytes accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("SHA mismatch"),"wrong asset digest rejected");}
  }
  System.out.println("PASS R113: changing P NxN Main/Main10 finite file and pinned HLS first/replay, 98304 exact ARGB pixels and 476160 silent PCM samples; wrong profile asset rejected.");
 }
}
