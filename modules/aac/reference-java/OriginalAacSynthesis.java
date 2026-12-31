package com.freeview.tv.proprietary;

/** Experimental AAC-LC spectral reconstruction and filterbank. Inputs are already
 * entropy-decoded, dequantized spectral coefficients; no AAC bitstream decoding.
 * One instance per channel. Sine and KBD windows, 1024/128 sample geometry only. */
public final class OriginalAacSynthesis {
 public enum Sequence { ONLY_LONG, LONG_START, EIGHT_SHORT, LONG_STOP }
 public enum Shape { SINE, KBD }
 private static final int N=1024,S=128,P=448;
 private static final double[][] LONG={sine(N),kbd(N,4)}, SHORT={sine(S),kbd(S,6)};
 private final double[] overlap=new double[N];
 private Sequence previous=Sequence.ONLY_LONG;
 private Shape previousShape=Shape.SINE;
 void copyFrom(OriginalAacSynthesis source){System.arraycopy(source.overlap,0,overlap,0,N);previous=source.previous;previousShape=source.previousShape;}
 public void reset(){java.util.Arrays.fill(overlap,0);previous=Sequence.ONLY_LONG;previousShape=Shape.SINE;}
 private static double[] sine(int n){double[] w=new double[n];for(int i=0;i<n;i++)w[i]=Math.sin(Math.PI*(i+.5)/(2*n));return w;}
 private static double i0(double x){double sum=1,t=1;for(int k=1;k<=40;k++){t*=x*x/(4.0*k*k);sum+=t;if(t<sum*1e-16)break;}return sum;}
 private static double[] kbd(int n,double alpha){double[] w=new double[n];double sum=0;for(int i=0;i<=n;i++){double r=2.0*i/n-1;sum+=i0(Math.PI*alpha*Math.sqrt(Math.max(0,1-r*r)));if(i<n)w[i]=sum;}for(int i=0;i<n;i++)w[i]=Math.sqrt(w[i]/sum);return w;}
 public static double inverseQuantize(int coefficient,int scaleFactor){
  if(coefficient < -8191||coefficient>8191||scaleFactor<0||scaleFactor>255)throw new IllegalArgumentException("AAC spectral range");
  return Math.copySign(Math.pow(Math.abs(coefficient),4.0/3.0)*Math.pow(2,(scaleFactor-100)/4.0),coefficient);
 }
 /** O(N log N) inverse MDCT, expressed as real bins of an 8N DFT.
  * Odd spectral indices encode the half-bin offsets of the AAC transform. */
 private static final FftPlan LONG_PLAN=new FftPlan(8*N),SHORT_PLAN=new FftPlan(8*S);
 private static final class FftPlan {
  final int size;final int[] reverse;final double[] cos,sin;
  FftPlan(int size){this.size=size;reverse=new int[size];cos=new double[size/2];sin=new double[size/2];int bits=Integer.numberOfTrailingZeros(size);for(int i=0;i<size;i++)reverse[i]=Integer.reverse(i) >>> (32-bits);for(int i=0;i<size/2;i++){double a=2*Math.PI*i/size;cos[i]=Math.cos(a);sin[i]=Math.sin(a);}}
  double[] transform(double[] a,int offset,int n){double[] re=new double[size],im=new double[size];for(int k=0;k<n;k++)re[reverse[2*k+1]]=a[offset+k];
   for(int len=2;len<=size;len*=2){int half=len/2,step=size/len;for(int base=0;base<size;base+=len)for(int j=0;j<half;j++){int u=base+j,v=u+half,w=j*step;double r=re[v]*cos[w]-im[v]*sin[w],i=re[v]*sin[w]+im[v]*cos[w];re[v]=re[u]-r;im[v]=im[u]-i;re[u]+=r;im[u]+=i;}}
   double[] out=new double[2*n];for(int t=0;t<out.length;t++)out[t]=re[2*t+1+n]*2/n;return out;
  }
 }
 static double[] imdct(double[] a,int offset,int n){
  if(a==null||(n!=N&&n!=S)||offset<0||offset>a.length-n)throw new IllegalArgumentException("AAC transform geometry");
  boolean nonzero=false;for(int k=0;k<n;k++)if(a[offset+k]!=0){nonzero=true;break;}
  if(!nonzero)return new double[2*n];return (n==N?LONG_PLAN:SHORT_PLAN).transform(a,offset,n);
 }
 private static boolean legal(Sequence a,Sequence b){return switch(a){case ONLY_LONG,LONG_STOP -> b==Sequence.ONLY_LONG||b==Sequence.LONG_START;case LONG_START,EIGHT_SHORT -> b==Sequence.EIGHT_SHORT||(a==Sequence.EIGHT_SHORT&&b==Sequence.LONG_STOP);};}
 /** Returns 1024 normalized synthesis samples. Rejects invalid input before changing state. */
 public double[] synthesize(double[] spectral,Sequence seq,Shape shape){
  if(spectral==null||spectral.length!=N||seq==null||shape==null||!legal(previous,seq))throw new IllegalArgumentException("AAC filterbank geometry or sequence");
  for(double v:spectral)if(!Double.isFinite(v)||Math.abs(v)>1e15)throw new IllegalArgumentException("AAC spectral value");
  double[] frame=new double[2*N];double[] lp=LONG[previousShape.ordinal()],lc=LONG[shape.ordinal()],sp=SHORT[previousShape.ordinal()],sc=SHORT[shape.ordinal()];
  if(seq==Sequence.EIGHT_SHORT){for(int b=0;b<8;b++){double[] x=imdct(spectral,b*S,S);int start=P+b*S;double[] left=b==0?sp:sc;for(int i=0;i<S;i++){frame[start+i]+=x[i]*left[i];frame[start+S+i]+=x[S+i]*sc[S-1-i];}}}
  else {double[] x=imdct(spectral,0,N);for(int i=0;i<N;i++){
    double left=seq==Sequence.LONG_STOP?(i<P?0:i<P+S?sp[i-P]:1):lp[i];
    double right=seq==Sequence.LONG_START?(i<P?1:i<P+S?sc[S-1-(i-P)]:0):lc[N-1-i];
    frame[i]=x[i]*left;frame[N+i]=x[N+i]*right;
  }}
  double[] result=new double[N];for(int i=0;i<N;i++){result[i]=frame[i]+overlap[i];overlap[i]=frame[N+i];}previous=seq;previousShape=shape;return result;
 }
}
