package com.freeview.tv.proprietary;
import java.nio.file.*;
import java.util.*;
import java.io.*;
/** Optional validation with independently reviewed external table manifest. */
public final class AacPacketReferenceComparison {
 public static void main(String[] args)throws Exception{
  if(args.length<3)throw new IllegalArgumentException("manifest expected-sha256 at-least-one-adts-input");
  var books=OriginalAacBookSet.load(Files.readAllBytes(Path.of(args[0])),HexFormat.of().parseHex(args[1]));
  for(int a=2;a<args.length;a++){
   byte[] data=Files.readAllBytes(Path.of(args[a]));var units=OriginalAacTransport.parseAdts(data,0);
   var packet=new OriginalAacPacketSession(books,units.get(0).config.audioSpecificConfig());
   var stream=new OriginalAacPcmStream(books,0);var frames=new ArrayList<OriginalAacPcmStream.Frame>();
   for(int i=0;i<data.length;i+=1024)frames.addAll(stream.feed(Arrays.copyOfRange(data,i,Math.min(i+1024,data.length))));stream.finish();
   if(frames.size()!=units.size())throw new AssertionError("Frame count");
   long count=0,nonzero=0;for(int i=0;i<units.size();i++){var u=units.get(i);var f=packet.decode(u.payload(),u.ptsUs);var expect=frames.get(i);if(f.ptsUs()!=expect.ptsUs()||!Arrays.equals(f.samples(),expect.samples()))throw new AssertionError("PCM differs");short[] pcm=OriginalAacPacketSession.pcm16(f.samples());count+=pcm.length;for(short v:pcm)if(v!=0)nonzero++;}
   if(nonzero==0)throw new AssertionError("Expected non-silent PCM");System.out.println(Path.of(args[a]).getFileName()+": "+units.size()+" frames, "+count+" samples, "+nonzero+" nonzero PCM16; raw and ADTS output identical.");
  }
 }
}
