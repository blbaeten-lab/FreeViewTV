package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R135Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int allPixels=0,allAudio=0;
  for(int d:new int[]{8,10}){
   String f="tests/fixtures/hevc-r135-reordered-"+d;byte[] raw;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f+".yuv.gz")))){raw=in.readAllBytes();}
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var demux=new MatroskaDemuxer(input);var v=demux.tracks.stream().filter(t->t.type==1).findFirst().orElseThrow();var a=demux.tracks.stream().filter(t->t.type==2).findFirst().orElseThrow();
    boolean reordered=false;long prev=-1;for(var packet:v.samples){if(packet.ptsNs<prev)reordered=true;prev=packet.ptsNs;}check(reordered&&v.samples.size()==18&&v.samples.stream().filter(p->p.key).count()==2,"actual two GOP reordered MKV");
    var p=new OriginalMediaPipeline(demux,0,null,true);
    for(int pass=0;pass<3;pass++){
     long now=pass*6000000L,anchor=pass==2?1800000L:0;int first=pass==2?9:0;
     if(pass>0)check(p.seekUs(pass==2?2100000L:0,now)==anchor,"seek to preceding IDR");
     int expectedAudio=0;for(var packet:a.samples)if(packet.ptsNs>=anchor*1000)expectedAudio+=OriginalPacketAudio.decode(a,demux.read(packet)).samples.length;
     p.play(now);int[] n={first},audio={0};long[] timestamp={-1};
     var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame frame){check(pts>=timestamp[0]&&pts==n[0]*200000000L,"real monotonic display timestamp");timestamp[0]=pts;OriginalHevc4364R103Test.pixel(frame,raw,n[0]++,d);}public void audio(long pts,OriginalFlac.Audio pcm){check(pts>=timestamp[0]&&pts>=anchor*1000,"global timestamp order and seek floor");timestamp[0]=pts;check(pcm.rate==48000&&pcm.channels==2,"FLAC metadata");for(int x:pcm.samples){check(x==0,"exact independent synthetic silence");audio[0]++;}}};
     int attempts=0;while(!p.ended()){check(++attempts<1000,"bounded reorder");check(p.pump(now+5500000,1+(attempts%4),sink)>0||p.ended(),"no decode starvation");}
     check(n[0]==18&&audio[0]==expectedAudio,"whole GOP video/audio counts "+n[0]+" "+audio[0]+" vs "+expectedAudio);
     allPixels+=(18-first)*4096;allAudio+=audio[0];
    }
   }
  }
  System.out.println("PASS R135: actual two-GOP reordered finite MKV B-pyramid Main/Main10 first/replay and preceding-IDR seek, "+allPixels+" exact independent pixels, "+allAudio+" exact silent PCM samples, globally ordered timestamps and bounded decoding.");
 }
}
