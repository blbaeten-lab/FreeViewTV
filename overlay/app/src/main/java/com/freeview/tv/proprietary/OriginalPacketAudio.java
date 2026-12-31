package com.freeview.tv.proprietary;
/** Native integer and IEEE floating-point PCM packet decoding; FLAC remains independently decoded. */
public final class OriginalPacketAudio {
 private OriginalPacketAudio(){}
 public static boolean supports(MatroskaDemuxer.Track t){
  if(t==null)return false;
  if(t.codec.equals("A_FLAC"))return true;
  if(t.channels<1||t.channels>8||t.sampleRate<1)return false;
  if(t.codec.equals("A_PCM/FLOAT/IEEE"))return t.bitDepth==32||t.bitDepth==64;
  if(t.codec.equals("A_MS/ACM"))return acm(t)!=null;
  if(t.codec.equals("A_PCM/INT/LIT")&&t.bitDepth==8)return true;
  return (t.codec.equals("A_PCM/INT/LIT")||t.codec.equals("A_PCM/INT/BIG"))&&(t.bitDepth==16||t.bitDepth==24||t.bitDepth==32);
 }
 private record Acm(int tag,int align,int frames,int[][] coeff,int validBits){}
 /** Strict WAVEFORMATEX wrapper: PCM, IEEE float, G.711 and IMA/MS ADPCM. */
 private static Acm acm(MatroskaDemuxer.Track t){
  byte[] data=t.codecPrivate;if(data==null||data.length<18||data.length>1046)return null;
  java.nio.ByteBuffer b=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
  int tag=b.getShort()&65535,ch=b.getShort()&65535;long rate=b.getInt()&0xffffffffL,bytes=b.getInt()&0xffffffffL;
  int align=b.getShort()&65535,bits=b.getShort()&65535,extra=b.getShort()&65535;
  if(ch!=t.channels||rate!=t.sampleRate||bits!=t.bitDepth||data.length!=18+extra||align<1||bytes<1)return null;
  int valid=bits;
  if(tag==65534){
   // WAVEFORMATEXTENSIBLE: no ambiguous padding, masks or subformats.
   if(extra!=22||(ch!=1&&ch!=2&&ch!=6))return null;
   valid=b.getShort()&65535;if(valid<8||valid>bits)return null;
   long mask=b.getInt()&0xffffffffL;
   if(mask!=(ch==1?4:ch==2?3:63))return null;
   long subtype=b.getInt()&0xffffffffL;
   if((subtype!=1&&subtype!=3)||b.getShort()!=0||b.getShort()!=16)return null;
   byte[] tail=new byte[8];b.get(tail);
   if(!java.util.Arrays.equals(tail,new byte[]{(byte)128,0,0,(byte)170,0,56,(byte)155,113}))return null;
   tag=(int)subtype;if(tag==3&&valid!=bits)return null;
  }else if((tag==1||tag==3)&&extra!=0)return null;
  if(tag==1||tag==3){
   if(ch<1||ch>2&&(ch!=6||extra!=22)||(tag==1?bits!=8&&bits!=16&&bits!=24&&bits!=32:bits!=32&&bits!=64))return null;
   return align==ch*(bits/8)&&bytes==rate*align?new Acm(tag,align,1,null,valid):null;
  }
  if(tag==6||tag==7)return bits==8&&align==ch&&extra==0&&bytes==rate*ch?new Acm(tag,align,1,null,valid):null;
  if((tag!=17&&tag!=2)||bits!=4||ch<1||ch>2||bytes>rate*ch*8||extra<2)return null;
  int frames=b.getShort()&65535;
  if(tag==17){return extra==2&&align>=4*ch&&(align-4*ch)%(4*ch)==0&&frames==1+(align-4*ch)*2/ch?new Acm(tag,align,frames,null,valid):null;}
  if(extra<4||align<7*ch||frames!=2+(align-7*ch)*2/ch)return null;
  int count=b.getShort()&65535;if(count<1||count>256||extra!=4+4*count)return null;
  int[][] coeff=new int[count][2];for(int i=0;i<count;i++){coeff[i][0]=b.getShort();coeff[i][1]=b.getShort();}
  return new Acm(tag,align,frames,coeff,valid);
 }
 /** Six channels are meaningful only with the FLAC order or verified explicit 0x3f WAVE speaker mask. */
 static boolean knownSurround51(MatroskaDemuxer.Track t){
  if(t==null||t.channels!=6)return false;
  if(t.codec.equals("A_FLAC"))return true;
  if(!t.codec.equals("A_MS/ACM")||t.codecPrivate==null||t.codecPrivate.length!=40)return false;
  var format=acm(t);
  return format!=null&&(format.tag==1||format.tag==3)&&(t.codecPrivate[0]&255)==254&&(t.codecPrivate[1]&255)==255;
 }
 private static OriginalFlac.Audio pcm16(MatroskaDemuxer.Track t,short[] pcm){
  int[] out=new int[pcm.length];for(int i=0;i<out.length;i++)out[i]=pcm[i];
  return new OriginalFlac.Audio(t.sampleRate,t.channels,16,out);
 }
 public static OriginalFlac.Audio decode(MatroskaDemuxer.Track t,byte[] data){
  if(!supports(t)||data==null||data.length==0||data.length>4*1024*1024)throw new IllegalArgumentException("Unsupported audio packet");
  if(t.codec.equals("A_FLAC"))return OriginalFlac.decodeFrame(t.codecPrivate,data);
  if(t.codec.equals("A_MS/ACM")){
   var format=acm(t);if(format==null||data.length%format.align!=0)throw new IllegalArgumentException("Partial ACM audio block");
   if(format.tag==1)return integer(t,data,false,format.validBits);
   if(format.tag==3)return floating(t,data);
   if(format.tag==6||format.tag==7)return pcm16(t,OriginalAudioDecoder.g711(data,format.tag==6));
   long count=(long)(data.length/format.align)*format.frames*t.channels;if(count>4L*1024*1024)throw new IllegalArgumentException("ACM decoded audio bound");
   int[] out=new int[(int)count];int at=0;
   for(int i=0;i<data.length;i+=format.align){byte[] block=java.util.Arrays.copyOfRange(data,i,i+format.align);
    short[] pcm=format.tag==17?OriginalAudioDecoder.imaAcm(block,t.channels):OriginalAudioDecoder.msAdpcm(block,t.channels,format.coeff);
    if(pcm.length!=format.frames*t.channels)throw new IllegalArgumentException("ACM decoded block geometry");
    for(short v:pcm)out[at++]=v;
   }
   return new OriginalFlac.Audio(t.sampleRate,t.channels,16,out);
  }
  if(t.codec.equals("A_PCM/FLOAT/IEEE"))return floating(t,data);
  return integer(t,data,t.codec.equals("A_PCM/INT/BIG"),t.bitDepth);
 }
 private static OriginalFlac.Audio floating(MatroskaDemuxer.Track t,byte[] data){
  int width=t.bitDepth/8;if(data.length%(width*t.channels)!=0)throw new IllegalArgumentException("Partial float PCM frame");
  if(OriginalHevcNativeMath.audioActive())return pcm16(t,OriginalHevcNativeMath.audio(data,4,t.bitDepth,t.channels,null));
  java.nio.ByteBuffer buffer=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
  int[] samples=new int[data.length/width];
  for(int i=0;i<samples.length;i++){
   double v=width==4?buffer.getFloat():buffer.getDouble();
   if(!Double.isFinite(v))throw new IllegalArgumentException("Nonfinite float PCM");
   samples[i]=(int)Math.max(-32768,Math.min(32767,Math.rint(v*32768.0)));
  }
  return new OriginalFlac.Audio(t.sampleRate,t.channels,16,samples);
 }
 private static OriginalFlac.Audio integer(MatroskaDemuxer.Track t,byte[] data,boolean big,int valid){
  if(t.bitDepth==8){if(data.length%t.channels!=0)throw new IllegalArgumentException("Partial 8-bit audio frame");return pcm16(t,OriginalAudioDecoder.pcm(data,8,false));}
  int n=t.bitDepth/8;if(data.length%(n*t.channels)!=0)throw new IllegalArgumentException("Partial PCM frame");
  if(OriginalHevcNativeMath.audioActive()&&t.bitDepth==16&&valid==16)return pcm16(t,OriginalAudioDecoder.pcm(data,16,big));
  int padding=t.bitDepth-valid,mask=(1<<padding)-1;
  int[] samples=new int[data.length/n];for(int i=0;i<samples.length;i++){int v=0;for(int j=0;j<n;j++)v=(v<<8)|(data[i*n+(big?j:n-1-j)]&255);int shift=32-t.bitDepth;v=(v<<shift)>>shift;
   if((v&mask)!=0)throw new IllegalArgumentException("Nonzero valid-bit PCM padding");samples[i]=v>>padding;}
  return new OriginalFlac.Audio(t.sampleRate,t.channels,valid,samples);
 }
}
