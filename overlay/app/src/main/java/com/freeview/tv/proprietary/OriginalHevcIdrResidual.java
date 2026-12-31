package com.freeview.tv.proprietary;
import java.io.IOException;
/** Intra slice residual contexts, Main/Main10, diagonal scans with optional sign hiding.
 * Numeric initialization values are HEVC H.265 section 9.3 context-table data.
 * No external decoder is linked. */
final class OriginalHevcIdrResidual {
 private static final int X=5,Y=23,G=41,S=45,O=89,T=113;
 static int[] init(){return new int[]{184,184,63,94,141,
  110,110,124,125,140,153,125,127,140,109,111,143,127,111,79,108,123,63,
  110,110,124,125,140,153,125,127,140,109,111,143,127,111,79,108,123,63,
  91,171,134,141,
  111,111,125,110,110,94,124,108,124,107,125,141,179,153,125,107,125,141,179,153,125,107,125,141,179,153,125,140,139,182,182,152,136,152,136,153,136,139,111,136,139,111,141,111,
  140,92,137,138,140,152,138,139,153,74,149,92,139,107,122,152,140,179,166,182,140,227,122,197,
  138,153,136,167,152,152,154,154};}
 static int[] decode(OriginalHevcContextBank b,int n,boolean luma,boolean signHiding)throws IOException{return decode(b,n,luma,signHiding,0);}
 static int[] decode(OriginalHevcContextBank b,int n,boolean luma,boolean signHiding,int offset)throws IOException{return decode(b,n,luma,signHiding,offset,0);}
 static int[] decode(OriginalHevcContextBank b,int n,boolean luma,boolean signHiding,int offset,int scanIndex)throws IOException{
  int max=2*Integer.numberOfTrailingZeros(n)-1;
  int px=0,py=0;
  while(px<max&&b.decision(offset+X+OriginalHevcResidualContexts.lastPrefix(n,luma,px))==1)px++;
  while(py<max&&b.decision(offset+Y+OriginalHevcResidualContexts.lastPrefix(n,luma,py))==1)py++;
  int x=OriginalHevcCoefficientSyntax.lastCoordinate(n,px,b::bypass),y=OriginalHevcCoefficientSyntax.lastCoordinate(n,py,b::bypass);
  if(scanIndex==2){int tmp=x;x=y;y=tmp;}
  return OriginalHevcGroupedResidual.decode(n,x,y,luma,new OriginalHevcGroupedResidual.Syntax(){
   public int group(int gx,int gy,boolean r,boolean d)throws IOException{return b.decision(offset+G+OriginalHevcResidualContexts.group(luma,r,d));}
   public int significant(int i,boolean r,boolean d)throws IOException{return b.decision(offset+S+OriginalHevcResidualContexts.significant(n,luma,i,r,d,scanIndex));}
   public int greaterOne(int i,int set,int c)throws IOException{return b.decision(offset+O+OriginalHevcResidualContexts.greaterOne(luma,set,c));}
   public int greaterTwo(int i,int set)throws IOException{return b.decision(offset+T+OriginalHevcResidualContexts.greaterTwo(luma,set));}
   public int bypass()throws IOException{return b.bypass();}
  },signHiding,scanIndex);
 }
 static int deltaQp(OriginalHevcContextBank b,int previous,int depth)throws IOException{return deltaQp(b,previous,depth,119);}
 static int deltaQp(OriginalHevcContextBank b,int previous,int depth,int ctx)throws IOException{
  int mag=0;while(mag<5&&b.decision(ctx+(mag==0?0:1))==1)mag++;
  if(mag==5){int k=0;while(b.bypass()==1){if(k>=6)throw new IOException("QP delta prefix");mag+=1<<k++;}int suffix=0;for(int i=0;i<k;i++)suffix=2*suffix+b.bypass();mag+=suffix;}
  int off=6*(depth-8);if(mag>26+off/2)throw new IOException("QP delta range");
  int delta=mag!=0&&b.bypass()==1?-mag:mag;if(delta>25+off/2)throw new IOException("QP delta range");return Math.floorMod(previous+delta+off,52+off)-off;
 }
 static int chromaQp(int qp,int offset,int depth){int d=6*(depth-8),q=Math.max(-d,Math.min(57,qp+offset));if(q>=30&&q<=43)q=new int[]{29,30,31,32,33,33,34,34,35,35,36,36,37,37}[q-30];else if(q>43)q-=6;return q+d;}
}
