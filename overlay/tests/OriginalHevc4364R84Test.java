package com.freeview.tv.proprietary;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

public final class OriginalHevc4364R84Test {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 interface Attempt{void run()throws Exception;}
 static void reject(Attempt a,String why)throws Exception{try{a.run();throw new AssertionError(why);}catch(IOException expected){}}
 public static void main(String[] args)throws Exception{
  var books=OriginalAac4363R12PcmStreamTest.books();
  // A fork must preserve the Java Random bit sequence, and then independently
  // preserve nonzero synthetic PNS output, overlap, timestamps and failure flags.
  var rng=new OriginalAacNoise.StateRandom(0x4363L);var javaRng=new java.util.Random(0x4363L);
  for(int i=0;i<4096;i++)check(rng.nextDouble()==javaRng.nextDouble(),"Java Random compatibility");
  var f=OriginalAac4363R11StereoNoiseTest.frame(0,90,94);
  var original=new OriginalAacPacketSession(books,f.config.audioSpecificConfig());
  var control=new OriginalAacPacketSession(books,f.config.audioSpecificConfig());
  long time=0;double energy=0;int samples=0;
  for(int n=0;n<12;n++){
   var a=original.decode(f.payload(),time);var b=control.decode(f.payload(),time);
   check(Arrays.equals(a.samples(),b.samples()),"prefork exact");time+=21333;
  }
  var fork=original.fork();var bad=original.fork();
  long t=time;reject(()->bad.decode(new byte[]{(byte)0xe0},t),"bad fork packet");
  reject(()->bad.decode(f.payload(),t),"failed branch remains failed");
  reject(()->bad.fork().decode(f.payload(),t),"failed branch fork stays failed");
  for(int n=0;n<32;n++){
   var expected=control.decode(f.payload(),time);var a=fork.decode(f.payload(),time);var b=original.decode(f.payload(),time);
   check(Arrays.equals(expected.samples(),a.samples())&&Arrays.equals(expected.samples(),b.samples()),"exact nonzero independent fork");
   for(double v:a.samples()){energy+=v*v;samples++;}time+=21333;
  }
  check(energy>0&&Double.isFinite(energy),"nonzero synthetic PNS");
  // Fixed surround decoder tags, channels and overlap must be forked independently.
  for(int c=3;c<=6;c++){
   var u=OriginalAacTransport.parseAdts(Files.readAllBytes(Path.of("tests/fixtures/r13-surround/silence"+c+".aac")),0);
   var base=new OriginalAacPacketSession(books,u.get(0).config.audioSpecificConfig());
   base.decode(u.get(0).payload(),u.get(0).ptsUs);var copy=base.fork();
   for(int i=1;i<u.size();i++)check(Arrays.equals(base.decode(u.get(i).payload(),u.get(i).ptsUs).samples(),copy.decode(u.get(i).payload(),u.get(i).ptsUs).samples()),"surround fork");
  }
  byte[] a=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-0.ts")),b=Files.readAllBytes(Path.of("tests/fixtures/hevc-r83-1.ts"));
  byte[] badSegment=b.clone();int last=-1;
  for(int i=0;i+8<badSegment.length;i++)if((badSegment[i]&255)==255&&(badSegment[i+1]&255)==241&&(badSegment[i+2]&255)==0x4c&&(badSegment[i+3]&0xc0)==0x80)last=i;
  check(last>0,"final AAC ADTS located");badSegment[last+7]=(byte)0xe0;
  var corrupt=new AtomicBoolean(false);
  var s=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  s.createContext("/list",e->{byte[] m=("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:20\n#EXTINF:0.8,\na.ts\n#EXTINF:0.8,\nb.ts\n#EXT-X-ENDLIST\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(200,m.length);e.getResponseBody().write(m);e.close();});
  s.createContext("/a.ts",e->{e.sendResponseHeaders(200,a.length);e.getResponseBody().write(a);e.close();});
  s.createContext("/b.ts",e->{byte[] data=corrupt.get()?badSegment:b;e.sendResponseHeaders(200,data.length);e.getResponseBody().write(data);e.close();});
  s.start();
  try(var live=OriginalLiveHevcAv.checkpointed(2,1024*1024,0,books);
      var replay=new OriginalLiveHevcAv(1,1024*1024,0,books,256)){
   URI url=URI.create("http://127.0.0.1:"+s.getAddress().getPort()+"/list");
   live.source(0,url,0);live.refresh(0);live.source(1,url,0);live.refresh(1);replay.source(0,url,0);replay.refresh(0);
   var first=live.next(0);var replayFirst=replay.next(0);check(first.audio().size()==replayFirst.audio().size(),"first decoded");
   check(live.next(1).audio().isEmpty(),"muted slot still checkpointed");
   corrupt.set(true);reject(()->live.next(0),"partially decoded corrupt segment rejected");
   corrupt.set(false);var good=live.next(0);var ref=replay.next(0);
   check(good.video().sequence()==21&&good.audio().size()==ref.audio().size(),"same sequence retried");live.selectAudio(1);
   var afterSwitch=live.next(1);check(afterSwitch.audio().size()==ref.audio().size(),"selected muted history");
   for(int i=0;i<ref.audio().size();i++){
    var r=ref.audio().get(i);for(var actual:new OriginalLiveHevcAv.Audio[]{good.audio().get(i),afterSwitch.audio().get(i)})check(actual.ptsUs()==r.ptsUs()&&Arrays.equals(actual.pcm(),r.pcm()),"checkpoint/replay exact");
   }
   check(live.next(0)==null&&live.next(1)==null,"both finished");
  }finally{s.stop(0);}
  System.out.println("PASS R84: "+samples+" exact nonzero synthetic PNS samples across decoder forks, independent failure, surround state and real continuous HLS checkpoint vs replay with corrupted late AAC retry and audio selection.");
 }
}
