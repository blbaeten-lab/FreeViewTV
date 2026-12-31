package com.freeview.tv.proprietary;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Reuses the exact deterministic R173 case construction; original Java scalar is oracle.
 * Optional native flag additionally compares the original R175 JNI implementation. */
public final class GenerateOriginalMathVectors {
 public static void main(String[] args) throws Exception {
  if(args.length<1 || args.length>2)throw new IllegalArgumentException("usage: output [native]");
  boolean nativeProof=args.length==2 && args[1].equals("native");
  if(args.length==2&&!nativeProof)throw new IllegalArgumentException("native");
  if(OriginalHevcNativeMath.active())throw new AssertionError("native activated by default");
  if(nativeProof&&!OriginalHevcNativeMath.enableForPrivateTest())throw new AssertionError("exact original JNI unavailable");
  Random r=new Random(4364173L);int cases=0;long samples=0;
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[0]))))){
   out.write(new byte[]{'E','L','M','1'});out.writeInt(3200);
   for(int n:new int[]{4,8,16,32})for(int d:new int[]{8,10})for(boolean dst:new boolean[]{false,true}){
    if(dst&&n!=4)continue;
    for(int k=0;k<320;k++){
     int[] c=new int[n*n];
     switch(k%8){
      case 0:break;
      case 1:c[0]=r.nextInt(65536)-32768;break;
      case 2:c[r.nextInt(c.length)]=32767;break;
      case 3:for(int j=0;j<8;j++)c[r.nextInt(c.length)]=r.nextInt(65536)-32768;break;
      case 4:Arrays.fill(c,-32768);break;
      case 5:Arrays.fill(c,32767);break;
      case 6:for(int j=0;j<c.length;j++)if(r.nextInt(8)==0)c[j]=r.nextInt(65536)-32768;break;
      default:for(int j=0;j<c.length;j++)c[j]=r.nextInt(65536)-32768;
     }
     int[] expected=OriginalHevcReconstruction.inverseJava(c,n,d,dst);
     if(nativeProof&&!Arrays.equals(expected,OriginalHevcReconstruction.inverse(c,n,d,dst)))throw new AssertionError("JNI mismatch "+n+"/"+d+"/"+dst+"/"+k);
     out.writeByte(n);out.writeByte(d);out.writeByte(dst?1:0);out.writeByte(k%8);out.writeInt(c.length);
     for(int v:c)out.writeShort(v);
     for(int v:expected){if(v<-32768||v>32767)throw new AssertionError("range");out.writeShort(v);}
     samples+=c.length;cases++;
    }
   }
  } finally{OriginalHevcNativeMath.disable();}
  if(cases!=3200)throw new AssertionError("case count");
  System.out.println("PASS Java oracle, "+cases+" blocks, "+samples+" samples, original JNI compared="+nativeProof);
 }
}
