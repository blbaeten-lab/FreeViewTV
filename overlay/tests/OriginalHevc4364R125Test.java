package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R125Test {
 static final String SHA8="0911e6bcc499196e20063b68ed9f38b9d037d50a229f1676f9ac74a075e21372",SHA10="8c8a7363c00335754203955ff0bb404e649eb0989e4aaf695781d3475b6842f8";
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] raw(int depth)throws Exception{try(var i=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r125-combined3-"+depth+".yuv.gz")))){return i.readAllBytes();}}
 public static void main(String[] args)throws Exception{
  verifyCombinedSyntax();
  for(int depth:new int[]{8,10}){
   byte[] raw=raw(depth);String sha=depth==8?SHA8:SHA10;
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-combined"+depth+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)check(pipe.seekUs(0,now)==0,"rewind");pipe.play(now);int[] pics={0},audio={0};var e=new OriginalBitmapEvidence(6);
     var sink=new OriginalMediaPipeline.Sink(){public void video(long pts,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);e.append(f.argb);}public void audio(long pts,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"FLAC format");for(int v:a.samples){check(v==0,"silent synthetic FLAC");audio[0]++;}}};
     while(!pipe.ended())check(pipe.pump(now+4000000,4,sink)>0||pipe.ended(),"finite progress");check(pics[0]==6&&audio[0]==115200&&e.digest().equals(sha),"finite counts/digest "+pics[0]+"/"+audio[0]);}
   }
   try(var demo=new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-combined"+depth+".ts")),null,false,false,depth,true,true,false,false,true)){
    var p=new OriginalLivePresentation(0,2*1024*1024,false);
    for(int pass=0;pass<2;pass++){long now=pass*5000000L;if(pass!=0)p.reset(now);var batch=demo.decode(now);check(batch.size()==1&&p.offer(batch.get(0),now),"HLS admission");p.finish(now);p.play(now);int[] pics={0},audio={0};var e=new OriginalBitmapEvidence(6);
     var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){OriginalHevc4364R103Test.pixel(f,raw,pics[0]++,depth);e.append(f.argb);}public void audio(long t,int rate,int c,short[] pcm){check(rate==48000&&c==2,"AAC format");for(short v:pcm){check(v==0,"silent AAC");audio[0]++;}}};
     while(p.queuedEvents()>0)p.pump(now+4000000,8,sink);
     check(p.ended(now+4000000)&&pics[0]==6&&audio[0]==118784&&e.digest().equals(sha),"HLS counts/digest");}
   }
   try{new OriginalSyntheticHlsDemo(Files.newInputStream(Path.of("app/src/main/assets/original-hls-temporal"+depth+".ts")),null,false,false,depth,true,true,false,false,true);throw new AssertionError("incorrect pinned profile accepted");}catch(java.io.IOException expected){check(expected.getMessage().contains("SHA mismatch"),"wrong profile digest");}
  }
  System.out.println("PASS R125: six-frame actual combined weighted/temporal/deblock/SAO/AMP Main/Main10 MKV and pinned HLS first/replay, 196608 exact original ARGB pixels and ordered digests.");
 }

 static void verifyCombinedSyntax()throws Exception{
  int samples=0,weighted=0,temporal=0,sao=0,deblock=0,amp=0;
  for(int depth:new int[]{8,10})for(int variant:new int[]{1,3}){
   int[] stats={0,0,0,0,0};String f="tests/fixtures/hevc-r125-combined"+variant+"-"+depth;
   byte[] compressed=Files.readAllBytes(Path.of(f+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new java.util.ArrayList<OriginalHevcPackets.Nal>();parser.push(compressed,0,compressed.length,nals::add);parser.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence seq=null;int pics=0;
   for(var n:nals){
    int[][] planes=null;if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;
    else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);seq=new OriginalHevcInterSequence(p.width(),p.height(),p.depth(),4,0,1024*1024);planes=seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,OriginalHevcFlatIdr.decode(sps,pps,n.bytes)).get(0).planes();}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);check(h.temporal()&&h.weights()!=null&&!h.deblockDisabled(),"actual combined flags");var r=OriginalHevcNonResidualP.decodeWithResidual(p,h,h.pocLsb(),seq);stats[0]+=r.weightedLumaBlocks()+r.weightedChromaBlocks();stats[1]+=r.temporalMerge()+r.temporalMvp();stats[2]+=r.saoChanged();stats[3]+=r.deblockChanged();stats[4]+=r.ampHorizontal()+r.ampVertical();planes=r.frames().get(0).planes();}
    if(planes!=null)samples+=OriginalHevc4364R117Test.exact(planes,ref,depth,pics++);
   }
   check(pics==6,"combined six actual pictures");for(int v:stats)check(v>0,"each combined feature actually exercised");
   weighted+=stats[0];temporal+=stats[1];sao+=stats[2];deblock+=stats[3];amp+=stats[4];
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] frame={0},n={0};for(int off=0;off<compressed.length;off+=11)stream.push(compressed,off,Math.min(11,compressed.length-off),x->n[0]+=OriginalHevc4364R117Test.exact(x.planes(),ref,depth,frame[0]++));stream.finish(x->n[0]+=OriginalHevc4364R117Test.exact(x.planes(),ref,depth,frame[0]++));check(frame[0]==6,"chunked combined stream");samples+=n[0];
  }
  System.out.println("Combined proof: "+samples+" exact YUV samples, "+weighted+" weighted blocks, "+temporal+" temporal picks, "+sao+" SAO and "+deblock+" deblock changes, "+amp+" AMP CUs.");
 }
}
