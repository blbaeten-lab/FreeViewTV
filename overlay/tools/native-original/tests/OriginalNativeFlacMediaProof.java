package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.io.*;
public final class OriginalNativeFlacMediaProof{
 public static void main(String[] args)throws Exception{
  long packets=0,values=0;
  for(String f:new String[]{"original-demo.mkv","original-hevc-demo.mkv","original-hevc-wavefront8-demo.mkv","original-hevc-wavefront10-demo.mkv","original-surround-flac-demo.mkv"}){
   try(var input=MediaInput.file(Path.of("app/src/main/assets",f).toFile())){
    var d=new MatroskaDemuxer(input);var t=d.tracks.stream().filter(x->x.codec.equals("A_FLAC")).findFirst().orElseThrow();
    for(var p:t.samples){byte[] frame=d.read(p);var expected=OriginalFlac.decodeFrame(t.codecPrivate,frame);
     if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableFlacForPrivateTest())throw new AssertionError("native FLAC");
     try{var actual=OriginalFlac.decodeFrame(t.codecPrivate,frame);
      if(actual.rate!=expected.rate||actual.channels!=expected.channels||actual.bits!=expected.bits||!Arrays.equals(actual.samples,expected.samples))throw new AssertionError("native FLAC mismatch");
      byte[] bad=frame.clone();bad[bad.length-1]^=1;try{OriginalFlac.decodeFrame(t.codecPrivate,bad);throw new AssertionError("bad CRC accepted");}catch(IllegalArgumentException ok){}
      if(OriginalHevcNativeMath.flacCalls()!=1)throw new AssertionError("FLAC invocation");
     }finally{OriginalHevcNativeMath.disable();}
     packets++;values+=expected.samples.length;
    }
   }
  }
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableFlacForPrivateTest())throw new AssertionError("native FLAC opt-in");
  try{OriginalPacket4364R171Test.main(new String[0]);OriginalHevc4364R146Test.main(new String[0]);
   if(OriginalHevcNativeMath.flacCalls()==0)throw new AssertionError("actual FLAC playback proof");
   System.out.println("PASS R189: "+packets+" exact portable FLAC frame calls, "+values+" signed samples and CRC rejection; actual independent surround downmix and full-HD playback "+OriginalHevcNativeMath.flacCalls()+" native FLAC frames.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
