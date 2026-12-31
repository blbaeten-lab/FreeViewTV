package com.freeview.tv.proprietary;

/** Experimental progressive 4:2:0 motion compensation, with 14-bit intermediate precision. */
public final class OriginalHevcMotion {
 private OriginalHevcMotion(){}
 private static final int[][] L={{0,0,0,64,0,0,0,0},{-1,4,-10,58,17,-5,1,0},{-1,4,-11,40,40,-11,4,-1},{0,1,-5,17,58,-10,4,-1}};
 private static final int[][] C={{0,64,0,0},{-2,58,10,-2},{-4,54,16,-2},{-6,46,28,-4},{-4,36,36,-4},{-4,28,46,-6},{-2,16,54,-4},{-2,10,58,-2}};
 public static final class Plane {
  private final int[] samples; private final int width,height,depth;
  public Plane(int[] samples,int width,int height,int depth){this(samples,width,height,depth,false);}
  private Plane(int[] samples,int width,int height,int depth,boolean sharedImmutable){
   if(width<1||height<1||(long)width*height>Integer.MAX_VALUE||samples==null||samples.length!=(long)width*height||(depth!=8&&depth!=10))throw new IllegalArgumentException("reference dimensions or depth");
   this.samples=sharedImmutable?samples:samples.clone();this.width=width;this.height=height;this.depth=depth;
   if(!sharedImmutable)for(int v:this.samples)if(v<0||v>=(1<<depth))throw new IllegalArgumentException("reference sample range");
  }
  // Only the display queue can supply its already validated private immutable snapshot.
  static Plane sharedValidatedSnapshot(int[] samples,int width,int height,int depth){return new Plane(samples,width,height,depth,true);}
  private int at(long x,long y){return samples[(int)Math.max(0,Math.min(height-1L,y))*width+(int)Math.max(0,Math.min(width-1L,x))];}
  private int horizontal(long x,long y,int[] coeff,int offset){int a=0;for(int i=0;i<coeff.length;i++)a+=coeff[i]*at(x+i-offset,y);return a;}
  // Numerator at scale 2^(20-depth). Fractional phase is constant
  // throughout a partition; separable two-axis filtering reuses a horizontal
  // intermediate row instead of recomputing it for every vertical tap.
  private int[] blockNumerators(int x,int y,int mvX,int mvY,int w,int h,boolean chroma){
   int scale=chroma?8:4,off=chroma?1:3;int[][] taps=chroma?C:L;
   long sx=(long)x+Math.floorDiv(mvX,scale),sy=(long)y+Math.floorDiv(mvY,scale);
   int fx=Math.floorMod(mvX,scale),fy=Math.floorMod(mvY,scale),shift=depth-8;
   int[] out=new int[w*h];
   if(fx==0&&fy==0){for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=at(sx+i,sy+j)<<(20-depth);return out;}
   if(fy==0){for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=(horizontal(sx+i,sy+j,taps[fx],off)>>shift)<<6;return out;}
   if(fx==0){int[] c=taps[fy];for(int j=0;j<h;j++)for(int i=0;i<w;i++){int v=0;for(int k=0;k<c.length;k++)v+=c[k]*at(sx+i,sy+j+k-off);out[j*w+i]=(v>>shift)<<6;}return out;}
   int[] hc=taps[fx],vc=taps[fy],rows=new int[w*(h+vc.length-1)];
   for(int j=0;j<h+vc.length-1;j++)for(int i=0;i<w;i++)rows[j*w+i]=horizontal(sx+i,sy+j-off,hc,off)>>shift;
   for(int j=0;j<h;j++)for(int i=0;i<w;i++){int v=0;for(int k=0;k<vc.length;k++)v+=vc[k]*rows[(j+k)*w+i];out[j*w+i]=v;}
   return out;
  }
  /** A private bounded halo tile maps each reference's signed integer motion
   * independently; edge extension is identical even at extreme coordinates.
   * No full-picture JNI copy or repeated scan is required. */
  private short[] nativeTile(int x,int y,int mx,int my,int w,int h,boolean chroma){
   int scale=chroma?8:4,off=chroma?1:3,halo=chroma?3:7,tw=w+halo,th=h+halo;
   long sx=(long)x+Math.floorDiv(mx,scale)-off,sy=(long)y+Math.floorDiv(my,scale)-off;
   short[] tile=new short[tw*th];boolean inside=sx>=0&&sy>=0&&sx+tw<=width&&sy+th<=height;
   for(int j=0;j<th;j++)for(int i=0;i<tw;i++)tile[j*tw+i]=(short)(inside?samples[((int)sy+j)*width+(int)sx+i]:at(sx+i,sy+j));
   return tile;
  }
  private int[] nativePredict(Plane other,int x,int y,int ax,int ay,int bx,int by,int w,int h,boolean chroma,int op,int denom,int wa,int oa,int wb,int ob){
   int scale=chroma?8:4,halo=chroma?3:7;
   short[] a=nativeTile(x,y,ax,ay,w,h,chroma),b=other==null?null:other.nativeTile(x,y,bx,by,w,h,chroma);
   return OriginalHevcNativeMath.motion(a,b,w+halo,h+halo,depth,w,h,chroma,Math.floorMod(ax,scale),Math.floorMod(ay,scale),Math.floorMod(bx,scale),Math.floorMod(by,scale),op,denom,wa,oa,wb,ob);
  }
  private static int clip(int x,int depth){return Math.max(0,Math.min((1<<depth)-1,x));}
  public int[] predict(int x,int y,int mvX,int mvY,int w,int h,boolean chroma){
   checkBlock(w,h);if(OriginalHevcNativeMath.motionActive())return nativePredict(null,x,y,mvX,mvY,0,0,w,h,chroma,0,0,0,0,0,0);int[] out=new int[w*h];int scale=chroma?8:4,shift=20-depth;
   // Exact integer motion requires no interpolation or rounding. Copy from
   // fully interior reference rows; use the existing edge extension otherwise.
   if(Math.floorMod(mvX,scale)==0&&Math.floorMod(mvY,scale)==0){
    long sx=(long)x+mvX/scale,sy=(long)y+mvY/scale;
    if(sx>=0&&sy>=0&&sx+w<=width&&sy+h<=height){
     for(int j=0;j<h;j++)System.arraycopy(samples,((int)sy+j)*width+(int)sx,out,j*w,w);
    }else for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=at(sx+i,sy+j);
    return out;
   }
   int fx=Math.floorMod(mvX,scale),fy=Math.floorMod(mvY,scale),off=chroma?1:3;int[][] taps=chroma?C:L;
   long sx=(long)x+Math.floorDiv(mvX,scale),sy=(long)y+Math.floorDiv(mvY,scale);
   // Single-axis uniprediction rounds directly from original sample precision.
   if(fy==0){for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=clip((horizontal(sx+i,sy+j,taps[fx],off)+32)>>6,depth);return out;}
   if(fx==0){int[] c=taps[fy];for(int j=0;j<h;j++)for(int i=0;i<w;i++){int v=0;for(int k=0;k<c.length;k++)v+=c[k]*at(sx+i,sy+j+k-off);out[j*w+i]=clip((v+32)>>6,depth);}return out;}
   int[] filtered=blockNumerators(x,y,mvX,mvY,w,h,chroma);for(int i=0;i<out.length;i++)out[i]=clip((filtered[i]+(1<<(shift-1)))>>shift,depth);return out;
  }
  public int[] bipredict(Plane other,int x,int y,int ax,int ay,int bx,int by,int w,int h,boolean chroma){
   if(other==null||other.depth!=depth)throw new IllegalArgumentException("reference depth mismatch");checkBlock(w,h);if(OriginalHevcNativeMath.motionActive())return nativePredict(other,x,y,ax,ay,bx,by,w,h,chroma,1,0,0,0,0,0);int[] out=new int[w*h];int scale=chroma?8:4,shift=15-depth;
   // Integer-position bi prediction reduces to rounded sample averaging.
   // Long coordinates preserve edge extension for extreme signed vectors.
   if(Math.floorMod(ax,scale)==0&&Math.floorMod(ay,scale)==0&&Math.floorMod(bx,scale)==0&&Math.floorMod(by,scale)==0){
    long sx=(long)x+ax/scale,sy=(long)y+ay/scale,tx=(long)x+bx/scale,ty=(long)y+by/scale;
    if(sx>=0&&sy>=0&&sx+w<=width&&sy+h<=height&&tx>=0&&ty>=0&&tx+w<=other.width&&ty+h<=other.height){
     for(int j=0;j<h;j++){int a=((int)sy+j)*width+(int)sx,b=((int)ty+j)*other.width+(int)tx;for(int i=0;i<w;i++)out[j*w+i]=(samples[a+i]+other.samples[b+i]+1)>>1;}
    }else for(int j=0;j<h;j++)for(int i=0;i<w;i++)out[j*w+i]=(at(sx+i,sy+j)+other.at(tx+i,ty+j)+1)>>1;
    return out;
   }
   int[] an=blockNumerators(x,y,ax,ay,w,h,chroma),bn=other.blockNumerators(x,y,bx,by,w,h,chroma);
   for(int i=0;i<out.length;i++)out[i]=clip(((an[i]>>6)+(bn[i]>>6)+(1<<(shift-1)))>>shift,depth);return out;
  }
  /** Weighted prediction from resolved slice weights and offsets (8/10-bit, 4:2:0).
   * Offsets are the final signed 8-bit-domain offsets, not coded chroma deltas. */
  public int[] weighted(Plane other,int x,int y,int ax,int ay,int bx,int by,int w,int h,boolean chroma,int denom,int weightA,int offsetA,int weightB,int offsetB){
   checkBlock(w,h);
   if(denom<0||denom>7||weightA<(1<<denom)-128||weightA>(1<<denom)+127||offsetA< -128||offsetA>127||other!=null&&(other.depth!=depth||other.width!=width||other.height!=height||weightB<(1<<denom)-128||weightB>(1<<denom)+127||offsetB< -128||offsetB>127))throw new IllegalArgumentException("weighted prediction parameters");
   if(OriginalHevcNativeMath.motionActive())return nativePredict(other,x,y,ax,ay,bx,by,w,h,chroma,2,denom,weightA,offsetA,weightB,offsetB);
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
   int[] an=blockNumerators(x,y,ax,ay,w,h,chroma),bn=other==null?null:other.blockNumerators(x,y,bx,by,w,h,chroma);
   for(int i=0;i<out.length;i++){
    long a=(an[i]>>6)*(long)weightA;
    long v=other==null?((a+round)>>shift)+oa:(a+(bn[i]>>6)*(long)weightB+(oa+ob+1)*round)>>shift;
    out[i]=(int)Math.max(0,Math.min((1<<depth)-1,v));
   }return out;
  }
  private static void checkBlock(int w,int h){if(w<1||h<1||w>64||h>64)throw new IllegalArgumentException("block size");}
 }
}
