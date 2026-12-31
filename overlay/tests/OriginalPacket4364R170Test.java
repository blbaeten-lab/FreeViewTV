package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;
public final class OriginalPacket4364R170Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int expected(byte[] raw,int i){return (short)((raw[2*i]&255)|((raw[2*i+1]&255)<<8));}
 public static void main(String[] args)throws Exception{
  int total=0;
  for(String codec:new String[]{"adpcm_ima_wav-1","adpcm_ima_wav-2","adpcm_ms-1","adpcm_ms-2"}){
   int channels=codec.endsWith("-1")?1:2;String f="tests/fixtures/audio-r170-"+codec;byte[] ref=Files.readAllBytes(Path.of(f+".pcm"));
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var demux=new MatroskaDemuxer(input);var track=demux.tracks.stream().filter(t->t.type==2).findFirst().orElseThrow();
    check(OriginalPacketAudio.supports(track)&&track.sampleRate==8000&&track.channels==channels&&track.bitDepth==4,"actual audio track metadata");
    check(track.codec.equals("A_MS/ACM"),"actual Matroska codec ID");
    int n=0;for(var packet:track.samples){var out=OriginalPacketAudio.decode(track,input.exact(packet.offset,packet.size));for(int v:out.samples)check(v==expected(ref,n++),"exact packet PCM "+codec);}
    check(n==ref.length/2,"actual packet sample count");total+=n;
    var pipe=new OriginalMediaPipeline(demux,0);int[] pcm={0},video={0};long[] last={-1};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame frame){check(pts>=last[0]&&frame.width==32&&frame.height==32,"actual video timing");last[0]=pts;video[0]++;}public void audio(long pts,OriginalFlac.Audio a){check(pts>=last[0]&&a.rate==8000&&a.channels==channels,"actual audio timing");last[0]=pts;for(int v:a.samples)check(v==expected(ref,pcm[0]++),"exact pipeline PCM "+codec);}};
    pipe.play(0);while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"bounded playback");
    check(pcm[0]==ref.length/2&&video[0]==4,"actual complete finite playback");total+=pcm[0];pipe.seekUs(0,2000001);pcm[0]=video[0]=0;last[0]=-1;
    while(!pipe.ended())check(pipe.pump(4000000,8,sink)>0||pipe.ended(),"bounded replay");
    check(pcm[0]==ref.length/2&&video[0]==4,"actual exact replay");total+=pcm[0];
    if(track.codec.equals("A_MS/ACM")){byte[] bad=track.codecPrivate.clone();bad[0]=5;var malformed=new MatroskaDemuxer.Track(2,2,"A_MS/ACM",bad,0,8000,channels,4);check(!OriginalPacketAudio.supports(malformed),"unknown ACM subtype rejected");try{OriginalPacketAudio.decode(malformed,new byte[1]);throw new AssertionError("bad ACM accepted");}catch(IllegalArgumentException expected){}}
   }
  }
  System.out.println("PASS R170: actual Matroska IMA/MS ADPCM mono/stereo tracks, "+total+" exact independent non-silent PCM16 samples through direct packets, finite playback and seek/replay; malformed ACM rejected.");
 }
}
