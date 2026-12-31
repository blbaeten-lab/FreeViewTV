package com.freeview.tv.proprietary;
import java.io.*;
import java.util.*;
public final class GenerateAacMathVectors{
 static int records,steps,valid,bad,values;
 static class W implements AutoCloseable{
  final DataOutputStream out,in;
  W(String vector,String inputs)throws Exception{out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(vector)));in=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(inputs)));}
  void i(int x)throws IOException{out.writeInt(x);in.writeInt(x);}
  void d(double x)throws IOException{long b=Double.doubleToLongBits(x);out.writeLong(b);in.writeLong(b);}
  void ints(int[] a)throws IOException{i(a.length);for(int x:a)i(x);}
  void doubles(double[] a)throws IOException{i(a.length);for(double x:a)d(x);}
  void record(int op)throws IOException{i(op);records++;}
  void ok(double[] a)throws IOException{valid++;values+=a.length;out.writeInt(0);out.writeInt(a.length);for(double x:a)out.writeLong(Double.doubleToLongBits(x));}
  void ok(int[] a)throws IOException{valid++;values+=a.length;out.writeInt(0);out.writeInt(a.length);for(int x:a)out.writeInt(x);}
  void bad()throws IOException{bad++;out.writeInt(1);}
  public void close()throws IOException{out.close();in.close();}
 }
 static double[] signal(int n,int salt,int mag){double[] a=new double[n];for(int i=0;i<n;i++)a[i]=((i*31L+salt*73L)%257-128)*mag/128.0;return a;}
 static int[] qsignal(int n,int salt){int[] a=new int[n];for(int i=0;i<n;i++)a[i]=(i*31+salt*73)%16383-8191;return a;}
 static void inv(W w,int q,int scale)throws Exception{w.record(0);w.i(q);w.i(scale);try{w.ok(new double[]{OriginalAacSynthesis.inverseQuantize(q,scale)});}catch(IllegalArgumentException e){w.bad();}}
 static void imdct(W w,double[] a,int off,int n)throws Exception{w.record(1);w.doubles(a);w.i(off);w.i(n);try{w.ok(OriginalAacSynthesis.imdct(a,off,n));}catch(IllegalArgumentException e){w.bad();}}
 static void synth(W w,int[] seq,int[] shape,double[][] a)throws Exception{
  w.record(2);w.i(seq.length);var state=new OriginalAacSynthesis();
  for(int i=0;i<seq.length;i++){w.i(seq[i]);if(seq[i]==-1){state.reset();continue;}w.i(shape[i]);w.doubles(a[i]);steps++;
   try{var x=seq[i]<0||seq[i]>3?null:OriginalAacSynthesis.Sequence.values()[seq[i]];var y=shape[i]<0||shape[i]>1?null:OriginalAacSynthesis.Shape.values()[shape[i]];w.ok(state.synthesize(a[i],x,y));}
   catch(IllegalArgumentException e){w.bad();}
  }
 }
 static void pulses(W w,int[] q,int[][] p)throws Exception{w.record(3);w.ints(q);w.i(p.length);var list=new ArrayList<OriginalAacTools.Pulse>();for(int[] x:p){w.i(x[0]);w.i(x[1]);list.add(new OriginalAacTools.Pulse(x[0],x[1]));}
  try{w.ok(OriginalAacSpectral.pulses(q,new OriginalAacTools.Data(list,List.of())));}catch(IllegalArgumentException e){w.bad();}
 }
 static void deq(W w,int[] q,int[] offsets,int[] scales)throws Exception{w.record(4);w.ints(q);w.ints(offsets);w.ints(scales);try{w.ok(OriginalAacSpectral.dequantize(q,offsets,scales));}catch(IllegalArgumentException e){w.bad();}}
 static void lpc(W w,int res,int[] a)throws Exception{w.record(5);w.i(res);w.ints(a);try{w.ok(OriginalAacSpectral.lpc(new OriginalAacTools.Filter(0,0,false,res,a)));}catch(IllegalArgumentException e){w.bad();}}
 static void tns(W w,double[] a,int start,int end,int reverse,int res,int[] idx)throws Exception{w.record(6);w.doubles(a);w.i(start);w.i(end);w.i(reverse);w.i(res);w.ints(idx);try{w.ok(OriginalAacSpectral.tns(a,start,end,new OriginalAacTools.Filter(0,0,reverse!=0,res,idx)));}catch(IllegalArgumentException e){w.bad();}}
 static void ms(W w,double[] a,double[] b,boolean[] mask)throws Exception{w.record(7);w.doubles(a);w.doubles(b);w.i(mask.length);for(boolean x:mask)w.i(x?1:0);try{var r=OriginalAacSpectral.midSide(a,b,mask);double[] flat=new double[r[0].length*2];System.arraycopy(r[0],0,flat,0,r[0].length);System.arraycopy(r[1],0,flat,r[0].length,r[1].length);w.ok(flat);}catch(IllegalArgumentException e){w.bad();}}
 public static void main(String[] args)throws Exception{
  try(W w=new W(args[0],args[1])){
   w.i(0x454c4d40);
   for(int scale=0;scale<256;scale++)for(int q:new int[]{-8192,-8191,-4096,-8,-1,0,1,8,4096,8191,8192})inv(w,q,scale);
   Random rng=new Random(175040L);for(int i=0;i<4096;i++)inv(w,rng.nextInt(16383)-8191,rng.nextInt(256));inv(w,1,-1);inv(w,1,256);
   for(int n:new int[]{128,1024})for(int salt=0;salt<8;salt++){double[] a=signal(n+7,salt,salt==0?0:salt==7?1000000:100);imdct(w,a,7,n);double[] basis=new double[n];basis[(salt*31)%n]=salt+1;imdct(w,basis,0,n);}
   imdct(w,new double[128],1,128);imdct(w,new double[1024],0,257);
   for(int shape=0;shape<2;shape++)for(int salt=0;salt<4;salt++){
    int[] seq={0,0,1,2,2,3,0,-1,1,2,3,0};int[] sh=new int[seq.length];double[][] a=new double[seq.length][];
    for(int i=0;i<seq.length;i++){sh[i]=(i+shape)%2;a[i]=signal(1024,salt+i,i%4==0?0:salt==3?1000000:100);}
    synth(w,seq,sh,a);
   }
   double[] nan=signal(1024,1,100);nan[0]=Double.NaN;double[] huge=signal(1024,2,100);huge[0]=1e16;
   synth(w,new int[]{0,2,0,0,5,0,1,0,2,3,0,-1,0},new int[]{0,1,0,0,0,3,0,1,1,0,0,0,0},new double[][]{signal(1024,1,100),new double[1024],nan,huge,new double[1024],new double[1024],new double[1024],new double[1024],signal(1024,2,100),new double[1024],new double[1024],new double[0],new double[1024]});
   for(int salt=0;salt<64;salt++){int[] q=qsignal(1024,salt);pulses(w,q,new int[][]{{salt,0},{salt+1,1},{512,2},{1000,3}});}
   int[] z=new int[1024];z[0]=8191;z[1]=-8191;pulses(w,z,new int[][]{{0,1}});pulses(w,z,new int[][]{{1,1}});pulses(w,z,new int[][]{{-1,0}});pulses(w,z,new int[][]{{2,16}});pulses(w,new int[1023],new int[0][]);
   for(int n:new int[]{128,1024})for(int salt=0;salt<64;salt++){int[] q=qsignal(n,salt);int[] offs={0,n/8,n/4,n/2,3*n/4};int[] scales={salt,salt+32,salt+64,salt+128};deq(w,q,offs,scales);}
   deq(w,new int[128],new int[]{0,5,5},new int[]{100,100});deq(w,new int[128],new int[]{1,2},new int[]{100});deq(w,new int[128],new int[]{0,129},new int[]{100});deq(w,new int[128],new int[]{0,2},new int[]{256});
   int[] tail=new int[128];tail[127]=9999;deq(w,tail,new int[]{0,4},new int[]{100});deq(w,new int[128],new int[]{0},new int[0]);
   for(int res=3;res<=4;res++)for(int order=0;order<=12;order++)for(int salt=0;salt<16;salt++){
    int[] idx=new int[order];int half=1<<(res-1);for(int j=0;j<order;j++)idx[j]=(salt+j*3)%(2*half)-half;lpc(w,res,idx);
    if(salt<4)for(int reverse=0;reverse<2;reverse++)tns(w,signal(128,salt,1),3,125,reverse,res,idx);
   }
   lpc(w,2,new int[]{0});lpc(w,4,new int[]{8});lpc(w,3,new int[13]);tns(w,new double[]{Double.NaN},0,1,0,3,new int[0]);tns(w,new double[]{1e16},0,1,0,3,new int[0]);tns(w,new double[]{1},1,0,0,3,new int[0]);
   for(int n:new int[]{0,1,128,1024})for(int salt=0;salt<16;salt++){boolean[] mask=new boolean[n];for(int j=0;j<n;j++)mask[j]=((j+salt)%3)==0;ms(w,signal(n,salt,100),signal(n,salt+1,200),mask);}
   ms(w,new double[]{Double.MAX_VALUE},new double[]{Double.MAX_VALUE},new boolean[]{true});ms(w,new double[]{Double.NaN},new double[]{1},new boolean[]{false});ms(w,new double[1],new double[2],new boolean[1]);
   w.i(-1);
  }
  System.out.printf("records=%d synthesis_steps=%d valid=%d malformed=%d values=%d%n",records,steps,valid,bad,values);
 }
}
