package com.freeview.tv.proprietary;
import java.nio.file.*;
import java.util.*;
public final class OriginalHevc4364R95Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int exact(int[][] planes,byte[] ref,int depth,int frame){
  int stride=depth==8?1:2,at=frame*6144*stride,n=0;
  for(int[] plane:planes)for(int v:plane){int expected=ref[at++]&255;if(stride==2)expected|=(ref[at++]&255)<<8;check(v==expected,"independent variable IDR/P sample "+frame+" "+n);n++;}
  return n;
 }
 public static void main(String[] args)throws Exception{
  int splits=0,small=0,large=0,samples=0;
  for(int depth:new int[]{8,10}){
   byte[] raw=Files.readAllBytes(Path.of("tests/fixtures/hevc-r95-variable"+depth+".hevc")),ref=Files.readAllBytes(Path.of("tests/fixtures/hevc-r95-variable"+depth+".yuv"));
   var parser=new OriginalHevcByteStream(1024*1024);var units=new ArrayList<OriginalHevcPackets.Nal>();parser.push(raw,0,raw.length,units::add);parser.finish(units::add);
   byte[] sps=null,pps=null;
   for(var n:units){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){
     var s=OriginalHevcIdrSlice.parse(sps,pps,n.bytes);check(s.variableCuAllowed&&s.ctuSize==32&&!s.singleFlatCu,"actual variable CU SPS");
     var f=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);
     samples+=exact(f.planes(),ref,depth,0);
     splits+=f.splitNodes();small+=f.smallCu();large+=f.largeCu();
    }
   }
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};
   for(int off=0;off<raw.length;off+=7)stream.push(raw,off,Math.min(7,raw.length-off),f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   stream.finish(f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   check(i[0]==3,"original IDR and P frames");samples+=n[0];
  }
  check(splits>0&&small>0&&large>0,"actual split and unsplit CUs: "+splits+" "+small+" "+large);
  System.out.println("PASS R95: variable 32x32 original IDR coding trees, "+splits+" real splits, "+small+" 16x16 leaves, "+large+" 32x32 leaves, "+samples+" independent Main/Main10 samples including P continuation.");
 }
}
