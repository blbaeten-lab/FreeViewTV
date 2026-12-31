package com.freeview.tv.proprietary;

import java.io.IOException;
/** Single-slice single-tile SAO syntax and post-reconstruction filtering.
 * Reads CTU merge flags in raster order and filters only after all pre-SAO
 * current-picture samples are available. Deblocking must already be disabled. */
final class OriginalHevcSaoPicture {
 private final int w,h,ctu,depth,cols,rows,mergeContext,typeContext;
 private final boolean luma,chroma;
 private final OriginalHevcContextBank bank;
 private final OriginalHevcSao.Params[][] grid;
 private int next,changed;
 OriginalHevcSaoPicture(int w,int h,int ctu,int depth,boolean luma,boolean chroma,OriginalHevcContextBank bank,int mergeContext,int typeContext){
  if(w<2||h<2||(w&1)!=0||(h&1)!=0||(long)w*h>2100000||(ctu!=16&&ctu!=32&&ctu!=64)||(depth!=8&&depth!=10)||!(luma||chroma)||bank==null)throw new IllegalArgumentException("SAO picture geometry");
  this.w=w;this.h=h;this.ctu=ctu;this.depth=depth;this.luma=luma;this.chroma=chroma;this.bank=bank;this.mergeContext=mergeContext;this.typeContext=typeContext;
  cols=(w+ctu-1)/ctu;rows=(h+ctu-1)/ctu;grid=new OriginalHevcSao.Params[cols*rows][];
 }
 void ctu(int x,int y)throws IOException{
  if(next>=grid.length||x!=(next%cols)*ctu||y!=(next/cols)*ctu)throw new IOException("SAO CTU raster order");
  OriginalHevcSao.Params[] left=next%cols==0?null:grid[next-1],above=next<cols?null:grid[next-cols];
  grid[next++]=OriginalHevcSao.ctu(new OriginalHevcSao.MergeBins(){
   public int merge()throws IOException{return bank.decision(mergeContext);}
   public int type()throws IOException{return bank.decision(typeContext);}
   public int bypass()throws IOException{return bank.bypass();}
  },depth,luma,chroma,left,above);
 }
 int[][] filter(int[][] picture){
  if(next!=grid.length||picture==null||picture.length!=3)throw new IllegalArgumentException("incomplete SAO picture");
  int[][] result=new int[3][];changed=0;
  for(int p=0;p<3;p++){
   int scale=p==0?1:2;OriginalHevcSao.Params[] params=new OriginalHevcSao.Params[grid.length];
   for(int i=0;i<grid.length;i++)params[i]=grid[i][p];
   result[p]=OriginalHevcSao.filterGrid(picture[p],w/scale,h/scale,depth,ctu/scale,params);
   for(int i=0;i<result[p].length;i++)if(result[p][i]!=picture[p][i])changed++;
  }
  return result;
 }
 int changed(){return changed;}
}
