package com.freeview.tv.proprietary;
import java.util.Arrays;
/** Opt-in experimental native math; Java remains the default. */
final class OriginalHevcNativeMath{
 private OriginalHevcNativeMath(){}
 private static volatile boolean active;
 static boolean active(){return active;}
 static synchronized boolean enableForPrivateTest(){
  active=false;
  try{
   System.loadLibrary("eliteoriginalmath");
   for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32}){
    int[] c=new int[n*n];c[0]=137;c[n*n-1]=-89;
    if(!Arrays.equals(OriginalHevcReconstruction.inverseJava(c,n,d,false),inverseNative(c,n,d,false)))return false;
   }
   active=true;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static synchronized void disable(){active=false;}
 static int[] inverse(int[] input,int n,int depth,boolean dst){if(!active)throw new IllegalStateException("native math not enabled");return inverseNative(input,n,depth,dst);}
 private static native int[] inverseNative(int[] input,int n,int depth,boolean dst);
}
