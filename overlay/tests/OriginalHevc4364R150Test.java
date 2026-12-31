package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R150Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  check(OriginalHevcQuantGroup.supported(1,16,8)&&OriginalHevcQuantGroup.supported(1,32,8)&&!OriginalHevcQuantGroup.supported(2,16,8),"verified depth-one geometry accepted; smaller than minimum rejected");
  int samples=0,totalI=0,totalP=0,totalB=0,totalChanges=0;
  for(int d:new int[]{8,10}){
   String f="tests/fixtures/hevc-r150-qg8-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc")),ref;try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},cnt={0};int ic=0,pc=0,bc=0,change=0;
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=frame->{check(frame.poc==n[0],"actual adaptive QP picture order");cnt[0]+=OriginalHevc4364R117Test.exact(frame.planes(),ref,d,n[0]++);};
   for(var nal:nals){
    if(nal.type==33)sps=nal.bytes;else if(nal.type==34)pps=nal.bytes;else if(nal.type==19||nal.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.qpDelta()&&p.qpDeltaDepth()==1&&p.ctuSize()==16&&p.minCbSize()==8&&p.maxReorder()>0,"actual depth-one QG, CTU16/min8, B reorder");
     seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);var res=OriginalHevcFlatIdr.decodeWithStats(sps,pps,nal.bytes);ic+=res.qpGroups();change+=res.qpChanges();seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,res.planes()).forEach(sink);
    }else if(nal.type==0||nal.type==1){var h=OriginalHevcInterHeader.parse(p,nal.bytes);check(!h.deblockDisabled(),"actual adaptive QP deblock enabled");if(h.sliceType()==0){var res=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);bc+=res.qpGroups();change+=res.qpChanges();res.frames().forEach(sink);}else{var res=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);pc+=res.qpGroups();change+=res.qpChanges();res.frames().forEach(sink);}}}
   seq.finish().forEach(sink);check(n[0]==9&&ic==(d==8?52:58)&&pc==(d==8?38:33)&&bc==(d==8?80:69)&&change==(d==8?64:61),"actual independently checked IDR/P/B coded groups and nonzero QP changes");
   samples+=cnt[0];totalI+=ic;totalP+=pc;totalB+=bc;totalChanges+=change;
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=cnt[0]=0;
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"chunked adaptive QP order");cnt[0]+=OriginalHevc4364R117Test.exact(frame.planes(),ref,d,n[0]++);};for(int i=0;i<data.length;i+=23)stream.push(data,i,Math.min(23,data.length-i),out);stream.finish(out);check(n[0]==9,"actual complete CRF sequence");samples+=cnt[0];
  }
  System.out.println("PASS R150: actual CRF/AQ depth-one 8x8 coding groups, "+totalI+" IDR, "+totalP+" P, "+totalB+" B coded QG deltas, "+totalChanges+" nonzero QP changes, "+samples+" exact Main/Main10 independent samples including actual QP-aware deblock.");
 }
}
