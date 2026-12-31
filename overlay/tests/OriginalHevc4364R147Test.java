package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R147Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] read(String f)throws Exception{try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f)))){return in.readAllBytes();}}
 public static void main(String[] args)throws Exception{
  int samples=0,modified=0,changed0=0,changed1=0,duplicate0=0,duplicate1=0,temporal=0;
  for(int d:new int[]{8,10})for(String mode:new String[]{"rotate","repeat"}){
   String base="tests/fixtures/hevc-r147-"+mode+"-"+d;
   byte[] data=Files.readAllBytes(Path.of(base+".hevc")),ref=read(base+".yuv.gz"),original=read("tests/fixtures/hevc-r134-b2-"+d+".yuv.gz");
   check(!Arrays.equals(ref,original),"independent decoded output actually changes with modified references");
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},count={0};
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=f->{check(f.poc==n[0],"absolute display order");count[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,d,n[0]++);};
   for(var nal:nals){
    if(nal.type==33)sps=nal.bytes;else if(nal.type==34)pps=nal.bytes;
    else if(nal.type==19||nal.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.listModification()&&p.maxReorder()>0,"actual PPS explicit lists");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,nal.bytes)).forEach(sink);}
    else if(nal.type==0||nal.type==1){
     var h=OriginalHevcInterHeader.parse(p,nal.bytes);int poc=h.pocLsb();
     if(h.sliceType()==0){
      check(h.l0Modification().size()==h.l0Count()&&h.l1Modification().size()==h.l1Count(),"actual both B lists explicitly signaled");
      int[] a=h.l0Modification().stream().mapToInt(Integer::intValue).toArray(),b=h.l1Modification().stream().mapToInt(Integer::intValue).toArray();
      int[] m0=h.references().list(poc,seq.references(),false,h.l0Count(),a),m1=h.references().list(poc,seq.references(),true,h.l1Count(),b);
      if(!Arrays.equals(m0,h.references().list(poc,seq.references(),false,h.l0Count(),null)))changed0++;
      if(!Arrays.equals(m1,h.references().list(poc,seq.references(),true,h.l1Count(),null)))changed1++;
      if(Arrays.stream(m0).distinct().count()<m0.length)duplicate0++;
      if(Arrays.stream(m1).distinct().count()<m1.length)duplicate1++;
      var out=OriginalHevcBExplicit.decode(p,h,poc,seq);temporal+=out.temporalMerge()+out.temporalMvp();out.frames().forEach(sink);modified++;
     }else{check(h.l0Modification().isEmpty(),"P list default preserved");OriginalHevcNonResidualP.decodeWithResidual(p,h,poc,seq).frames().forEach(sink);}
    }
   }
   seq.finish().forEach(sink);check(n[0]==9,"actual nine-picture list-modified GOP");samples+=count[0];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=count[0]=0;
   OriginalHevcMovingStream.Sink o=f->{check(f.poc==n[0],"chunked actual display order");count[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,d,n[0]++);};for(int i=0;i<data.length;i+=19)stream.push(data,i,Math.min(19,data.length-i),o);stream.finish(o);check(n[0]==9,"all chunked frames");samples+=count[0];
  }
  check(modified==20&&changed0>0&&changed1>0&&duplicate0>0&&duplicate1>0&&temporal>0,"actual reorder, repeated references and temporal use");
  System.out.println("PASS R147: "+modified+" actual B pictures with explicit both-list modification, "+changed0+" changed L0/"+changed1+" changed L1 lists, "+duplicate0+" repeated L0/"+duplicate1+" repeated L1 actual lists, "+temporal+" temporal predictions, "+samples+" independent exact Main/Main10 samples.");
 }
}
