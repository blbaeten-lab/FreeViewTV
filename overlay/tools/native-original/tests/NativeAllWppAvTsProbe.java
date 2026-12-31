package com.freeview.tv.proprietary;
public final class NativeAllWppAvTsProbe{
 public static void main(String[] args)throws Exception{
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableSaoForPrivateTest()||!OriginalHevcNativeMath.enableIntraForPrivateTest()||!OriginalHevcNativeMath.enableColorForPrivateTest()||!OriginalHevcNativeMath.enableMotionForPrivateTest()||!OriginalHevcNativeMath.enableDemuxForPrivateTest()||!OriginalHevcNativeMath.enableFlacForPrivateTest()||!OriginalHevcNativeMath.enableTsForPrivateTest())throw new AssertionError("native opt-in unavailable");
  try{OriginalHevc4364R154Test.main(new String[0]);OriginalHevc4364R146Test.main(new String[0]);
   if(OriginalHevcNativeMath.calls()==0||OriginalHevcNativeMath.saoCalls()==0||OriginalHevcNativeMath.intraCalls()==0||OriginalHevcNativeMath.colors()==0||OriginalHevcNativeMath.motionCalls()==0||OriginalHevcNativeMath.demuxCalls()==0||OriginalHevcNativeMath.flacCalls()==0||OriginalHevcNativeMath.tsCalls()==0)throw new AssertionError("missing component");
   System.out.println("Actual combined transform="+OriginalHevcNativeMath.calls()+" SAO="+OriginalHevcNativeMath.saoCalls()+" intra="+OriginalHevcNativeMath.intraCalls()+" color="+OriginalHevcNativeMath.colors()+" motion="+OriginalHevcNativeMath.motionCalls()+" demux="+OriginalHevcNativeMath.demuxCalls()+" flac="+OriginalHevcNativeMath.flacCalls()+" ts="+OriginalHevcNativeMath.tsCalls());}
  finally{OriginalHevcNativeMath.disable();}
 }
}
