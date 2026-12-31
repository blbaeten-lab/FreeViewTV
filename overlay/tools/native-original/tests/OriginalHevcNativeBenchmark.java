package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevcNativeBenchmark{
 static volatile long blackhole;
 static final int[] SIZES={4,8,16,32};
 static int[][][] cases(){
  Random r=new Random(4364175L);int[][][] all=new int[4][128][];
  for(int j=0;j<4;j++){int n=SIZES[j]; for(int k=0;k<128;k++){int[] a=new int[n*n];for(int i=0;i<a.length;i++)if(k%2==0||r.nextInt(10)==0)a[i]=r.nextInt(4096)-2048;all[j][k]=a;}}
  return all;
 }
 static long time(int[][][] all,boolean nativeMode,int reps){
  if(nativeMode){if(!OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("native unavailable");}else OriginalHevcNativeMath.disable();
  long sum=0, start=System.nanoTime();
  try{for(int z=0;z<reps;z++)for(int j=0;j<4;j++)for(int k=0;k<128;k++){int[] a=OriginalHevcReconstruction.inverse(all[j][k],SIZES[j],8+(k%2)*2,false);sum+=a[(k+z)%a.length];}}
  finally{OriginalHevcNativeMath.disable();}
  long elapsed=System.nanoTime()-start;blackhole=sum;return elapsed;
 }
 public static void main(String[] args){
  int[][][] all=cases();
  for(int j=0;j<4;j++){int n=SIZES[j]; for(int k=0;k<128;k++){int d=8+(k%2)*2;int[] expected=OriginalHevcReconstruction.inverseJava(all[j][k],n,d,false);if(!OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("native unavailable");int[] actual=OriginalHevcReconstruction.inverse(all[j][k],n,d,false);OriginalHevcNativeMath.disable();if(!Arrays.equals(expected,actual))throw new AssertionError("native mismatch");}}
  time(all,false,20);time(all,true,20);
  long[] j=new long[7],n=new long[7];long expected=0;
  for(int i=0;i<7;i++){if(i%2==0){j[i]=time(all,false,40);expected=blackhole;n[i]=time(all,true,40);}else{n[i]=time(all,true,40);expected=blackhole;j[i]=time(all,false,40);}if(blackhole!=expected)throw new AssertionError("benchmark mismatch");}
  Arrays.sort(j);Arrays.sort(n);
  System.out.printf(Locale.ROOT,"Exact 512 mixed dense/sparse test blocks; median of 7 paired runs, 20,480 transforms per run: Java %.3f ms, original native %.3f ms, ratio %.3fx. Host-only microbenchmark; not playback speed.%n",j[3]/1e6,n[3]/1e6,(double)j[3]/n[3]);
 }
}
