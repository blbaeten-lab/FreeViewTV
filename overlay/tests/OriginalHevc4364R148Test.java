package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R148Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  int scalar=0,iSkip=0,pSkip=0,bSkip=0,samples=0;
  for(int d:new int[]{8,10}){
   int shift=13-d;
   for(int base=-32768;base<32768;base+=16){int[] in=new int[16];for(int j=0;j<16;j++)in[j]=base+j;int[] out=OriginalHevcReconstruction.inverseSkip4(in,d);for(int j=0;j<16;j++){check(out[j]==Math.floorDiv(in[j]+(1<<(shift-1)),1<<shift),"independent signed skip scaling");scalar++;}}
   try{OriginalHevcReconstruction.inverseSkip4(new int[64],d);throw new AssertionError("unsupported skip size");}catch(IllegalArgumentException expected){}
   String f="tests/fixtures/hevc-r148-tskip-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},count={0};int is=0,ps=0,bs=0;
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=frame->{check(frame.poc==n[0],"actual display POC");count[0]+=OriginalHevc4364R117Test.exact(frame.planes(),ref,d,n[0]++);};
   for(var nal:nals){if(nal.type==33)sps=nal.bytes;else if(nal.type==34)pps=nal.bytes;else if(nal.type==19||nal.type==20){
     p=OriginalHevcInterHeader.parameters(sps,pps);check(p.transformSkip()&&p.maxReorder()>0,"actual enabled PPS flag");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);
     var res=OriginalHevcFlatIdr.decodeWithStats(sps,pps,nal.bytes);is+=res.transformSkips();seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,res.planes()).forEach(sink);
    }else if(nal.type==0||nal.type==1){var h=OriginalHevcInterHeader.parse(p,nal.bytes);if(h.sliceType()==0){var res=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);bs+=res.transformSkips();res.frames().forEach(sink);}else{var res=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);ps+=res.transformSkips();res.frames().forEach(sink);}}}
   seq.finish().forEach(sink);check(n[0]==9&&is==(d==8?58:51)&&ps==(d==8?7:8)&&bs==(d==8?113:90),"actual Main/Main10 I/P/B coded transform skip counts");samples+=count[0];iSkip+=is;pSkip+=ps;bSkip+=bs;
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=count[0]=0;
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"chunked POC");count[0]+=OriginalHevc4364R117Test.exact(frame.planes(),ref,d,n[0]++);};for(int pos=0;pos<data.length;pos+=17)stream.push(data,pos,Math.min(17,data.length-pos),out);stream.finish(out);check(n[0]==9,"all actual chunked pictures");samples+=count[0];
  }
  System.out.println("PASS R148: "+iSkip+" actual IDR, "+pSkip+" P, "+bSkip+" B coded 4x4 transform skips, "+samples+" exact independent Main/Main10 YUV samples across direct/chunked decode and "+scalar+" signed scalar scaling comparisons.");
 }
}
