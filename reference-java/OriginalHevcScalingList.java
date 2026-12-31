package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
/** Bounded Main/Main10 4:2:0 scaling-list syntax and raster quantization weights. */
final class OriginalHevcScalingList {
 interface Reader{int bit()throws IOException;int ue(int max)throws IOException;int se(int min,int max)throws IOException;}
 private static final int[] DEFAULT_INTRA={
  16,16,16,16,17,18,21,24,16,16,16,16,17,19,22,25,
  16,16,17,18,20,22,25,29,16,16,18,21,24,27,31,36,
  17,17,20,24,30,35,41,47,18,19,22,27,35,44,54,65,
  21,22,25,31,41,54,70,88,24,25,29,36,47,65,88,115};
 private static final int[] DEFAULT_INTER={
  16,16,16,16,17,18,20,24,16,16,16,17,18,20,24,25,
  16,16,17,18,20,24,25,28,16,17,18,20,24,25,28,33,
  17,18,20,24,25,28,33,41,18,20,24,25,28,33,41,54,
  20,24,25,28,33,41,54,71,24,25,28,33,41,54,71,91};

 private final int[][][] values=new int[4][6][];
 private final int[][] dc=new int[4][6];private int explicitMatrices,predictedCopies,defaultMatrices;
 private static final OriginalHevcScalingList DEFAULTS=new OriginalHevcScalingList();
 private OriginalHevcScalingList(){
  for(int size=0;size<4;size++)for(int m=0;m<6;m++){
   values[size][m]=size==0?new int[16]:(m<3?DEFAULT_INTRA:DEFAULT_INTER).clone();
   if(size==0)Arrays.fill(values[size][m],16);dc[size][m]=16;
  }
 }
 static OriginalHevcScalingList defaults(){return DEFAULTS;}
 static OriginalHevcScalingList read(Reader b)throws IOException{
  var result=new OriginalHevcScalingList();
  for(int size=0;size<4;size++){int side=size==0?4:8,step=size==3?3:1;
   for(int m=0;m<6;m+=step){
    if(b.bit()==0){int delta=b.ue(m/step);if(delta!=0){result.predictedCopies++;int ref=m-delta*step;result.values[size][m]=result.values[size][ref].clone();result.dc[size][m]=result.dc[size][ref];}else result.defaultMatrices++;}
    else{result.explicitMatrices++;int next=8;if(size>=2){next=b.se(-7,247)+8;result.dc[size][m]=next;}
     for(int sum=0;sum<2*side-1;sum++)for(int x=Math.max(0,sum-side+1);x<=Math.min(side-1,sum);x++){
      next=Math.floorMod(next+b.se(-128,127),256);int y=sum-x;result.values[size][m][y*side+x]=next;
     }
    }
   }
  }
  return result;
 }
 int explicitMatrices(){return explicitMatrices;}int predictedCopies(){return predictedCopies;}int defaultMatrices(){return defaultMatrices;}
 int weight(int n,int plane,boolean intra,int pos){
  int size=Integer.numberOfTrailingZeros(n)-2,m=plane+(intra?0:3);
  if(size<0||size>3||plane<0||plane>2||size==3&&plane!=0||pos<0||pos>=n*n)throw new IllegalArgumentException("scaling list coordinate");
  if(size>=2&&pos==0)return dc[size][m];
  if(size==0)return values[size][m][pos];
  int expand=size-1;return values[size][m][((pos/n)>>expand)*8+((pos%n)>>expand)];
 }
}
