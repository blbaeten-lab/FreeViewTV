package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R123Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] plane,byte[] ref,int d){int at=0,num=0;for(int[] p:plane)for(int v:p){int ex=ref[at++]&255;if(d==10)ex|=(ref[at++]&255)<<8;check(v==ex,"real variable intra deblocking sample "+num);num++;}check(at==ref.length,"reference length");return num;}
 public static void main(String[]args)throws Exception{
  int changed=0,luma=0,chroma=0,tiny=0,split=0,nxn=0,samples=0;
  for(int d:new int[]{8,10})for(int v:new int[]{0,2}){
   String file="tests/fixtures/hevc-r123-intra-deblock"+v+"-"+d;byte[] data=Files.readAllBytes(Path.of(file+".hevc")),ref;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(file+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);byte[] sps=null,pps=null;int pics=0;
   for(var n:nals){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20){var h=OriginalHevcIdrSlice.parse(sps,pps,n.bytes);check(h.variableCuAllowed&&!h.singleFlatCu&&!h.deblockDisabled,"actual variable intra deblock");var result=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);check(result.deblockChanged()>0&&result.tinyCu()>0&&result.transformSplits()>0&&result.nxnPartitions()>0,"actual changed nonflat IDR");changed+=result.deblockChanged();luma+=result.deblockLumaChanged();chroma+=result.deblockChromaChanged();tiny+=result.tinyCu();split+=result.transformSplits();nxn+=result.nxnPartitions();samples+=exact(result.planes(),ref,d);pics++;}}
   check(pics==1,"exactly one IDR");
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] count={0},n={0};for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->{n[0]+=exact(f.planes(),ref,d);count[0]++;});stream.finish(f->{n[0]+=exact(f.planes(),ref,d);count[0]++;});check(count[0]==1,"whole original stream IDR");samples+=n[0];
  }
  check(changed==luma+chroma&&luma>0,"actual mapped deblock changes");
  System.out.println("PASS R123: "+changed+" changed filtered samples ("+luma+" luma, "+chroma+" chroma), "+tiny+" tiny CUs, "+split+" transform splits, "+nxn+" NxN, "+samples+" exact independent Main/Main10 samples.");
 }
}
