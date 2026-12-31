package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalNativeColorBenchmark{
 static volatile long blackhole;
 static long time(int[][] p,int w,int h,int depth,boolean nativeMode,int reps){
  if(nativeMode){if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableColorForPrivateTest())throw new AssertionError("native color unavailable");}else OriginalHevcNativeMath.disable();
  long sum=0,start=System.nanoTime();
  try{for(int j=0;j<reps;j++){int[] actual=OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,true);sum+=actual[(j*1037)%actual.length];}}
  finally{OriginalHevcNativeMath.disable();}
  long elapsed=System.nanoTime()-start;blackhole=sum;return elapsed;
 }
 public static void main(String[] args){
  int w=1920,h=1080,n=w*h,cs=n/4;Random r=new Random(4364176);
  for(int depth:new int[]{8,10}){
   int[][] p={new int[n],new int[cs],new int[cs]};for(int[] a:p)for(int i=0;i<a.length;i++)a[i]=r.nextInt(1<<depth);
   int[] expected=OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,true);if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableColorForPrivateTest())throw new AssertionError("native color unavailable");if(!Arrays.equals(expected,OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,true)))throw new AssertionError("color differs");OriginalHevcNativeMath.disable();
   time(p,w,h,depth,false,12);time(p,w,h,depth,true,12);
   long[] j=new long[7],c=new long[7];
   for(int i=0;i<7;i++){long sum;if(i%2==0){j[i]=time(p,w,h,depth,false,8);sum=blackhole;c[i]=time(p,w,h,depth,true,8);}else{c[i]=time(p,w,h,depth,true,8);sum=blackhole;j[i]=time(p,w,h,depth,false,8);}if(sum!=blackhole)throw new AssertionError("benchmark mismatch");}
   Arrays.sort(j);Arrays.sort(c);System.out.printf(Locale.ROOT,"Main%d exact full-HD opaque ARGB, median 7 alternating runs of 8 frames: Java %.3f ms/native %.3f ms, ratio %.3fx. Host-only color conversion, not playback.%n",depth,j[3]/1e6,c[3]/1e6,(double)j[3]/c[3]);
  }
 }
}
