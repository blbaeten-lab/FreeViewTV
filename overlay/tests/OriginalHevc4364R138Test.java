package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R138Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int bits:new int[]{4,6,8,16}){int mod=1<<bits;
   check(OriginalHevcPoc.resolve(0,bits,mod-1,false)==mod,"P anchor wrap");
   check(OriginalHevcPoc.resolve(mod-1,bits,mod+1,true)==mod-1,"B picture before modulus boundary");
   check(OriginalHevcPoc.resolve(0,bits,mod+1,true)==mod,"B at wrapped zero");
   for(int[] bad:new int[][]{{0,0,0},{mod,mod-1,0},{1,1,1},{5,2,1}})try{OriginalHevcPoc.resolve(bad[0],bits,bad[1],bad[2]!=0);throw new AssertionError("invalid order accepted");}catch(java.io.IOException accepted){}
  }
  check(OriginalHevcPacketDecoder.sameParameterSet(new byte[]{0x44,1,3,0},new byte[]{0x44,1,3}),"only trailing zero padding");
  check(!OriginalHevcPacketDecoder.sameParameterSet(new byte[]{0x44,1,3,0},new byte[]{0x44,1,2}),"nonzero parameter change rejected");
  int exact=0,pixels=0,audioSum=0,wrapped=0;
  for(int d:new int[]{8,10}){
   String f="tests/fixtures/hevc-r138-wrap-"+d;byte[] data=Files.readAllBytes(Path.of(f+".hevc")),raw;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of(f+".yuv.gz")))){raw=in.readAllBytes();}
   var reader=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();reader.push(data,0,data.length,nals::add);reader.finish(nals::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters param=null;int anchor=0,b=0,cross=0;
   for(var n:nals){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20){param=OriginalHevcInterHeader.parameters(sps,pps);check(param.pocBits()==4&&param.maxReorder()>0,"actual four-bit POC/reordering");}
    else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(param,n.bytes);boolean bi=h.sliceType()==0;int full=OriginalHevcPoc.resolve(h.pocLsb(),param.pocBits(),anchor,bi);if(full>=16)cross++;if(bi)b++;else anchor=full;}}
   check(cross==7&&b==14,"actual wrapped P/B picture count "+cross+" "+b);wrapped+=cross;
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] n={0},cnt={0};
   OriginalHevcMovingStream.Sink out=frame->{check(frame.poc==n[0],"monotonic real reconstructed POC");cnt[0]+=OriginalHevc4364R117Test.exact(frame.planes(),raw,d,n[0]++);};
   for(int at=0;at<data.length;at+=47)stream.push(data,at,Math.min(47,data.length-at),out);stream.finish(out);check(n[0]==23,"whole raw stream");exact+=cnt[0];
   try(var input=MediaInput.file(Path.of(f+".mkv").toFile())){
    var demux=new MatroskaDemuxer(input);var v=demux.tracks.stream().filter(t->t.type==1).findFirst().orElseThrow();boolean reordered=false;long last=-1;for(var packet:v.samples){if(packet.ptsNs<last)reordered=true;last=packet.ptsNs;}
    var cfg=OriginalHevcConfig.parse(v.codecPrivate);byte[] privatePps=cfg.parameterSets().stream().filter(x->((x[0]>>1)&63)==34).findFirst().orElseThrow();
    byte[] packetPps=cfg.sample(demux.read(v.samples.get(0))).stream().filter(x->((x[0]>>1)&63)==34).findFirst().orElseThrow();
    check(!Arrays.equals(privatePps,packetPps)&&OriginalHevcPacketDecoder.sameParameterSet(privatePps,packetPps),"real Matroska codec-private padding difference");
    check(reordered&&v.samples.size()==23&&v.samples.stream().filter(x->x.key).count()==1,"actual 23 picture one-GOP reordered Matroska");
    var p=new OriginalMediaPipeline(demux,0,null,true);
    for(int pass=0;pass<2;pass++){long now=pass*6000000L;if(pass!=0)check(p.seekUs(4300000,now)==0,"preceding independent GOP anchor");p.play(now);int[] pic={0},pcm={0};long[] pts={-1};
     var sink=new OriginalMediaPipeline.Sink(){public void video(long t,OriginalMjpeg.Frame f){check(t>=pts[0]&&t==pic[0]*200000000L,"exact monotonic POC/PTS");pts[0]=t;OriginalHevc4364R103Test.pixel(f,raw,pic[0]++,d);}public void audio(long t,OriginalFlac.Audio a){check(t>=pts[0]&&a.rate==48000&&a.channels==2,"A/V timing and metadata");pts[0]=t;for(int x:a.samples){check(x==0,"exact independent silence");pcm[0]++;}}};
     int attempts=0;while(!p.ended()){check(++attempts<2000,"bounded pipeline");check(p.pump(now+5500000,1+(attempts%5),sink)>0||p.ended(),"progress");}
     check(pic[0]==23&&pcm[0]==441600,"exact container playback counts");pixels+=pic[0]*4096;audioSum+=pcm[0];
    }
   }
  }
  System.out.println("PASS R138: "+wrapped+" actual wrapped P/B picture LSBs, "+exact+" independent YUV samples, "+pixels+" exact container ARGB pixels and "+audioSum+" silent PCM samples. POC wrap and preceding keyframe seek/replay.");
 }
}
