package com.freeview.tv.nativecore;
import java.io.*;
import java.util.*;
/** Bounded clear single-program MPEG-TS PES extraction. Outputs PES payloads, not codec access units.
 * PAT/PMT must fit in one packet; unsupported fragmented tables fail explicitly. */
public final class TsPesReader {
 public interface Sink {void packet(int pid,int streamType,long pts90k,byte[] payload)throws IOException;}
 private static final int LIMIT=4*1024*1024;
 private final Sink sink; private int pmt=-1; private final Map<Integer,Integer> types=new LinkedHashMap<>();
 private final Map<Integer,ByteArrayOutputStream> pending=new HashMap<>(); private final Map<Integer,Integer> continuity=new HashMap<>();
 public TsPesReader(Sink sink){this.sink=Objects.requireNonNull(sink);}
 public Map<Integer,Integer> streams(){return Collections.unmodifiableMap(new LinkedHashMap<>(types));}
 private static int u(byte[] a,int i){return a[i]&255;}
 private static int pid(byte[] a,int i){return ((u(a,i)&31)<<8)|u(a,i+1);}
 public void accept(byte[] data)throws IOException{
  if(data.length%188!=0)throw new IOException("Partial TS packet");
  for(int off=0;off<data.length;off+=188){ContainerHeaders.Ts h=ContainerHeaders.ts(data,off);int end=off+188;if(h.payloadOffset<0)continue;int p=h.payloadOffset;
   if(h.pid==0||h.pid==pmt){if(h.start)table(data,p,end,h.pid==0);continue;}
   if(!types.containsKey(h.pid))continue;
   boolean discontinuity=((u(data,off+3)&32)!=0)&&u(data,off+4)>0&&(u(data,off+5)&128)!=0;
   Integer old=continuity.put(h.pid,h.continuity);
   if(!discontinuity&&old!=null&&old==h.continuity)continue;
   if(discontinuity||(old!=null&&((old+1)&15)!=h.continuity)){pending.remove(h.pid);}
   if(h.start){emit(h.pid);pending.put(h.pid,new ByteArrayOutputStream());}
   ByteArrayOutputStream b=pending.get(h.pid);if(b!=null){if(end-p>LIMIT-b.size()){pending.remove(h.pid);throw new IOException("PES too large");}b.write(data,p,end-p);}
  }
 }
 private void table(byte[] a,int p,int end,boolean pat)throws IOException{
  if(p>=end)return;int pointer=u(a,p++);p+=pointer;if(p>end-3)throw new IOException("Truncated PSI");
  int len=((u(a,p+1)&15)<<8)|u(a,p+2), stop=p+3+len-4;
  if(len<9||stop+4>end)throw new IOException("Fragmented or invalid PSI");
  if((u(a,p+5)&1)==0)return;
  if(pat){if(u(a,p)!=0)throw new IOException("Invalid PAT");for(int i=p+8;i+4<=stop;i+=4){int program=(u(a,i)<<8)|u(a,i+1);if(program!=0){int newPmt=pid(a,i+2);if(newPmt!=pmt){pmt=newPmt;types.clear();pending.clear();continuity.clear();}return;}}}
  else {if(u(a,p)!=2||p+12>stop)throw new IOException("Invalid PMT");int i=p+12+(((u(a,p+10)&15)<<8)|u(a,p+11));Map<Integer,Integer> next=new LinkedHashMap<>();while(i<stop){if(i+5>stop)throw new IOException("Invalid PMT stream");int n=((u(a,i+3)&15)<<8)|u(a,i+4);if(i+5+n>stop)throw new IOException("Invalid descriptor length");next.put(pid(a,i+1),u(a,i));i+=5+n;}
   if(!types.equals(next)){pending.clear();continuity.clear();types.clear();types.putAll(next);}}
 }
 private void emit(int pid)throws IOException{
  ByteArrayOutputStream b=pending.remove(pid);if(b==null)return;byte[] a=b.toByteArray();if(a.length<9||u(a,0)!=0||u(a,1)!=0||u(a,2)!=1)return;
  int length=(u(a,4)<<8)|u(a,5), end=length==0?a.length:6+length,start=9+u(a,8);if(end>a.length||start>end)return;
  long pts=-1;if((u(a,7)&128)!=0){if(start<14||(u(a,9)&1)==0||(u(a,11)&1)==0||(u(a,13)&1)==0)return;pts=((long)(u(a,9)&14)<<29)|((long)u(a,10)<<22)|((long)(u(a,11)&254)<<14)|((long)u(a,12)<<7)|(u(a,13)>>1);}
  if(start<end)sink.packet(pid,types.get(pid),pts,Arrays.copyOfRange(a,start,end));
 }
 public void finish()throws IOException{for(int pid:new ArrayList<>(pending.keySet()))emit(pid);}
 public void reset(){pending.clear();continuity.clear();types.clear();pmt=-1;}
}
