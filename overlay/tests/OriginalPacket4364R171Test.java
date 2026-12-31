package com.freeview.tv.proprietary;
import java.nio.file.*;import java.security.*;import java.util.*;
public final class OriginalPacket4364R171Test{
 static void check(boolean x,String why){if(!x)throw new AssertionError(why);}
 static void add(MessageDigest d,short[] pcm){for(short v:pcm){d.update((byte)v);d.update((byte)(v>>>8));}}
 public static void main(String[] args)throws Exception{
  List<String> ref=Files.readAllLines(Path.of("tests/fixtures/audio-r171-reference.sha256"));check(ref.size()==2,"independent reference digests");
  try(var input=MediaInput.file(Path.of("app/src/main/assets/original-surround-flac-demo.mkv").toFile())){
   var pipeline=new OriginalMediaPipeline(new MatroskaDemuxer(input),0);check(pipeline.audioCodec().equals("A_FLAC"),"known FLAC layout only");
   for(int run=0;run<2;run++){
    MessageDigest raw=MessageDigest.getInstance("SHA-256"),stereo=MessageDigest.getInstance("SHA-256");int[] frames={0},pics={0};long[] pts={-1};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(f.width==64&&f.height==64&&t>=pts[0],"actual video geometry/timing");pts[0]=t;pics[0]++;}public void audio(long t,OriginalFlac.Audio a){
     check(a.rate==48000&&a.channels==6&&a.bits==16&&t>=pts[0],"actual FLAC 5.1 format/timing");pts[0]=t;
     short[] original=a.pcm16(),mix=OriginalFlacStereoDownmix.mix51(a);check(mix.length*3==original.length,"stereo geometry");
     add(raw,original);add(stereo,mix);check(Arrays.equals(original,a.pcm16()),"source audio not mutated");frames[0]+=mix.length/2;
    }};
    if(run>0)pipeline.seekUs(0,2000001);pipeline.play(run==0?0:2000001);
    while(!pipeline.ended())check(pipeline.pump(run==0?2000000:4000000,8,sink)>0||pipeline.ended(),"bounded playback");
    check(pics[0]==4&&frames[0]==38400,"actual audio/video counts");
    check(HexFormat.of().formatHex(raw.digest()).equals(ref.get(0)),"independent six-channel PCM exact");
    check(HexFormat.of().formatHex(stereo.digest()).equals(ref.get(1)),"independent stereo downmix exact");
   }
  }
  int[] full=new int[12];Arrays.fill(full,0,6,32767);Arrays.fill(full,6,12,-32768);
  check(Arrays.equals(OriginalFlacStereoDownmix.mix51(new OriginalFlac.Audio(48000,6,16,full)),new short[]{32767,32767,-32768,-32768}),"normalized no correlated clipping");
  try{OriginalFlacStereoDownmix.mix51(new OriginalFlac.Audio(48000,4,16,new int[4]));throw new AssertionError("unknown layout accepted");}catch(IllegalArgumentException expected){}
  System.out.println("PASS R171: actual FLAC 5.1 finite first/replay 76,800 frames, 460,800 exact independent source PCM16 and 153,600 stereo downmix samples, unchanged source and normalized full-scale. Android private stereo sink gate pending.");
 }
}
