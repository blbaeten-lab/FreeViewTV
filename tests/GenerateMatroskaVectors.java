package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class GenerateMatroskaVectors {
 static byte[] cat(byte[]... parts){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] p:parts)b.writeBytes(p);return b.toByteArray();}
 static byte[] hex(long n){int w=1;while(w<8&&(n>>>(8*w))!=0)w++;byte[] a=new byte[w];for(int j=w-1;j>=0;j--){a[j]=(byte)n;n>>>=8;}return a;}
 static byte[] vint(long n,int width){byte[] a=new byte[width];for(int j=width-1;j>=0;j--){a[j]=(byte)n;n>>>=8;}a[0]|=(byte)(128>>>(width-1));return a;}
 static byte[] vint(long n){int w=1;while(w<8&&n>=((1L<<(7*w))-1))w++;return vint(n,w);}
 static byte[] e(long id,byte[]... b){byte[] payload=cat(b);return cat(hex(id),vint(payload.length),payload);}
 static byte[] eWide(int width,long id,byte[]... b){byte[] payload=cat(b);return cat(hex(id),vint(payload.length,width),payload);}
 static byte[] u(long id,long n){return e(id,hex(n));}
 static byte[] ascii(String s){return s.getBytes(StandardCharsets.US_ASCII);}
 static byte[] data(int n,int seed){byte[] a=new byte[n];for(int i=0;i<n;i++)a[i]=(byte)(seed+29*i);return a;}
 static byte[] header(String s){return e(0x1a45dfa3,e(0x4282,ascii(s)));}
 static byte[] file(byte[]... children){return cat(header("matroska"),e(0x18538067,children));}
 static byte[] unknownFile(byte[]... children){return cat(header("webm"),hex(0x18538067),new byte[]{(byte)0xff},cat(children));}
 static byte[] audio(float f,long channels,long depth){return e(0xe1,e(0xb5,ByteBuffer.allocate(4).putFloat(f).array()),u(0x9f,channels),u(0x6264,depth));}
 static byte[] audio64(double f){return e(0xe1,e(0xb5,ByteBuffer.allocate(8).putDouble(f).array()));}
 static byte[] track(long id,long type,byte[] codec,long dur,byte[]... extra){return e(0xae,u(0xd7,id),u(0x83,type),e(0x86,codec),u(0x23e383,dur),cat(extra));}
 static byte[] tracks(byte[]... t){return e(0x1654ae6b,t);}
 static byte[] info(long scale){return e(0x1549a966,u(0x2ad7b1,scale));}
 static byte[] block(long tag,long id,int delta,int flags,byte[]... body){return e(tag,vint(id),new byte[]{(byte)(delta>>8),(byte)delta,(byte)flags},cat(body));}
 static byte[] cluster(long time,byte[]... b){return e(0x1f43b675,u(0xe7,time),cat(b));}
 static final byte[] T=track(1,1,ascii("V_TEST"),40000000,e(0x63a2,data(13,7)));
 static final byte[] A=track(129,2,ascii("A_TEST"),20000000,audio(48000,2,24));
 static final byte[] TS=tracks(T,A);
 static byte[] fixture(int variant){
  byte[] simple=block(0xa3,1,-3,128,data(7,variant));
  byte[] xiph=block(0xa3,129,5,130,new byte[]{2,(byte)255,5,3},data(260,2),data(3,3),data(7,4));
  byte[] fixed=block(0xa3,1,7,132,new byte[]{3},data(20,8));
  byte[] ebml=block(0xa3,129,9,134,new byte[]{3},vint(5),vint(63+2),vint(63-3),data(5,1),data(7,2),data(4,3),data(8,4));
  byte[] group=e(0xa0,block(0xa1,1,11,0,data(9,3)));
  byte[] nonkey=e(0xa0,block(0xa1,1,11,128,data(9,4)),e(0xfb,new byte[]{(byte)0xff}));
  byte[] sameKey=block(0xa3,1,11,128,data(3,5));
  byte[] c=cluster(variant, simple,xiph,fixed,ebml,group,nonkey,sameKey);
  return variant%2==0?file(info(variant+1),TS,c):unknownFile(c,TS,info(variant+1));
 }
 static final long[] SEEK={Long.MIN_VALUE,-10000000,-1,0,1,10,1000000,40000000,1000000000,Long.MAX_VALUE};
 static long fnv(byte[] bytes){long h=0xcbf29ce484222325L;for(byte b:bytes){h^=b&255;h*=0x100000001b3L;}return h;}
 static int records,valid,invalid,packets;
 static void record(DataOutputStream out,byte[] p)throws Exception{
  records++;out.writeInt(p.length);out.write(p);
  MediaInput in=new MediaInput(){public long length(){return p.length;}public int read(long pos,byte[] b,int offset,int n){if(pos>=p.length)return -1;int z=Math.min(Math.min(n,7),p.length-(int)pos);System.arraycopy(p,(int)pos,b,offset,z);return z;}public void close(){}};
  MatroskaDemuxer d;
  try{d=new MatroskaDemuxer(in);}catch(IOException ex){invalid++;out.writeInt(1);return;}
  valid++;out.writeInt(0);out.writeInt(d.tracks.size());int all=0;for(var t:d.tracks)all+=t.samples.size();out.writeInt(all);packets+=all;
  for(var t:d.tracks){
   out.writeLong(t.id);out.writeLong(t.type);out.writeLong(t.defaultDurationNs);
   out.writeInt(t.sampleRate);out.writeInt(t.channels);out.writeInt(t.bitDepth);
   byte[] codec=t.codec.getBytes(StandardCharsets.UTF_8);out.writeInt(codec.length);out.write(codec);
   out.writeInt(t.codecPrivate.length);out.write(t.codecPrivate);
   out.writeInt(t.samples.size());
   for(var p0:t.samples){out.writeLong(p0.offset);out.writeLong(p0.ptsNs);out.writeInt(p0.size);out.writeInt(p0.key?1:0);out.writeLong(fnv(d.read(p0)));}
   for(long time:SEEK)out.writeInt(t.seek(time));
  }
 }
 public static void main(String[] args)throws Exception{
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
   out.writeInt(0x454c4d35);
   if(args.length>1){for(int i=1;i<args.length;i++){byte[] b=Files.readAllBytes(Path.of(args[i]));record(out,b);for(int cut:new int[]{0,1,4,20,b.length-1})if(cut>=0&&cut<=b.length)record(out,Arrays.copyOf(b,cut));}}
   else{
    for(int i=0;i<64;i++)record(out,fixture(i));
    for(int w=1;w<=8;w++){
     long bias=(1L<<(7*w-1))-1;
     byte[] wideBlock=eWide(w,0xa3,vint(1,w),new byte[]{0,3,(byte)134,2},vint(3,w),vint(bias+1,w),data(3,1),data(4,2),data(5,3));
     byte[] c=eWide(w,0x1f43b675,u(0xe7,1),wideBlock);
     byte[] seg=cat(eWide(w,0x1654ae6b,track(1,1,ascii("V"),1)),c);
     record(out,cat(header("webm"),hex(0x18538067),vint((1L<<(7*w))-1,w),seg));
    }

    byte[] p=fixture(2);
    for(int cut=0;cut<=p.length;cut++)record(out,Arrays.copyOf(p,cut));
    Random r=new Random(175042L);
    for(int i=0;i<2000;i++){byte[] b=p.clone();int k=r.nextInt(b.length);b[k]^=(byte)(1+r.nextInt(255));record(out,b);}
    record(out,file(TS));record(out,file(TS,cluster(0)));record(out,file(TS,cluster(0,block(0xa3,1,-32768,128,data(1,0)))));
    record(out,file(tracks(track(5,2,new byte[]{65,(byte)128,0,(byte)255},3,audio64(44100)),track(7,1,ascii("V"),0)),cluster(0,block(0xa3,5,0,128,data(1,0)))));
    record(out,file(tracks(track(1,2,ascii("A"),1,audio64(768000)))));
    record(out,file(tracks(track(1,2,ascii("A"),1,audio64(1)))));
    record(out,file(TS,cluster(0,block(0xa3,1,0,132,new byte[]{(byte)255},data(256,1)))));
    byte[][] many=new byte[65][];for(int i=0;i<65;i++)many[i]=track(i+1,1,ascii("V"),1);
    record(out,file(tracks(Arrays.copyOf(many,64))));record(out,file(tracks(many)));
    for(double x:new double[]{0,-1,0.5,44100.5,768001,Double.NaN,Double.POSITIVE_INFINITY,Double.MIN_VALUE})record(out,file(tracks(track(1,2,ascii("A"),1,audio64(x)))));
    byte[][] bad={
     file(),file(TS,TS),file(info(1),info(2),TS),file(info(0),TS),file(info(1000000001),TS),file(tracks(T,T)),
     file(tracks(track(0,1,ascii("V"),1))),file(tracks(track(1,0,ascii("V"),1))),file(tracks(track(1,1,new byte[0],1))),
     file(tracks(track(1,1,ascii("V"),1,e(0x6d80)))),file(tracks(track(1,1,ascii("V"),1,e(0x23314f)))),
     file(tracks(track(1,2,ascii("A"),1,audio(48000,0,16)))),file(tracks(track(1,2,ascii("A"),1,audio(48000,33,16)))),file(tracks(track(1,2,ascii("A"),1,audio(48000,2,65)))),
     file(TS,e(0x1f43b675)),file(TS,cluster(0,u(0xe7,0))),file(TS,cluster(0,e(0xa0))),
     file(TS,cluster(0,e(0xa0,block(0xa1,1,0,0,data(1,1)),block(0xa1,1,0,0,data(1,2))))),
     file(TS,cluster(0,block(0xa3,2,0,128,data(1,1)))),file(TS,cluster(0,block(0xa3,1,0,128))),
     file(TS,cluster(0,block(0xa3,1,0,132))),file(TS,cluster(0,block(0xa3,1,0,132,new byte[]{0},data(2,1)))),
     file(TS,cluster(0,block(0xa3,1,0,132,new byte[]{1},data(3,1)))),
     file(TS,cluster(0,block(0xa3,1,0,130,new byte[]{1,(byte)255}))),
     file(TS,cluster(0,block(0xa3,1,0,130,new byte[]{1,0},data(2,1)))),
     file(TS,cluster(0,block(0xa3,1,0,134,new byte[]{1,0}))),
     file(TS,cluster(0,block(0xa3,1,0,134,new byte[]{1,(byte)0x85},data(2,1)))),
     file(tracks(track(1,1,ascii("V"),0)),cluster(0,block(0xa3,1,0,132,new byte[]{1},data(4,1)))),
     file(TS,cluster(Long.MAX_VALUE,block(0xa3,1,1,128,data(3,1)))),
     file(TS,cluster(Long.MAX_VALUE,block(0xa3,1,0,128,data(3,1)))),
     file(tracks(track(1,1,ascii("V"),Long.MAX_VALUE)),cluster(1,block(0xa3,1,0,132,new byte[]{1},data(2,1)))),
     cat(header("bad"),e(0x18538067,TS)),cat(header("matroska"),e(0x18538067,TS),e(0x18538067,TS)),
     cat(header("matroska"),e(0x18538067,TS,new byte[]{(byte)0xec,(byte)0xff})),new byte[]{0}
    };
    for(byte[] b:bad)record(out,b);
   }
   out.writeInt(-1);
  }
  System.out.printf("records=%d valid=%d malformed=%d packets=%d%n",records,valid,invalid,packets);
 }
}
