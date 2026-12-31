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
   enabled.set(new long[3]);return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static void disable(){enabled.remove();}
 static long calls(){long[] count=enabled.get();return count==null?0:count[0];}
 static int[] inverse(int[] input,int n,int depth,boolean dst){long[] count=enabled.get();if(count==null)throw new IllegalStateException("native math not enabled");int[] result=inverseNative(input,n,depth,dst);count[0]++;return result;}
 static boolean colorActive(){long[] count=enabled.get();return count!=null&&count[2]==1;}
 static boolean enableColorForPrivateTest(){long[] count=enabled.get();if(count==null)return false;count[2]=0;
  try{int[][] planes={{16,235,81,145},{90},{240}};
   if(!Arrays.equals(OriginalVideoDecoder.i420IntPlanes(planes,2,2,8,false),colorNative(planes[0],planes[1],planes[2],2,2,8,false)))return false;
   count[2]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static long colors(){long[] count=enabled.get();return count==null?0:count[1];}
 static int[] color(int[][] planes,int w,int h,int depth,boolean bt709){long[] count=enabled.get();if(count==null||count[2]!=1)throw new IllegalStateException("native color not enabled");int[] result=colorNative(planes[0],planes[1],planes[2],w,h,depth,bt709);count[1]++;return result;}
 private static native int[] colorNative(int[] y,int[] u,int[] v,int w,int h,int depth,boolean bt709);
 private static native int[] inverseNative(int[] input,int n,int depth,boolean dst);
}
