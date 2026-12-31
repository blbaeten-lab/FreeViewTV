package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R141Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int d:new int[]{8,10}){
   byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r138-wrap-"+d+".yuv.gz")))){raw=in.readAllBytes();}
   String digest=null;
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-poc-wrap"+d+"-demo.mkv").toFile())){
    var p=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    for(int pass=0;pass<2;pass++){long now=pass*6000000L;if(pass!=0)check(p.seekUs(4300000,now)==0,"one original long GOP seek");p.play(now);int[] pic={0},pcm={0};var e=new OriginalBitmapEvidence(23);
     var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pic[0]++,d);e.append(f.argb);}public void audio(long t,OriginalFlac.Audio a){for(int x:a.samples){check(x==0,"independent silence");pcm[0]++;}}};
     while(!p.ended())check(p.pump(now+5500000,8,sink)>0||p.ended(),"finite progress");
     check(pic[0]==23&&pcm[0]==441600,"exact 23 images and finite audio");
     if(digest==null)digest=e.digest();else check(digest.equals(e.digest()),"finite replay same digest");
    }
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-poc-wrap"+d+".ts")),null,false,false,d,true,true,false,false,false,true,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*6000000L;if(pass!=0)p.reset(now);var list=demo.decode(now);check(list.size()==1&&p.offer(list.get(0),now),"pinned wrap HLS and existing capacity");p.finish(now);p.play(now);int[] pic={0},pcm={0};var e=new OriginalBitmapEvidence(23);
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pic[0]++,d);e.append(f.argb);}public void audio(long t,int rate,int c,short[] a){for(short x:a){check(x==0,"synthetic silence");pcm[0]++;}}};
     while(p.queuedEvents()>0)check(p.pump(now+6000000,8,sink)>0,"HLS progress");
     check(p.ended(now+6000000)&&pic[0]==23&&pcm[0]==444416&&digest.equals(e.digest()),"same exact ordered picture digest and live PCM count");
    }
   }
   byte[] bad=Files.readAllBytes(Path.of("app/src/main/assets/original-hls-poc-wrap"+d+".ts"));bad[bad.length-1]^=1;
   try(var invalid=new OriginalSyntheticHlsDemo(new java.io.ByteArrayInputStream(bad),null,false,false,d,true,true,false,false,false,true,true)){throw new AssertionError("modified demo accepted");}catch(java.io.IOException ex){check(ex.getMessage().contains("SHA mismatch"),"exact asset gate");}
   check(digest.equals(d==8?"5b588f29ea43f9646db6cd07f65f4e122f65896c5a2b3ab155d972da70296926":"57383a80288136e7bdab7818564454e8b56e0f6dff20200b575714bded7964d7"),"independent expected ordered digest");
   System.out.println("R141 actual depth "+d+" digest "+digest);
  }
  System.out.println("PASS R141: pinned private 23-picture POC wrap MKV and HLS first/replay, same independent bit-depth bitmap digest, strict local asset pin and exact audio frames.");
 }
}
