package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental container-facing AAC-LC packet decoder. Requires verified external books.
 * One raw block per packet; caller provides container timestamps and resets on discontinuity. */
public final class OriginalAacPacketSession {
 private final OriginalAacTransport.Config config;
 private final OriginalAacMonoDecoder mono;
 private final OriginalAacStereoDecoder stereo;
 private final OriginalAacMultichannelDecoder multi;
 private boolean failed;
 private long lastPts=-1;
 public OriginalAacPacketSession(OriginalAacBookSet books,byte[] audioSpecificConfig)throws IOException{
  if(books==null)throw new IOException("AAC books required");
  config=OriginalAacTransport.parseConfig(audioSpecificConfig);
  if(config.channelConfig>6)throw new IOException("Unsupported AAC channel layout");
  OriginalAacBands.offsets(config.frequencyIndex,false);
  mono=config.channels==1?books.mono():null;stereo=config.channels==2?books.stereo():null;multi=config.channels>2?new OriginalAacMultichannelDecoder(books):null;
 }
 private OriginalAacPacketSession(OriginalAacPacketSession source){
  config=source.config;mono=source.mono==null?null:source.mono.fork();stereo=source.stereo==null?null:source.stereo.fork();
  multi=source.multi==null?null:source.multi.fork();failed=source.failed;lastPts=source.lastPts;
 }
 /** Independent decoder state, including overlap, window sequence, channel tags and PNS state.
  * Caller owns and serializes each branch; failed forks remain failed until reset. */
 public OriginalAacPacketSession fork(){return new OriginalAacPacketSession(this);}
 public void reset(){if(mono!=null)mono.reset();if(stereo!=null)stereo.reset();if(multi!=null)multi.reset();failed=false;lastPts=-1;}
 public OriginalAacPcmStream.Frame decode(byte[] payload,long ptsUs)throws IOException{
  if(failed)throw new IOException("AAC packet session requires reset");
  try{
   if(ptsUs<lastPts)throw new IOException("AAC timestamps regressed; reset required");
   var unit=OriginalAacTransport.rawUnit(config,payload,ptsUs);
   double[] pcm=mono!=null?mono.decode(unit):stereo!=null?stereo.decode(unit):multi.decode(unit);
   if(pcm.length!=1024*config.channels)throw new IOException("Invalid PCM length");
   for(int i=0;i<pcm.length;i++)pcm[i]=OriginalAacPcmStream.normalizedSample(pcm[i]);
   lastPts=ptsUs;return new OriginalAacPcmStream.Frame(ptsUs,config.sampleRate,config.channels,pcm);
  }catch(IOException|RuntimeException e){failed=true;throw new IOException("AAC packet decode failed; reset required",e);}
 }
 /** Saturating conversion for signed PCM16 audio sinks; no wraparound. */
 public static short[] pcm16(double[] samples){
  if(samples==null||samples.length>8192)throw new IllegalArgumentException("PCM frame bounds");
  short[] out=new short[samples.length];
  for(int i=0;i<samples.length;i++){
   double x=samples[i];if(!Double.isFinite(x))throw new IllegalArgumentException("Nonfinite PCM");
   out[i]=(short)Math.max(-32768,Math.min(32767,Math.round(x*32768.0)));
  }return out;
 }
}
