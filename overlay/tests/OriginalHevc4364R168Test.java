package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R168Test{
 static int[] reference(int[] src,int w,int h,int d,int block,OriginalHevcSao.Params[] grid){
  int[] out=src.clone(),dx={1,0,1,1},dy={0,1,1,-1};int cols=(w-1)/block+1,max=(1<<d)-1;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){var p=grid[y/block*cols+x/block];int i=y*w+x,v=src[i],o=0;int[] offsets=p.offsets();
   if(p.type==OriginalHevcSao.Type.BAND){int b=((v>>(d-5))-p.position)&31;if(b<4)o=offsets[b];}
   else if(p.type==OriginalHevcSao.Type.EDGE){int a=dx[p.position],b=dy[p.position];if(x-a>=0&&x-a<w&&x+a>=0&&x+a<w&&y-b>=0&&y-b<h&&y+b>=0&&y+b<h){int c=Integer.compare(v,src[(y-b)*w+x-a])+Integer.compare(v,src[(y+b)*w+x+a]);if(c!=0)o=offsets[c<0?c+2:c+1];}}
   out[i]=Math.max(0,Math.min(max,v+o));
  }return out;
 }
 public static void main(String[] args)throws Exception{
  var c=OriginalHevcSao.Params.class.getDeclaredConstructor(OriginalHevcSao.Type.class,int.class,int[].class);c.setAccessible(true);
  Random r=new Random(4364165L);long samples=0,changed=0;int pictures=0;
  for(int d:new int[]{8,10})for(int k=0;k<500;k++){int w=1+r.nextInt(99),h=1+r.nextInt(93),block=4<<r.nextInt(5),max=(1<<d)-1;
   int[] src=new int[w*h];for(int i=0;i<src.length;i++)src[i]=r.nextInt(max+1);var g=new OriginalHevcSao.Params[((w-1)/block+1)*((h-1)/block+1)];
   for(int i=0;i<g.length;i++){var type=OriginalHevcSao.Type.values()[r.nextInt(3)];int pos=r.nextInt(type==OriginalHevcSao.Type.EDGE?4:32),limit=(1<<(d-5))-1;int[] o=new int[4];for(int j=0;j<4;j++)o[j]=type==OriginalHevcSao.Type.EDGE?(j<2?1:-1)*r.nextInt(limit+1):r.nextInt(2*limit+1)-limit;g[i]=c.newInstance(type,pos,o);}
   int[] saved=src.clone(),old=reference(src,w,h,d,block,g);var result=OriginalHevcSao.filterOwnedGrid(src,w,h,d,block,g);int[] actual=result.samples();int expectedChanged=0;for(int i=0;i<src.length;i++)if(src[i]!=old[i])expectedChanged++;if(result.changed()!=expectedChanged||!Arrays.equals(src,saved))throw new AssertionError("change count or source mutation");
   if(!Arrays.equals(old,actual))throw new AssertionError("grid "+d+"/"+w+"/"+h+"/"+block);
   for(int i=0;i<src.length;i++)if(src[i]!=actual[i])changed++;samples+=src.length;pictures++;
   Arrays.fill(g,g[0]);old=reference(src,w,h,d,block,g);actual=OriginalHevcSao.filter(src,w,h,d,g[0]);if(!Arrays.equals(old,actual))throw new AssertionError("standalone");samples+=src.length;
  }
  for(int d:new int[]{8,10}){
   int[] src=new int[64];Arrays.fill(src,1<<(d-1));var off=c.newInstance(OriginalHevcSao.Type.OFF,0,new int[4]);var zero=c.newInstance(OriginalHevcSao.Type.BAND,31,new int[4]);
   var grid=new OriginalHevcSao.Params[]{off,zero,zero,off};var owned=OriginalHevcSao.filterOwnedGrid(src,8,8,d,4,grid);
   if(owned.samples()!=src||owned.changed()!=0||OriginalHevcSao.filterGrid(src,8,8,d,4,grid)==src)throw new AssertionError("owned/public identity");
  }
  if(changed<10000)throw new AssertionError("insufficient actual changed pixels");
  System.out.println("PASS R168: "+pictures+" deterministic mixed SAO grids plus standalone planes, "+samples+" exact scalar output samples, "+changed+" actually changed grid samples; Inline exact changed count, internal zero-offset plane reuse, public defensive copy.");
 }
}
