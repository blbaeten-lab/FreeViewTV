package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.io.*;
public final class OriginalNativeMatroskaMediaProof{
 public static void main(String[] args)throws Exception{
  long packets=0,bytes=0;
  for(String f:new String[]{"original-demo.mkv","original-hevc-demo.mkv","original-hevc-wavefront8-demo.mkv","original-hevc-wavefront10-demo.mkv","original-surround-flac-demo.mkv","original-surround-pcm-demo.mkv"}){
   File file=Path.of("app/src/main/assets",f).toFile();
   try(var a=MediaInput.file(file);var b=MediaInput.file(file)){
    var expected=new MatroskaDemuxer(a);
    if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableDemuxForPrivateTest())throw new AssertionError("native demux");
    try{var actual=new MatroskaDemuxer(b);if(expected.tracks.size()!=actual.tracks.size())throw new AssertionError("track count");
     for(int i=0;i<expected.tracks.size();i++){var x=expected.tracks.get(i);var y=actual.tracks.get(i);
      if(x.id!=y.id||x.type!=y.type||x.defaultDurationNs!=y.defaultDurationNs||x.sampleRate!=y.sampleRate||x.channels!=y.channels||x.bitDepth!=y.bitDepth||!x.codec.equals(y.codec)||!Arrays.equals(x.codecPrivate,y.codecPrivate)||x.samples.size()!=y.samples.size())throw new AssertionError("track mismatch "+f);
      for(int j=0;j<x.samples.size();j++){var p=x.samples.get(j);var q=y.samples.get(j);if(p.offset!=q.offset||p.size!=q.size||p.ptsNs!=q.ptsNs||p.key!=q.key||!Arrays.equals(expected.read(p),actual.read(q)))throw new AssertionError("packet mismatch "+f);packets++;bytes+=p.size;}
      for(long t:new long[]{-1,0,100000000,500000000,Long.MAX_VALUE})if(x.seek(t)!=y.seek(t))throw new AssertionError("seek mismatch");
     }
     if(OriginalHevcNativeMath.demuxCalls()!=1)throw new AssertionError("native index missing");
    }finally{OriginalHevcNativeMath.disable();}
   }
  }
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableDemuxForPrivateTest())throw new AssertionError("native demux opt-in");
  try{OriginalHevc4364R146Test.main(new String[0]);if(OriginalHevcNativeMath.demuxCalls()==0)throw new AssertionError("actual decode not using native index");
   System.out.println("PASS R188: "+packets+" exact native/Java packets ("+bytes+" payload bytes) across six synthetic MKV fixtures; actual full-HD reference playback with "+OriginalHevcNativeMath.demuxCalls()+" native Matroska indexes.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
