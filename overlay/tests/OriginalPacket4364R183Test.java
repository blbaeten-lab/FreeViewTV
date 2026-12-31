package com.freeview.tv.proprietary;
import java.nio.file.*;
public final class OriginalPacket4364R183Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static short expected(byte[] b,int i){return(short)((b[i*2]&255)|((b[i*2+1]&255)<<8));}
 public static void main(String[] args)throws Exception{
  int total=0;
  for(int bits:new int[]{20,24}){
   String f="tests/fixtures/audio-r183-"+bits;byte[] ref=Files.readAllBytes(Path.of(f+".pcm"));int container=bits==20?24:32;int count=9600;
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var demux=new MatroskaDemuxer(input);var track=demux.tracks.stream().filter(t->t.type==2).findFirst().orElseThrow();
    check(OriginalPacketAudio.supports(track)&&track.bitDepth==container&&track.channels==2,"actual extensible valid-bit metadata");
    int n=0;for(var packet:track.samples){byte[] bytes=input.exact(packet.offset,packet.size);var audio=OriginalPacketAudio.decode(track,bytes);check(audio.bits==bits,"valid bits retained");for(short v:audio.pcm16())check(v==expected(ref,n++),"packet exact");}
    check(n==count,"packet count");total+=n;
    var pipe=new OriginalMediaPipeline(demux,0);int[] pcm={0},video={0};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame frame){video[0]++;}public void audio(long pts,OriginalFlac.Audio a){check(a.bits==bits&&a.channels==2&&a.rate==8000,"finite metadata");for(short v:a.pcm16())check(v==expected(ref,pcm[0]++),"finite exact");}};
    pipe.play(0);while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"bounded finite");check(pcm[0]==count&&video[0]==3,"finite count");total+=pcm[0];
    pipe.seekUs(0,2000001);pcm[0]=video[0]=0;while(!pipe.ended())check(pipe.pump(4000000,8,sink)>0||pipe.ended(),"bounded replay");check(pcm[0]==count&&video[0]==3,"replay count");total+=pcm[0];
    byte[] misaligned=new byte[container/8*2];misaligned[0]=1;try{OriginalPacketAudio.decode(track,misaligned);throw new AssertionError("nonzero low padding was accepted");}catch(IllegalArgumentException ok){}
    byte[] bad=track.codecPrivate.clone();bad[18]=(byte)(container+1);var invalid=new MatroskaDemuxer.Track(2,2,"A_MS/ACM",bad,0,8000,2,container);check(!OriginalPacketAudio.supports(invalid),"valid bit > container rejected");
   }
  }
  System.out.println("PASS R183: actual 20-valid/24-container and 24-valid/32-container extensible PCM, "+total+" exact independent PCM16 samples direct/finite/replay; exact valid precision retained and nonzero padding rejected.");
 }
}
