package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R120Test {
 static final String SHA8="fddb71f8832a24ca8f25d08844c36904de78bbe1d41f85196cae20bff76dacc6",SHA10="aaeb460ab7a139589366fe7f04273bf664f0f9a7e72b469ca20d6f18bec09bb7";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] raw(int depth)throws Exception{try(var i=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r119-weight3-"+depth+".yuv.gz")))){return i.readAllBytes();}}
 public static void main(String[] args)throws Exception{
  for(int depth:new int[]{8,10}){
   byte[] raw=raw(depth);String sha=depth==8?SHA8:SHA10;
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-weighted"+depth+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)check(pipe.seekUs(0,now)==0,"rewind");pipe.play(now);int[] pics={0},audio={0};var e=new OriginalBitmapEvidence(6);
     var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);e.append(f.argb);}public void audio(long pts,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"FLAC format");for(int v:a.samples){check(v==0,"silent synthetic FLAC");audio[0]++;}}};
     while(!pipe.ended())check(pipe.pump(now+4000000,4,sink)>0||pipe.ended(),"finite progress");check(pics[0]==6&&audio[0]==115200&&e.digest().equals(sha),"finite counts/digest "+pics[0]+"/"+audio[0]);}
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-weighted"+depth+".ts")),null,false,false,depth,true,true,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)p.reset(now);var batch=demo.decode(now);check(batch.size()==1&&p.offer(batch.get(0),now),"HLS admission");p.finish(now);p.play(now);int[] pics={0},audio={0};var e=new OriginalBitmapEvidence(6);
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);e.append(f.argb);}public void audio(long t,int rate,int c,short[] pcm){check(rate==48000&&c==2,"AAC format");for(short v:pcm){check(v==0,"silent AAC");audio[0]++;}}};
     while(p.queuedEvents()>0)p.pump(now+4000000,8,sink);
     check(p.ended(now+4000000)&&pics[0]==6&&audio[0]==118784&&e.digest().equals(sha),"HLS counts/digest");}
   }
   try{new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-multiref"+depth+".ts")),null,false,false,depth,true,true,true);throw new AssertionError("incorrect pinned profile accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("SHA mismatch"),"wrong profile digest");}
  }
  System.out.println("PASS R120: six-frame actual weighted multi-reference Main/Main10 MKV and pinned HLS first/replay, 196608 exact original ARGB pixels and ordered digests.");
 }
}
