package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;
public final class OriginalPacket4364R179Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int expected(byte[] raw,int i){return (short)((raw[2*i]&255)|((raw[2*i+1]&255)<<8));}
 public static void main(String[] args)throws Exception{
  int total=0;
  for(String codec:new String[]{"u8","s16","s24","f32","f64","ext24","extf32"}){
   int ch=Set.of("s16","f32","ext24").contains(codec)?2:1;
   int bits=switch(codec){case "u8"->8;case "s16"->16;case "s24","ext24"->24;case "f64"->64;default->32;};
   String f="tests/fixtures/audio-r179-"+codec;byte[] ref=Files.readAllBytes(Path.of(f+".pcm"));
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var demux=new MatroskaDemuxer(input);var track=demux.tracks.stream().filter(t->t.type==2).findFirst().orElseThrow();
    check(track.codec.equals("A_MS/ACM")&&OriginalPacketAudio.supports(track)&&track.sampleRate==8000&&track.channels==ch&&track.bitDepth==bits,"actual ACM PCM metadata "+codec);
    int n=0;for(var packet:track.samples){var out=OriginalPacketAudio.decode(track,input.exact(packet.offset,packet.size));for(short v:out.pcm16())check(v==expected(ref,n++),"exact packet PCM "+codec);}
    check(n==4800*ch,"actual packet sample count");total+=n;
    var pipe=new OriginalMediaPipeline(demux,0);int[] pcm={0},video={0};long[] last={-1};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame frame){check(pts>=last[0]&&frame.width==32&&frame.height==32,"actual video timing");last[0]=pts;video[0]++;}public void audio(long pts,OriginalFlac.Audio a){check(pts>=last[0]&&a.rate==8000&&a.channels==ch,"actual audio timing");last[0]=pts;for(short v:a.pcm16())check(v==expected(ref,pcm[0]++),"exact pipeline PCM "+codec);}};
    pipe.play(0);while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"bounded playback");
    check(pcm[0]==4800*ch&&video[0]==3,"actual complete finite playback");total+=pcm[0];pipe.seekUs(0,2000001);pcm[0]=video[0]=0;last[0]=-1;
    while(!pipe.ended())check(pipe.pump(4000000,8,sink)>0||pipe.ended(),"bounded replay");
    check(pcm[0]==4800*ch&&video[0]==3,"actual exact replay");total+=pcm[0];
    byte[] bad=track.codecPrivate.clone();bad[12]^=1;var malformed=new MatroskaDemuxer.Track(2,2,"A_MS/ACM",bad,0,8000,ch,bits);check(!OriginalPacketAudio.supports(malformed),"bad block alignment rejected");
    if(codec.startsWith("ext"))for(int ix:new int[]{18,20,24,32}){bad=track.codecPrivate.clone();if(ix==18){bad[18]=0;bad[19]=0;}else bad[ix]^=1;malformed=new MatroskaDemuxer.Track(2,2,"A_MS/ACM",bad,0,8000,ch,bits);check(!OriginalPacketAudio.supports(malformed),"bad valid bits, mask or subformat rejected");}
    if(bits>8||ch>1)try{OriginalPacketAudio.decode(track,new byte[1]);throw new AssertionError("partial frame accepted");}catch(IllegalArgumentException ok){}
    if(codec.equals("f32")||codec.equals("extf32")){byte[] nan=new byte[ch*4];java.nio.ByteBuffer.wrap(nan).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(Float.NaN);try{OriginalPacketAudio.decode(track,nan);throw new AssertionError("NaN accepted");}catch(IllegalArgumentException ok){}}
   }
  }
  System.out.println("PASS R179: actual seven ACM PCM integer/float and extensible mono/stereo Matroska tracks, "+total+" exact independent non-silent PCM16 samples through direct packets, finite playback and replay, strict malformed metadata and nonfinite rejection.");
 }
}
