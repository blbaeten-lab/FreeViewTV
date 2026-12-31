package com.freeview.tv.proprietary;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
public final class OriginalHevc4364R93Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int exact(int[][] actual,byte[] reference,int depth,int index){
  int[][] expected=OriginalHevc4364R74Test.planes(reference,64,64,depth,index);int samples=0;
  for(int k=0;k<3;k++){check(Arrays.equals(actual[k],expected[k]),"independent SAO samples depth "+depth+" picture "+index+" plane "+k);samples+=actual[k].length;}return samples;
 }
 public static void main(String[] args)throws Exception{
  int all=0,changed=0,changedIdr=0,changedP=0;
  for(int depth:new int[]{8,10}){
   byte[] data=Files.readAllBytes(Path.of("tests/fixtures/hevc-r93-sao"+depth+".hevc")),ref=Files.readAllBytes(Path.of("tests/fixtures/hevc-r93-sao"+depth+".yuv"));
   var parser=new OriginalHevcByteStream(1024*1024);var units=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,units::add);parser.finish(units::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters params=null;OriginalHevcInterSequence sequence=null;int pictures=0;
   for(var n:units){
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){
     var s=OriginalHevcIdrSlice.parse(sps,pps,n.bytes);check(s.deblockDisabled&&(s.saoLuma||s.saoChroma),"actual SAO flags");
     var decoded=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);
     all+=exact(decoded.planes(),ref,depth,pictures++);changedIdr+=decoded.saoChanged();
     params=OriginalHevcInterHeader.parameters(sps,pps);sequence=new OriginalHevcInterSequence(64,64,depth,4,0,64*64*6L);
     sequence.intra(0,OriginalHevcShortTermRps.empty(),true,true,decoded.planes());
    }else if(n.type==0||n.type==1){
     check(sequence!=null,"first IDR");var h=OriginalHevcInterHeader.parse(params,n.bytes);
     check(h.saoLuma()||h.saoChroma(),"actual P SAO flags");
     var refs=sequence.references();try{OriginalHevcNonResidualP.decode(params,h,h.pocLsb(),sequence);throw new AssertionError("strict previous P API allowed SAO");}catch(IOException expected){}
     check(sequence.references().equals(refs),"strict rejection atomic");
     if(pictures==1){
      try{var cut=OriginalHevcInterHeader.parse(params,Arrays.copyOf(n.bytes,Math.max(3,n.bytes.length/2)));OriginalHevcNonResidualP.decodeWithResidual(params,cut,h.pocLsb(),sequence);throw new AssertionError("truncated SAO P accepted");}catch(IOException expected){}
      check(sequence.references().equals(refs),"truncated SAO picture reference atomic");
     }
     var p=OriginalHevcNonResidualP.decodeWithResidual(params,h,h.pocLsb(),sequence);
     check(p.frames().size()==1,"P output");all+=exact(p.frames().get(0).planes(),ref,depth,pictures++);changedP+=p.saoChanged();
    }
   }
   check(pictures==3,"all SAO frames");
   // End-to-end original stream must apply filters before storing reference surfaces.
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] index={0},samples={0};
   for(int off=0;off<data.length;off+=13)stream.push(data,off,Math.min(13,data.length-off),f->samples[0]+=exact(f.planes(),ref,depth,index[0]++));
   stream.finish(f->samples[0]+=exact(f.planes(),ref,depth,index[0]++));check(index[0]==3,"complete stream");all+=samples[0];
  }
  changed=changedIdr+changedP;
  check(changedIdr>0&&changedP>0,"actual SAO filters not merely enabled: I="+changedIdr+" P="+changedP);
  System.out.println("PASS R93: actual IDR/P SAO in Main/Main10, "+all+" exact independently decoded YUV samples, "+changed+" actual sample changes (I "+changedIdr+", P "+changedP+"); filtered reference state verified.");
 }
}
