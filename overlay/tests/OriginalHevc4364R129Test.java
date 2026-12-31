package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R129Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int[] sum=new int[16];int samples=0,bCount=0;
  for(int depth:new int[]{8,10})for(String v:new String[]{"1","3"}){
   String base="tests/fixtures/hevc-r129-b"+v+"-"+depth;byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(base+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] stat=new int[16],pics={0},total={0};int b=0;
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> consume=f->{check(f.poc==pics[0],"actual display order");total[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,pics[0]++);};
   for(var n:nals){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.maxReorder()>0,"actual B reorder sequence");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,p.maxReorder(),1024*1024);seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).forEach(consume);}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);
     if(h.sliceType()==0){check(h.weights()!=null&&h.weights().l1().get(0).lumaPresent()&&h.weights().l1().get(0).chromaPresent(),"actual B nonidentity L1 luma/chroma weights");b++;var r=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);int[] x={r.skips(),r.explicit(),r.uni0(),r.uni1(),r.bi(),r.residual(),r.intra(),r.mvd(),r.rectangularHorizontal(),r.rectangularVertical(),r.ampHorizontal(),r.ampVertical(),r.weightedLuma(),r.weightedChroma(),r.weightedBi(),r.weightedUniL1()};for(int i=0;i<x.length;i++)stat[i]+=x[i];r.frames().forEach(consume);}
     else OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq).frames().forEach(consume);
    }
   }
   seq.finish().forEach(consume);check(pics[0]==6&&b==2&&stat[1]>0&&stat[2]>0&&stat[3]>0&&stat[5]>0&&stat[7]>0,"actual B explicit uni L0/L1 and residual/motion");check(stat[8]>0&&stat[9]>0&&stat[12]>0&&stat[13]>0&&stat[14]>0&&stat[15]>0,"actual selected weighted luma/chroma bi and L1 uni rectangles");bCount+=b;samples+=total[0];for(int i=0;i<sum.length;i++)sum[i]+=stat[i];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->{check(f.poc==i[0],"chunked display order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});stream.finish(f->{check(f.poc==i[0],"chunked final order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});check(i[0]==6,"whole B stream");samples+=n[0];
  }
  check(sum[12]>0&&sum[13]>0&&sum[14]>0&&sum[15]>0,"actual weighted B modes");
  System.out.println("PASS R129: "+sum[12]+" actual weighted luma and "+sum[13]+" weighted chroma blocks, "+sum[14]+" weighted bi and "+sum[15]+" weighted L1 uni plane blocks;  "+sum[8]+" horizontal and "+sum[9]+" vertical B rectangles, "+sum[10]+" horizontal and "+sum[11]+" vertical AMP;  "+bCount+" actual reordered B pictures, "+sum[0]+" skips, "+sum[1]+" explicit ("+sum[2]+" L0/"+sum[3]+" L1/"+sum[4]+" bi), "+sum[5]+" residual and "+sum[6]+" intra B CUs, "+sum[7]+" nonzero MVD; "+samples+" exact independent Main/Main10 samples.");
 }
}
