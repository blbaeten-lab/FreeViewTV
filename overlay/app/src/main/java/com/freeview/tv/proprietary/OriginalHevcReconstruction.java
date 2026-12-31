package com.freeview.tv.proprietary;
/** HEVC Main/Main10 block primitives. Inputs are already dequantized coefficients and
 * prepared reference samples; no slice parsing, smoothing, or in-loop filtering. */
public final class OriginalHevcReconstruction {
 private OriginalHevcReconstruction(){}
 private static final int[][] T4={{64,64,64,64},{83,36,-36,-83},{64,-64,-64,64},{36,-83,83,-36}};
 private static final int[][] T8={{64,64,64,64,64,64,64,64},{89,75,50,18,-18,-50,-75,-89},{83,36,-36,-83,-83,-36,36,83},{75,-18,-89,-50,50,89,18,-75},{64,-64,-64,64,64,-64,-64,64},{50,-89,18,75,-75,-18,89,-50},{36,-83,83,-36,-36,83,-83,36},{18,-50,75,-89,89,-75,50,-18}};
 // Integer HEVC transform cosine samples at multiples of pi/64.
 private static final int[] COS={90,90,90,90,89,88,87,85,83,82,80,78,75,73,70,67,64,61,57,54,50,46,43,38,36,31,25,22,18,13,9,4,0};
 private static int[][] matrix(int n){int[][] t=new int[n][n];for(int k=0;k<n;k++)for(int x=0;x<n;x++){if(k==0){t[k][x]=64;continue;}int a=(k*(2*x+1)*(32/n))%128;if(a>64)a=128-a;t[k][x]=a<=32?COS[a]:-COS[64-a];}return t;}
 private static final int[][] T16=matrix(16),T32=matrix(32);
 // H.265 default quantization matrix values; 4x4 is flat, 16/32
 // use the normative 8x8 expansion and a separately inferred DC of 16.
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
 public static int[] dequantize(int[] levels,int n,int depth,int qp){return dequantize(levels,n,depth,qp,false,false);}
 static int[] dequantize(int[] levels,int n,int depth,int qp,boolean defaultScaling,boolean intra){
  check(n,depth);if(levels==null||levels.length!=n*n||qp<0||qp>51+6*(depth-8))throw new IllegalArgumentException("HEVC quantization");
  int[] out=new int[n*n];int[] scales={40,45,51,57,64,72};int shift=depth+Integer.numberOfTrailingZeros(n)-5;long factor=(long)scales[qp%6]*(1L<<(qp/6));
  int[] matrix=intra?DEFAULT_INTRA:DEFAULT_INTER;int expand=Integer.numberOfTrailingZeros(n)-3;
  for(int i=0;i<out.length;i++){if(levels[i]<-32768||levels[i]>32767)throw new IllegalArgumentException("level range");int weight=16;if(defaultScaling&&n>=8&&i!=0)weight=matrix[((i/n)>>expand)*8+((i%n)>>expand)];out[i]=rounded(levels[i]*factor*weight,shift);}
  return out;
 }
 /** Reconstruct one already entropy-decoded intra transform block, with prepared references. */
 public static int[] reconstruct(int[] levels,int[] top,int[] left,int n,int depth,int qp,int mode,boolean dst){return add(predict(top,left,n,depth,mode),inverse(dequantize(levels,n,depth,qp),n,depth,dst),n,depth);}
 private static final int[][] DST={{29,55,74,84},{74,74,0,-74},{84,-29,-74,55},{55,-84,74,-29}};
 private static void check(int n,int depth){if((n!=4&&n!=8&&n!=16&&n!=32)||(depth!=8&&depth!=10))throw new IllegalArgumentException("HEVC block format");}
 private static int clip(long x,int lo,int hi){return (int)Math.max(lo,Math.min(hi,x));}
 private static int rounded(long x,int shift){return clip((x+(1L<<(shift-1)))>>shift,-32768,32767);}
 /** Main/Main10 4x4 transform-skip residual: q-scaled coefficient samples
  * converted to spatial residuals with the normative transform shift. */
 public static int[] inverseSkip4(int[] coeff,int depth){
  check(4,depth);if(coeff==null||coeff.length!=16)throw new IllegalArgumentException("transform skip block");
  int shift=13-depth;int[] out=new int[16];
  for(int i=0;i<16;i++){int v=coeff[i];if(v< -32768||v>32767)throw new IllegalArgumentException("coefficient range");out[i]=(v+(1<<(shift-1)))>>shift;}
  return out;
 }
 /** Exact two-pass integer inverse with coefficient-sparse accumulation.
  * At n<=32, even every term at the signed coefficient limit is below
  * 32*90*32768, so the unrounded accumulation is safe in a signed int.
  * Each stage rounds and clips at precisely the same boundary as before. */
 public static int[] inverse(int[] coeff,int n,int depth,boolean dst){
  check(n,depth);if(dst&&n!=4||coeff==null||coeff.length!=n*n)throw new IllegalArgumentException("HEVC transform");
  int[][] t=dst?DST:n==4?T4:n==8?T8:n==16?T16:T32;int nonzero=0;for(int v:coeff){if(v< -32768||v>32767)throw new IllegalArgumentException("coefficient range");if(v!=0)nonzero++;}
  int[] out=new int[n*n];if(nonzero==0)return out;
  if(!dst&&nonzero==1&&coeff[0]!=0){int dc=rounded(64L*coeff[0],7);java.util.Arrays.fill(out,rounded(64L*dc,20-depth));return out;}
  // Transposed intermediate keeps each output vector contiguous. Reuse
  // the output array itself as the second-stage accumulator.
  int[] tmp=new int[n*n];
  for(int k=0;k<n;k++){int[] basis=t[k];int row=k*n;for(int x=0;x<n;x++){int v=coeff[row+x];if(v==0)continue;int at=x*n;for(int y=0;y<n;y++)tmp[at+y]+=basis[y]*v;}}
  for(int i=0;i<tmp.length;i++)tmp[i]=rounded(tmp[i],7);
  for(int k=0;k<n;k++){int[] basis=t[k];int at=k*n;for(int y=0;y<n;y++){int v=tmp[at+y];if(v==0)continue;int row=y*n;for(int x=0;x<n;x++)out[row+x]+=basis[x]*v;}}
  for(int i=0;i<out.length;i++)out[i]=rounded(out[i],20-depth);return out;
 }

 /** References index 0 is top-left, indices 1..2N are neighboring samples. */
 public static int[] predict(int[] top,int[] left,int n,int depth,int mode){check(n,depth);if(top==null||left==null||top.length!=2*n+1||left.length!=2*n+1||top[0]!=left[0]||mode<0||mode>34)throw new IllegalArgumentException("HEVC references/mode");int max=(1<<depth)-1;for(int[] a:new int[][]{top,left})for(int v:a)if(v<0||v>max)throw new IllegalArgumentException("reference range");int[] out=new int[n*n];if(mode==0){for(int y=0;y<n;y++)for(int x=0;x<n;x++)out[y*n+x]=((n-1-x)*left[y+1]+(x+1)*top[n+1]+(n-1-y)*top[x+1]+(y+1)*left[n+1]+n)/(2*n);return out;}if(mode==1){int sum=n;for(int i=1;i<=n;i++)sum+=top[i]+left[i];java.util.Arrays.fill(out,sum/(2*n));return out;}
  int[] angles={0,2,5,9,13,17,21,26,32},inv={0,4096,1638,910,630,482,390,315,256};boolean vertical=mode>=18;int delta=vertical?mode-26:10-mode,abs=Math.abs(delta),angle=Integer.signum(delta)*angles[abs];int[] main=vertical?top:left,side=vertical?left:top,ref=new int[3*n+1];System.arraycopy(main,0,ref,n,main.length);if(angle<0){int acc=128;for(int k=-1;k>((n*angle)>>5);k--){acc+=inv[abs];ref[n+k]=side[acc>>8];}}
  for(int y=0;y<n;y++)for(int x=0;x<n;x++){int d=((vertical?y:x)+1)*angle,i=n+(vertical?x:y)+1+(d>>5),f=d&31;out[y*n+x]=f==0?ref[i]:((32-f)*ref[i]+f*ref[i+1]+16)>>5;}return out;
 }
 public static int[] add(int[] prediction,int[] residual,int n,int depth){check(n,depth);if(prediction==null||residual==null||prediction.length!=n*n||residual.length!=n*n)throw new IllegalArgumentException("HEVC block length");int max=(1<<depth)-1;int[] out=new int[n*n];for(int i=0;i<out.length;i++){if(prediction[i]<0||prediction[i]>max)throw new IllegalArgumentException("prediction range");out[i]=clip((long)prediction[i]+residual[i],0,max);}return out;}
 public static OriginalAvcCabacCore.Context context(int init,int qp){if(init<0||init>255)throw new IllegalArgumentException("HEVC init value");return OriginalAvcCabacCore.Context.initialize((init>>>4)*5-45,((init&15)<<3)-16,qp);}
}
