package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R98Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int exact(int[][] planes,byte[] ref,int depth,int frame){int stride=depth==8?1:2,at=frame*6144*stride,n=0;for(int[] plane:planes)for(int v:plane){int ex=ref[at++]&255;if(stride==2)ex|=(ref[at++]&255)<<8;check(v==ex,"independent directional sample "+depth+" "+frame+" "+n);n++;}return n;}
 public static void main(String[] args)throws Exception{
  int horizontal=0,vertical=0,samples=0;
  for(int depth:new int[]{8,10}){
   byte[] data=Files.readAllBytes(Path.of("tests/fixtures/hevc-r98-directional"+depth+".hevc")),ref;
   try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r98-directional"+depth+".yuv.gz")))){ref=in.readAllBytes();}
   var parser=new OriginalHevcByteStream(1024*1024);var nals=new ArrayList<OriginalHevcPackets.Nal>();parser.push(data,0,data.length,nals::add);parser.finish(nals::add);byte[] sps=null,pps=null;
   for(var n:nals){if(n.type==33)sps=n.bytes;else if(n.type==34)pps=n.bytes;else if(n.type==19||n.type==20){var f=OriginalHevcFlatIdr.decodeWithStats(sps,pps,n.bytes);samples+=exact(f.planes(),ref,depth,0);check(f.directionalTransforms()>0,"actual coded directional transforms");horizontal+=f.horizontalTransforms();vertical+=f.verticalTransforms();}}
   var stream=new OriginalHevcMovingStream(1024*1024,1024*1024);int[] i={0},n={0};
   for(int off=0;off<data.length;off+=7)stream.push(data,off,Math.min(7,data.length-off),f->n[0]+=exact(f.planes(),ref,depth,i[0]++));
   stream.finish(f->n[0]+=exact(f.planes(),ref,depth,i[0]++));check(i[0]==3,"actual original continuous IDR/P");samples+=n[0];
  }
  check(horizontal>0&&vertical>0,"actual both scan orders "+horizontal+"/"+vertical);
  for(int n:new int[]{4,8})for(int direction=1;direction<=2;direction++){
   int[] scan=OriginalHevcCoefficientSyntax.scan(n,direction);boolean[] present=new boolean[n*n];
   for(int i:scan){check(i>=0&&i<present.length&&!present[i],"unique scan");present[i]=true;}
   check(scan[1]==(direction==1?1:n),"directional order");
  }
  System.out.println("PASS R98: "+horizontal+" actual horizontal and "+vertical+" vertical coded residual scans, "+samples+" exact Main/Main10 reference samples across original streams.");
 }
}
