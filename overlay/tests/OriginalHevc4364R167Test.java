package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalHevc4364R167Test{
static final class Baseline {
 private final int width,height,depth; private int strongFiltered,strongChanged; private final int[] pixels; private final boolean[] ready;
 public Baseline(int width,int height,int depth){
  if(width<1||height<1||(long)width*height>16777216||(depth!=8&&depth!=10))throw new IllegalArgumentException("plane format");
  this.width=width;this.height=height;this.depth=depth;pixels=new int[width*height];ready=new boolean[pixels.length];
 }
 /** Current-picture shared plane for intra CUs following already reconstructed inter CUs. */
 Baseline(int width,int height,int depth,int[] pixels,boolean[] ready){
  if(width<1||height<1||(long)width*height>16777216||(depth!=8&&depth!=10)||pixels==null||ready==null||pixels.length!=(long)width*height||ready.length!=pixels.length)throw new IllegalArgumentException("shared plane format");
  this.width=width;this.height=height;this.depth=depth;this.pixels=pixels;this.ready=ready;
 }
 private int sample(int x,int y){return x<0||y<0||x>=width||y>=height||!ready[y*width+x]?-1:pixels[y*width+x];}
 private void bounds(int x,int y,int n){if((n!=4&&n!=8&&n!=16&&n!=32)||x<0||y<0||x>width-n||y>height-n)throw new IllegalArgumentException("block bounds");}
 /** Reference order runs from bottom-left through top-left to top-right. Missing entries are substituted from the nearest preceding available entry, or the first available entry. */
 public int[][] references(int x,int y,int n){bounds(x,y,n);int[] ring=new int[4*n+1];for(int i=0;i<2*n;i++)ring[i]=sample(x-1,y+2*n-1-i);ring[2*n]=sample(x-1,y-1);for(int i=1;i<=2*n;i++)ring[2*n+i]=sample(x+i-1,y-1);
  int first=0;while(first<ring.length&&ring[first]<0)first++;if(first==ring.length)Arrays.fill(ring,1<<(depth-1));else{Arrays.fill(ring,0,first,ring[first]);for(int i=first+1;i<ring.length;i++)if(ring[i]<0)ring[i]=ring[i-1];}
  int[] top=new int[2*n+1],left=top.clone();for(int i=0;i<=2*n;i++){top[i]=ring[2*n+i];left[i]=ring[2*n-i];}return new int[][]{top,left};
 }
 /** No constrained-intra, tile/slice availability, or loop filters here. */
 public void reconstruct(int x,int y,int n,int[] coeff,int qp,int mode,boolean luma,boolean dst){
  reconstruct(x,y,n,coeff,qp,mode,luma,dst,false);
 }
 public int strongFiltered(){return strongFiltered;}
 public int strongChanged(){return strongChanged;}
 public void reconstruct(int x,int y,int n,int[] coeff,int qp,int mode,boolean luma,boolean dst,boolean strongEnabled){reconstruct(x,y,n,coeff,qp,mode,luma,dst,strongEnabled,false);}
 void reconstruct(int x,int y,int n,int[] coeff,int qp,int mode,boolean luma,boolean dst,boolean strongEnabled,boolean transformSkip){reconstruct(x,y,n,coeff,qp,mode,luma,dst,strongEnabled,transformSkip,null,luma?0:1);}
 void reconstruct(int x,int y,int n,int[] coeff,int qp,int mode,boolean luma,boolean dst,boolean strongEnabled,boolean transformSkip,OriginalHevcScalingList scalingList,int plane){
  if(transformSkip&&n!=4)throw new IllegalArgumentException("transform skip geometry");
  bounds(x,y,n);for(int j=0;j<n;j++)for(int i=0;i<n;i++)if(ready[(y+j)*width+x+i])throw new IllegalStateException("overlapping block");
  int[][] r=references(x,y,n);int[] top=r[0],left=r[1];
  // HEVC luma reference filtering, including optional SPS strong smoothing for 32x32.
  int distance=Math.min(Math.abs(mode-10),Math.abs(mode-26));int threshold=n==8?7:n==16?1:n==32?0:99;
  if(luma&&mode!=1&&distance>threshold){int[] t=top.clone(),l=left.clone();
   if(strongEnabled&&n==32&&Math.abs(top[0]+top[64]-2*top[32])<(1<<(depth-5))&&Math.abs(left[0]+left[64]-2*left[32])<(1<<(depth-5))){
    for(int i=1;i<64;i++){t[i]=((64-i)*top[0]+i*top[64]+32)>>6;l[i]=((64-i)*left[0]+i*left[64]+32)>>6;if(t[i]!=((top[i-1]+2*top[i]+top[i+1]+2)>>2))strongChanged++;if(l[i]!=((left[i-1]+2*left[i]+left[i+1]+2)>>2))strongChanged++;}strongFiltered++;
   }else{t[0]=l[0]=(left[1]+2*top[0]+top[1]+2)>>2;for(int i=1;i<2*n;i++){t[i]=(top[i-1]+2*top[i]+top[i+1]+2)>>2;l[i]=(left[i-1]+2*left[i]+left[i+1]+2)>>2;}}top=t;left=l;}
  int[] pred=OriginalHevcReconstruction.predict(top,left,n,depth,mode);
  if(luma&&n<32){int max=(1<<depth)-1;if(mode==1){pred[0]=(top[1]+2*pred[0]+left[1]+2)>>2;for(int i=1;i<n;i++){pred[i]=(top[i+1]+3*pred[i]+2)>>2;pred[i*n]=(left[i+1]+3*pred[i*n]+2)>>2;}}else if(mode==26){for(int j=0;j<n;j++)pred[j*n]=Math.max(0,Math.min(max,top[1]+((left[j+1]-top[0])>>1)));}else if(mode==10){for(int i=0;i<n;i++)pred[i]=Math.max(0,Math.min(max,left[1]+((top[i+1]-top[0])>>1)));}}
  int[] scaled=OriginalHevcReconstruction.dequantize(coeff,n,depth,qp,scalingList,plane,true);int[] residual=transformSkip?OriginalHevcReconstruction.inverseSkip4(scaled,depth):OriginalHevcReconstruction.inverse(scaled,n,depth,dst);int[] block=OriginalHevcReconstruction.add(pred,residual,n,depth);
  for(int j=0;j<n;j++){System.arraycopy(block,j*n,pixels,(y+j)*width+x,n);Arrays.fill(ready,(y+j)*width+x,(y+j)*width+x+n,true);}
 }
 public int[] picture(){for(boolean b:ready)if(!b)throw new IllegalStateException("incomplete plane");return pixels.clone();}
 public void reset(){Arrays.fill(pixels,0);Arrays.fill(ready,false);}
}

 public static void main(String[] args){
  Random r=new Random(4364167L);long samples=0;int cases=0;
  for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32})for(int mode=0;mode<=34;mode++)for(boolean luma:new boolean[]{false,true}){
   int w=64,h=64,x=16,y=16;int[] seed=new int[w*h];boolean[] ready=new boolean[seed.length];Arrays.fill(ready,true);
   for(int i=0;i<seed.length;i++)seed[i]=r.nextInt(1<<d);for(int row=y;row<y+n;row++)Arrays.fill(ready,row*w+x,row*w+x+n,false);
   int[] a=seed.clone(),b=seed.clone();boolean[] ar=ready.clone(),br=ready.clone();
   var old=new Baseline(w,h,d,a,ar);var opt=new OriginalHevcIntraPicture(w,h,d,b,br);
   int[] zero=new int[n*n];int qp=r.nextInt(52+6*(d-8));boolean skip=n==4&&mode%2==0,dst=n==4&&luma;
   old.reconstruct(x,y,n,zero,qp,mode,luma,dst,true,skip);opt.reconstruct(x,y,n,zero,qp,mode,luma,dst,true,skip);
   if(!Arrays.equals(a,b)||!Arrays.equals(ar,br)||opt.zeroResidualFastPaths()!=1)throw new AssertionError("exact zero residual "+d+"/"+n+"/"+mode);
   samples+=n*n;cases++;
  }
  var q=new OriginalHevcIntraPicture(16,16,8);
  try{q.reconstruct(0,0,8,new int[64],20,1,true,true);throw new AssertionError("invalid DST");}catch(IllegalArgumentException expected){}
  try{q.reconstruct(0,0,8,new int[64],52,1,true,false);throw new AssertionError("invalid QP");}catch(IllegalArgumentException expected){}
  q.reconstruct(0,0,8,new int[64],25,1,true,false);q.reset();if(q.zeroResidualFastPaths()!=0)throw new AssertionError("reset");
  System.out.println("PASS R167: "+cases+" independent baseline zero-residual intra blocks, "+samples+" exact Main/Main10 samples across every mode and TU size, preserved bounds and reset.");
 }
}
