package com.freeview.tv.proprietary;
public final class OriginalNativeMotionMediaProof {
 public static void main(String[] args)throws Exception{
  if(!OriginalHevcNativeMath.enableForPrivateTest()||OriginalHevcNativeMath.motionActive()||!OriginalHevcNativeMath.enableMotionForPrivateTest())throw new AssertionError("native motion opt-in");
  try{OriginalHevc4364R142Test.main(new String[0]);long prior=OriginalHevcNativeMath.motionCalls();
      OriginalHevc4364R154Test.main(new String[0]);long delta=OriginalHevcNativeMath.motionCalls()-prior;
      if(prior==0||delta==0)throw new AssertionError("missing native calls");
      System.out.println("PASS R187: "+prior+" deterministic native motion blocks and "+delta+" actual WPP native motion blocks, exact independent samples.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
