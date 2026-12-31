package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R181Test{
 static void reject(Runnable r){try{r.run();throw new AssertionError("incomplete accepted");}catch(IllegalStateException expected){}}
 static void check(int[] a,int v){for(int x:a)if(x!=v)throw new AssertionError("stale or wrong sample "+x+" vs "+v);}
 public static void main(String[] args){
  int values=0;
  for(int depth:new int[]{8,10}){
   int high=(1<<depth)-1,mid=1<<(depth-1);
   OriginalHevcInterPicture p=new OriginalHevcInterPicture(8,8,depth,2);
   int[][] old={new int[64],new int[16],new int[16]};for(int[] a:old)Arrays.fill(a,high);
   p.store(0,old);for(int plane=0;plane<3;plane++){int n=plane==0?8:4;p.block(plane,0,0,n,n,0,0,0,null,0,0,null);}
   int[][] previous=p.finish();for(int[] a:previous)check(a,high);
   for(int run=0;run<10;run++){
    p.begin();reject(p::finish);
    for(int plane=0;plane<3;plane++){int size=plane==0?8:4;for(int y=0;y<size;y+=4)for(int x=0;x<size;x+=4)p.intraBlock(plane,x,y,4,new int[16],0,1);}
    int[][] now=p.finish();for(int[] a:now){check(a,mid);values+=a.length;}
    for(int[] a:previous)check(a,high);
   }
   p.reset();reject(p::finish);if(!p.referencePocs().isEmpty())throw new AssertionError("references retained");
   OriginalHevcIntraPicture raw=new OriginalHevcIntraPicture(8,8,depth);
   raw.reconstruct(0,0,4,new int[16],0,1,true,false);raw.reset();reject(raw::picture);
   int[][] refs=raw.references(4,4,4);for(int[] a:refs)check(a,mid);
   for(int y=0;y<8;y+=4)for(int x=0;x<8;x+=4)raw.reconstruct(x,y,4,new int[16],0,1,true,false);
   check(raw.picture(),mid);values+=64;
  }
  System.out.println("PASS R181: "+values+" exact reused-picture samples, prior frame isolation, reset/finish guards and fresh intra references. Avoids writing 6 bytes per coded pixel each complete picture reset.");
 }
}
