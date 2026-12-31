package com.freeview.tv.proprietary;
import java.nio.file.*;import java.util.zip.GZIPInputStream;
public final class OriginalHevc4364R103Test{
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static int clip(int x){return Math.max(0,Math.min(255,x));}
 static int get(byte[] raw,int at,int depth){if(depth==8)return raw[at]&255;int i=at*2;return (raw[i]&255)|((raw[i+1]&255)<<8);}
 static void pixel(OriginalMjpeg.Frame f,byte[] raw,int frame,int depth){
  check(f.width==64&&f.height==64,"real complex output geometry");int off=6144*frame,scale=depth==10?4:1;
  for(int y=0;y<64;y++)for(int x=0;x<64;x++){
   int pos=y*64+x,c=(y/2)*32+x/2,l=get(raw,off+pos,depth)-16*scale,u=get(raw,off+4096+c,depth)-128*scale,v=get(raw,off+5120+c,depth)-128*scale;
   int r=clip(Math.floorDiv(298*l+409*v+128*scale,256*scale)),g=clip(Math.floorDiv(298*l-100*u-208*v+128*scale,256*scale)),b=clip(Math.floorDiv(298*l+516*u+128*scale,256*scale));
   check(f.argb[pos]==(0xff000000|(r<<16)|(g<<8)|b),"exact independent ARGB "+depth+" frame "+frame+" pixel "+pos);
  }
 }
 public static void main(String[] args)throws Exception{
  for(int depth:new int[]{8,10}){
   byte[] raw;try(var f=new GZIPInputStream(Files.newInputStream(Path.of("tests/fixtures/hevc-r102-nxn"+depth+".yuv.gz")))){raw=f.readAllBytes();}
   try(var input=MediaInput.file(Path.of("app/src/main/assets/original-hevc-complex"+depth+"-demo.mkv").toFile())){
    var pipe=new OriginalMediaPipeline(new MatroskaDemuxer(input),0,null,true);
    int[] pics={0},audio={0};var sink=new OriginalMediaPipeline.Sink(){
     public void video(long pts,OriginalMjpeg.Frame f){pixel(f,raw,pics[0]++,depth);}
     public void audio(long pts,OriginalFlac.Audio a){check(a.channels==2&&a.rate==48000,"FLAC metadata");for(int s:a.samples){check(s==0,"synthetic silence");audio[0]++;}}
    };
    for(int pass=0;pass<2;pass++){
     if(pass!=0)check(pipe.seekUs(0,5000000)==0,"rewind");
     pipe.play(pass==0?0:5000000);pics[0]=audio[0]=0;
     while(!pipe.ended())check(pipe.pump(pass==0?4000000:9000000,4,sink)>0||pipe.ended(),"finite original output");
     check(pics[0]==3&&audio[0]==57600,"exact first/replay picture/audio counts "+pics[0]+"/"+audio[0]);
    }
   }
  }
  int[][] invalid={{0,0,0,1024},{512},{512}};try{OriginalVideoDecoder.i420Planes10(invalid,2,2,false);throw new AssertionError("invalid 10-bit sample accepted");}catch(IllegalArgumentException expected){}
  System.out.println("PASS R103: actual original Main/Main10 complex Matroska first/replay, 49152 exact ARGB pixels and 230400 silent PCM samples; Main10 retained until final RGB rounding.");
 }
}
