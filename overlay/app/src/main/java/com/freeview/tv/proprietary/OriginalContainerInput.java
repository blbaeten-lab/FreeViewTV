package com.freeview.tv.proprietary;
import java.io.*;
import java.util.*;
import com.freeview.tv.nativecore.TsPesReader;
/** Content-based container detection and bounded finite transport-stream extraction. */
public final class OriginalContainerInput {
 public enum Format { MP4, MATROSKA, MPEG_TS, AVI, UNKNOWN }
 public static Format detect(MediaInput input)throws IOException {
  byte[] b=input.exact(0,(int)Math.min(4096,input.length()));
  if(b.length>=4 && (b[0]&255)==0x1a && (b[1]&255)==0x45 && (b[2]&255)==0xdf && (b[3]&255)==0xa3)return Format.MATROSKA;
  if(b.length>=12 && ascii(b,0,"RIFF") && ascii(b,8,"AVI "))return Format.AVI;
  if(b.length>=8 && (ascii(b,4,"ftyp")||ascii(b,4,"moov")||ascii(b,4,"mdat")||ascii(b,4,"free")||ascii(b,4,"wide")))return Format.MP4;
  if(b.length>=564 && b[0]==0x47 && b[188]==0x47 && b[376]==0x47)return Format.MPEG_TS;
  return Format.UNKNOWN;
 }
 private static boolean ascii(byte[] b,int off,String s){for(int i=0;i<s.length();i++)if(b[off+i]!=(byte)s.charAt(i))return false;return true;}
 public interface Sink {void packet(int pid,int type,long ptsNs,byte[] payload)throws IOException;}
 /** Streams PES payloads without retaining the entire file. Input remains caller-owned. */
 public static Map<Integer,Integer> extractTs(MediaInput input,Sink sink)throws IOException {
  Objects.requireNonNull(sink);long length=input.length();if(length%188!=0||detect(input)!=Format.MPEG_TS)throw new IOException("Not aligned MPEG-TS");
  if(OriginalHevcNativeMath.tsActive())return nativeExtractTs(input,length,sink);
  TsPesReader reader=new TsPesReader((pid,type,pts,payload)->sink.packet(pid,type,pts<0?Long.MIN_VALUE:pts*100000L/9,payload));
  for(long p=0;p<length;){int n=(int)Math.min(188L*128,length-p);reader.accept(input.exact(p,n));p+=n;}
  reader.finish();return reader.streams();
 }
 /** Explicit finite local synthetic segment only; normal streaming stays Java. */
 private static Map<Integer,Integer> nativeExtractTs(MediaInput input,long length,Sink sink)throws IOException{
  if(length<1||length>8L*1024*1024)throw new IOException("Private native TS segment size");
  try{
   byte[] data=OriginalHevcNativeMath.ts(input.exact(0,(int)length));
   var b=java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
   if(b.getInt()!=0x31535445)throw new IOException("Native TS index version");
   int ns=b.getInt(),np=b.getInt(),arena=b.getInt();
   if(ns<0||ns>128||np<0||np>100000||arena<0||arena>length||b.remaining()!=(long)ns*8+(long)np*32+arena)throw new IOException("Native TS index counts");
   LinkedHashMap<Integer,Integer> streams=new LinkedHashMap<>();
   for(int i=0;i<ns;i++){int pid=b.getInt(),type=b.getInt();if(pid<0||pid>8191||type<0||type>255||streams.put(pid,type)!=null)throw new IOException("Native TS stream bounds");}
   int base=b.position()+np*32;long lastOffset=0;
   for(int i=0;i<np;i++){
    int pid=b.getInt(),type=b.getInt(),size=b.getInt(),finish=b.getInt();long pts=b.getLong(),off=b.getLong();
    if(pid<0||pid>8191||type<0||type>255||size<1||off<0||off>arena||size>arena-off||pts< -1||pts>0x1ffffffffL||finish<0||finish>1||off<lastOffset)throw new IOException("Native TS PES bounds");
    lastOffset=off+size;
    sink.packet(pid,type,pts<0?Long.MIN_VALUE:pts*100000L/9,Arrays.copyOfRange(data,base+(int)off,base+(int)off+size));
   }
   return Collections.unmodifiableMap(streams);
  }catch(java.nio.BufferUnderflowException|IllegalArgumentException e){throw new IOException("Native TS index failed",e);}
 }

}
