package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R166Test{
 public static void main(String[] args)throws Exception{
  int[] residual={1,2,3,4},weights={0,1,0,0,0};
  var normal=new OriginalHevcInterSequence.Block(0,0,0,2,2,0,0,0,-1,0,0,residual,weights);
  residual[0]=99;weights[1]=99;
  if(normal.residual[0]!=1||normal.weights[1]!=1)throw new AssertionError("public defensive copy");
  var owned=new int[]{1,2,3,4};var ownedWeights=new int[]{0,1,0,0,0};
  var internal=OriginalHevcInterSequence.Block.decoded(0,0,0,2,2,0,0,0,-1,0,0,owned,ownedWeights);
  if(internal.residual!=owned||internal.weights==ownedWeights)throw new AssertionError("internal residual only ownership");
  var seq=new OriginalHevcInterSequence(16,16,8,2,0,1536);
  int[][] seed={new int[256],new int[64],new int[64]};for(int[] p:seed)Arrays.fill(p,100);
  seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,seed);
  var blocks=new ArrayList<OriginalHevcInterSequence.Block>();var arrays=new ArrayList<int[]>();
  for(int plane=0;plane<3;plane++){int n=plane==0?16:8;int[] a=new int[n*n];for(int i=0;i<a.length;i++)a[i]=(i%11)-5;arrays.add(a);blocks.add(OriginalHevcInterSequence.Block.decoded(plane,0,0,n,n,0,0,0,-1,0,0,a,null));}
  String syntax="010111";int[] at={0};var rps=OriginalHevcShortTermRps.read(()->syntax.charAt(at[0]++)-'0',List.of(),false);var frames=seq.inter(1,rps,true,true,1,null,0,null,blocks);if(frames.size()!=1)throw new AssertionError("reference output");
  long checked=0;for(int p=0;p<3;p++){int[] a=arrays.get(p),out=frames.get(0).planes()[p];for(int i=0;i<a.length;i++){int v=(i%11)-5;if(a[i]!=v||out[i]!=100+v)throw new AssertionError("ownership reconstruction");checked++;}}
  System.out.println("PASS R166: caller-owned arrays still defensive; actual internal decoded residual arrays transferred read-only, "+checked+" exact reconstructed samples, no residual mutation.");
 }
}
