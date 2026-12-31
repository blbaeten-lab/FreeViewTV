package com.freeview.tv.nativecore;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public final class GenerateTsVectors {
 static byte[] cat(byte[]... parts){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] p:parts)b.writeBytes(p);return b.toByteArray();}
 static byte[] bytes(int... a){byte[] b=new byte[a.length];for(int i=0;i<a.length;i++)b[i]=(byte)a[i];return b;}
 static byte[] data(int n,int seed){byte[] b=new byte[n];for(int i=0;i<n;i++)b[i]=(byte)(seed+31*i);return b;}
 static byte[] packet(int pid,int cc,boolean start,byte[] payload,boolean disc){
  if(payload.length<1||payload.length>184||disc&&payload.length>182)throw new IllegalArgumentException();
  byte[] b=new byte[188];Arrays.fill(b,(byte)0xff);
  b[0]=0x47;b[1]=(byte)((pid>>8)|(start?64:0));b[2]=(byte)pid;
  int p=4;
  if(payload.length==184)b[3]=(byte)(0x10|(cc&15));
  else{b[3]=(byte)(0x30|(cc&15));int len=183-payload.length;b[4]=(byte)len;if(len>0)b[5]=(byte)(disc?128:0);p=5+len;}
  System.arraycopy(payload,0,b,p,payload.length);return b;
 }
 static byte[] adapt(int pid,int cc){byte[] b=new byte[188];b[0]=0x47;b[1]=(byte)(pid>>8);b[2]=(byte)pid;b[3]=(byte)(0x20|(cc&15));b[4]=(byte)183;b[5]=(byte)128;return b;}
 static byte[] section(int id,byte[] body){int len=body.length+4;return cat(bytes(id,0xb0|(len>>8),len),body,bytes(0,0,0,0));}
 static byte[] pat(int pmt,boolean current){return section(0,bytes(0,1,current?0xc1:0xc0,0,0,0,1,0xe0|(pmt>>8),pmt));}
 static byte[] pmt(int[] pids,int[] types,boolean current){
  ByteArrayOutputStream b=new ByteArrayOutputStream();b.writeBytes(bytes(0,1,current?0xc1:0xc0,0,0,0xe1,0,0xf0,0));
  for(int i=0;i<pids.length;i++)b.writeBytes(bytes(types[i],0xe0|(pids[i]>>8),pids[i],0xf0,0));
  return section(2,b.toByteArray());
 }
 static byte[] psi(int pid,byte[] table,int pointer){return packet(pid,0,true,cat(bytes(pointer),new byte[pointer],table),false);}
 static byte[] tables(){return cat(psi(0,pat(100,true),0),psi(100,pmt(new int[]{256,257},new int[]{0x24,0x0f},true),0));}
 static byte[] stamp(long t,int prefix){return bytes(prefix|((int)(t>>29)&14)|1,(int)(t>>22),((int)(t>>14)&254)|1,(int)(t>>7),((int)t<<1)|1);}
 static byte[] pes(byte[] payload,long pts,boolean zero,boolean dts){
  byte[] header=pts<0?new byte[0]:dts?cat(stamp(pts,0x30),stamp(pts==0?0:pts-1,0x10)):stamp(pts,0x20);
  int len=zero?0:3+header.length+payload.length;
  return cat(bytes(0,0,1,0xe0,len>>8,len,0x80,pts<0?0:dts?0xc0:0x80,header.length),header,payload);
 }
 static byte[] chain(int pid,int cc,byte[] stream){
  ByteArrayOutputStream b=new ByteArrayOutputStream();for(int p=0;p<stream.length;p+=184){int n=Math.min(184,stream.length-p);b.writeBytes(packet(pid,cc++,p==0,Arrays.copyOfRange(stream,p,p+n),false));}return b.toByteArray();
 }
 static byte[] good(int i){
  return cat(tables(),chain(256,14,pes(data(440+i,1),i==0?0:8589934591L-i,false,i%2==0)),
   chain(257,0,pes(data(15,i),90000+i,false,false)),adapt(256,7),
   chain(256,1,pes(data(7,2),-1,false,false)),
   chain(257,1,pes(data(49,3),i,true,false)));
 }
 static final class Event{int pid,type,phase;long pts;byte[] bytes;Event(int p,int t,long v,byte[] b,int f){pid=p;type=t;pts=v;bytes=b;phase=f;}}
 static long hash(byte[] b){long h=0xcbf29ce484222325L;for(byte x:b){h^=x&255;h*=0x100000001b3L;}return h;}
 static int records,valid,malformed,events,headers;
 static void record(DataOutputStream out,byte[] b)throws Exception{
  records++;out.writeInt(b.length);out.write(b);
  // All packet-aligned header attempts, plus terminal partial/offset+1 cases.
  int attempts=(b.length/188)+2;out.writeInt(attempts);
  for(int i=0;i<attempts;i++){
   int pos=i<b.length/188?i*188:i==b.length/188?b.length:1;out.writeInt(pos);headers++;
   try{var h=ContainerHeaders.ts(b,pos);out.writeInt(0);out.writeInt(h.pid);out.writeInt(h.continuity);out.writeInt(h.start?1:0);out.writeLong(h.payloadOffset);}
   catch(IOException ex){out.writeInt(1);}
  }
  ArrayList<Event> es=new ArrayList<>();int[] stage={0};
  TsPesReader r=new TsPesReader((pid,type,pts,p)->es.add(new Event(pid,type,pts,p,stage[0])));
  try{r.accept(b);stage[0]=1;r.finish();}catch(IOException ex){malformed++;out.writeInt(1);return;}
  // Java HashMap finish order is unspecified: normalize only EOF batch by PID.
  int start=0;while(start<es.size()&&es.get(start).phase==0)start++;
  es.subList(start,es.size()).sort(Comparator.comparingInt(x->x.pid));
  valid++;out.writeInt(0);out.writeInt(r.streams().size());for(var s:r.streams().entrySet()){out.writeInt(s.getKey());out.writeInt(s.getValue());}
  out.writeInt(es.size());events+=es.size();for(var e:es){out.writeInt(e.pid);out.writeInt(e.type);out.writeLong(e.pts);out.writeInt(e.phase);out.writeInt(e.bytes.length);out.writeLong(hash(e.bytes));}
 }
 public static void main(String[] args)throws Exception{
  try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(args[0])))){
   out.writeInt(0x454c4d36);
   if(args.length>1){for(int i=1;i<args.length;i++){byte[] b=Files.readAllBytes(Path.of(args[i]));record(out,b);for(int n:new int[]{0,1,187,188,b.length-1})if(n>=0&&n<=b.length)record(out,Arrays.copyOf(b,n));}}
   else{
    for(int i=0;i<128;i++)record(out,good(i));
    byte[] g=good(0);for(int n=0;n<=g.length;n+=13)record(out,Arrays.copyOf(g,n));record(out,Arrays.copyOf(g,g.length-1));
    Random random=new Random(1750188L);for(int i=0;i<2000;i++){byte[] b=g.clone();int p=random.nextInt(b.length);b[p]^=(byte)(1+random.nextInt(255));record(out,b);}
    byte[] p=pes(data(20,1),1234,false,false),q=pes(data(35,3),4567,false,false);
    byte[] t=packet(256,0,true,p,false);
    byte[][] fixtures={
     new byte[0],tables(),cat(tables(),t),cat(tables(),t,t,packet(256,1,true,q,false)),
     cat(tables(),t,packet(256,2,true,q,false)),cat(tables(),t,packet(256,0,true,q,true)),
     cat(tables(),t,adapt(256,8),packet(256,1,true,q,false)),
     cat(tables(),t,psi(100,pmt(new int[]{257,256},new int[]{15,36},true),4),packet(256,1,true,q,false)),
     cat(tables(),t,psi(100,pmt(new int[]{256},new int[]{27},true),1),packet(256,1,true,q,false)),
     cat(tables(),t,psi(0,pat(101,true),1),psi(101,pmt(new int[]{258},new int[]{15},true),0),packet(258,0,true,q,false)),
     cat(tables(),t,psi(0,pat(101,false),0),packet(256,1,true,q,false)),
     cat(tables(),t,psi(100,pmt(new int[]{256},new int[]{27},false),0),packet(256,1,true,q,false)),
     cat(tables(),packet(256,0,false,p,false),packet(257,0,true,q,false)),
     cat(tables(),packet(256,0,true,bytes(0,0,0,0,0,0,0,0,0),false)),
     cat(tables(),packet(256,0,true,bytes(0,0,1,0xe0,0xff,0xff,0x80,0,0),false)),
     cat(tables(),packet(256,0,true,bytes(0,0,1,0xe0,0,3,0x80,0,99),false)),
     cat(tables(),packet(256,0,true,bytes(1,2,3),false)),
     cat(tables(),packet(256,0,true,bytes(0,0,1,0xe0,0,0,0x80,0x80,0,10),false)),
     cat(tables(),packet(256,0,true,pes(data(4,2),8589934591L,true,true),false)),
     cat(tables(),packet(256,0,true,pes(new byte[0],-1,false,false),false)),
     psi(0,section(1,bytes(0,1,0xc1,0,0,0,1,0xe0,100)),0),
     cat(psi(0,pat(100,true),0),psi(100,section(2,bytes(0,1,0xc1,0,0,0xe1,0,0xf0,0,36,0xe1,0,0xf0,20)),0)),
     packet(0,0,true,bytes(255),false),packet(0,0,true,bytes(0,0,0x0f,0xff,0,0,0,0),false),
     cat(psi(0,pat(100,true),0),psi(100,pmt(new int[]{256,256},new int[]{36,15},true),0),packet(256,0,true,p,false)),
     cat(tables(),packet(8191,0,true,q,false),packet(256,0,true,p,false)),
     cat(tables(),packet(256,15,true,p,false),packet(256,0,true,q,false))
    };
    for(byte[] b:fixtures)record(out,b);
    for(int i=0;i<5;i++){byte[] b=t.clone();if(i==0)b[0]=0;if(i==1)b[1]|=128;if(i==2)b[3]|=0x80;if(i==3)b[3]=0;if(i==4)b[4]=(byte)184;record(out,b);}
    byte[] broken=p.clone();broken[9]&=~1;record(out,cat(tables(),packet(256,0,true,broken,false)));
    byte[] limit=pes(data(4*1024*1024-9,13),-1,true,false);
    record(out,cat(tables(),chain(256,0,limit)));
    record(out,cat(tables(),chain(256,0,cat(limit,bytes(1)))));
    byte[] badAdapt=adapt(256,0);badAdapt[4]=(byte)182;record(out,cat(tables(),badAdapt));
   }
   out.writeInt(-1);
  }
  System.out.printf("records=%d valid=%d malformed=%d PES=%d header_attempts=%d%n",records,valid,malformed,events,headers);
 }
}
