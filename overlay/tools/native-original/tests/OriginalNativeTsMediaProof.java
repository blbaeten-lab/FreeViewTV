package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;
public final class OriginalNativeTsMediaProof{
 record P(int pid,int type,long pts,byte[] data){}
 public static void main(String[] args)throws Exception{
  long packets=0,payload=0;
  for(String f:new String[]{"original-hls-0.ts","original-hls-fullhd-0.ts","original-hls-wavefront8.ts","original-hls-wavefront10.ts"}){
   try(var a=MediaInput.file(Path.of("app/src/main/assets",f).toFile());var b=MediaInput.file(Path.of("app/src/main/assets",f).toFile())){
    var expected=new ArrayList<P>();var actual=new ArrayList<P>();var map=OriginalContainerInput.extractTs(a,(pid,t,pts,p)->expected.add(new P(pid,t,pts,p)));
    if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableTsForPrivateTest())throw new AssertionError("native TS");
    try{var got=OriginalContainerInput.extractTs(b,(pid,t,pts,p)->actual.add(new P(pid,t,pts,p)));
     if(!map.equals(got)||expected.size()!=actual.size())throw new AssertionError("TS metadata count");
     // Original Java HashMap EOF order is unspecified; preserve exact per-PID emission order.
     Comparator<P> order=Comparator.comparingInt(P::pid);expected.sort(order);actual.sort(order);
     for(int j=0;j<expected.size();j++){var x=expected.get(j);var y=actual.get(j);if(x.pid!=y.pid||x.type!=y.type||x.pts!=y.pts||!Arrays.equals(x.data,y.data))throw new AssertionError("TS payload mismatch "+f);packets++;payload+=x.data.length;}
     if(OriginalHevcNativeMath.tsCalls()!=1)throw new AssertionError("native TS invocation");
    }finally{OriginalHevcNativeMath.disable();}
   }
  }
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableTsForPrivateTest())throw new AssertionError("native TS opt-in");
  try{OriginalHevc4364R146Test.main(new String[0]);if(OriginalHevcNativeMath.tsCalls()==0)throw new AssertionError("native TS playback missing");
   System.out.println("PASS R190: "+packets+" exact native/Java PES packets, "+payload+" payload bytes in four synthetic TS files, actual full-HD HLS reference playback "+OriginalHevcNativeMath.tsCalls()+" native segments.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
