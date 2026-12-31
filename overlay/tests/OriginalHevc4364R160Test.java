package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R160Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,List<String> refs,int depth,int frame,int count){
  try{var digest=java.security.MessageDigest.getInstance("SHA-256");int samples=0;for(int[] plane:planes)for(int v:plane){check(v>=0&&v<(1<<depth),"sample range");digest.update((byte)v);if(depth==10)digest.update((byte)(v>>8));samples++;}check(samples==count,"complete frame geometry");check(java.util.HexFormat.of().formatHex(digest.digest()).equals(refs.get(frame)),"exact independent frame digest "+depth+"/"+frame);return samples;}catch(java.security.NoSuchAlgorithmException e){throw new AssertionError(e);}
 }
 public static void main(String[] args)throws Exception{
  byte[] nal={2,1,(byte)128,0,0,3,1,32,48,64},rbsp={(byte)128,0,0,1,32,48,64};
  var parts=OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(4),2);
  check(Arrays.equals(parts.get(0),new byte[]{0,0,1})&&Arrays.equals(parts.get(1),new byte[]{32,48,64}),"EBSP offsets remove emulation-prevention byte");
  for(int[] bad:new int[][]{{2,2},{0,2},{4,3},{99,2}})try{OriginalHevcWavefrontRows.split(nal,rbsp,1,List.of(bad[0]),bad[1]);throw new AssertionError("invalid WPP bounds accepted");}catch(java.io.IOException expected){}
  for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32}){
   int[] levels=new int[n*n];Arrays.fill(levels,16);int shift=d+Integer.numberOfTrailingZeros(n)-5;int dc=(int)((16L*40*16+(1L<<(shift-1)))>>shift);
   int[] intra=OriginalHevcReconstruction.dequantize(levels,n,d,0,true,true),inter=OriginalHevcReconstruction.dequantize(levels,n,d,0,true,false);
   check(intra[0]==dc&&inter[0]==dc,"inferred DC");
   int a=n==4?16:115,b=n==4?16:91;
   check(intra[n*n-1]==((16L*40*a+(1L<<(shift-1)))>>shift)&&inter[n*n-1]==((16L*40*b+(1L<<(shift-1)))>>shift),"normative terminal matrix element");
  }
  int samples=0,rows=0,bPics=0,groups=0,changes=0;
  for(int ctu:new int[]{32,64})for(int d:new int[]{8,10}){
   int w=ctu==32?128:256,h=ctu==32?128:192,total=w*h*3/2;String f="tests/fixtures/hevc-r160-default"+ctu+"-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc"));List<String> ref=Files.readAllLines(Path.of(f+".sha256"));check(ref.size()==5,"five independent frame digests");
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int[] n={0},count={0};
   java.util.function.Consumer<OriginalHevcDisplayQueue.Frame> sink=frame->{check(frame.width==w&&frame.height==h&&frame.poc==n[0],"actual WPP geometry/order");count[0]+=exact(frame.planes(),ref,d,n[0]++,total);};
   for(var x:nals){if(x.type==33)sps=x.bytes;else if(x.type==34)pps=x.bytes;else if(x.type==19||x.type==20){
     p=OriginalHevcInterHeader.parameters(sps,pps);check(p.wavefront()&&p.scalingEnabled()&&p.ctuSize()==ctu,"actual default scaling list enabled and WPP SPS/PPS");
     var idr=OriginalHevcIdrSlice.parse(sps,pps,x.bytes);check(idr.rows().size()==h/ctu,"independently bounded IDR row substreams");rows+=idr.rows().size();
     seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),8,p.maxReorder(),1024*1024);var res=OriginalHevcFlatIdr.decodeWithStats(sps,pps,x.bytes);groups+=res.qpGroups();changes+=res.qpChanges();seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,res.planes()).forEach(sink);
    }else if(x.type==0||x.type==1){var header=OriginalHevcInterHeader.parse(p,x.bytes);check(header.rows().size()==h/ctu,"actual inter row substreams");rows+=header.rows().size();
     if(header.sliceType()==0){bPics++;var res=OriginalHevcBExplicit.decode(p,header,header.pocLsb(),seq);groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}else{var res=OriginalHevcNonResidualP.decodeWithResidual(p,header,header.pocLsb(),seq);groups+=res.qpGroups();changes+=res.qpChanges();res.frames().forEach(sink);}}}
   seq.finish().forEach(sink);check(n[0]==5,"five real WPP frames");samples+=count[0];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);n[0]=count[0]=0;
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"WPP chunk order");count[0]+=exact(frame.planes(),ref,d,n[0]++,total);};for(int i=0;i<data.length;i+=13)stream.push(data,i,Math.min(13,data.length-i),out);stream.finish(out);samples+=count[0];check(n[0]==5,"complete chunked wavefront I/P/B");
  }
  check(rows==70&&bPics==8,"actual wavefront rows and B frames");System.out.println("PASS R160: "+rows+" actual WPP row arithmetic substreams, "+bPics+" real B pictures and "+samples+" exact independent I/P/B Main/Main10 YUV samples direct/chunked. Normative default intra/inter matrices with 8x8, expanded 16x16/32x32 and flat 4x4, explicit custom lists remain rejected.");
 }
}
