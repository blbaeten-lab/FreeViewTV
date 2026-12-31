package com.freeview.tv.proprietary;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R88Test {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  String[] expected={"c51028c326750a11060d2eee7648ebb8b412d8458b786fac8bca3fac42ff380a","eb798c68bb9379e10b600917ad5ffc8b0f08994bc625ee130bd853d0129854d8","20d441f88edd2a38c9acea563a6ce7e66d666dc335572b8c86c44f9d8c9a1ef5"};
  byte[] hevc;try(var in=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r88-wide.hevc.gz")))){hevc=in.readAllBytes();}
  long samples=0;
  for(int chunk:new int[]{4096,65536}){
   var decoder=new OriginalHevcMovingStream(2*1024*1024,2*1024*1024);var digest=MessageDigest.getInstance("SHA-256");int[] n={0},count={0};
   OriginalHevcMovingStream.Sink sink=f->{
    check(f.width==1280&&f.height==720&&f.depth==8&&f.poc==n[0]&&n[0]<expected.length,"720p geometry/order");
    int[][] planes=f.planes();for(int[] plane:planes){byte[] bytes=new byte[plane.length];for(int i=0;i<plane.length;i++)bytes[i]=(byte)plane[i];digest.update(bytes);count[0]+=plane.length;}
    check(HexFormat.of().formatHex(digest.digest()).equals(expected[n[0]++]),"independent YUV digest");
   };
   for(int i=0;i<hevc.length;i+=chunk)decoder.push(hevc,i,Math.min(chunk,hevc.length-i),sink);
   decoder.finish(sink);check(n[0]==3&&count[0]==4147200,"all 720p samples");samples+=count[0];
  }
  int integerChecks=0;
  for(int depth:new int[]{8,10}){
   int[] ref=new int[67*65];for(int i=0;i<ref.length;i++)ref[i]=(i*37+23)&((1<<depth)-1);
   var plane=new OriginalHevcMotion.Plane(ref,67,65,depth);
   for(boolean chroma:new boolean[]{false,true})for(int x:new int[]{-4,0,5,63,Integer.MAX_VALUE})for(int y:new int[]{-3,0,9,60,Integer.MIN_VALUE})
    for(int dx:new int[]{-8,-1,0,1,9})for(int dy:new int[]{-7,0,8}){
     int scale=chroma?8:4;int[] output=plane.predict(x,y,dx*scale,dy*scale,8,7,chroma);
     for(int j=0;j<7;j++)for(int i=0;i<8;i++){
      int xx=(int)Math.max(0,Math.min(66L,(long)x+dx+i)),yy=(int)Math.max(0,Math.min(64L,(long)y+dy+j));
      check(output[j*8+i]==ref[yy*67+xx],"scalar integer motion including edge/overflow");integerChecks++;
     }
    }
   for(int n:new int[]{4,8,16,32}){
    check(Arrays.stream(OriginalHevcReconstruction.inverse(new int[n*n],n,depth,false)).allMatch(v->v==0),"zero transform");
    int[] bad=new int[n*n];bad[n*n-1]=32768;try{OriginalHevcReconstruction.inverse(bad,n,depth,false);throw new AssertionError("invalid zero-fast-path coeff");}catch(IllegalArgumentException expectedFailure){}
   }
  }
  System.out.println("PASS R88: exact original 720p IDR+P streams, "+samples+" independent samples across 2 chunkings; "+integerChecks+" scalar integer-motion comparisons, zero transform rejection preserved.");
 }
}
