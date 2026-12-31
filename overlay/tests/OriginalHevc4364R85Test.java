package com.freeview.tv.proprietary;
import java.nio.file.*;
import java.util.*;
public final class OriginalHevc4364R85Test {
 public static void main(String[] args)throws Exception{
  byte[] asset=Files.readAllBytes(Path.of("app/src/main/assets/original-hevc-demo.mkv"));
  byte[] reference=Files.readAllBytes(Path.of("tests/fixtures/hevc-r80-motion-flac.mkv"));
  if(!Arrays.equals(asset,reference))throw new AssertionError("exact verified synthetic asset changed");
  var manifest=Files.readString(Path.of("app/src/main/AndroidManifest.xml"));
  if(!manifest.contains("android:name=\".proprietary.OriginalOutputActivity\" android:exported=\"false\""))throw new AssertionError("experimental activity not private");
  String main=Files.readString(Path.of("app/src/main/java/com/freeview/tv/MainActivity.java"));
  if(!main.contains("Original HEVC/FLAC demo")||!main.contains("if(i==4||i==5)trial.putExtra(com.freeview.tv.proprietary.OriginalOutputActivity.EXPERIMENT_HEVC,true)"))throw new AssertionError("explicit experiment gate");
  var path=Path.of("app/src/main/assets/original-hevc-demo.mkv");
  try(var in=MediaInput.file(path.toFile())){
   MatroskaDemuxer demux=new MatroskaDemuxer(in);
   try{new OriginalMediaPipeline(demux,0);throw new AssertionError("HEVC accidentally default");}catch(java.io.IOException expected){}
   var p=new OriginalMediaPipeline(demux,0,null,true);
   int[] frames={0},audio={0};p.play(0);
   var sink=new OriginalMediaPipeline.Sink(){
    public void video(long ns,OriginalMjpeg.Frame f){if(f.width!=32||f.height!=32)throw new AssertionError("geometry");frames[0]++;}
    public void audio(long ns,OriginalFlac.Audio a){if(a.channels!=2||a.rate!=48000)throw new AssertionError("audio format");audio[0]+=a.samples.length/a.channels;}
   };
   while(!p.ended())if(p.pump(1000000,4,sink)==0&&!p.ended())throw new AssertionError("stall");
   if(frames[0]!=4||audio[0]!=38400)throw new AssertionError("asset presentation count");
  }
  System.out.println("PASS R85: exact packaged synthetic HEVC/FLAC demo, 4 moving pictures and 38400 audio frames; explicit original player opt-in and private Activity.");
 }
}
