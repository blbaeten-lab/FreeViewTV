package com.freeview.tv.proprietary;
import java.util.*;
public final class OriginalNativeAudioMediaProof{
 private static void equal(short[] a,short[] b){if(!Arrays.equals(a,b))throw new AssertionError("native PCM mismatch");}
 private static void reject(Runnable r){try{r.run();throw new AssertionError("malformed accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
  Random random=new Random(0x191);
  List<byte[]> packets=new ArrayList<>();List<short[]> outputs=new ArrayList<>();
  for(int i=0;i<128;i++){byte[] d=new byte[(i%41)*4];random.nextBytes(d);packets.add(d);outputs.add(OriginalAudioDecoder.pcm(d,32,false));}
  byte[] g=new byte[256];for(int i=0;i<g.length;i++)g[i]=(byte)i;
  short[] alaw=OriginalAudioDecoder.g711(g,true),mulaw=OriginalAudioDecoder.g711(g,false);
  byte[] ima=new byte[]{42,0,5,0,21,37,-81,127};
  short[] wav=OriginalAudioDecoder.imaWav(ima,1),acm=OriginalAudioDecoder.imaAcm(ima,1);
  byte[] ms={0,16,0,1,0,2,0,23};int[][] coeff={{256,0},null};short[] msExpected=OriginalAudioDecoder.msAdpcm(ms,1,coeff);
  if(!OriginalHevcNativeMath.enableForPrivateTest()||!OriginalHevcNativeMath.enableAudioForPrivateTest())throw new AssertionError("native audio unavailable");
  try{
   for(int i=0;i<packets.size();i++)equal(outputs.get(i),OriginalAudioDecoder.pcm(packets.get(i),32,false));
   equal(alaw,OriginalAudioDecoder.g711(g,true));equal(mulaw,OriginalAudioDecoder.g711(g,false));equal(wav,OriginalAudioDecoder.imaWav(ima,1));equal(acm,OriginalAudioDecoder.imaAcm(ima,1));equal(msExpected,OriginalAudioDecoder.msAdpcm(ms,1,coeff));
   reject(()->OriginalAudioDecoder.msAdpcm(new byte[]{1,16,0,1,0,2,0},1,coeff));
   reject(()->OriginalAudioDecoder.imaWav(new byte[]{0,0,89,0},1));
   reject(()->OriginalAudioDecoder.pcm(new byte[1],16,false));
   OriginalPacket4364R169Test.main(new String[0]);OriginalPacket4364R170Test.main(new String[0]);
   OriginalPacket4364R179Test.main(new String[0]);OriginalPacket4364R180Test.main(new String[0]);
   long calls=OriginalHevcNativeMath.audioCalls();if(calls<128+5)throw new AssertionError("native PCM not used");
   System.out.println("PASS R191: exact portable original PCM/G711/IMA/MS/float, actual finite packet, first/replay and 5.1 downmix; "+calls+" native calls. Full-depth 24/32-bit and valid-bit padding preserved in Java.");
  }finally{OriginalHevcNativeMath.disable();}
 }
}
