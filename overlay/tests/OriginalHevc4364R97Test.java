package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R97Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,byte[] ref,int depth,int frame){int stride=depth==8?1:2,at=frame*6144*stride,n=0;for(int[] plane:planes)for(int v:plane){int ex=ref[at++]&255;if(stride==2)ex|=(ref[at++]&255)<<8;check(v==ex,"independent minCU8 sample "+frame+" "+n);n++;}return n;}
 public static void main(String[] args)throws Exception{
  int tiny=0,small=0,large=0,splits=0,samples=0;
  for(int depth:new int[]{8,10}){
   byte[] raw=Files.readAllBytes(Path.of("tests/fixtures/hevc-r97-min8-"+depth+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r97-min8-"+depth+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var units=new ArrayList<OriginalHevcPackets.Nal>();parser.push(raw,0,raw.length,units::add);parser.finish(units::add);
   byte[] sps=null,pps=null;for(var n:units){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){
     var s=OriginalHevcIdrSlice.parse(sps,pps,n.bytes);check(s.minCuSize==8&&s.ctuSize==32&&s.variableCuAllowed,"actual 8x8 minimum CU");
     var f=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);samples+=exact(f.planes(),ref,depth,0);
     tiny+=f.tinyCu();small+=f.smallCu();large+=f.largeCu();splits+=f.splitNodes();
    }
   }
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};
   for(int off=0;off<raw.length;off+=3)stream.push(raw,off,Math.min(3,raw.length-off),f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   stream.finish(f->n[0]+=exact(f.planes(),ref,depth,i[0]++));check(i[0]==3,"complete actual IDR/P");samples+=n[0];
  }
  check(tiny>0&&splits>0,"actual minCU8 coded leaves: "+tiny);
  System.out.println("PASS R97: "+tiny+" genuine 8x8 intra CUs, "+small+" 16x16, "+large+" 32x32 leaves, "+splits+" real split nodes; "+samples+" exact Main/Main10 samples through P continuation.");
 }
}
