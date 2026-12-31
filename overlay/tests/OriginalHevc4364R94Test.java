package com.freeview.tv.proprietary;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
public final class OriginalHevc4364R94Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int samples=0,idrChanges=0,pChanges=0,saoChanges=0;
  for(int depth:new int[]{8,10}){
   byte[] raw=Files.readAllBytes(Path.of("tests/fixtures/hevc-r94-deblock"+depth+".hevc")),ref=Files.readAllBytes(Path.of("tests/fixtures/hevc-r94-deblock"+depth+".yuv"));
   var parser=new OriginalHevcByteStream(1024*1024);var units=new ArrayList<OriginalHevcPackets.Nal>();parser.push(raw,0,raw.length,units::add);parser.finish(units::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters params=null;OriginalHevcInterSequence seq=null;int index=0;
   for(var n:units){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){
     var h=OriginalHevcIdrSlice.parse(sps,pps,n.bytes);check(!h.deblockDisabled&&h.betaOffset==3&&h.tcOffset==3,"actual filter offsets");
     var f=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);check(f.deblockChanged()>0,"actual I boundary changes");
     samples+=OriginalHevc4364R93Test.exact(f.planes(),ref,depth,index++);idrChanges+=f.deblockChanged();saoChanges+=f.saoChanged();
     params=OriginalHevcInterHeader.parameters(sps,pps);seq=new OriginalHevcInterSequence(64,64,depth,4,0,64*64*6L);seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,f.planes());
    }else if(n.type==0||n.type==1){
     var h=OriginalHevcInterHeader.parse(params,n.bytes);check(!h.deblockDisabled()&&h.betaOffset()==3&&h.tcOffset()==3,"P filter offsets");
     var before=seq.references();try{OriginalHevcNonResidualP.decode(params,h,h.pocLsb(),seq);throw new AssertionError("strict old P filter path accepted");}catch(IOException expected){}
     check(seq.references().equals(before),"strict filter rejection atomic");
     var f=OriginalHevcNonResidualP.decodeWithResidual(params,h,h.pocLsb(),seq);
     samples+=OriginalHevc4364R93Test.exact(f.frames().get(0).planes(),ref,depth,index++);pChanges+=f.deblockChanged();saoChanges+=f.saoChanged();
    }
   }
   check(index==3,"three actual frames");
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] pics={0},sum={0};
   for(int i=0;i<raw.length;i+=11)stream.push(raw,i,Math.min(11,raw.length-i),f->sum[0]+=OriginalHevc4364R93Test.exact(f.planes(),ref,depth,pics[0]++));
   stream.finish(f->sum[0]+=OriginalHevc4364R93Test.exact(f.planes(),ref,depth,pics[0]++));check(pics[0]==3,"actual filtered reference continuation");samples+=sum[0];
  }
  check(idrChanges>0&&pChanges>0&&saoChanges>0,"both deblock/SAO actually changed samples");
  int[][] planes={new int[32*32],new int[16*16],new int[16*16]};
  for(int p=0;p<3;p++){int w=p==0?32:16;for(int y=0;y<w;y++)for(int x=0;x<w;x++)planes[p][y*w+x]=90+8*(x/(w/2));}
  var same=new OriginalHevcDeblock.Cell(false,false,0,0);var changed=new OriginalHevcDeblock.Cell(false,false,4,0);
  int[] qp={30,30,30,30};var no=OriginalHevcDeblock.flat16(planes,32,32,8,qp,3,3,0,0,new OriginalHevcDeblock.Cell[]{same,same,same,same});
  check(Arrays.deepEquals(no,planes),"equal motion no residual strength zero");
  var weak=OriginalHevcDeblock.flat16(planes,32,32,8,qp,3,3,0,0,new OriginalHevcDeblock.Cell[]{same,changed,same,changed});
  check(!Arrays.equals(weak[0],planes[0])&&Arrays.equals(weak[1],planes[1])&&Arrays.equals(weak[2],planes[2]),"motion boundary strength one luma only");
  System.out.println("PASS R94: actual flat Main/Main10 I/P deblock + SAO; "+samples+" exact independent samples, "+idrChanges+" I boundary changes, "+pChanges+" P boundary changes and "+saoChanges+" SAO changes; filtered references exact.");
 }
}
