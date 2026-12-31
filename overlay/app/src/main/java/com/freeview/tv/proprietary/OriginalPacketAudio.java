package com.freeview.tv.proprietary;
/** Native integer and IEEE floating-point PCM packet decoding; FLAC remains independently decoded. */
public final class OriginalPacketAudio {
 private OriginalPacketAudio(){}
 public static boolean supports(MatroskaDemuxer.Track t){
  if(t==null)return false;
  if(t.codec.equals("A_FLAC"))return true;
  if(t.channels<1||t.channels>8||t.sampleRate<1)return false;
  if(t.codec.equals("A_PCM/FLOAT/IEEE"))return t.bitDepth==32||t.bitDepth==64;
  if(t.codec.equals("A_MS/ACM"))return g711Tag(t)!=0;
  if(t.codec.equals("A_PCM/INT/LIT")&&t.bitDepth==8)return true;
  return (t.codec.equals("A_PCM/INT/LIT")||t.codec.equals("A_PCM/INT/BIG"))&&(t.bitDepth==16||t.bitDepth==24||t.bitDepth==32);
 }
 /** Exact WAVEFORMATEX wrapper for the G.711 A-law and mu-law formats. */
 private static int g711Tag(MatroskaDemuxer.Track t){
  byte[] data=t.codecPrivate;if(data==null||data.length!=18||t.bitDepth!=8)return 0;
  java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
  int tag=b.getShort()&65535,ch=b.getShort()&65535;long rate=b.getInt()&0xffffffffL,bytes=b.getInt()&0xffffffffL;
  int align=b.getShort()&65535,bits=b.getShort()&65535,extra=b.getShort()&65535;
  if((tag!=6&&tag!=7)||ch!=t.channels||rate!=t.sampleRate||bytes!=rate*ch||align!=ch||bits!=8||extra!=0)return 0;
  return tag;
 }
 private static OriginalFlac.Audio pcm16(MatroskaDemuxer.Track t,short[] pcm){
  int[] out=new int[pcm.length];for(int i=0;i<out.length;i++)out[i]=pcm[i];
  return new OriginalFlac.Audio(t.sampleRate,t.channels,16,out);
 }
 public static OriginalFlac.Audio decode(MatroskaDemuxer.Track t,byte[] data){
  if(!supports(t)||data==null||data.length==0||data.length>4*1024*1024)throw new IllegalArgumentException("Unsupported audio packet");
  if(t.codec.equals("A_FLAC"))return OriginalFlac.decodeFrame(t.codecPrivate,data);
  if(t.codec.equals("A_MS/ACM")||t.codec.equals("A_PCM/INT/LIT")&&t.bitDepth==8){
   if(data.length%t.channels!=0)throw new IllegalArgumentException("Partial 8-bit audio frame");
   return pcm16(t,t.codec.equals("A_MS/ACM")?OriginalAudioDecoder.g711(data,g711Tag(t)==6):OriginalAudioDecoder.pcm(data,8,false));
  }
  if(t.codec.equals("A_PCM/FLOAT/IEEE")){
   int width=t.bitDepth/8;if(data.length%(width*t.channels)!=0)throw new IllegalArgumentException("Partial float PCM frame");
   java.nio.ByteBuffer buffer=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
   int[] samples=new int[data.length/width];
   for(int i=0;i<samples.length;i++){
    double v=width==4?buffer.getFloat():buffer.getDouble();
    if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite float PCM");
    samples[i]=(int)Math.max(-32768,Math.min(32767,Math.rint(v*32768.0)));
   }
   return new OriginalFlac.Audio(t.sampleRate,t.channels,16,samples);
  }
  int n=t.bitDepth/8;if(data.length%(n*t.channels)!=0)throw new IllegalArgumentException("Partial PCM frame");
  int[] samples=new int[data.length/n];boolean big=t.codec.equals("A_PCM/INT/BIG");
  for(int i=0;i<samples.length;i++){int v=0;for(int j=0;j<n;j++)v=(v<<8)|(data[i*n+(big?j:n-1-j)]&255);int shift=32-t.bitDepth;samples[i]=(v<<shift)>>shift;}
  return new OriginalFlac.Audio(t.sampleRate,t.channels,t.bitDepth,samples);
 }
}
