package com.freeview.tv.proprietary;
import java.io.*;
import java.util.*;
/** Restricted single-layer first IDR slice arithmetic entry. No CTU decoding. */
public final class OriginalHevcIdrSlice {
 private static IOException bad(){return new IOException("Unsupported or malformed HEVC IDR syntax");}
 private static final class B {
  byte[] a; int p;
  B(byte[] n,int type)throws IOException{if(n==null||n.length<3||n.length>8*1024*1024||((n[0]&255)>>1)!=type||(n[1]&255)!=1)throw bad();ByteArrayOutputStream o=new ByteArrayOutputStream();int z=0;for(int i=2;i<n.length;i++){int v=n[i]&255;if(z>=2&&v==3){if(i+1>=n.length||(n[i+1]&255)>3)throw bad();z=0;continue;}o.write(v);z=v==0?z+1:0;}a=o.toByteArray();}
  int r(int n)throws IOException{if(n<0||n>31||p+n>8L*a.length)throw bad();int v=0;while(n-->0){v=v*2+((a[p/8]>>(7-p%8))&1);p++;}return v;}
  int u(int max)throws IOException{int z=0;while(r(1)==0)if(++z>20)throw bad();int v=(1<<z)-1+r(z);if(v>max)throw bad();return v;}
  int s(int max)throws IOException{int v=u(2*max);return (v&1)==0?-v/2:(v+1)/2;}
  void zero()throws IOException{if(r(1)!=0)throw bad();}
 }
 private static void readScaling(B b)throws IOException{
  OriginalHevcScalingList.read(new OriginalHevcScalingList.Reader(){
   public int bit()throws IOException{return b.r(1);}
   public int ue(int max)throws IOException{return b.u(max);}
   public int se(int min,int max)throws IOException{int v=b.s(Math.max(-min,max));if(v<min||v>max)throw bad();return v;}
  });
 }
 public final int qp,headerBytes,ctuSize,minCuSize,minTuSize,maxTuSize,intraDepth; public final boolean saoLuma,saoChroma;
 private final byte[] payload;private final List<byte[]> rows;
 public final boolean residualAllowed,signHiding,cuQpDelta,deblockDisabled,transformSkip; public final int cbOffset,crOffset,ppsCbOffset,ppsCrOffset,betaOffset,tcOffset; public final boolean singleFlatCu,variableCuAllowed; public final int depth,width,height;
 private OriginalHevcIdrSlice(int q,int h,int c,boolean l,boolean ch,byte[] p,boolean flat,int depth,int width,int height,boolean residualAllowed,int cbOffset,int crOffset,boolean signHiding,boolean cuQpDelta,boolean deblockDisabled,int ppsCbOffset,int ppsCrOffset,int betaOffset,int tcOffset,boolean variableCuAllowed,int minCuSize,int minTuSize,int maxTuSize,int intraDepth,boolean transformSkip,List<byte[]> rows){this.rows=List.copyOf(rows);this.transformSkip=transformSkip;this.minTuSize=minTuSize;this.maxTuSize=maxTuSize;this.intraDepth=intraDepth;this.minCuSize=minCuSize;this.variableCuAllowed=variableCuAllowed;this.ppsCbOffset=ppsCbOffset;this.ppsCrOffset=ppsCrOffset;this.betaOffset=betaOffset;this.tcOffset=tcOffset;this.deblockDisabled=deblockDisabled;this.signHiding=signHiding;this.cuQpDelta=cuQpDelta;this.residualAllowed=residualAllowed;this.cbOffset=cbOffset;this.crOffset=crOffset;this.width=width;this.height=height;qp=q;headerBytes=h;ctuSize=c;saoLuma=l;saoChroma=ch;payload=p;singleFlatCu=flat;this.depth=depth;}
 public OriginalAvcCabacCore arithmetic()throws IOException{return new OriginalAvcCabacCore(rows.get(0));}
 List<byte[]> rows(){return rows;}
 public static OriginalHevcIdrSlice parse(byte[] sps,byte[] pps,byte[] slice)throws IOException{
  B s=new B(sps,33);s.r(4);if(s.r(3)!=0)throw bad();s.r(1);for(int i=0;i<3;i++)s.r(32-1);s.r(3);int sid=s.u(15);if(s.u(3)!=1)throw bad();int width=s.u(16384),height=s.u(16384);boolean crop=s.r(1)!=0;if(crop){int l=s.u(16384),r=s.u(16384),t=s.u(16384),bot=s.u(16384);if(2L*(l+r)>=width||2L*(t+bot)>=height)throw bad();}int bd=s.u(2);if(s.u(2)!=bd)throw bad();s.u(12);s.r(1);s.u(16);s.u(16);s.u(1048575);int min=s.u(3)+3,ctu=min+s.u(3);if(ctu>6||width==0||height==0||bd==1)throw bad();int minTu=s.u(6)+2,maxTu=minTu+s.u(6);if(minTu>5||maxTu>5||maxTu>ctu)throw bad();s.u(6);int intraDepth=s.u(6);boolean scaling=s.r(1)!=0;if(scaling&&s.r(1)!=0)readScaling(s);s.r(1);boolean sao=s.r(1)!=0;s.zero();
  B p=new B(pps,34);int pid=p.u(63);if(p.u(15)!=sid)throw bad();p.r(1);boolean output=p.r(1)!=0;int extra=p.r(3);boolean signHiding=p.r(1)!=0;p.r(1);p.u(14);p.u(14);int init=p.s(51)+26;p.r(1);boolean transformSkip=p.r(1)!=0;boolean cuQp=p.r(1)!=0;int cuQpDepth=cuQp?p.u(6):0;int cbOffset=p.s(12),crOffset=p.s(12),ppsCbOffset=cbOffset,ppsCrOffset=crOffset;boolean chroma=p.r(1)!=0;p.r(1);p.r(1);boolean bypass=p.r(1)!=0;p.zero();boolean wavefront=p.r(1)!=0;boolean loop=p.r(1)!=0,override=false,disabled=false;int betaOffset=0,tcOffset=0;if(p.r(1)!=0){override=p.r(1)!=0;disabled=p.r(1)!=0;if(!disabled){betaOffset=p.s(6);tcOffset=p.s(6);}}if(p.r(1)!=0){if(!scaling)throw bad();readScaling(p);}p.r(1);p.u(6);boolean ext=p.r(1)!=0;p.zero();
  if(slice==null||slice.length<3)throw bad();int type=(slice[0]&255)>>1;if(type!=19&&type!=20)throw bad();B b=new B(slice,type);if(b.r(1)!=1)throw bad();b.r(1);if(b.u(63)!=pid)throw bad();for(int i=0;i<extra;i++)b.r(1);if(b.u(2)!=2)throw bad();if(output)b.r(1);boolean l=false,c=false;if(sao){l=b.r(1)!=0;c=b.r(1)!=0;}int q=init+b.s(63);if(q< -6*bd||q>51)throw bad();if(chroma){cbOffset+=b.s(12);crOffset+=b.s(12);}if(override&&b.r(1)!=0){disabled=b.r(1)!=0;if(!disabled){betaOffset=b.s(6);tcOffset=b.s(6);}}if(loop&&(l||c||!disabled))b.r(1);List<Integer> entries=new ArrayList<>();if(wavefront){int count=b.u(4095);if(count>0){int size=1+b.u(29);for(int i=0;i<count;i++)entries.add(b.r(size)+1);}}if(ext){int n=b.u(65536);for(int i=0;i<n;i++)b.r(8);}if(b.r(1)!=1)throw bad();while(b.p%8!=0)b.zero();byte[] data=Arrays.copyOfRange(b.a,b.p/8,b.a.length);List<byte[]> rows=wavefront?OriginalHevcWavefrontRows.split(slice,b.a,b.p/8,entries,(height+(1<<ctu)-1)/(1<<ctu)):List.of(data);OriginalHevcIdrSlice out=new OriginalHevcIdrSlice(q,b.p/8,1<<ctu,l,c,data,width>=16&&height>=16&&width%16==0&&height%16==0&&(long)width*height<=2100000&&min==4&&ctu==4&&maxTu>=4&&minTu<=4&&intraDepth==0&&!bypass,8+bd,width,height,(OriginalHevcQuantGroup.supported(cuQpDepth,1<<ctu,1<<min))&&Math.abs(cbOffset)<=12&&Math.abs(crOffset)<=12,cbOffset,crOffset,signHiding,cuQp,disabled,ppsCbOffset,ppsCrOffset,betaOffset,tcOffset,width>=16&&height>=16&&width%(1<<min)==0&&height%(1<<min)==0&&(long)width*height<=2100000&&(min==3||min==4)&&ctu>=4&&ctu<=6&&maxTu>=2&&minTu<=min&&intraDepth<=3&&!bypass&&(!cuQp||OriginalHevcQuantGroup.supported(cuQpDepth,1<<ctu,1<<min)),1<<min,1<<minTu,1<<maxTu,intraDepth,transformSkip,rows);out.arithmetic();return out;
 }
}
