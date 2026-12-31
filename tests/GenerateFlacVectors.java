package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class GenerateFlacVectors {
 static class BW {
  ByteArrayOutputStream out=new ByteArrayOutputStream();int value,n;
  void u(long a,int bits){for(int i=bits-1;i>=0;i--){value=(value<<1)|(int)((a>>>i)&1);if(++n==8){out.write(value);value=0;n=0;}}}
  void unary(long q){for(long i=0;i<q;i++)u(0,1);u(1,1);}
  void align(){while(n!=0)u(0,1);}
  byte[] data(){if(n!=0)throw new AssertionError("unaligned");return out.toByteArray();}
 }
 static byte[] cat(byte[]... parts){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] p:parts)b.writeBytes(p);return b.toByteArray();}
 static byte[] bytes(int... a){byte[] b=new byte[a.length];for(int i=0;i<a.length;i++)b[i]=(byte)a[i];return b;}
 static int crc(byte[] a,int width,int poly){int v=0,mask=(1<<width)-1;for(byte x:a){v^=(x&255)<<(width-8);for(int j=0;j<8;j++)v=((v<<1)^((v&(1<<(width-1)))!=0?poly:0))&mask;}return v;}
 static byte[] metadata(int rate,int channels,int depth,int max,boolean wrap){
  BW w=new BW();w.u(1,16);w.u(max,16);w.u(0,24);w.u(0,24);w.u(rate,20);w.u(channels-1,3);w.u(depth-1,5);w.u(0,4);w.u(0,32);for(int j=0;j<16;j++)w.u(0x77,8);
  return wrap?cat(bytes('f','L','a','C',0x80,0,0,34),w.data()):w.data();
 }
 static long fixed(long[] x,int i,int order){
  switch(order){case 1:return x[i-1];case 2:return 2*x[i-1]-x[i-2];case 3:return 3*x[i-1]-3*x[i-2]+x[i-3];case 4:return 4*x[i-1]-6*x[i-2]+4*x[i-3]-x[i-4];default:return 0;}
 }
 static class Sub {
  int type,waste,method,partOrder,k,raw,shift,precision;long[] values,coef;
  Sub(int type,long[] values){this.type=type;this.values=values;precision=5;k=3;}
 }
 static void sub(BW w,Sub a,int depth){
  w.u(0,1);w.u(a.type,6);w.u(a.waste==0?0:1,1);if(a.waste>0)w.unary(a.waste-1);int d=depth-a.waste;
  long[] x=a.values;int n=x.length;
  if(a.type==0){w.u(x[0],d);return;}
  if(a.type==1){for(long v:x)w.u(v,d);return;}
  boolean fixed=a.type<=12;int order=fixed?a.type-8:a.type-31;
  for(int i=0;i<order;i++)w.u(x[i],d);
  if(!fixed){w.u(a.precision-1,4);w.u(a.shift,5);for(long c:a.coef)w.u(c,a.precision);}
  long[] residual=new long[n];for(int i=order;i<n;i++){
   long p=fixed?fixed(x,i,order):0;
   if(!fixed){for(int j=0;j<order;j++)p+=a.coef[j]*x[i-j-1];p=a.shift>=0?p>>a.shift:p<<-a.shift;}
   residual[i]=x[i]-p;
  }
  w.u(a.method,2);w.u(a.partOrder,4);int parts=1<<a.partOrder,kbits=4+a.method,at=order;
  for(int part=0;part<parts;part++){
   int count=n/parts-(part==0?order:0);
   w.u(a.k,kbits);
   if(a.k==(1<<kbits)-1){w.u(a.raw,5);for(int j=0;j<count;j++)w.u(residual[at++],a.raw);}
   else for(int j=0;j<count;j++){long v=residual[at++]>=0?residual[at-1]*2:-residual[at-1]*2-1;w.unary(v>>>a.k);w.u(v,a.k);}
  }
 }
 static byte[] frame(int rate,int depth,int ca,int n,int bs,int sr,int sz,int frameNo,Sub... subs){
  BW w=new BW();w.u(0x3ffe,14);w.u(0,1);w.u(frameNo&1,1);w.u(bs,4);w.u(sr,4);w.u(ca,4);w.u(sz,3);w.u(0,1);
  if(frameNo<128)w.u(frameNo,8);else{w.u(0xc0|(frameNo>>6),8);w.u(0x80|(frameNo&63),8);}
  if(bs==6)w.u(n-1,8);if(bs==7)w.u(n-1,16);
  if(sr==12)w.u(rate/1000,8);if(sr==13)w.u(rate,16);if(sr==14)w.u(rate/10,16);
  byte[] h=w.data();w.u(crc(h,8,7),8);
  for(int c=0;c<subs.length;c++)sub(w,subs[c],depth+((ca==8&&c==1||ca==9&&c==0||ca==10&&c==1)?1:0));
  w.align();byte[] f=w.data();int crc=crc(f,16,0x8005);return cat(f,bytes(crc>>8,crc));
 }
 static long[] signal(int n,int salt,int range){long[] a=new long[n];for(int i=0;i<n;i++)a[i]=((i*13+salt*7)%range)-range/2;return a;}
 static long[] constant(int n,long v){long[] a=new long[n];Arrays.fill(a,v);return a;}
 static int records,valid,bad,samples;
 static void record(DataOutputStream out,byte[] priv,byte[] frame)throws Exception{
  records++;out.writeInt(priv.length);out.write(priv);out.writeInt(frame.length);out.write(frame);
  OriginalFlac.Audio a;
  try{a=OriginalFlac.decodeFrame(priv,frame);}catch(IllegalArgumentException e){bad++;out.writeInt(1);return;}
  valid++;samples+=a.samples.length;out.writeInt(0);out.writeInt(a.rate);out.writeInt(a.channels);out.writeInt(a.bits);out.writeInt(a.samples.length);
  for(int v:a.samples)out.writeInt(v);
 }
 static byte[] rawFrame(BW payload){
  byte[] base=frame(48000,16,0,16,6,10,4,0,new Sub(0,constant(16,0)));
  payload.align();byte[] f=cat(Arrays.copyOf(base,7),payload.data());int c=crc(f,16,0x8005);return cat(f,bytes(c>>8,c));
 }
 static byte[] repair(byte[] a,boolean header){byte[] b=a.clone();if(header)b[6]=(byte)crc(Arrays.copyOf(b,6),8,7);int c=crc(Arrays.copyOf(b,b.length-2),16,0x8005);b[b.length-2]=(byte)(c>>8);b[b.length-1]=(byte)c;return b;}
static byte[] validFrame(){return frame(48000,16,1,32,6,10,4,3,new Sub(1,signal(32,2,101)),new Sub(1,signal(32,7,201)));}
 public static void main(String[] args)throws Exception{
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
   out.writeInt(0x454c4d37);
   for(int depth=4;depth<=32;depth++)for(int ch=1;ch<=8;ch++)for(int mode=0;mode<2;mode++){
    int n=16;Sub[] sub=new Sub[ch];for(int c=0;c<ch;c++)sub[c]=new Sub(mode,mode==0?constant(n,(c%3)-1):signal(n,c,Math.min(15,1<<(Math.min(depth,8)-1))));
    record(out,metadata(48000,ch,depth,n,mode==1),frame(48000,depth,ch-1,n,6,0,0,mode,sub));
   }
   for(int depth:new int[]{8,12,16,20,24,32})for(int order=0;order<=4;order++)for(int method=0;method<=1;method++)for(int part=0;part<=3;part++)for(int escape=0;escape<=1;escape++){
    int n=32;Sub a=new Sub(8+order,signal(n,order,9));a.method=method;a.partOrder=part;a.k=escape==1?(1<<(4+method))-1:2;a.raw=8;
    record(out,metadata(44100,1,depth,n,false),frame(44100,depth,0,n,6,9,0,order,a));
   }
   for(int order:new int[]{1,2,4,8,16,32})for(int shift:new int[]{-2,0,3})for(int waste:new int[]{0,2})for(int method=0;method<=1;method++){
    int n=64;Sub a=new Sub(31+order,signal(n,order,17));a.coef=new long[order];for(int k=0;k<order;k++)a.coef[k]=(k%3)-1;a.shift=shift;a.waste=waste;a.method=method;a.k=method==0?4:5;
    record(out,metadata(48000,1,24,n,true),frame(48000,24,0,n,6,10,6,130,a));
   }
   for(int ca=8;ca<=10;ca++)for(int depth:new int[]{8,16,24,32}){
    int n=16;long[] x=new long[n],y=new long[n];long mn=-(1L<<(depth-1)),mx=(1L<<(depth-1))-1;
    for(int j=0;j<n;j++){long l=j%2==0?mn:mx,r=j%2==0?mx:mn;long side=l-r;if(ca==8){x[j]=l;y[j]=side;}else if(ca==9){x[j]=side;y[j]=r;}else{x[j]=(l+r)>>1;y[j]=side;}}
    record(out,metadata(96000,2,depth,n,false),frame(96000,depth,ca,n,6,11,0,1,new Sub(1,x),new Sub(1,y)));
   }
   int[] rates={48000,88200,176400,192000,8000,16000,22050,24000,32000,44100,48000,96000,77000,12345,50000};
   for(int sr=0;sr<rates.length;sr++){int rate=rates[sr];record(out,metadata(rate,1,16,16,false),frame(rate,16,0,16,6,sr,4,0,new Sub(0,constant(16,0))));}
   for(int bs=1;bs<=15;bs++){
    int n=bs==1?192:bs<=5?576<<(bs-2):bs==6?23:bs==7?513:256<<(bs-8);
    record(out,metadata(48000,1,16,n,false),frame(48000,16,0,n,bs,10,4,0,new Sub(0,constant(n,-1))));
   }
   for(int sz:new int[]{1,2,4,5,6,7}){int depth=new int[]{0,8,12,0,16,20,24,32}[sz];record(out,metadata(48000,1,depth,12,false),frame(48000,depth,0,12,6,10,sz,0,new Sub(1,signal(12,2,15))));}
   Sub zero=new Sub(8,constant(32,0));zero.method=1;zero.k=31;zero.raw=0;zero.partOrder=2;record(out,metadata(48000,1,16,32,false),frame(48000,16,0,32,6,10,4,0,zero));
   byte[] p=metadata(48000,2,16,32,false),f=validFrame();
   for(int cut=0;cut<=f.length;cut++)record(out,p,Arrays.copyOf(f,cut));
   for(int cut=0;cut<p.length;cut++)record(out,Arrays.copyOf(p,cut),f);
   Random random=new Random(1750401L);for(int j=0;j<1200;j++){byte[] b=f.clone();b[random.nextInt(b.length)]^=(byte)(1+random.nextInt(255));record(out,p,b);}
   for(int j=0;j<128;j++){byte[] b=p.clone();b[random.nextInt(b.length)]^=(byte)(1+random.nextInt(255));record(out,b,f);}
   record(out,metadata(44100,2,16,32,false),f);record(out,metadata(48000,1,16,32,false),f);record(out,metadata(48000,2,24,32,false),f);record(out,metadata(48000,2,16,31,false),f);record(out,p,cat(f,f));
   byte[] mp=metadata(48000,1,16,16,false);
   BW reserved=new BW();reserved.u(0,1);reserved.u(2,6);reserved.u(0,1);record(out,mp,rawFrame(reserved));
   BW wasted=new BW();wasted.u(0,1);wasted.u(0,6);wasted.u(1,1);wasted.unary(15);record(out,mp,rawFrame(wasted));
   BW method=new BW();method.u(0,1);method.u(8,6);method.u(0,1);method.u(2,2);method.u(0,4);record(out,mp,rawFrame(method));
   BW parts=new BW();parts.u(0,1);parts.u(8,6);parts.u(0,1);parts.u(0,2);parts.u(5,4);record(out,mp,rawFrame(parts));
   BW precision=new BW();precision.u(0,1);precision.u(32,6);precision.u(0,1);precision.u(0,16);precision.u(15,4);record(out,mp,rawFrame(precision));
   long[] huge=constant(33,Integer.MAX_VALUE);Sub overflow=new Sub(63,huge);overflow.coef=constant(32,16383);overflow.precision=15;overflow.shift=-16;overflow.k=15;overflow.raw=0;
   record(out,metadata(48000,1,32,33,false),frame(48000,32,0,33,6,10,7,0,overflow));
   long[] beyond=constant(16,32768);beyond[0]=32767;Sub range=new Sub(9,beyond);range.k=0;record(out,mp,frame(48000,16,0,16,6,10,4,0,range));
   byte[] badNumber=frame(48000,16,0,16,6,10,4,0,new Sub(0,constant(16,0)));badNumber[4]=(byte)0x80;record(out,mp,repair(badNumber,true));
   byte[] badDepth=frame(48000,16,0,16,6,10,4,0,new Sub(0,constant(16,0)));badDepth[3]=(byte)((badDepth[3]&0xf1)|6);record(out,mp,repair(badDepth,true));

   out.writeInt(-1);
  }
  System.out.printf("records=%d valid=%d malformed=%d samples=%d%n",records,valid,bad,samples);
 }
}
