package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R134Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int[] sum=new int[22];int samples=0,bCount=0;
  for(int depth:new int[]{8,10})for(String v:new String[]{"0","2"}){
   String base="tests/fixtures/hevc-r134-b"+v+"-"+depth;byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(base+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] stat=new int[22],pics={0},total={0};int b=0;
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> consume=f->{check(f.poc==pics[0],"actual display order");total[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,pics[0]++);};
   for(var n:nals){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.maxReorder()>0,"actual B reorder sequence");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).forEach(consume);}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);
     check(h.temporal(),"actual P/B temporal flag");if(h.sliceType()==0){b++;var r=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);int[] x={r.skips(),r.explicit(),r.uni0(),r.uni1(),r.bi(),r.residual(),r.intra(),r.mvd(),r.rectangularHorizontal(),r.rectangularVertical(),r.ampHorizontal(),r.ampVertical(),r.deblockChanged(),r.saoChanged(),r.strength1(),r.strength2(),r.secondaryL0(),r.secondaryL1(),r.explicitSecondaryL0(),r.explicitSecondaryL1(),r.temporalMerge(),r.temporalMvp()};for(int i=0;i<x.length;i++)stat[i]+=x[i];r.frames().forEach(consume);}
     else OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq).frames().forEach(consume);
    }
   }
   seq.finish().forEach(consume);check(pics[0]==9&&b==5&&stat[1]>0&&stat[2]>0&&stat[3]>0&&stat[5]>0&&stat[7]>0,"actual B explicit uni L0/L1 and residual/motion");check(stat[16]>0&&stat[17]>0&&stat[18]>0&&stat[19]>0&&stat[21]>0,"actual secondary references and selected B temporal MVP");if(v.equals("2"))check(stat[20]>0,"actual B temporal merge selected");bCount+=b;samples+=total[0];for(int i=0;i<sum.length;i++)sum[i]+=stat[i];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->{check(f.poc==i[0],"chunked display order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});stream.finish(f->{check(f.poc==i[0],"chunked final order");n[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,depth,i[0]++);});check(i[0]==9,"whole B stream");samples+=n[0];
  }
  check(sum[20]>0&&sum[21]>0,"actual temporal B merge and MVP");
  System.out.println("PASS R134: "+sum[20]+" actual B temporal merge and "+sum[21]+" selected B temporal MVP; "+sum[16]+" secondary L0 and "+sum[17]+" secondary L1; "+bCount+" actual reordered B pictures; "+samples+" exact independent Main/Main10 samples.");
 }
}
