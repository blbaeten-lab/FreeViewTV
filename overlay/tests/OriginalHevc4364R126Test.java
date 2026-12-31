package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R126Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] raw(String path)throws Exception{try(var in=new GZIPInputStream(Files.newInputStream(Path.of(path)))){return in.readAllBytes();}}
 public static void main(String[] args)throws Exception{
  int altered=0,samples=0,secondary=0,explicit=0,swappedScaled=0;
  for(int d:new int[]{8,10})for(String mode:new String[]{"swap","repeat"}){
   var expectedList=mode.equals("swap")?List.of(1,0):List.of(0,0);
   String base="tests/fixtures/hevc-r126-"+mode+"-"+d;
   byte[] compressed=Files.readAllBytes(Path.of(base+".hevc")),ref=raw(base+".yuv.gz"),original=raw("tests/fixtures/hevc-r117-ref2-"+d+".yuv.gz");
   check(!Arrays.equals(ref,original),"list modification actually changes independent decoded output");
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(compressed,0,compressed.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int frame=0,modified=0,secondary0=secondary;
   for(var n:nals){int[][] planes=null;
    if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.listModification(),"actual PPS list modification flag");seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,0,1024*1024);planes=seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).get(0).planes();}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);if(h.pocLsb()>1){check(h.l0Modification().equals(expectedList),"actual modified P list indices");modified++;}else check(h.l0Modification().isEmpty(),"single reference no list change");var r=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);secondary+=r.secondaryReferences();explicit+=r.explicitSecondary();if(mode.equals("repeat"))check(r.scaledPredictors()==0,"duplicate POC never needs scaled MVP");else swappedScaled+=r.scaledPredictors();planes=r.frames().get(0).planes();}
    if(planes!=null)samples+=OriginalHevc4364R117Test.exact(planes,ref,d,frame++);
   }
   check(frame==6&&modified==4&&secondary>secondary0,"actual modified compressed P pictures and secondary selection");altered+=modified;
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},count={0};for(int off=0;off<compressed.length;off+=7)stream.push(compressed,off,Math.min(7,compressed.length-off),f->count[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,d,i[0]++));stream.finish(f->count[0]+=OriginalHevc4364R117Test.exact(f.planes(),ref,d,i[0]++));check(i[0]==6,"whole modified list stream");samples+=count[0];
  }
  check(swappedScaled>0&&secondary>0&&explicit>0,"actual selected modified multi-ref motion");
  System.out.println("PASS R126: "+altered+" actual swapped/repeated reference-list P slices; "+secondary+" secondary selections, "+explicit+" explicit, "+swappedScaled+" scaled swapped predictors; "+samples+" exact independent Main/Main10 samples.");
 }
}
