package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R145Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int[][] data(int w,int h,int d){int[][] p={new int[w*h],new int[w*h/4],new int[w*h/4]};for(int k=0;k<3;k++)for(int i=0;i<p[k].length;i++)p[k][i]=(i*13+k*7)&((1<<d)-1);return p;}
 static int[][] copy(int[][] a){return new int[][]{a[0].clone(),a[1].clone(),a[2].clone()};}
 static void exact(int[][] a,int[][] b){for(int i=0;i<3;i++)check(Arrays.equals(a[i],b[i]),"exact immutable plane "+i);}
 static int[][] fromRef(OriginalHevcInterPicture p,int poc,int w,int h){
  p.begin();for(int k=0;k<3;k++){int a=k==0?w:w/2,b=k==0?h:h/2;for(int y=0;y<b;y+=16)for(int x=0;x<a;x+=16)p.block(k,x,y,Math.min(16,a-x),Math.min(16,b-y),poc,0,0,null,0,0,null);}return p.finish();
 }
 public static void main(String[] args){
  int samples=0;
  for(int d:new int[]{8,10})for(int reorder:new int[]{0,1,2}){
   int w=64,h=32;var p=new OriginalHevcInterPicture(w,h,d,3);var q=new OriginalHevcDisplayQueue(w,h,d,reorder,6L*w*h*(reorder+1));int[][] caller=data(w,h,d),expected=copy(caller);
   var first=q.commit(p,0,OriginalHevcShortTermRps.empty(),true,true,caller);
   // Mutating caller after commit cannot affect either immutable reader.
   for(int[] plane:caller)Arrays.fill(plane,0);exact(fromRef(p,0,w,h),expected);
   var frames=first.isEmpty()?q.finish():first;check(frames.size()==1,"one exact frame output");var f=frames.get(0);exact(f.planes(),expected);int[][] external=f.planes();for(int[] plane:external)Arrays.fill(plane,1);exact(f.planes(),expected);exact(fromRef(p,0,w,h),expected);
   var crop=f.cropped(2,2,60,28);check(crop.width==60&&crop.height==28,"cropped readback");for(int[] plane:crop.planes())Arrays.fill(plane,2);exact(f.planes(),expected);exact(fromRef(p,0,w,h),expected);
   // Public reference-only commit still clones own caller storage.
   var other=new OriginalHevcInterPicture(w,h,d,3);int[][] own=data(w,h,d);other.commit(0,OriginalHevcShortTermRps.empty(),true,own);for(int[] plane:own)Arrays.fill(plane,0);exact(fromRef(other,0,w,h),expected);
   // Failed shared commit cannot alter prior reference or queued output.
   var p2=new OriginalHevcInterPicture(w,h,d,3);var q2=new OriginalHevcDisplayQueue(w,h,d,1,12L*w*h);q2.commit(p2,0,OriginalHevcShortTermRps.empty(),true,true,data(w,h,d));
   int[][] bad=data(w,h,d);bad[2][0]=1<<d;
   try{q2.commit(p2,1,OriginalHevcShortTermRps.empty(),true,true,bad);throw new AssertionError("invalid sample accepted");}catch(IllegalArgumentException ok){}
   check(p2.referencePocs().equals(Set.of(0))&&q2.pending()==1,"atomic failure");exact(q2.finish().get(0).planes(),expected);exact(fromRef(p2,0,w,h),expected);samples+=expected[0].length*3/2*9;
  }
  System.out.println("PASS R145: "+samples+" exact immutable reference/display samples across depths and reorder, caller/readback/crop isolation and atomic failure. Shared owned surfaces eliminate a duplicate plane copy.");
 }
}
