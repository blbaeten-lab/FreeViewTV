package com.freeview.tv.proprietary;
/** Explicit known-layout 5.1 to stereo fallback for a two-channel sink.
 * FLAC and explicit WAVE speaker mask 0x3f order: FL, FR, FC, LFE, BL, BR. Q15 weights normalize
 * each output channel, so even correlated full-scale inputs do not clip. */
final class OriginalFlacStereoDownmix{
 private OriginalFlacStereoDownmix(){}
 static final int FRONT=32768,SURROUND=23170,LFE=8192,DENOM=FRONT+2*SURROUND+LFE;
 static short[] mix51(OriginalFlac.Audio a){
  if(a==null||a.channels!=6||a.bits<4||a.bits>32||a.samples.length%6!=0)throw new IllegalArgumentException("Known 5.1 layout");
  short[] input=a.pcm16(),out=new short[input.length/3];
  for(int i=0,j=0;i<input.length;i+=6,j+=2){
   long shared=(long)SURROUND*input[i+2]+(long)LFE*input[i+3];
   out[j]=sample((long)FRONT*input[i]+(long)SURROUND*input[i+4]+shared);
   out[j+1]=sample((long)FRONT*input[i+1]+(long)SURROUND*input[i+5]+shared);
  }
  return out;
 }
 private static short sample(long sum){long v=(sum>=0?sum+DENOM/2:sum-DENOM/2)/DENOM;return(short)Math.max(-32768,Math.min(32767,v));}
}
