package com.freeview.tv.proprietary;
/** Native opt-in proof on existing, independent synthetic video reference suites. */
public final class OriginalHevcNativeMediaProof {
 public static void main(String[] args)throws Exception {
   if(OriginalHevcNativeMath.active() || !OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("native opt-in failed");
   try{
      OriginalHevc4364R146Test.main(new String[0]);
      OriginalHevc4364R154Test.main(new String[0]);
      OriginalHevc4364R161Test.main(new String[0]);
      OriginalHevc4364R163Test.main(new String[0]);
      OriginalHevc4364R164Test.main(new String[0]);
      System.out.println("PASS R173 actual synthetic media with explicit native kernel enabled.");
   }finally{OriginalHevcNativeMath.disable();}
 }
}
