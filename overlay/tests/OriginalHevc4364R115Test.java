package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R115Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,byte[] ref,int depth,int frame){int stride=depth==8?1:2,at=frame*24576*stride,n=0;for(int[] plane:planes)for(int v:plane){int ex=ref[at++]&255;if(stride==2)ex|=(ref[at++]&255)<<8;check(v==ex,"actual P asymmetric motion sample "+depth+" "+frame+" "+n);n++;}return n;}
 public static void main(String[] args)throws Exception{
  int horizontal=0,vertical=0,distinct=0,ampH=0,ampV=0,small=0,large=0,samples=0;
  for(int[] spec:new int[][]{{8,2},{8,3},{10,2},{10,3},{8,4}}){int depth=spec[0],variant=spec[1];int a0=ampH+ampV;
   String base="tests/fixtures/hevc-r115-amp"+variant+"-"+depth;byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of(base+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);byte[] sps=null,pps=null;
   OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int frame=0;
   for(var n:nals){
    int[][] planes=null;
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.ctuSize()==32&&p.minCbSize()==8&&p.maxTransformSize()==32&&p.ampEnabled(),"real AMP P prediction geometry");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,0,1024*1024);planes=seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).get(0).planes();}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);var out=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);horizontal+=out.partitionH();vertical+=out.partitionV();distinct+=out.partitionDistinct();ampH+=out.ampHorizontal();ampV+=out.ampVertical();small+=out.ampSmallFirst();large+=out.ampLargeFirst();planes=out.frames().get(0).planes();}
    if(planes!=null)samples+=exact(planes,ref,depth,frame++);
   }
   check(frame==4&&ampH+ampV>a0,"actual AMP partition per clip");
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};
   for(int off=0;off<data.length;off+=11)stream.push(data,off,Math.min(11,data.length-off),f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   stream.finish(f->n[0]+=exact(f.planes(),ref,depth,i[0]++));check(i[0]==4,"actual whole original P stream");samples+=n[0];
  }
  check(ampH>0&&ampV>0&&small>0&&large>0,"actual horizontal and vertical asymmetric motion and both partition ratios");
  System.out.println("PASS R115: "+ampH+" horizontal and "+ampV+" vertical actual AMP CUs; "+small+" small-first and "+large+" large-first; "+samples+" exact independent Main/Main10 samples.");
 }
}
