package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;import java.net.*;import java.nio.file.*;import java.security.*;import java.util.*;
public final class OriginalHevc4364R144Test{
 static final int W=1920,H=1080;
 static final String[][] YUV={
 {"c8ba55953b683204789ce2ee3194cc56e1fc918377dec57917940e22117d338e","d174004bf33a7109e09bb4645910425396692677c31873d4e03dd69440a7f03a","9f2716a9fc38056f8b82e4f8f284fae5d7457197c68fdcb9e0842c025750b0d5","21e6f7bbd9c2cf9f9b2f86e435b71f642e5bd18ec54fb77806195e2821a6d2dd"},
 {"4bc74bea480a206a4860adcb14207f49cf7926acb2b05eab2783a7af0edc2498","ba6377b092c0f0a30b812406d83ffd1666e67d74476adfd102953b852c3d7f2a","23bec1d87fb887d1fff1f8c421851ef532d65ecf9435884763f62e3a4d5f7b6e","8cd8f9d1c2c29c26ab95f1cefcd8bed574051ece995d5a6f7606fb7177a48457"}};
 static final String[][] RGB={
 {"3680500eef9075b7d8792991180af6f61d20215331efbe0e2d311bdfab3479c0","d675c93690972998d3f1d902e821fbce28e983df070f66cb7ed1a96b2c66d44d","ff8bad4dcaf2d27406156634d7c7482f9b84bc059ef4451dd534abc8d1247949","489d1e7d1c3fa79a0c9e78b00cda55d47752e7d97c27b3b16ec8b9162e5725b7"},
 {"1f87485c886e6145bae6457e58c2b278bd58073e530d71b2401a33ae3f1ee686","a377edb7b4cfb016065358852338fe729bc59d209a8d7b99d256e9e1f871e8c1","567ea37d2c55483bbc2b78a6dbabd302cdd1186aad72b74adeae5689bab02bcc","0f8ef8acc75c1faee318e259691a11213228d1e3e966a66b28f662378d5019f4"}};
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static void raw(OriginalHevcDisplayQueue.Frame f,int i,int d,MessageDigest md){
  check(f.width==W&&f.height==H&&f.depth==d&&f.poc==i&&i<4,"visible geometry/absolute POC");int b=d==10?2:1;
  for(int[] plane:f.planes()){byte[] bytes=new byte[plane.length*b];for(int k=0;k<plane.length;k++){bytes[k*b]=(byte)plane[k];if(b==2)bytes[k*b+1]=(byte)(plane[k]>>8);}md.update(bytes);}
  check(HexFormat.of().formatHex(md.digest()).equals(YUV[d==8?0:1][i]),"independent full-HD B YUV digest");
 }
 static void rgb(OriginalMjpeg.Frame f,int i,int d,MessageDigest md){
  check(f.width==W&&f.height==H&&i<4,"visible RGB geometry");byte[] bytes=new byte[f.argb.length*4];for(int k=0;k<f.argb.length;k++){int x=f.argb[k];bytes[4*k]=(byte)(x>>>24);bytes[4*k+1]=(byte)(x>>>16);bytes[4*k+2]=(byte)(x>>>8);bytes[4*k+3]=(byte)x;}
  check(HexFormat.of().formatHex(md.digest(bytes)).equals(RGB[d==8?0:1][i]),"independent full-HD B ARGB digest");
 }
 public static void main(String[] args)throws Exception{
  check(OriginalHevcPlaybackBounds.references(1920,1088,1,4)==4&&OriginalHevcPlaybackBounds.references(1920,1088,0,6)==2,"new limited wide B and unchanged wide P cap");
  for(int[] bad:new int[][]{{1920,1088,1,5},{1920,1088,2,4},{1920,1088,3,4},{1920,1088,4,4},{3840,2160,1,4}})try{OriginalHevcPlaybackBounds.references(bad[0],bad[1],bad[2],bad[3]);throw new AssertionError("invalid wide DPB admitted");}catch(java.io.IOException expected){}
  MessageDigest md=MessageDigest.getInstance("SHA-256");long samples=0,pixels=0,pcm=0;int bPics=0;
  for(int d:new int[]{8,10}){
   String f="tests/fixtures/hevc-r144-1080-b-"+d;byte[] bytes=Files.readAllBytes(Path.of(f+".hevc"));var parser=new OriginalHevcByteStream(2*1024*1024);var nal=new ArrayList<OriginalHevcPackets.Nal>();parser.push(bytes,0,bytes.length,nal::add);parser.finish(nal::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters p=null;int b=0;
   for(var n:nal){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20){p=OriginalHevcInterHeader.parameters(sps,pps);check(p.width()==1920&&p.height()==1080&&p.displayHeight()==1080&&p.maxDpbPictures()==4&&p.maxReorder()==1,"actual SPS bounded full-HD B profile");}else if(n.type==0||n.type==1&&p!=null){if(OriginalHevcInterHeader.parse(p,n.bytes).sliceType()==0)b++;}}
   check(b>0,"actual full-HD B picture");bPics+=b;
   var decoder=new OriginalHevcMovingStream(2*1024*1024,2*1024*1024);int[] n={0};for(int i=0;i<bytes.length;i+=32768)decoder.push(bytes,i,Math.min(32768,bytes.length-i),frame->raw(frame,n[0]++,d,md));decoder.finish(frame->raw(frame,n[0]++,d,md));check(n[0]==4,"all raw full-HD B frames");samples+=(long)n[0]*W*H*3/2;
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);pipe.play(0);int[] pics={0},audio={0};
    var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(t==pics[0]*200000000L,"finite full-HD B display PTS");rgb(f,pics[0]++,d,md);}public void audio(long t,OriginalFlac.Audio a){check(a.rate==48000&&a.channels==2,"FLAC metadata");for(int x:a.samples){check(x==0,"synthetic silence");audio[0]++;}}};
    while(!pipe.ended())check(pipe.pump(2000000,8,sink)>0||pipe.ended(),"finite full-HD B progress");check(pics[0]==4&&audio[0]==76800,"complete finite output");pixels+=(long)pics[0]*W*H;pcm+=audio[0];
   }
   byte[] ts=Files.readAllBytes(Path.of(f+".ts"));var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
   server.createContext("/list",e->{byte[] m="#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:0.8,\nfull.ts\n#EXT-X-ENDLIST\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);e.sendResponseHeaders(200,m.length);e.getResponseBody().write(m);e.close();});
   server.createContext("/full.ts",e->{e.sendResponseHeaders(200,ts.length);e.getResponseBody().write(ts);e.close();});server.start();
   try(var live=OriginalLiveHevcAv.checkpointed(1,2*1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
    live.source(0,URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list"),0);live.refresh(0);var batch=live.next(0);check(batch.video().video().size()==4&&live.next(0)==null,"real bounded full-HD B HLS");for(int i=0;i<4;i++)raw(batch.video().video().get(i).frame(),i,d,md);samples+=(long)4*W*H*3/2;
    var present=new OriginalLivePresentation(0,48L*1024*1024,false);check(present.offer(batch,0),"full-HD B queue");
    present.finish(0);present.play(0);int[] pics={0},audio={0};
    var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){rgb(f,pics[0]++,d,md);}public void audio(long t,int rate,int c,short[] x){check(rate==48000&&c==2,"AAC metadata");for(short a:x){check(a==0,"exact silent AAC");audio[0]++;}}};
    while(present.queuedEvents()>0)check(present.pump(2000000,8,sink)>0,"bounded HLS progress");check(present.ended(2000000)&&pics[0]==4&&audio[0]==79872,"actual live output counts");pixels+=(long)pics[0]*W*H;pcm+=audio[0];
   }finally{server.stop(0);}
  }
  System.out.println("PASS R144: "+bPics+" real full-HD B pictures, "+samples+" exact independent visible YUV samples, "+pixels+" exact independent ARGB pixels and "+pcm+" silent PCM samples through finite and live transport. Bounded coded DPB; not realtime acceptance.");
 }
}
