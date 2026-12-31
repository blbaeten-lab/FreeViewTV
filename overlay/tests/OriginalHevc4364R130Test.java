package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R130Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int[] sum=new int[16];int samples=0,bCount=0;
  for(int depth:new int[]{8,10})for(String v:new String[]{"0","2"}){
   String base="tests/fixtures/hevc-r130-b"+v+"-"+depth;byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(base+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] stat=new int[16],pics={0},total={0};int b=0;
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> consume=f->{check(f.poc==pics[0],"actual display order");total[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,pics[0]++);};
   for(var n:nals){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.maxReorder()>0,"actual B reorder sequence");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,p.maxReorder(),1024*1024);seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).forEach(consume);}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);
     if(h.sliceType()==0){check(!h.deblockDisabled(),"actual B deblocking enabled");b++;var r=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);int[] x={r.skips(),r.explicit(),r.uni0(),r.uni1(),r.bi(),r.residual(),r.intra(),r.mvd(),r.rectangularHorizontal(),r.rectangularVertical(),r.ampHorizontal(),r.ampVertical(),r.deblockChanged(),r.saoChanged(),r.strength1(),r.strength2()};for(int i=0;i<x.length;i++)stat[i]+=x[i];r.frames().forEach(consume);}
     else OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq).frames().forEach(consume);
    }
   }
   seq.finish().forEach(consume);check(pics[0]==6&&b==2&&stat[1]>0&&stat[2]>0&&stat[3]>0&&stat[5]>0&&stat[7]>0,"actual B explicit uni L0/L1 and residual/motion");check(stat[8]>0&&stat[9]>0&&stat[12]>0&&stat[14]>0,"actual B rectangles/deblock strength1");if(v.equals("2"))check(stat[4]>0&&stat[13]>0&&stat[15]>0,"actual B bi with SAO changes and strength2");bCount+=b;samples+=total[0];for(int i=0;i<sum.length;i++)sum[i]+=stat[i];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->{check(f.poc==i[0],"chunked display order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});stream.finish(f->{check(f.poc==i[0],"chunked final order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});check(i[0]==6,"whole B stream");samples+=n[0];
  }
  check(sum[12]>0&&sum[13]>0&&sum[14]>0&&sum[15]>0,"actual B deblock and SAO/strength maps");
  var grid=new OriginalHevcDeblock.MotionMap(16,16,30);
  grid.predictionBi(0,0,8,16,false,1,8,0,true,3,-8,0);
  grid.predictionBi(8,0,8,16,false,3,-8,0,true,1,8,0);
  check(grid.strength(2,1,true)==0,"equivalent swapped B refs do not invent filter boundary");
  var differing=new OriginalHevcDeblock.MotionMap(16,16,30);
  differing.predictionBi(0,0,8,16,false,1,8,0,true,3,-8,0);
  differing.predictionBi(8,0,8,16,false,3,-8,0,true,1,12,0);
  check(differing.strength(2,1,true)==1,"different swapped motion triggers filter");
  System.out.println("PASS R130: "+sum[12]+" actual B deblock and "+sum[13]+" actual SAO changed samples, "+sum[14]+" strength1 and "+sum[15]+" strength2 luma edges;  "+sum[8]+" horizontal and "+sum[9]+" vertical B rectangles, "+sum[10]+" horizontal and "+sum[11]+" vertical AMP;  "+bCount+" actual reordered B pictures, "+sum[0]+" skips, "+sum[1]+" explicit ("+sum[2]+" L0/"+sum[3]+" L1/"+sum[4]+" bi), "+sum[5]+" residual and "+sum[6]+" intra B CUs, "+sum[7]+" nonzero MVD; "+samples+" exact independent Main/Main10 samples.");
 }
}
