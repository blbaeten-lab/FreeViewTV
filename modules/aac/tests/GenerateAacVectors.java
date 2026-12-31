package com.freeview.tv.proprietary;
import java.io.*;
import java.util.*;
public final class GenerateAacVectors{
 static final int[] R={96000,88200,64000,48000,44100,32000,24000,22050,16000,12000,11025,8000,7350};
 static int configCount,batchCount,rawCount,entropyCount,geometryCount,bitsCount,valid,invalid,values,units;
 static byte[] bytes(int... x){byte[] b=new byte[x.length];for(int i=0;i<x.length;i++)b[i]=(byte)x[i];return b;}
 static byte[] cat(byte[]... p){ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] a:p)b.writeBytes(a);return b.toByteArray();}
 static byte[] data(int n,int salt){byte[] a=new byte[n];for(int i=0;i<n;i++)a[i]=(byte)(i*31+salt);return a;}
 static byte[] asc(int f,int c){return bytes(16|(f>>1),((f&1)<<7)|(c<<3));}
 static byte[] adts(int f,int c,int n,int salt){int len=n+7;return cat(bytes(255,0xf1,0x40|(f<<2)|(c>>2),((c&3)<<6)|(len>>11),len>>3,((len&7)<<5)|0x1f,0xfc),data(n,salt));}
 static long hash(byte[] b){long h=0xcbf29ce484222325L;for(byte x:b){h^=x&255;h*=0x100000001b3L;}return h;}
 static void write(DataOutputStream o,int... v)throws IOException{for(int x:v)o.writeInt(x);}
 static void blob(DataOutputStream o,byte[] b)throws IOException{write(o,b.length);o.write(b);}
 static void cfg(DataOutputStream o,OriginalAacTransport.Config c)throws IOException{write(o,c.sampleRate,c.channels,c.frequencyIndex,c.channelConfig);o.write(c.audioSpecificConfig());}
 static void status(DataOutputStream o,int x)throws IOException{write(o,x);if(x==0)valid++;else invalid++;}
 static int err(Exception e){return e instanceof IllegalArgumentException?2:1;}
 static void config(DataOutputStream o,byte[] b)throws Exception{configCount++;write(o,0);blob(o,b);try{var c=OriginalAacTransport.parseConfig(b);status(o,0);cfg(o,c);}catch(IOException e){status(o,1);}}
 static void batch(DataOutputStream o,byte[] b,long start)throws Exception{batchCount++;write(o,1);blob(o,b);o.writeLong(start);
  try{var list=OriginalAacTransport.parseAdts(b,start);status(o,0);write(o,list.size());int p=0;for(var u:list){byte[] raw=u.payload();cfg(o,u.config);o.writeLong(u.ptsUs);o.writeLong(p+7L);write(o,raw.length);o.writeLong(hash(raw));p+=raw.length+7;units++;}}
  catch(IOException e){status(o,1);}
 }
 static void raw(DataOutputStream o,int f,int c,byte[] b,long pts)throws Exception{rawCount++;write(o,2,f,c);blob(o,b);o.writeLong(pts);
  try{var u=OriginalAacTransport.rawUnit(OriginalAacTransport.parseConfig(asc(f,c)),b,pts);status(o,0);cfg(o,u.config);o.writeLong(u.ptsUs);write(o,u.payload().length);o.writeLong(hash(u.payload()));}
  catch(IOException e){status(o,1);}
 }
 static class BW{StringBuilder s=new StringBuilder();void u(int x,int n){for(int i=n-1;i>=0;i--)s.append((x>>>i)&1);}void text(String t){s.append(t);}int length(){return s.length();}byte[] bytes(){byte[] b=new byte[(s.length()+7)/8];for(int i=0;i<s.length();i++)if(s.charAt(i)=='1')b[i/8]|=(byte)(1<<(7-i%8));return b;}}
 static BW bs(String s){BW b=new BW();b.text(s);return b;}
 static final int[] C={0,2,3},L={1,2,2},S={0,1,-1};
 static void entropy(DataOutputStream o,int[] c,int[] l,int[] s,BW b,int mode,int... args)throws Exception{
  entropyCount++;write(o,3,c.length);for(int i=0;i<c.length;i++)write(o,c[i],l[i],s[i]);
  OriginalAacEntropy.Book book;
  try{book=new OriginalAacEntropy.Book(c,l,s);}catch(IllegalArgumentException ex){status(o,2);return;}
  write(o,0);blob(o,b.bytes());write(o,b.length(),mode,args.length);for(int v:args)write(o,v);
  var bits=new OriginalAacSections.Bits(b.bytes(),b.length());int[] result;
  try{
   if(mode==0)result=new int[]{book.decode(bits)};
   else if(mode==1){int g=args[0],bands=args[1],gain=args[2];int[][] sections=new int[g][bands];for(int i=0;i<g;i++)System.arraycopy(args,3+i*bands,sections[i],0,bands);int[][] r=OriginalAacEntropy.scales(bits,sections,gain,book);result=new int[g*bands];for(int i=0;i<g;i++)System.arraycopy(r[i],0,result,i*bands,bands);}
   else if(mode==2)result=OriginalAacTuples.decode(bits,args[0],book);
   else result=OriginalAacTuples.band(bits,args[0],book,args[1]);
  }catch(IllegalArgumentException|IOException e){status(o,err(e));write(o,bits.position());return;}
  status(o,0);write(o,bits.position(),result.length);for(int v:result)write(o,v);values+=result.length;
 }
 static void geometry(DataOutputStream o,BW b,int lb,int sb)throws Exception{
  geometryCount++;write(o,4);blob(o,b.bytes());write(o,b.length(),lb,sb);var bits=new OriginalAacSections.Bits(b.bytes(),b.length());OriginalAacSections.Geometry g;
  try{g=OriginalAacSections.geometry(bits,lb,sb);}catch(IllegalArgumentException|IOException e){status(o,err(e));write(o,bits.position());return;}
  status(o,0);int[] groups=g.groupLengths();write(o,bits.position(),g.sequence.ordinal(),g.shape.ordinal(),g.maxSfb,groups.length);for(int n:groups)write(o,n);
  try{int[][] sections=OriginalAacSections.sections(bits,g);status(o,0);write(o,bits.position());for(int[] row:sections)for(int x:row){write(o,x);values++;}}
  catch(IllegalArgumentException|IOException e){status(o,err(e));write(o,bits.position());}
 }
 static void bitReads(DataOutputStream o,byte[] b,int length,int... ops)throws Exception{
  bitsCount++;write(o,5);blob(o,b);write(o,length,ops.length);for(int n:ops)write(o,n);
  OriginalAacSections.Bits bits;try{bits=new OriginalAacSections.Bits(b,length);}catch(IllegalArgumentException e){status(o,2);return;}write(o,0);
  for(int n:ops){try{int v=bits.read(n);status(o,0);write(o,bits.position(),v);values++;}catch(IOException ex){status(o,1);write(o,bits.position());}}
 }
 static BW geomBits(int seq,int shape,int max,int mask){BW b=new BW();b.u(0,1);b.u(seq,2);b.u(shape,1);b.u(max,seq==2?4:6);b.u(seq==2?mask:0,seq==2?7:1);return b;}
 static void section(BW b,int cb,int len,int width){b.u(cb,4);int esc=(1<<width)-1;while(len>=esc){b.u(esc,width);len-=esc;}b.u(len,width);}
 public static void main(String[] argv)throws Exception{
  try(DataOutputStream o=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(argv[0])))){
   write(o,0x454c4d38);
   for(int x=0;x<65536;x++)config(o,bytes(x>>8,x));
   config(o,new byte[0]);config(o,bytes(1));config(o,bytes(1,2,3));
   for(int f=0;f<13;f++)for(int c=1;c<=7;c++){
    batch(o,cat(adts(f,c,1,1),adts(f,c,17,2),adts(f,c,8184,3)),123456);
    raw(o,f,c,data(17,1),1234);
   }
   byte[] standard=cat(adts(3,2,7,1),adts(3,2,8,2));
   for(int cut=0;cut<=standard.length;cut++)batch(o,Arrays.copyOf(standard,cut),0);
   for(int i=0;i<standard.length;i++)for(int bit=0;bit<8;bit++){byte[] b=standard.clone();b[i]^=(byte)(1<<bit);batch(o,b,0);}
   batch(o,cat(adts(3,2,1,2),adts(4,2,1,3)),0);batch(o,cat(adts(3,2,1,2),adts(3,1,1,3)),0);
   batch(o,standard,Long.MAX_VALUE);batch(o,standard,-1);batch(o,adts(3,2,1,1),Long.MAX_VALUE);
   ByteArrayOutputStream many=new ByteArrayOutputStream();for(int i=0;i<4096;i++)many.writeBytes(adts(3,2,1,i));batch(o,many.toByteArray(),0);many.writeBytes(adts(3,2,1,1));batch(o,many.toByteArray(),0);
   raw(o,3,2,new byte[0],0);raw(o,3,2,data(8191,1),Long.MAX_VALUE);raw(o,3,2,data(8192,1),0);raw(o,3,2,data(1,1),-1);raw(o,15,2,data(1,1),0);
   for(int len=1;len<=24;len++){int code=(1<<len)-1;String text="1".repeat(len);entropy(o,new int[]{code},new int[]{len},new int[]{len},bs(text),0);entropy(o,new int[]{code},new int[]{len},new int[]{len},bs(text.substring(0,len-1)),0);entropy(o,new int[]{code},new int[]{len},new int[]{len},bs("0"),0);}
   entropy(o,new int[]{0,0},new int[]{1,2},new int[]{0,1},bs(""),0);entropy(o,new int[]{0,0},new int[]{2,1},new int[]{0,1},bs(""),0);entropy(o,new int[]{0,0},new int[]{1,1},new int[]{0,1},bs(""),0);
   entropy(o,new int[]{-1},new int[]{1},new int[]{0},bs(""),0);entropy(o,new int[]{2},new int[]{1},new int[]{0},bs(""),0);entropy(o,new int[]{0},new int[]{25},new int[]{0},bs(""),0);entropy(o,new int[0],new int[0],new int[0],bs(""),0);
   int[] large=new int[4096],lengths=new int[4096],symbols=new int[4096];for(int i=0;i<4096;i++){large[i]=i;lengths[i]=12;symbols[i]=i-2048;}
   BW big=new BW();big.u(4095,12);entropy(o,large,lengths,symbols,big,0);
   for(int cb=1;cb<=11;cb++){
    int dim=cb<=4?4:2,radix=cb<=4?3:cb<=6?9:cb<=8?8:cb<=10?13:17,limit=1;boolean signed=cb<=2||cb==5||cb==6;for(int j=0;j<dim;j++)limit*=radix;
    for(int index=0;index<limit;index++){
     int[] tuple=new int[dim];int x=index;for(int j=dim-1;j>=0;j--){tuple[j]=x%radix;x/=radix;}
     BW b=bs("0");if(!signed){for(int v:tuple)if(v!=0)b.u((index&1),1);if(cb==11)for(int v:tuple)if(v==16)b.text("00000");}
     entropy(o,new int[]{0},new int[]{1},new int[]{index},b,2,cb);
    }
    entropy(o,new int[]{0},new int[]{1},new int[]{limit},bs("0"),2,cb);
   }
   for(int n=4;n<=12;n++){BW b=bs("00");b.text("1".repeat(n-4));b.u(0,1);b.u((1<<n)-1,n);entropy(o,new int[]{0},new int[]{1},new int[]{272},b,2,11);}
   entropy(o,new int[]{0},new int[]{1},new int[]{272},bs("001111111111"),2,11);
   for(int cb=0;cb<=15;cb++)for(int count:new int[]{0,1,2,4,8,1024,1025})entropy(o,new int[]{0},new int[]{1},new int[]{0},bs("0".repeat(2048)),3,cb,count);
   for(int groups=1;groups<=8;groups++)for(int bands:new int[]{0,1,6,31,63})for(int gain:new int[]{0,100,255}){
    int[] a=new int[3+groups*bands];a[0]=groups;a[1]=bands;a[2]=gain;for(int i=3;i<a.length;i++)a[i]=new int[]{1,0,13,14,15,2}[i%6];BW b=bs("0".repeat(4096));entropy(o,C,L,S,b,1,a);
   }
   entropy(o,C,L,S,bs("10"+"100000000"+"11"+"10"+"11"),1,1,6,100,1,0,13,14,13,1);
   entropy(o,C,L,S,bs("10"),1,1,1,255,1);entropy(o,C,L,S,bs("10"),1,1,1,100,12);
   entropy(o,new int[]{0},new int[]{1},new int[]{61},bs("0"),1,1,1,100,1);
   for(int seq=0;seq<4;seq++)for(int shape=0;shape<2;shape++)for(int mask=0;mask<(seq==2?128:1);mask++){
    int max=seq==2?15:63;BW b=geomBits(seq,shape,max,mask);int groups=seq==2?8-Integer.bitCount(mask):1;for(int g=0;g<groups;g++)section(b,g%12,max,seq==2?3:5);geometry(o,b,63,15);
   }
   for(int cb:new int[]{0,1,12,13,15})for(int count:new int[]{0,1,8,15,16}){BW b=geomBits(2,0,15,127);section(b,cb,count,3);geometry(o,b,63,15);}
   geometry(o,bs("1"),63,15);geometry(o,geomBits(0,0,63,0),62,15);geometry(o,geomBits(2,0,15,0),63,14);geometry(o,bs("0000000001"),63,15);geometry(o,geomBits(0,0,0,0),0,15);
   Random r=new Random(0x175AAC1L);for(int i=0;i<1000;i++){byte[] b=data(4,i);int length=r.nextInt(33);bitReads(o,b,length,0,1,7,24,-1,25,1);}
   bitReads(o,new byte[8193],0,1);bitReads(o,bytes(1),-1,1);bitReads(o,bytes(1),9,1);
   write(o,-1);
  }
  System.out.printf("config=%d batch=%d raw=%d entropy=%d geometry=%d bits=%d valid_ops=%d invalid_ops=%d values=%d units=%d%n",configCount,batchCount,rawCount,entropyCount,geometryCount,bitsCount,valid,invalid,values,units);
 }
}
