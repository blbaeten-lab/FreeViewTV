package com.freeview.tv;
import com.freeview.tv.nativecore.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;
public final class LiveHls4233Test {
 static int checks; static void ok(boolean b){if(!b)throw new AssertionError("check "+checks);checks++;}
 static byte[] get(String u)throws Exception{try(InputStream in=new URL(u).openStream()){return in.readAllBytes();}}
 static int code(String u)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();try{return c.getResponseCode();}finally{c.disconnect();}}
 public static void main(String[] args)throws Exception{
  AtomicInteger seq=new AtomicInteger(7), downloads=new AtomicInteger(), manifests=new AtomicInteger();byte[] ts=new byte[188];ts[0]=0x47;
  URI source=URI.create("https://example.test/channel.m3u8");
  HlsSegmentSource.Fetcher f=(u,max)->{if(u.getPath().endsWith(".m3u8")){manifests.incrementAndGet();int n=seq.get();return new HlsSegmentSource.Resource(u,("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:"+n+"\n#EXTINF:1,\n"+n+".ts\n#EXTINF:1,\n"+(n+1)+".ts\n").getBytes(StandardCharsets.UTF_8));}downloads.incrementAndGet();return new HlsSegmentSource.Resource(u,ts);};
  AtomicLong now=new AtomicLong(0);LiveHlsRelay relay=new LiveHlsRelay(source,f,now::get);String local;
  try{local=relay.start();ok(local.startsWith("http://127.0.0.1:"));ok(local.equals(relay.start()));String base=local.substring(0,local.lastIndexOf('/')+1);String list=new String(get(local),StandardCharsets.UTF_8);ok(list.contains("#EXT-X-MEDIA-SEQUENCE:7"));ok(list.contains("seg/7.ts"));ok(!list.contains("example.test"));ok(manifests.get()==1);ok(get(base+"seg/7.ts").length==188);ok(get(base+"seg/7.ts")[0]==0x47);ok(downloads.get()==1);ok(code(base+"seg/999.ts")==404);ok(code(base.replaceFirst("/[a-f0-9-]+/$","/wrong/")+"live.m3u8")==404);seq.set(8);now.addAndGet(TimeUnit.MILLISECONDS.toNanos(499));ok(new String(get(local),StandardCharsets.UTF_8).contains("#EXT-X-MEDIA-SEQUENCE:7"));ok(manifests.get()==1);now.addAndGet(TimeUnit.MILLISECONDS.toNanos(1));ok(new String(get(local),StandardCharsets.UTF_8).contains("#EXT-X-MEDIA-SEQUENCE:8"));ok(manifests.get()==2);ok(get(base+"seg/8.ts").length==188);ok(downloads.get()==2);seq.set(20);now.addAndGet(TimeUnit.MILLISECONDS.toNanos(500));get(local);ok(code(base+"seg/7.ts")==404);}
  finally{relay.close();}
  try{relay.start();throw new AssertionError("closed relay restarted");}catch(IOException expected){checks++;}
  try(LiveHlsRelay finite=new LiveHlsRelay(source,(u,max)->new HlsSegmentSource.Resource(u,"#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXTINF:1,\na.ts\n#EXT-X-ENDLIST\n".getBytes(StandardCharsets.UTF_8)))){try{finite.start();throw new AssertionError("finite accepted");}catch(IOException expected){checks++;}}
  System.out.println("LiveHls4233Test PASS: "+checks+" checks");
 }
}
