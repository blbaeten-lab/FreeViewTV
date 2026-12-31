package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.*;
import java.util.*;
public final class GenerateAudioVectors{
 static int records,valid,bad,samples;
 static byte[] data(int n,int seed){byte[] b=new byte[n];for(int i=0;i<n;i++)b[i]=(byte)(seed+31*i);return b;}
 static byte[] cat(byte[]... p){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] x:p)b.writeBytes(x);return b.toByteArray();}
 static void blob(DataOutputStream o,byte[] b)throws IOException{o.writeInt(b.length);o.write(b);}
 static void result(DataOutputStream o,short[] x)throws IOException{valid++;samples+=x.length;o.writeInt(0);o.writeInt(x.length);for(short s:x)o.writeShort(s);}
 static void result(DataOutputStream o,int[] x)throws IOException{short[] a=new short[x.length];for(int i=0;i<x.length;i++){if(x[i]!=(short)x[i])throw new AssertionError("PCM16");a[i]=(short)x[i];}result(o,a);}
 static void bad(DataOutputStream o)throws IOException{bad++;o.writeInt(1);}
 static void record(DataOutputStream o,int op,int a,int b,byte[] data,int[][] coeff)throws Exception{
  records++;o.writeInt(op);o.writeInt(a);o.writeInt(b);if(op==3){o.writeInt(coeff.length);for(int[] x:coeff){o.writeInt(x[0]);o.writeInt(x[1]);}}blob(o,data);
  try{short[] x=switch(op){case 0->OriginalAudioDecoder.pcm(data,a,b!=0);case 1->OriginalAudioDecoder.g711(data,a!=0);case 2->b==0?OriginalAudioDecoder.imaWav(data,a):OriginalAudioDecoder.imaAcm(data,a);case 3->OriginalAudioDecoder.msAdpcm(data,a,coeff);default->throw new AssertionError();};result(o,x);}catch(IllegalArgumentException e){bad(o);}
 }
 static void packet(DataOutputStream o,int op,int rate,int ch,int bits,byte[] priv,byte[] b)throws Exception{
  records++;o.writeInt(op);o.writeInt(rate);o.writeInt(ch);o.writeInt(bits);blob(o,priv);blob(o,b);
  var t=new MatroskaDemuxer.Track(1,2,op==4?"A_PCM/FLOAT/IEEE":"A_MS/ACM",priv,0,rate,ch,bits);
  if(op==5)o.writeInt(OriginalPacketAudio.supports(t)?0:1);
  try{result(o,OriginalPacketAudio.decode(t,b).samples);}catch(IllegalArgumentException ex){bad(o);}
 }
 static byte[] wave(int tag,int rate,int ch,int bits,int align,int frames,int[][] coeff){
  int extra=tag==17?2:tag==2?4+4*coeff.length:0;
  var b=ByteBuffer.allocate(18+extra).order(ByteOrder.LITTLE_ENDIAN);b.putShort((short)tag).putShort((short)ch).putInt(rate).putInt(tag==6||tag==7?rate*ch:rate*ch).putShort((short)align).putShort((short)bits).putShort((short)extra);
  if(extra>0)b.putShort((short)frames);if(tag==2){b.putShort((short)coeff.length);for(int[] c:coeff)b.putShort((short)c[0]).putShort((short)c[1]);}return b.array();
 }
 static byte[] ima(int ch,int groups,int index,int code,int seed){
  byte[] a=data(4*ch+4*ch*groups,seed);for(int c=0;c<ch;c++){int p=c*4;a[p]=(byte)(seed+13*c);a[p+1]=(byte)(seed>>8);a[p+2]=(byte)index;a[p+3]=0;}
  if(code>=0)Arrays.fill(a,4*ch,a.length,(byte)(code|(code<<4)));return a;
 }
 static byte[] ms(int ch,int payload,int pred,int delta,int seed,int code){
  var b=ByteBuffer.allocate(7*ch+payload).order(ByteOrder.LITTLE_ENDIAN);
  for(int c=0;c<ch;c++)b.put((byte)pred);for(int c=0;c<ch;c++)b.putShort((short)delta);for(int c=0;c<ch;c++)b.putShort((short)(seed+c));for(int c=0;c<ch;c++)b.putShort((short)(-seed-c));
  for(int i=0;i<payload;i++)b.put((byte)(code<0?i*31+seed:code));return b.array();
 }
 static byte[] floatBits(int width,long... x){var b=ByteBuffer.allocate(width*x.length).order(ByteOrder.LITTLE_ENDIAN);for(long v:x)if(width==4)b.putInt((int)v);else b.putLong(v);return b.array();}
 public static void main(String[] args)throws Exception{
  try(DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
   o.writeInt(0x454c4d39);
   byte[] all=data(256,0);for(int law=0;law<=1;law++)record(o,1,law,0,all,null);
   for(int big=0;big<=1;big++)for(int bits:new int[]{8,16,24,32}){
    var b=ByteBuffer.allocate(bits==16?65536*2:4096*(bits/8)).order(big!=0?ByteOrder.BIG_ENDIAN:ByteOrder.LITTLE_ENDIAN);
    for(int i=0;i<(bits==16?65536:4096);i++){if(bits==8)b.put((byte)i);else if(bits==16)b.putShort((short)i);else if(bits==32)b.putInt(i*1048573);else{int x=i*4093;if(big!=0)b.put((byte)(x>>16)).put((byte)(x>>8)).put((byte)x);else b.put((byte)x).put((byte)(x>>8)).put((byte)(x>>16));}}
    record(o,0,bits,big,b.array(),null);record(o,0,bits,big,new byte[0],null);record(o,0,bits,big,data(3,1),null);
   }
   record(o,0,12,0,data(4,1),null);
   for(int width:new int[]{4,8}){
    ByteBuffer b=ByteBuffer.allocate(width*65540).order(ByteOrder.LITTLE_ENDIAN);
    for(int i=-32770;i<32770;i++){double x=(i+0.5)/32768.0;if(width==4)b.putFloat((float)x);else b.putDouble(x);}
    packet(o,4,48000,1,width*8,new byte[0],b.array());
    long[] extremes=width==4?new long[]{0,0x80000000L,1,0x80000001L,0x7f7fffffL,0xff7fffffL,0x3f800000L,0xbf800000L,0x00800000L,0x80800000L}:new long[]{0,Long.MIN_VALUE,1,Long.MIN_VALUE|1,0x7fefffffffffffffL,0xffefffffffffffffL,0x3ff0000000000000L,0xbff0000000000000L,0x0010000000000000L,0x8010000000000000L};
    packet(o,4,48000,1,width*8,new byte[0],floatBits(width,extremes));
    long[] nonfinite=width==4?new long[]{0x7f800000L,0xff800000L,0x7fc00000L,0x7f800001L}:new long[]{0x7ff0000000000000L,0xfff0000000000000L,0x7ff8000000000000L,0x7ff0000000000001L};
    for(long v:nonfinite)packet(o,4,48000,1,width*8,new byte[0],floatBits(width,v));
    Random r=new Random(175032L+width);for(int i=0;i<512;i++){long x=width==4?r.nextInt():r.nextLong();packet(o,4,48000,1,width*8,new byte[0],floatBits(width,x));}
    for(int ch=1;ch<=8;ch++){long[] x=new long[ch*3];for(int i=0;i<x.length;i++)x[i]=width==4?Float.floatToIntBits((i-10)/32768f):Double.doubleToLongBits((i-10)/32768.0);byte[] p=floatBits(width,x);packet(o,4,48000,ch,width*8,new byte[0],p);packet(o,4,48000,ch,width*8,new byte[0],Arrays.copyOf(p,p.length-1));}
   }
   for(int ch=1;ch<=2;ch++)for(int acm=0;acm<=1;acm++)for(int idx=0;idx<=88;idx++)for(int code=0;code<16;code++)record(o,2,ch,acm,ima(ch,1,idx,code,(idx*255+code*13)-16000),null);
   for(int ch=1;ch<=2;ch++)for(int acm=0;acm<=1;acm++){
    record(o,2,ch,acm,ima(ch,0,88,15,32767),null);record(o,2,ch,acm,ima(ch,8,88,-1,-32768),null);record(o,2,ch,acm,ima(ch,1,89,0,0),null);
    byte[] p=ima(ch,1,0,0,0);p[3]=1;record(o,2,ch,acm,p,null);record(o,2,ch,acm,Arrays.copyOf(p,p.length-1),null);
   }
   int[][] coeff={{256,0},{512,-256},{-123,311},{32767,-32768},{-32768,32767},{0,0}};
   for(int ch=1;ch<=2;ch++)for(int pred=0;pred<coeff.length;pred++)for(int delta:new int[]{16,17,32767})for(int code=0;code<256;code++)record(o,3,ch,0,ms(ch,3,pred,delta,code*251,code),coeff);
   for(int ch=1;ch<=2;ch++){record(o,3,ch,0,ms(ch,256,0,32767,32767,0x88),coeff);record(o,3,ch,0,ms(ch,1,0,15,0,0),coeff);record(o,3,ch,0,ms(ch,1,6,16,0,0),coeff);record(o,3,ch,0,ms(ch,1,0,16,0,0),new int[][]{{32768,0}});record(o,3,ch,0,ms(ch,0,0,16,0,0),coeff);record(o,3,ch,0,data(7*ch-1,1),coeff);}
   for(int ch=1;ch<=2;ch++){
    for(int tag:new int[]{6,7}){byte[] priv=wave(tag,8000,ch,8,ch,1,coeff);packet(o,5,8000,ch,8,priv,data(ch*256,3));packet(o,5,8000,ch,8,priv,new byte[0]);}
    byte[] p=ima(ch,2,17,-1,33),priv=wave(17,8000,ch,4,p.length,17,coeff);packet(o,5,8000,ch,4,priv,cat(p,p));packet(o,5,8000,ch,4,priv,Arrays.copyOf(p,p.length-1));
    byte[] m=ms(ch,5*ch,2,32,77,-1),mp=wave(2,8000,ch,4,m.length,12,coeff);packet(o,5,8000,ch,4,mp,cat(m,m));packet(o,5,8000,ch,4,mp,Arrays.copyOf(m,m.length-1));
    for(int x=0;x<priv.length;x++){byte[] q=priv.clone();q[x]^=1;packet(o,5,8000,ch,4,q,p);}
    for(int x=0;x<mp.length;x++){byte[] q=mp.clone();q[x]^=1;packet(o,5,8000,ch,4,q,m);}
   }
   o.writeInt(-1);
  }
  System.out.printf("records=%d valid=%d malformed=%d samples=%d%n",records,valid,bad,samples);
 }
}
