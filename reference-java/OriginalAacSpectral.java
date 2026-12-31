package com.freeview.tv.proprietary;

/** Experimental AAC spectral reconstruction primitives. Entropy codebooks and
 * sample-rate-specific band selection must be supplied by the caller. */
public final class OriginalAacSpectral {
 private OriginalAacSpectral() {}
 public static int[] pulses(int[] quantized, OriginalAacTools.Data data) {
  if(quantized==null||quantized.length!=1024||data==null)throw new IllegalArgumentException("AAC pulse geometry");
  int[] result=quantized.clone();
  for(int q:result)if(q < -8191||q>8191)throw new IllegalArgumentException("AAC coefficient range");
  for(OriginalAacTools.Pulse p:data.pulses()) {
   int i=p.position(),a=p.amplitude();if(i<0||i>=1024||a<0||a>15)throw new IllegalArgumentException("AAC pulse");
   int q=result[i];result[i]=q>0?q+a:q-a;
   if(Math.abs(result[i])>8191)throw new IllegalArgumentException("AAC pulse overflow");
  }
  return result;
 }
 public static double[] dequantize(int[] q,int[] offsets,int[] scales) {
  if(q==null||offsets==null||scales==null||(q.length!=128&&q.length!=1024)||offsets.length!=scales.length+1||offsets[0]!=0||offsets[offsets.length-1]>q.length)throw new IllegalArgumentException("AAC bands");
  double[] out=new double[q.length];
  for(int b=0;b<scales.length;b++) {if(offsets[b+1]<=offsets[b])throw new IllegalArgumentException("AAC band ordering");for(int i=offsets[b];i<offsets[b+1];i++)out[i]=OriginalAacSynthesis.inverseQuantize(q[i],scales[b]);}
  return out;
 }
 /** Convert signed TNS indices to LPC coefficients by reflection recursion. */
 public static double[] lpc(OriginalAacTools.Filter f) {
  if(f==null||f.resolution()<3||f.resolution()>4)throw new IllegalArgumentException("AAC TNS resolution");
  int[] indices=f.coefficients();if(indices.length>12)throw new IllegalArgumentException("AAC TNS order");
  double[] a=new double[indices.length];int half=1<<(f.resolution()-1);
  for(int m=0;m<indices.length;m++) {int v=indices[m];if(v< -half||v>=half)throw new IllegalArgumentException("AAC TNS index");double k=-Math.sin(Math.PI*v/(2.0*half+(v<0?1:-1)));double[] old=a.clone();for(int i=0;i<m;i++)a[i]=old[i]+k*old[m-1-i];a[m]=k;}
  return a;
 }
 /** All-pole synthesis over a caller-resolved TNS region, with fresh filter state. */
 public static double[] tns(double[] input,int start,int end,OriginalAacTools.Filter f) {
  if(input==null||input.length>1024||start<0||end<start||end>input.length)throw new IllegalArgumentException("AAC TNS region");
  double[] out=input.clone(),a=lpc(f);
  for(double v:out)if(!Double.isFinite(v))throw new IllegalArgumentException("AAC nonfinite spectrum");
  int step=f.reverse()?-1:1,first=f.reverse()?end-1:start;
  for(int n=0;n<end-start;n++){int i=first+n*step;double y=out[i];for(int j=0;j<Math.min(n,a.length);j++)y-=a[j]*out[i-(j+1)*step];if(!Double.isFinite(y)||Math.abs(y)>1e15)throw new IllegalArgumentException("AAC TNS overflow");out[i]=y;}
  return out;
 }
 /** Mid/side reconstruction for explicitly selected spectral lines. */
 public static double[][] midSide(double[] mid,double[] side,boolean[] mask) {
  if(mid==null||side==null||mask==null||mid.length!=side.length||mid.length!=mask.length||mid.length>1024)throw new IllegalArgumentException("AAC stereo geometry");
  double[] l=mid.clone(),r=side.clone();for(int i=0;i<l.length;i++){if(mask[i]){l[i]=mid[i]+side[i];r[i]=mid[i]-side[i];}if(!Double.isFinite(l[i])||!Double.isFinite(r[i]))throw new IllegalArgumentException("AAC stereo overflow");}return new double[][]{l,r};
 }
}
