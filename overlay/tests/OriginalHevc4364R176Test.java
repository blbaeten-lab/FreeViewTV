package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R176Test{
 public static void main(String[] args){
  if(OriginalHevcNativeMath.active())throw new AssertionError("native default");
  if(args.length==0){System.out.println("PASS R176: original Java color conversion remains default; isolated native proof required.");return;}
  Random r=new Random(4364176L);long total=0;int cases=0;
  for(int depth:new int[]{8,10})for(boolean bt709:new boolean[]{false,true})for(int[] size:new int[][]{{1,1},{2,1},{1,2},{3,3},{17,19},{32,31},{64,64},{256,192},{1920,1080}}){
   int w=size[0],h=size[1],n=w*h,cs=((w+1)/2)*((h+1)/2),max=(1<<depth)-1;int[][] p={new int[n],new int[cs],new int[cs]};
   for(int[] a:p)for(int i=0;i<a.length;i++)a[i]=r.nextInt(max+1);
   int[][] keep=Arrays.stream(p).map(int[]::clone).toArray(int[][]::new);
   int[] expected=OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,bt709);
   if(!OriginalHevcNativeMath.enableForPrivateTest()||OriginalHevcNativeMath.colorActive()||!OriginalHevcNativeMath.enableColorForPrivateTest())throw new AssertionError("native selftest or color opt-in leakage");
   try{if(!Arrays.equals(expected,OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,bt709)))throw new AssertionError("native I420 differs");if(OriginalHevcNativeMath.colors()!=1)throw new AssertionError("native color invocation");if(!Arrays.deepEquals(keep,p))throw new AssertionError("source mutation");p[1][0]=max+1;try{OriginalVideoDecoder.i420IntPlanes(p,w,h,depth,bt709);throw new AssertionError("bad unsigned input");}catch(IllegalArgumentException ok){}}
   finally{OriginalHevcNativeMath.disable();}
   total+=n;cases++;
  }
  System.out.println("PASS R176: "+cases+" Java/native I420 cases, "+total+" exact ARGB pixels, odd and full-HD geometries, both depths/color matrices, source unchanged and invalid sample rejected.");
 }
}
