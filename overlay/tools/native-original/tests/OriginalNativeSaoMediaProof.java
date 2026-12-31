package com.freeview.tv.proprietary;
public final class OriginalNativeSaoMediaProof{
 public static void main(String[] args)throws Exception{
  if(!OriginalHevcNativeMath.enableForPrivateTest()||OriginalHevcNativeMath.saoActive()||!OriginalHevcNativeMath.enableSaoForPrivateTest())throw new AssertionError("native SAO opt-in");
  try{
   OriginalHevc4364R168Test.main(new String[0]);
   OriginalHevc4364R93Test.main(new String[0]);
   OriginalHevc4364R94Test.main(new String[0]);
   long prior=OriginalHevcNativeMath.saoCalls();OriginalHevc4364R154Test.main(new String[0]);
   System.out.println("R154 actual WPP native SAO invocations "+(OriginalHevcNativeMath.saoCalls()-prior));
   if(OriginalHevcNativeMath.saoCalls()==0)throw new AssertionError("no native SAO planes");
   System.out.println("PASS R185 actual and randomized portable SAO grids, "+OriginalHevcNativeMath.saoCalls()+" actual JNI grid invocations; original Java path default.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
