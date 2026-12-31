package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R164Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,List<String> refs,int depth,int frame,int count){
  try{var digest=java.security.MessageDigest.getInstance("SHA-256");int samples=0;for(int[] plane:planes)for(int v:plane){check(v>=0&&v<(1<<depth),"sample range");digest.update((byte)v);if(depth==10)digest.update((byte)(v>>8));samples++;}check(samples==count,"complete frame geometry");check(java.util.HexFormat.of().formatHex(digest.digest()).equals(refs.get(frame)),"exact independent frame digest "+depth+"/"+frame);return samples;}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public static void main(String[] args)throws Exception{
  byte[] nal={2,1,(byte)128,0,0,3,1,32,48,64},rbsp={(byte)128,0,0,1,32,48,64};
  var parts=OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(4),2);
  check(Arrays.equals(parts.get(0),new byte[]{0,0,1})&&Arrays.equals(parts.get(1),new byte[]{32,48,64}),"EBSP offsets remove emulation-prevention byte");
  for(int[] bad:new int[][]{{2,2},{0,2},{4,3},{99,2}})try{OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(bad[0]),bad[1]);throw new AssertionError("invalid WPP bounds accepted");}catch(java.io.IOException expected){}
  int samples=0,rows=0,bPics=0,groups=0,changes=0,high=0,refLayer=0;
  for(int d:new int[]{8,10}){
   int ctu=16,w=64,h=64,total=w*h*3/2;String f="tests/fixtures/hevc-r164-layers-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc"));List<String> ref=Files.readAllLines(Path.of(f+".sha256"));check(ref.size()==9,"nine independent frame digests");
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},count={0};
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=frame->{check(frame.width==w&&frame.height==h&&frame.poc==n[0],"actual WPP geometry/order");count[0]+=exact(frame.planes(),ref,d,n[0]++,total);};
   for(var x:nals){if(x.type==33)sps=x.bytes;else if(x.type==34)pps=x.bytes;else if(x.type==19||x.type==20){
     p=OriginalHevcInterHeader.parameters(sps,pps);check(!p.wavefront()&&p.maxTemporalId()==2&&p.ctuSize()==ctu,"actual three temporal sublayers");

     var idr=OriginalHevcIdrSlice.parse(sps,pps,x.bytes);check(idr.rows().size()==1,"independently bounded IDR row substreams");rows+=idr.rows().size();
     seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);var res=OriginalHevcFlatIdr.decodeWithStats(sps,pps,x.bytes);groups+=res.qpGroups();changes+=res.qpChanges();seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,res.planes()).forEach(sink);
    }else if(x.type==0||x.type==1||x.type==2||x.type==3){var header=OriginalHevcInterHeader.parse(p,x.bytes);check(header.rows().size()==1,"actual inter row substreams");rows+=header.rows().size();if(x.type==2||x.type==3){check(x.temporalId==(x.type==2?2:1)&&header.sliceType()==0,"actual high temporal B role");if(x.type==2)high++;else refLayer++;byte[] wrong=x.bytes.clone();wrong[1]=1;try{OriginalHevcInterHeader.parse(p,wrong);throw new AssertionError("wrong layer accepted");}catch(java.io.IOException expected){}}var copy=header.rows();byte saved=copy.get(0)[0];copy.get(0)[0]^=1;check(header.rows().get(0)[0]==saved,"defensive API-compatible row copy");try{copy.add(new byte[1]);throw new AssertionError("mutable row list");}catch(UnsupportedOperationException expected){}
     if(header.sliceType()==0){bPics++;var res=OriginalHevcBExplicit.decode(p,header,header.pocLsb(),seq);if(x.type==3)check(seq.references().contains(header.pocLsb()),"actual TSA_R reference retained");if(x.type==2)check(!seq.references().contains(header.pocLsb()),"actual TSA_N not retained");groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}else{var res=OriginalHevcNonResidualP.decodeWithResidual(p,header,header.pocLsb(),seq);groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}}}
   seq.finish().forEach(sink);check(n[0]==9,"five real WPP frames");samples+=count[0];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=count[0]=0;
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"WPP chunk order");count[0]+=exact(frame.planes(),ref,d,n[0]++,total);};for(int i=0;i<data.length;i+=13)stream.push(data,i,Math.min(13,data.length-i),out);stream.finish(out);samples+=count[0];check(n[0]==9,"complete chunked wavefront I/P/B");
  }
  check(rows==18&&bPics==12&&high==8&&refLayer==4,"actual wavefront rows and B frames");System.out.println("PASS R164: "+high+" actual temporal-layer-2 TSA_N nonreference B and "+refLayer+" temporal-layer-1 TSA_R reference B pictures, "+bPics+" real hierarchical B pictures and "+samples+" exact independent I/P/B Main/Main10 YUV samples direct/chunked. Three bounded SPS sublayers, mismatched layer rejected.");
 }
}
