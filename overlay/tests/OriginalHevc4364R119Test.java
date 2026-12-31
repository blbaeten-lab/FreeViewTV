package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R119Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,byte[] ref,int depth,int frame){int stride=depth==8?1:2,at=frame*6144*stride,n=0;for(int[] plane:planes)for(int v:plane){int ex=ref[at++]&255;if(stride==2)ex|=(ref[at++]&255)<<8;check(v==ex,"actual P secondary reference sample "+depth+" "+frame+" "+n);n++;}return n;}
 public static void main(String[] args)throws Exception{
  int secondary=0,explicit=0,scaled=0,samples=0,wl=0,wc=0,wr=0,ws=0;
  for(int depth:new int[]{8,10})for(int variant:new int[]{1,3}){int s0=secondary,e0=explicit,c0=scaled,wl0=wl,wc0=wc,wr0=wr,ws0=ws;
   String base="tests/fixtures/hevc-r119-weight"+variant+"-"+depth;byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of(base+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);byte[] sps=null,pps=null;
   OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int frame=0;
   for(var n:nals){
    int[][] planes=null;
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.ctuSize()==16&&p.minCbSize()==8&&p.maxTransformSize()==16,"real P reference geometry");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,0,1024*1024);planes=seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).get(0).planes();}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);var out=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);secondary+=out.secondaryReferences();explicit+=out.explicitSecondary();scaled+=out.scaledPredictors();wl+=out.weightedLumaBlocks();wc+=out.weightedChromaBlocks();wr+=out.weightedResidualBlocks();ws+=out.secondaryOnWeightedSlice();planes=out.frames().get(0).planes();}
    if(planes!=null)samples+=exact(planes,ref,depth,frame++);
   }
   check(frame==6&&secondary>s0&&explicit>e0&&scaled>c0&&wl>wl0&&wc>wc0&&wr>wr0&&ws>ws0,"real weighted and unweighted selected references, residuals, chroma, scaled predictor per clip");
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};
   for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   stream.finish(f->n[0]+=exact(f.planes(),ref,depth,i[0]++));check(i[0]==6,"actual whole original P stream");samples+=n[0];
  }
  check(secondary>0&&explicit>0&&scaled>0,"actual multi-reference P motion");
  System.out.println("PASS R119: "+wl+" weighted luma, "+wc+" weighted chroma, "+wr+" weighted residual plane blocks, "+ws+" secondary partitions on nonidentity weighted slices;  "+secondary+" secondary references including "+explicit+" explicit, "+scaled+" selected scaled predictors; "+samples+" exact independent Main/Main10 samples.");
 }
}
