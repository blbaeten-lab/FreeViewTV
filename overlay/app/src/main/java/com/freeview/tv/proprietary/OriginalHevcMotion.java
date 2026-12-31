package com.freeview.tv.proprietary;

/** Experimental progressive 4:2:0 motion compensation, with 14-bit intermediate precision. */
public final class OriginalHevcMotion {
 private OriginalHevcMotion(){}
 private static final int[][] L={{0,0,0,64,0,0,0,0},{-1,4,-10,58,17,-5,1,0},{-1,4,-11,40,40,-11,4,-1},{0,1,-5,17,58,-10,4,-1}};
 private static final int[][] C={{0,64,0,0},{-2,58,10,-2},{-4,54,16,-2},{-6,46,28,-4},{-4,36,36,-4},{-4,28,46,-6},{-2,16,54,-4},{-2,10,58,-2}};
 public static final class Plane {
  private final int[] samples; private final int width,height,depth;
  public Plane(int[] samples,int width,int height,int depth){
   if(width<1||height<1||(long)width*height>Integer.MAX_VALUE||samples==null||samples.length!=(long)width*height||(depth!=8&&depth!=10))throw new IllegalArgumentException("reference dimensions or depth");
   this.samples=samples.clone();this.width=width;this.height=height;this.depth=depth;
   for(int v:this.samples)if(v<0||v>=(1<<depth))throw new IllegalArgumentException("reference sample range");
  }
  private int at(long x,long y){return samples[(int)Math.max(0,Math.min(height-1L,y))*width+(int)Math.max(0,Math.min(width-1L,x))];}
  private int horizontal(long x,long y,int[] coeff,int offset){int a=0;for(int i=0;i<coeff.length;i++)a+=coeff[i]*at(x+i-offset,y);return a;}
  // Return a numerator at scale 2^(20-depth). Retain the second-stage low bits for uniprediction rounding.
  private int numerator(long qx,long qy,boolean chroma){
   int scale=chroma?8:4,off=chroma?1:3;int[][] taps=chroma?C:L;
   long x=Math.floorDiv(qx,scale),y=Math.floorDiv(qy,scale);int fx=Math.floorMod(qx,scale),fy=Math.floorMod(qy,scale);
   int shift=depth-8;
   if(fx==0&&fy==0)return at(x,y)<<(20-depth);
   if(fy==0)return (horizontal(x,y,taps[fx],off)>>shift)<<6;
   if(fx==0){int s=0;for(int j=0;j<taps[fy].length;j++)s+=taps[fy][j]*at(x,y+j-off);return (s>>shift)<<6;}
   int s=0;for(int j=0;j<taps[fy].length;j++)s+=taps[fy][j]*(horizontal(x,y+j-off,taps[fx],off)>>shift);return s;
  }
  private static int clip(int x,int depth){return Math.max(0,Math.min((1<<depth)-1,x));}
  public int[] predict(int x,int y,int mvX,int mvY,int w,int h,boolean chroma){
   checkBlock(w,h);int[] out=new int[w*h];int scale=chroma?8:4,shift=20-depth;
   // Exact integer motion requires no interpolation or rounding. Copy from
   // fully interior reference rows; use the existing edge extension otherwise.
   if(Math.floorMod(mvX,scale)==0&&Math.floorMod(mvY,scale)==0){
    long sx=(long)x+mvX/scale,sy=(long)y+mvY/scale;
    if(sx>=0&&sy>=0&&sx+w<=width&&sy+h<=height){
     for(int j=0;j<h;j++)System.arraycopy(samples,((int)sy+j)*width+(int)sx,out,j*w,w);
    }else for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=at(sx+i,sy+j);
    return out;
   }
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){
    long qx=((long)x+i)*scale+mvX,qy=((long)y+j)*scale+mvY;
    // Single-axis filters round directly from the original sample precision.
    int fx=Math.floorMod(qx,scale),fy=Math.floorMod(qy,scale),off=chroma?1:3;int[][] taps=chroma?C:L;
    if(fy==0&&fx!=0)out[j*w+i]=clip((horizontal(Math.floorDiv(qx,scale),Math.floorDiv(qy,scale),taps[fx],off)+32)>>6,depth);
    else if(fx==0&&fy!=0){int s=0;for(int k=0;k<taps[fy].length;k++)s+=taps[fy][k]*at(Math.floorDiv(qx,scale),Math.floorDiv(qy,scale)+k-off);out[j*w+i]=clip((s+32)>>6,depth);}
    else out[j*w+i]=clip((numerator(qx,qy,chroma)+(1<<(shift-1)))>>shift,depth);
   }return out;
  }
  public int[] bipredict(Plane other,int x,int y,int ax,int ay,int bx,int by,int w,int h,boolean chroma){
   if(other==null||other.depth!=depth)throw new IllegalArgumentException("reference depth mismatch");checkBlock(w,h);int[] out=new int[w*h];int scale=chroma?8:4,shift=15-depth;
   // Integer-position bi prediction reduces to rounded sample averaging.
   // Long coordinates preserve edge extension for extreme signed vectors.
   if(Math.floorMod(ax,scale)==0&&Math.floorMod(ay,scale)==0&&Math.floorMod(bx,scale)==0&&Math.floorMod(by,scale)==0){
    long sx=(long)x+ax/scale,sy=(long)y+ay/scale,tx=(long)x+bx/scale,ty=(long)y+by/scale;
    if(sx>=0&&sy>=0&&sx+w<=width&&sy+h<=height&&tx>=0&&ty>=0&&tx+w<=other.width&&ty+h<=other.height){
     for(int j=0;j<h;j++){int a=((int)sy+j)*width+(int)sx,b=((int)ty+j)*other.width+(int)tx;for(int i=0;i<w;i++)out[j*w+i]=(samples[a+i]+other.samples[b+i]+1)>>1;}
    }else for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=(at(sx+i,sy+j)+other.at(tx+i,ty+j)+1)>>1;
    return out;
   }
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){long qx=((long)x+i)*scale,qy=((long)y+j)*scale;int a=numerator(qx+ax,qy+ay,chroma)>>6,b=other.numerator(qx+bx,qy+by,chroma)>>6;out[j*w+i]=clip((a+b+(1<<(shift-1)))>>shift,depth);}return out;
  }
  /** Weighted prediction from resolved slice weights and offsets (8/10-bit, 4:2:0).
   * Offsets are the final signed 8-bit-domain offsets, not coded chroma deltas. */
  public int[] weighted(Plane other,int x,int y,int ax,int ay,int bx,int by,int w,int h,boolean chroma,int denom,int weightA,int offsetA,int weightB,int offsetB){
   checkBlock(w,h);
   if(denom<0||denom>7||weightA<(1<<denom)-128||weightA>(1<<denom)+127||offsetA< -128||offsetA>127||other!=null&&(other.depth!=depth||other.width!=width||other.height!=height||weightB<(1<<denom)-128||weightB>(1<<denom)+127||offsetB< -128||offsetB>127))throw new IllegalArgumentException("weighted prediction parameters");
   int[] out=new int[w*h];int scale=chroma?8:4,shift=14-depth+denom+(other==null?0:1);
   long oa=(long)offsetA<<(depth-8),ob=(long)offsetB<<(depth-8),round=1L<<(shift-1);
   // Integer-weighted motion uses the exact same intermediate scaling, but
   // avoids per-sample fractional phase calculations and tap dispatch.
   if(Math.floorMod(ax,scale)==0&&Math.floorMod(ay,scale)==0&&(other==null||Math.floorMod(bx,scale)==0&&Math.floorMod(by,scale)==0)){
    long sx=(long)x+ax/scale,sy=(long)y+ay/scale,tx=(long)x+bx/scale,ty=(long)y+by/scale;
    int precision=14-depth;
    boolean inside=sx>=0&&sy>=0&&sx+w<=width&&sy+h<=height&&(other==null||tx>=0&&ty>=0&&tx+w<=other.width&&ty+h<=other.height);
    for(int j=0;j<h;j++)for(int i=0;i<w;i++){
     int sa=inside?samples[((int)sy+j)*width+(int)sx+i]:at(sx+i,sy+j);
     long a=((long)sa<<precision)*weightA,v;
     if(other==null)v=((a+round)>>shift)+oa;
     else {int sb=inside?other.samples[((int)ty+j)*other.width+(int)tx+i]:other.at(tx+i,ty+j);v=(a+((long)sb<<precision)*weightB+(oa+ob+1)*round)>>shift;}
     out[j*w+i]=(int)Math.max(0,Math.min((1<<depth)-1,v));
    }return out;
   }
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){
    long qx=((long)x+i)*scale,qy=((long)y+j)*scale;
    long a=(numerator(qx+ax,qy+ay,chroma)>>6)*(long)weightA;
    long v=other==null?((a+round)>>shift)+oa:(a+(other.numerator(qx+bx,qy+by,chroma)>>6)*(long)weightB+(oa+ob+1)*round)>>shift;
    out[j*w+i]=(int)Math.max(0,Math.min((1<<depth)-1,v));
   }return out;
  }
  private static void checkBlock(int w,int h){if(w<1||h<1||w>64||h>64)throw new IllegalArgumentException("block size");}
 }
}
