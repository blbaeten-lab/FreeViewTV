package com.freeview.tv.proprietary;
import java.util.Arrays;
/** Opt-in experimental native math; Java remains the default. */
final class OriginalHevcNativeMath{
 private OriginalHevcNativeMath(){}
 private static final ThreadLocal<long[]> enabled=new ThreadLocal<>();
 static boolean active(){return enabled.get()!=null;}
 static boolean enableForPrivateTest(){
  enabled.remove();
  try{
   System.loadLibrary("eliteoriginalmath");
   for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32}){
    int[] c=new int[n*n];c[0]=137;c[n*n-1]=-89;
    if(!Arrays.equals(OriginalHevcReconstruction.inverseJava(c,n,d,false),inverseNative(c,n,d,false)))return false;
   }
   enabled.set(new long[1]);return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static void disable(){enabled.remove();}
 static long calls(){long[] count=enabled.get();return count==null?0:count[0];}
 static int[] inverse(int[] input,int n,int depth,boolean dst){long[] count=enabled.get();if(count==null)throw new IllegalStateException("native math not enabled");int[] result=inverseNative(input,n,depth,dst);count[0]++;return result;}
 private static native int[] inverseNative(int[] input,int n,int depth,boolean dst);
}
