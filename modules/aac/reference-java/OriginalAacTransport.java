package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
/** Bounded AAC-LC configuration and ADTS access-unit parser. Does not decode PCM. */
public final class OriginalAacTransport {
 private OriginalAacTransport() {}
 private static final int[] RATES={96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000,7350};
 public static final class Config {
  public final int sampleRate,channels,frequencyIndex,channelConfig;
  private Config(int f,int c)throws IOException {
   if(f<0||f>=RATES.length||c<1||c>7)throw new IOException("Unsupported AAC configuration");
   frequencyIndex=f;channelConfig=c;sampleRate=RATES[f];channels=c==7?8:c;
  }
  public byte[] audioSpecificConfig(){return new byte[]{(byte)((2<<3)|(frequencyIndex>>1)),(byte)(((frequencyIndex&1)<<7)|(channelConfig<<3))};}
 }
 public static Config parseConfig(byte[] data)throws IOException {
  if(data==null||data.length!=2)throw new IOException("Only two-byte AAC-LC config supported");
  int v=((data[0]&255)<<8)|(data[1]&255);
  if((v>>11)!=2||(v&7)!=0)throw new IOException("Unsupported AAC object or GASpecificConfig");
  return new Config((v>>7)&15,(v>>3)&15);
 }
 public static final class Unit {
  public final Config config;public final long ptsUs;private final byte[] payload;
  private Unit(Config c,long p,byte[] b){config=c;ptsUs=p;payload=b;}
  public byte[] payload(){return payload.clone();}
 }
 /** Raw AAC-LC access unit from a container with explicit AudioSpecificConfig. */
 public static Unit rawUnit(Config config,byte[] payload,long ptsUs)throws IOException {
  if(config==null||payload==null||payload.length==0||payload.length>8191||ptsUs<0)throw new IOException("AAC raw access unit bounds");
  return new Unit(config,ptsUs,payload.clone());
 }
 /** Complete ADTS batch only, MPEG-4 LC, one raw block per frame, no CRC. */
 public static List<Unit> parseAdts(byte[] data,long startUs)throws IOException {
  if(data==null||data.length<7||data.length>8*1024*1024||startUs<0)throw new IOException("AAC batch bounds");
  List<Unit> result=new ArrayList<>();int p=0;Config first=null;
  while(p<data.length){
   if(data.length-p<7||result.size()>=4096)throw new IOException("Truncated or excessive ADTS frames");
   int a=data[p]&255,b=data[p+1]&255,c=data[p+2]&255,d=data[p+3]&255,e=data[p+4]&255,f=data[p+5]&255,g=data[p+6]&255;
   if(a!=255||b!=0xf1||(c>>6)!=1||(g&3)!=0)throw new IOException("Unsupported ADTS header");
   Config cfg=new Config((c>>2)&15,((c&1)<<2)|(d>>6));
   int size=((d&3)<<11)|(e<<3)|(f>>5);
   if(size<=7||size>data.length-p)throw new IOException("ADTS frame length");
   if(first==null)first=cfg;else if(first.frequencyIndex!=cfg.frequencyIndex||first.channelConfig!=cfg.channelConfig)throw new IOException("AAC format changed within batch");
   long pts;try{pts=Math.addExact(startUs,result.size()*1024000000L/cfg.sampleRate);}catch(ArithmeticException ex){throw new IOException("AAC timestamp overflow",ex);}
   result.add(new Unit(cfg,pts,Arrays.copyOfRange(data,p+7,p+size)));p+=size;
  }
  return java.util.Collections.unmodifiableList(result);
 }
}
