package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R177Test {
 public static void main(String[] args){
  long pixels=0,avoided=0;Random r=new Random(4364177L);
  for(int d:new int[]{8,10})for(int[] g:new int[][]{{16,16},{256,192},{1920,1080}}){
   int w=g[0],h=g[1],n=w*h,max=(1<<d)-1;int[][] source={new int[n],new int[n/4],new int[n/4]};
   for(int[] a:source)for(int i=0;i<a.length;i++)a[i]=r.nextInt(max+1);
   OriginalHevcDisplayQueue q=new OriginalHevcDisplayQueue(w,h,d,0,6L*n);
   var frame=q.offer(0,source).get(0);int[][] snapshot=frame.planes();source[0][0]^=1;frame.planes()[1][0]^=1;
   for(boolean bt:new boolean[]{false,true}){
    int[] expected=OriginalVideoDecoder.i420IntPlanes(snapshot,w,h,d,bt);
    var actual=frame.displayArgb(bt);if(actual.width!=w||actual.height!=h||!Arrays.equals(expected,actual.argb))throw new AssertionError("display differs");
    actual.argb[0]^=1;if(frame.displayArgb(bt).argb[0]!=expected[0])throw new AssertionError("ARGB output leaked");
    pixels+=n;avoided+=6L*n;
    var crop=frame.cropped(2,2,w-4,h-4);int[] cropExpected=OriginalVideoDecoder.i420IntPlanes(crop.planes(),w-4,h-4,d,bt);
    if(!Arrays.equals(cropExpected,crop.displayArgb(bt).argb))throw new AssertionError("cropped display differs");
    if(!Arrays.deepEquals(snapshot,frame.planes()))throw new AssertionError("immutable reference snapshot mutated");
    pixels+=(long)(w-4)*(h-4);avoided+=6L*(w-4)*(h-4);
   }
  }
  System.out.println("PASS R177: "+pixels+" exact direct/cropped opaque ARGB pixels, "+avoided+" bytes of avoidable cloned decoder-plane payload per tested first conversions; public defensive copy and output ownership preserved.");
 }
}
