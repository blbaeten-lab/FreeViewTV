package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R178Test{
 public static void main(String[] args){
  Random rnd=new Random(4364178L);long samples=0,avoided=0;int cases=0;
  for(int d:new int[]{8,10})for(int[] g:new int[][]{{16,16,2,4,12,10},{256,192,4,6,248,180},{1920,1088,0,0,1920,1080},{1920,1088,8,4,1900,1080}}){
   int sw=g[0],sh=g[1],x=g[2],y=g[3],w=g[4],h=g[5],n=sw*sh,max=(1<<d)-1;int[][] raw={new int[n],new int[n/4],new int[n/4]};
   for(int[] plane:raw)for(int i=0;i<plane.length;i++)plane[i]=rnd.nextInt(max+1);
   var frame=new OriginalHevcDisplayQueue(sw,sh,d,0,6L*n).offer(0,raw).get(0);
   for(boolean bt:new boolean[]{false,true}){
    var expected=frame.cropped(x,y,w,h).displayArgb(bt);var actual=frame.displayArgbCropped(x,y,w,h,bt);
    if(actual.width!=w||actual.height!=h||!Arrays.equals(expected.argb,actual.argb))throw new AssertionError("strided crop differs");
    actual.argb[0]^=1;if(!Arrays.deepEquals(raw,frame.planes()))throw new AssertionError("source changed");
    samples+=(long)w*h;avoided+=6L*w*h;cases++;
   }
   try{frame.displayArgbCropped(1,0,w,h,false);throw new AssertionError("odd crop");}catch(IllegalArgumentException ok){}
   raw[0][y*sw+x]=-1;try{OriginalVideoDecoder.i420CropArgb(raw,sw,sh,x,y,w,h,d,false);throw new AssertionError("bad cropped sample");}catch(IllegalArgumentException ok){}
  }
  System.out.println("PASS R178: "+cases+" strided conformance windows, "+samples+" exact independently packed ARGB pixels; "+avoided+" bytes avoided cropped-plane allocation, invalid geometry/samples rejected.");
 }
}
