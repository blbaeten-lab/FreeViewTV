package com.freeview.tv.proprietary;
import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
public final class OriginalHevc4364R91Test {
 static final String[] YUV={"691c2a3965ffe2dda9a2337906cd08cdb50adddfd44fccc4922f8c9195095d21","3a507dfb4716a46229a99b700734e38dbd65e443158227b40c460da78a109c11","c7850b188ec3d367ed9f8ff5d942fe970052370bf84dcfa1bc5e21a2db350030","52ca9cf5e428e769f32f76c2000d68e64ef897a61be182022776e5bfa6795fca"};
 static final String[] RGB={"84c898ba9dbed57327fbeddde60887a1258c297510dc036dada9948bd4a49d8f","48de874e998f78a3884135d8c8cb1dd74412d23fe78b5588e553bc1286523053","b08d055983d4fa44646419dca6186cde4805807eb8c46815484caf4e665c7417","102c8e71de53b9cce49bbf8a47ed9c9483e19abee25a1afa5080a33324b5ccf9"};
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] file(String name)throws Exception{return Files.readAllBytes(Path.of("tests/fixtures",name));}
 static void yuv(OriginalHevcDisplayQueue.Frame f,int i,MessageDigest d){check(f.width==1920&&f.height==1080,"visible geometry");for(int[] plane:f.planes()){byte[] b=new byte[plane.length];for(int j=0;j<b.length;j++)b[j]=(byte)plane[j];d.update(b);}check(HexFormat.of().formatHex(d.digest()).equals(YUV[i]),"independent mixed P YUV "+i);}
 static void rgb(OriginalMjpeg.Frame f,int i,MessageDigest d){check(f.width==1920&&f.height==1080,"RGB geometry");byte[] data=new byte[f.argb.length*4];for(int j=0;j<f.argb.length;j++){int x=f.argb[j],at=j*4;data[at]=(byte)(x>>>24);data[at+1]=(byte)(x>>>16);data[at+2]=(byte)(x>>>8);data[at+3]=(byte)x;}d.update(data);check(HexFormat.of().formatHex(d.digest()).equals(RGB[i]),"independent mixed P RGB "+i);}
 static void serve(HttpServer s,String path,byte[] data){s.createContext(path,e->{e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});}
 public static void main(String[] args)throws Exception{
  var digest=MessageDigest.getInstance("SHA-256");byte[] raw=file("hevc-r91-mixed-second.hevc");
  var parser=new OriginalHevcByteStream(1024*1024);var nal=new ArrayList<OriginalHevcPackets.Nal>();parser.push(raw,0,raw.length,nal::add);parser.finish(nal::add);
  byte[] sps=null,pps=null,idr=null,picture=null;for(var n:nal){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20)idr=n.bytes;else if(n.type==0||n.type==1)picture=n.bytes;}
  check(sps!=null&&pps!=null&&idr!=null&&picture!=null,"actual second GOP");
  var params=OriginalHevcInterHeader.parameters(sps,pps);var header=OriginalHevcInterHeader.parse(params,picture);
  var seq=new OriginalHevcInterSequence(params.width(),params.height(),params.depth(),2,0,16L*1024*1024);
  var seed=OriginalHevcFlatIdr.decode(sps,pps,idr);
  var first=seq.intra(0,OriginalHevcShortTermRps.empty(),true,true,seed).get(0);
  yuv(first.cropped(params.cropLeft(),params.cropTop(),params.displayWidth(),params.displayHeight()),2,digest);
  try{OriginalHevcNonResidualP.decode(params,header,1,seq);throw new AssertionError("legacy strict decoder allowed mixed P");}catch(IOException expected){}
  check(seq.references().equals(Set.of(0)),"reference unchanged after strict rejection");
  var next=OriginalHevcNonResidualP.decodeWithResidual(params,header,1,seq);
  check(next.intraLeaves()>0&&next.frames().size()==1,"actual nonzero mixed P intra count");
  yuv(next.frames().get(0).cropped(params.cropLeft(),params.cropTop(),params.displayWidth(),params.displayHeight()),3,digest);
  int mixedLeaves=next.intraLeaves();
  try(var in=MediaInput.file(Path.of("tests/fixtures/hevc-r91-mixed-flac.mkv").toFile())){
   var p=new OriginalMediaPipeline(new MatroskaDemuxer(in),0,null,true);int[] video={0},audio={0};p.play(0);
   var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){rgb(f,video[0]++,digest);}public void audio(long t,OriginalFlac.Audio a){for(int x:a.samples){check(x==0,"FLAC silence");audio[0]++;}}};
   while(!p.ended())check(p.pump(4000000,4,sink)>0||p.ended(),"actual mixed P file progress");
   check(video[0]==4&&audio[0]==76800,"complete mixed P original MKV");
  }
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  serve(server,"/list",("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:0.4,\na.ts\n#EXTINF:0.4,\nb.ts\n#EXT-X-ENDLIST\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
  serve(server,"/a.ts",file("hevc-r91-mixed-0.ts"));serve(server,"/b.ts",file("hevc-r91-mixed-1.ts"));server.start();
  try(var source=OriginalLiveHevcAv.checkpointed(1,1024*1024,0,OriginalAac4363R12PcmStreamTest.books())){
   source.source(0,URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/list"),0);source.refresh(0);
   var a=source.next(0);var b=source.next(0);check(!b.video().discontinuity()&&source.next(0)==null,"continuous mixed P HLS");
   int i=0;for(var batch:List.of(a,b))for(var f:batch.video().video())yuv(f.frame(),i++,digest);
   var p=new OriginalLivePresentation(0,64L*1024*1024,false);check(p.offer(a,0)&&p.offer(b,0),"bounded full-HD mixed P queue");p.finish(0);p.play(0);int[] video={0},audio={0};
   var sink=new OriginalLivePresentation.Sink(){public void discontinuity(long t){}public void video(long t,OriginalMjpeg.Frame f){rgb(f,video[0]++,digest);}public void audio(long t,int r,int c,short[] pcm){for(short x:pcm){check(x==0,"AAC silence");audio[0]++;}}};
   while(p.queuedEvents()>0)p.pump(4000000,4,sink);
   check(video[0]==4&&audio[0]==79872&&p.ended(4000000),"complete mixed P original HLS");
  }finally{server.stop(0);}
  System.out.println("PASS R91: "+mixedLeaves+" actual P intra CUs; strict legacy rejection atomic; four unique 1080p original moving pictures exact through MKV/FLAC and continuous HLS/AAC with independent RGB and YUV references.");
 }
}
