package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R158Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,List<String> refs,int depth,int frame){
  try{var digest=java.security.MessageDigest.getInstance("SHA-256");int samples=0;for(int[] plane:planes)for(int v:plane){check(v>=0&&v<(1<<depth),"sample range");digest.update((byte)v);if(depth==10)digest.update((byte)(v>>8));samples++;}check(samples==73728,"complete frame geometry");check(java.util.HexFormat.of().formatHex(digest.digest()).equals(refs.get(frame)),"exact independent frame digest "+depth+"/"+frame);return samples;}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public static void main(String[] args)throws Exception{
  byte[] nal={2,1,(byte)128,0,0,3,1,32,48,64},rbsp={(byte)128,0,0,1,32,48,64};
  var parts=OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(4),2);
  check(Arrays.equals(parts.get(0),new byte[]{0,0,1})&&Arrays.equals(parts.get(1),new byte[]{32,48,64}),"EBSP offsets remove emulation-prevention byte");
  for(int[] bad:new int[][]{{2,2},{0,2},{4,3},{99,2}})try{OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(bad[0]),bad[1]);throw new AssertionError("invalid WPP bounds accepted");}catch(java.io.IOException expected){}
  int samples=0,rows=0,bPics=0,groups=0,changes=0;
  for(String cfg:new String[]{"32-16","64-16","64-32","64-32-nowpp"})for(int d:new int[]{8,10}){
   int ctu=Integer.parseInt(cfg.split("-")[0]),qg=Integer.parseInt(cfg.split("-")[1]);boolean wpp=!cfg.endsWith("nowpp");String f="tests/fixtures/hevc-r158-qg-"+cfg+"-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc"));List<String> ref=Files.readAllLines(Path.of(f+".sha256"));check(ref.size()==5,"five independent frame digests");
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},count={0};
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=frame->{check(frame.width==256&&frame.height==192&&frame.poc==n[0],"actual WPP geometry/order");count[0]+=exact(frame.planes(),ref,d,n[0]++);};
   for(var x:nals){if(x.type==33)sps=x.bytes;else if(x.type==34)pps=x.bytes;else if(x.type==19||x.type==20){
     p=OriginalHevcInterHeader.parameters(sps,pps);check(p.wavefront()==wpp&&p.qpDelta()&&p.ctuSize()==ctu&&p.qpDeltaDepth()==Integer.numberOfTrailingZeros(ctu/qg),"actual adaptive WPP enabled SPS/PPS");
     var idr=OriginalHevcIdrSlice.parse(sps,pps,x.bytes);check(idr.rows().size()==(wpp?192/ctu:1),"independently bounded IDR row substreams");if(wpp)rows+=idr.rows().size();
     seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);var res=OriginalHevcFlatIdr.decodeWithStats(sps,pps,x.bytes);groups+=res.qpGroups();changes+=res.qpChanges();seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,res.planes()).forEach(sink);
    }else if(x.type==0||x.type==1){var h=OriginalHevcInterHeader.parse(p,x.bytes);check(h.rows().size()==(wpp?192/ctu:1),"actual inter row substreams");if(wpp)rows+=h.rows().size();
     if(h.sliceType()==0){bPics++;var res=OriginalHevcBExplicit.decode(p,h,h.pocLsb(),seq);groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}else{var res=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}}}
   seq.finish().forEach(sink);check(n[0]==5,"five real WPP frames");samples+=count[0];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=count[0]=0;
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"WPP chunk order");count[0]+=exact(frame.planes(),ref,d,n[0]++);};for(int i=0;i<data.length;i+=13)stream.push(data,i,Math.min(13,data.length-i),out);stream.finish(out);samples+=count[0];check(n[0]==5,"complete chunked wavefront I/P/B");
  }
  check(rows==120&&bPics==16&&groups>0&&changes>0,"actual wavefront rows and B frames");System.out.println("PASS R158: "+rows+" actual WPP row arithmetic substreams, "+bPics+" real B pictures and "+samples+" exact independent I/P/B Main/Main10 YUV samples direct/chunked. Intermediate-size adaptive QP with/without WPP coded groups "+groups+", nonzero changes "+changes+". No real-time claim.");
 }
}
