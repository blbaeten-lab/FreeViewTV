package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R136Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[]args)throws Exception{
  for(int d:new int[]{8,10}){
   byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r135-reordered-"+d+".yuv.gz")))){raw=in.readAllBytes();}
   String full=d==8?"9f2acedc5f65a0cfccdb53a00b6b081a0a00107d5b88eddb7013947777f1cb43":"79d002597471ef4634d4bd8dbf9b2cf64cdcc74997e8ac57fc7f3d6ee0a5ec07";
   String tail=d==8?"95c83d596c10a2195e9cb5b1a6de5eff7bc124ca6c9e25284015800675b3915b":"4383f5401ba23d220810a55f65558da58d73bf477fecc0edcbfe5d458dae7e74";
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-b-reorder"+d+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    for(int pass=0;pass<3;pass++){long now=pass*6000000L,anchor=pass==2?1800000:0;int first=pass==2?9:0;
     if(pass>0)check(pipe.seekUs(pass==2?2100000:0,now)==anchor,"keyframe anchor");
     pipe.play(now);int[] pics={first},audio={0};var e=new OriginalBitmapEvidence(18-first);long[] last={-1};
     var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(t==pics[0]*200000000L&&t>=last[0],"exact reordered display timestamp");last[0]=t;OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,d);e.append(f.argb);}public void audio(long t,OriginalFlac.Audio a){check(t>=last[0]&&t>=anchor*1000&&a.rate==48000&&a.channels==2,"audio order/format");last[0]=t;for(int x:a.samples){check(x==0,"exact synthetic silence");audio[0]++;}}};
     int ticks=0;while(!pipe.ended()){check(++ticks<1000,"progress");check(pipe.pump(now+5500000,3,sink)>0||pipe.ended(),"decode stall");}
     check(pics[0]==18&&audio[0]==(pass==2?170496:345600)&&e.digest().equals(pass==2?tail:full),"exact render sequence and audio count "+audio[0]);
    }
   }
  }
  System.out.println("PASS R136: actual private two-GOP reordered MKV Main/Main10 first/replay and preceding-keyframe seek, exact 18/9 picture digest and silent PCM counts.");
 }
}
