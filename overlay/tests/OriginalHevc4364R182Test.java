package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R182Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args){
  Random rnd=new Random(4364182L);long checked=0;
  for(int depth:new int[]{8,10})for(int[] size:new int[][]{{16,16},{256,192},{1920,1080}}){
   int w=size[0],h=size[1],n=w*h;int[][] planes={new int[n],new int[n/4],new int[n/4]};
   for(int[] a:planes)for(int i=0;i<a.length;i++)a[i]=rnd.nextInt(1<<depth);
   var q=new OriginalHevcDisplayQueue(w,h,depth,0,6L*n);var refs=new OriginalHevcInterPicture(w,h,depth,2);
   int[][] invalid=Arrays.stream(planes).map(int[]::clone).toArray(int[][]::new);invalid[2][0]=1<<depth;
   try{q.commit(refs,0,OriginalHevcShortTermRps.empty(),true,true,invalid);throw new AssertionError("invalid snapshot accepted");}catch(IllegalArgumentException ok){}
   check(refs.referencePocs().isEmpty()&&q.pending()==0,"atomic invalid commit");
   var frame=q.commit(refs,0,OriginalHevcShortTermRps.empty(),true,true,planes).get(0);int[][] truth=frame.planes();
   for(int[] a:planes)Arrays.fill(a,0);var defensive=frame.planes();defensive[0][0]^=1;
   refs.begin();for(int plane=0;plane<3;plane++){int pw=plane==0?w:w/2,ph=plane==0?h:h/2;for(int y=0;y<ph;y+=64)for(int x=0;x<pw;x+=64)refs.block(plane,x,y,Math.min(64,pw-x),Math.min(64,ph-y),0,0,0,null,0,0,null);}
   check(Arrays.deepEquals(truth,refs.finish())&&Arrays.deepEquals(truth,frame.planes()),"decoded/reference snapshots exact and isolated");
   checked+=n+n/2;
   var wrongQ=new OriginalHevcDisplayQueue(16,16,depth,0,16*16*6);var wrong=wrongQ.offer(1,new int[][]{new int[256],new int[64],new int[64]}).get(0);
   try{refs.commitSharedSnapshot(2,OriginalHevcShortTermRps.empty(),wrong);throw new AssertionError("wrong POC accepted");}catch(IllegalArgumentException ok){}
  }
  System.out.println("PASS R182: "+checked+" exact owned display/reference samples, public clone isolation, shape/range atomicity and frame-typed reference authorization. Avoids revalidating the already verified immutable snapshot.");
 }
}
