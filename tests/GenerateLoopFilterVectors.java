package com.freeview.tv.proprietary;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Unmodified original R175 Java oracle, integer-only deterministic resolved filter parameters. */
public final class GenerateLoopFilterVectors {
 static final Random RAND=new Random(4364175003L);
 static Constructor<OriginalHevcSao.Params> constructor;
 static Method luma,chroma;
 static OriginalHevcSao.Params param(int type,int pos,int[] offsets)throws Exception{
  return constructor.newInstance(OriginalHevcSao.Type.values()[type],pos,offsets);
 }
 static int[] offsets(int type,int limit,int k){
  int[] out=new int[4];if(type==0)return out;
  for(int i=0;i<4;i++){
   int v;
   switch(Math.floorMod(k+i,5)){case 0:v=0;break;case 1:v=limit;break;case 2:v=-limit;break;case 3:v=1;break;default:v=RAND.nextInt(limit*2+1)-limit;}
   out[i]=type==2?(i<2?1:-1)*Math.abs(v):v;
  }return out;
 }
 static int[] pixels(int w,int h,int d,int k){
  int[] a=new int[w*h];int max=(1<<d)-1;
  for(int y=0;y<h;y++)for(int x=0;x<w;x++){
   int v;
   switch(k%7){case 0:v=RAND.nextInt(max+1);break;case 1:v=((x+y)&1)==0?max:0;break;case 2:v=(x*13+y*17)&max;break;case 3:v=(x%5==0?0:max);break;case 4:v=(x*max/Math.max(1,w-1));break;case 5:v=max/2;break;default:v=(x*3+y*5+(x/4+y/4)%2*max/2)&max;}
   a[y*w+x]=v;
  }return a;
 }
 static int[] edgeSamples(int d,int k){
  int max=(1<<d)-1,scale=1<<(d-8),base=RAND.nextInt(Math.max(1,max-32*scale))+16*scale;int[] a=new int[32];
  for(int line=0;line<4;line++)for(int j=0;j<8;j++){
   int v;
   switch(k%9){
    case 0:v=base;break;
    case 1:v=base+(j>=4?scale:0);break;
    case 2:v=base+(j>=4?5*scale:0)+((j%3)-1)*scale;break;
    case 3:v=j<4?0:max;break;
    case 4:v=base+(j==1?9*scale:j>=4?2*scale:0)+line*scale;break;
    case 5:v=j%2==0?0:max;break;
    case 6:v=RAND.nextInt(max+1);break;
    case 7:v=max-((j+line)%6)*scale;break;
    default:v=((j+line)%5)*scale;
   }
   a[line*8+j]=Math.max(0,Math.min(max,v));
  }return a;
 }
 public static void main(String[] args)throws Exception{
  if(args.length!=1)throw new IllegalArgumentException("output path");
  constructor=OriginalHevcSao.Params.class.getDeclaredConstructor(OriginalHevcSao.Type.class,int.class,int[].class);constructor.setAccessible(true);
  luma=OriginalHevcDeblock.class.getDeclaredMethod("lumaEdge",int[].class,int.class,int.class,int.class,int.class,int.class,int.class);luma.setAccessible(true);
  chroma=OriginalHevcDeblock.class.getDeclaredMethod("chromaEdge",int[].class,int.class,int.class,int.class,int.class,int.class);chroma.setAccessible(true);
  Field bf=OriginalHevcDeblock.class.getDeclaredField("BETA"),tf=OriginalHevcDeblock.class.getDeclaredField("TC");bf.setAccessible(true);tf.setAccessible(true);
  int[] betas=(int[])bf.get(null),tcs=(int[])tf.get(null);
  int[] widths={1,1,9,2,17,64,65,127},heights={1,9,1,2,13,64,67,5};
  try(FilterFixture out=new FilterFixture(Path.of(args[0]))){
   for(int d:new int[]{8,10}){
    int limit=(1<<(d-5))-1,scale=1<<(d-8),max=(1<<d)-1;
    // Every standalone OFF/BAND position/EDGE direction, tiny and non-square/CTA-crossing geometries.
    for(int t=0;t<3;t++)for(int p=0;p<(t==0?1:t==1?32:4);p++)for(int k=0;k<8;k++){
     int w=widths[k],h=heights[k];int[] src=pixels(w,h,d,p+k);
     var q=param(t,p,offsets(t,limit,p*3+k));
     int[] expected=OriginalHevcSao.filter(src,w,h,d,q);
     out.sao(0,w,h,d,0,new OriginalHevcSao.Params[]{q},src,expected);
    }
    // Every grid block size with incomplete edge CTUs, mix of modes and cross-boundary source samples.
    for(int block:new int[]{4,8,16,32,64})for(int k=0;k<40;k++){
     int w=k%8==0?1:1+RAND.nextInt(block*2+7),h=k%8==1?1:1+RAND.nextInt(block*2+5);
     int cols=(w-1)/block+1,rows=(h-1)/block+1;
     var q=new OriginalHevcSao.Params[cols*rows];
     for(int i=0;i<q.length;i++){
      int t=k%10==0?0:1+RAND.nextInt(2);
      if(k%5==0&&i%2==0&&k%10!=0)t=0;
      q[i]=param(t,t==0?0:RAND.nextInt(t==1?32:4),offsets(t,limit,k+i));
     }
     int[] src=pixels(w,h,d,k),copy=src.clone();
     var owned=OriginalHevcSao.filterOwnedGrid(src,w,h,d,block,q);
     int[] expected=OriginalHevcSao.filterGrid(src,w,h,d,block,q);
     if(!Arrays.equals(src,copy)||!Arrays.equals(expected,owned.samples())||owned.changed()!=java.util.stream.IntStream.range(0,src.length).filter(i->src[i]!=expected[i]).count())throw new AssertionError("original owned/grid parity");
     out.sao(1,w,h,d,block,q,src,expected);
    }
    // All actual beta/tc threshold table entries, plus explicit varied strong/weak patterns.
    for(int i=0;i<betas.length;i++)for(int j=0;j<tcs.length;j++){
     int[] src=edgeSamples(d,i*31+j),expected=src.clone();
     luma.invoke(null,expected,4,1,8,betas[i]*scale,tcs[j]*scale,max);
     out.edge(2,d,betas[i]*scale,tcs[j]*scale,src,expected);
    }
    for(int k=0;k<81;k++){
     int beta=64*scale,tc=(k%3==0?1:k%3==1?6:24)*scale;
     int[] src=edgeSamples(d,k),expected=src.clone();luma.invoke(null,expected,4,1,8,beta,tc,max);out.edge(2,d,beta,tc,src,expected);
    }
    for(int tc:tcs)for(int k=0;k<9;k++){
     int[] src=edgeSamples(d,k),expected=src.clone();
     chroma.invoke(null,expected,4,1,8,tc*scale,max);out.edge(3,d,0,tc*scale,src,expected);
    }
   }
   System.out.println("PASS unchanged R175 SAO/deblock Java oracle: "+out.records+" records, "+out.samples+" samples (integer-only).");
  }
 }
}
