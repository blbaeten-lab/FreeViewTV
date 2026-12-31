package com.freeview.tv.proprietary;
/** Experimental perceptual noise substitution, normalized per spectral band. */
final class OriginalAacNoise {
 private OriginalAacNoise(){}
 /** Copyable implementation of Java Random's specified 48-bit next() sequence.
  * The decoder uses only nextDouble(); no Gaussian cache is carried. */
 static final class StateRandom extends java.util.Random {
  private static final long serialVersionUID=1L;
  private static final long MULT=0x5DEECE66DL,MASK=(1L<<48)-1;
  private long state;
  StateRandom(long seed){super(seed);}
  @Override public synchronized void setSeed(long seed){super.setSeed(seed);state=(seed^MULT)&MASK;}
  @Override protected synchronized int next(int bits){state=(state*MULT+11)&MASK;return (int)(state >>> (48-bits));}
  synchronized void copyFrom(StateRandom source){state=source.state;}
 }
 static void fill(double[] out,int start,int end,int scale,java.util.Random random){
  if(out==null||start<0||end<=start||end>out.length||scale< -100||scale>155||random==null)throw new IllegalArgumentException("AAC noise geometry");
  double energy=0;
  for(int i=start;i<end;i++){double v=2*random.nextDouble()-1;out[i]=v;energy+=v*v;}
  if(energy==0){out[start]=1;energy=1;}
  double factor=Math.pow(2,(scale-100)/4.0)/Math.sqrt(energy);
  for(int i=start;i<end;i++)out[i]*=factor;
 }
}
