package com.freeview.tv.proprietary;
import java.nio.file.*;import java.security.*;import java.util.*;
public final class OriginalHevc4364R137Test{
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static int sample(int[] p,int w,int h,long x,long y){return p[(int)Math.max(0,Math.min(h-1L,y))*w+(int)Math.max(0,Math.min(w-1L,x))];}
 static int clip(long n,int depth){return(int)Math.max(0,Math.min((1<<depth)-1,n));}
 static int expected(int a,int b,int depth,int denom,int wa,int oa,int wb,int ob,boolean bi){
  int precision=14-depth,shift=precision+denom+(bi?1:0);long round=1L<<(shift-1),offa=(long)oa<<(depth-8),offb=(long)ob<<(depth-8);
  long v=((long)a<<precision)*wa;return clip(bi?(v+((long)b<<precision)*wb+(offa+offb+1)*round)>>shift:((v+round)>>shift)+offa,depth);
 }
 public static void main(String[] args)throws Exception{
  int scalar=0;Random r=new Random(4364137L);
  for(int depth:new int[]{8,10}){
   int[] a=new int[37*35],b=new int[37*35];for(int i=0;i<a.length;i++){a[i]=r.nextInt(1<<depth);b[i]=r.nextInt(1<<depth);}
   var p=new OriginalHevcMotion.Plane(a,37,35,depth);var q=new OriginalHevcMotion.Plane(b,37,35,depth);
   for(boolean chroma:new boolean[]{false,true})for(int n=0;n<300;n++){
    int s=chroma?8:4, w=1+r.nextInt(16),h=1+r.nextInt(16),x=n%11==0?Integer.MIN_VALUE:n%13==0?Integer.MAX_VALUE:r.nextInt(51)-7,y=n%17==0?Integer.MAX_VALUE:r.nextInt(48)-7;
    int ax=n%7==0?Integer.MIN_VALUE:(r.nextInt(19)-9)*s,ay=(r.nextInt(19)-9)*s,bx=(r.nextInt(19)-9)*s,by=n%9==0?Integer.MAX_VALUE-(s-1):(r.nextInt(19)-9)*s;
    int denom=r.nextInt(8),wa=(1<<denom)+r.nextInt(256)-128,wb=(1<<denom)+r.nextInt(256)-128,oa=r.nextInt(256)-128,ob=r.nextInt(256)-128;
    int[] bi=p.bipredict(q,x,y,ax,ay,bx,by,w,h,chroma),weighted=p.weighted(q,x,y,ax,ay,bx,by,w,h,chroma,denom,wa,oa,wb,ob),uni=p.weighted(null,x,y,ax,ay,bx,by,w,h,chroma,denom,wa,oa,wb,ob);
    for(int j=0;j<h;j++)for(int i=0;i<w;i++){int aa=sample(a,37,35,(long)x+ax/s+i,(long)y+ay/s+j),bb=sample(b,37,35,(long)x+bx/s+i,(long)y+by/s+j),k=j*w+i;
     check(bi[k]==(aa+bb+1)/2,"integer bi");check(weighted[k]==expected(aa,bb,depth,denom,wa,oa,wb,ob,true),"integer weighted bi");check(uni[k]==expected(aa,0,depth,denom,wa,oa,wb,ob,false),"integer weighted uni");scalar+=3;}
   }
  }
  String[][] hashes={
  {"83ed9ac85410112cc007d0646efc61f16a9791a0dee558dec3213ed527434493","fcced25994c9547eb368aa2c568a6d650e44eba13aee7028c27e0ad5f6cf00d9","b4fad302e035426da5eca47bef1c2797e4b57e1d6f8ac965fb14f82bcb6887ba","e226a740dbccd443bd56c47762ac5071b5c132788a76dcdd0e61cf636ebd71e1","f1167f2850781c4b6b7089f26fa38cd56d9b7ec0774f69e209b158a581dd2ed2"},
  {"9ff0c441946cde8b50c095c42252c07c4d37e3b201cb01de42fa8808878c3249","9acb6aee607c176192b8b6a4f02c3c53229d968155fd237917c7db4fc56bae51","f99019037a5219063045d51271b118fc46438338aa2a8e2bc54842e321f7da80","bf25748cc57f0bf3fa11112577f6803439198e8e432e5f2852791142dadfd942","c414bb358cb6adbbdc6641886cb1448e6b675a2fd00f772eb7f5ce7fd91b05e1"}};
  long samples=0;int actualB=0;
  for(int depth:new int[]{8,10}){
   byte[] stream=Files.readAllBytes(Path.of("tests/fixtures/hevc-r137-b720-"+depth+".hevc"));
   var parser=new OriginalHevcByteStream(2*1024*1024);var nal=new ArrayList<OriginalHevcPackets.Nal>();parser.push(stream,0,stream.length,nal::add);parser.finish(nal::add);
   byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters param=null;
   for(var n:nal){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20){param=OriginalHevcInterHeader.parameters(sps,pps);check(param.maxReorder()>0,"actual reordering");}else if(n.type==0||n.type==1){if(OriginalHevcInterHeader.parse(param,n.bytes).sliceType()==0)actualB++;}}
   for(int chunk:new int[]{32768,65536}){
    var decoder=new OriginalHevcMovingStream(2*1024*1024,2*1024*1024);var md=MessageDigest.getInstance("SHA-256");int[] n={0},count={0};int bytes=depth==10?2:1;
    OriginalHevcMovingStream.Sink sink=f->{check(f.width==1280&&f.height==720&&f.depth==depth&&f.poc==n[0]&&n[0]<5,"720p B geometry and presentation order");for(int[] plane:f.planes()){byte[] raw=new byte[plane.length*bytes];for(int i=0;i<plane.length;i++){raw[i*bytes]=(byte)plane[i];if(bytes==2)raw[i*bytes+1]=(byte)(plane[i]>>8);}md.update(raw);count[0]+=plane.length;}check(HexFormat.of().formatHex(md.digest()).equals(hashes[depth==8?0:1][n[0]++]),"independent 720p B sample digest");};
    for(int at=0;at<stream.length;at+=chunk)decoder.push(stream,at,Math.min(chunk,stream.length-at),sink);decoder.finish(sink);
    check(n[0]==5&&count[0]==6912000,"full five 720p pictures");samples+=count[0];
   }
  }
  check(actualB>=4,"actual B pictures observed");System.out.println("PASS R137: "+scalar+" scalar integer weighted/bi samples, "+actualB+" real B pictures, "+samples+" exact independent 720p Main/Main10 samples across two chunkings; not realtime acceptance.");
 }
}
