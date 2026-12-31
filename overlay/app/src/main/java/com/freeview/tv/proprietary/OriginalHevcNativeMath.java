package com.freeview.tv.proprietary;
import java.util.Arrays;
/** Opt-in experimental native math; Java remains the default. */
final class OriginalHevcNativeMath{
 private OriginalHevcNativeMath(){}
 private static final ThreadLocal<long[]> enabled=new ThreadLocal<>();
 static boolean active(){return enabled.get()!=null;}
 static boolean enableForPrivateTest(){
  enabled.remove();
  try{
   System.loadLibrary("eliteoriginalmath");
   for(int d:new int[]{8,10})for(int n:new int[]{4,8,16,32}){
    int[] c=new int[n*n];c[0]=137;c[n*n-1]=-89;
    if(!Arrays.equals(OriginalHevcReconstruction.inverseJava(c,n,d,false),inverseNative(c,n,d,false)))return false;
   }
   enabled.set(new long[17]);return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static void disable(){enabled.remove();}
 static long calls(){long[] count=enabled.get();return count==null?0:count[0];}
 static int[] inverse(int[] input,int n,int depth,boolean dst){long[] count=enabled.get();if(count==null)throw new IllegalStateException("native math not enabled");int[] result=inverseNative(input,n,depth,dst);count[0]++;return result;}
 static boolean colorActive(){long[] count=enabled.get();return count!=null&&count[2]==1;}
 static boolean enableColorForPrivateTest(){long[] count=enabled.get();if(count==null)return false;count[2]=0;
  try{int[][] planes={{16,235,81,145},{90},{240}};
   if(!Arrays.equals(OriginalVideoDecoder.i420IntPlanes(planes,2,2,8,false),colorNative(planes[0],planes[1],planes[2],2,2,8,false)))return false;
   count[2]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static long colors(){long[] count=enabled.get();return count==null?0:count[1];}
 static int[] color(int[][] planes,int w,int h,int depth,boolean bt709){long[] count=enabled.get();if(count==null||count[2]!=1)throw new IllegalStateException("native color not enabled");int[] result=colorNative(planes[0],planes[1],planes[2],w,h,depth,bt709);count[1]++;return result;}
 static boolean saoActive(){long[] c=enabled.get();return c!=null&&c[4]==1;}
 static long saoCalls(){long[] c=enabled.get();return c==null?0:c[3];}
 static boolean enableSaoForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[4]=0;
  try{int[] input=new int[16],changed={0};int[] result=saoNative(input,4,4,8,4,new int[]{1,0,1,0,0,0},changed);
   for(int v:result)if(v!=1)return false;if(changed[0]!=16)return false;c[4]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static OriginalHevcSao.FilterResult saoGrid(int[] input,int w,int h,int depth,int block,int[] params){
  long[] c=enabled.get();if(c==null||c[4]!=1)throw new IllegalStateException("native SAO not enabled");
  int[] changed={0};int[] out=saoNative(input,w,h,depth,block,params,changed);c[3]++;
  return new OriginalHevcSao.FilterResult(out,changed[0]);
 }
 private static native int[] saoNative(int[] input,int w,int h,int depth,int block,int[] params,int[] changed);
 static boolean intraActive(){long[] c=enabled.get();return c!=null&&c[6]==1;}
 static long intraCalls(){long[] c=enabled.get();return c==null?0:c[5];}
 static boolean enableIntraForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[6]=0;
  try{int[] a=new int[9],stats={0,0};Arrays.fill(a,128);int[] out=intraNative(a,a,4,8,1,true,false,stats);
   for(int v:out)if(v!=128)return false;if(stats[0]!=0||stats[1]!=0)return false;c[6]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 record IntraResult(int[] samples,int strongFiltered,int strongChanged){}
 static IntraResult intra(int[] top,int[] left,int n,int depth,int mode,boolean luma,boolean strong){
  long[] c=enabled.get();if(c==null||c[6]!=1)throw new IllegalStateException("native intra not enabled");
  int[] stats={0,0};int[] out=intraNative(top,left,n,depth,mode,luma,strong,stats);c[5]++;
  return new IntraResult(out,stats[0],stats[1]);
 }
 private static native int[] intraNative(int[] top,int[] left,int n,int depth,int mode,boolean luma,boolean strong,int[] stats);
 static boolean motionActive(){long[] c=enabled.get();return c!=null&&c[8]==1;}
 static long motionCalls(){long[] c=enabled.get();return c==null?0:c[7];}
 static boolean enableMotionForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[8]=0;
  try{short[] t=new short[64];Arrays.fill(t,(short)128);
   int[] out=motionNative(t,null,8,8,8,1,1,false,1,1,0,0,0,0,0,0,0,0);
   if(out.length!=1||out[0]!=128)return false;c[8]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static int[] motion(short[] a,short[] b,int tw,int th,int depth,int w,int h,boolean chroma,int ax,int ay,int bx,int by,int op,int denom,int wa,int oa,int wb,int ob){
  long[] c=enabled.get();if(c==null||c[8]!=1)throw new IllegalStateException("native motion not enabled");
  int[] out=motionNative(a,b,tw,th,depth,w,h,chroma,ax,ay,bx,by,op,denom,wa,oa,wb,ob);c[7]++;return out;
 }
 private static native int[] motionNative(short[] a,short[] b,int tw,int th,int depth,int w,int h,boolean chroma,int ax,int ay,int bx,int by,int op,int denom,int wa,int oa,int wb,int ob);
 static boolean demuxActive(){long[] c=enabled.get();return c!=null&&c[10]==1;}
 static long demuxCalls(){long[] c=enabled.get();return c==null?0:c[9];}
 static boolean enableDemuxForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[10]=0;
  try{demuxNative(new byte[1]);return false;}catch(IllegalArgumentException expected){c[10]=1;return true;}catch(LinkageError|RuntimeException e){return false;}
 }
 static byte[] demux(byte[] media){long[] c=enabled.get();if(c==null||c[10]!=1)throw new IllegalStateException("native demux not enabled");byte[] result=demuxNative(media);c[9]++;return result;}
 private static native byte[] demuxNative(byte[] media);
 static boolean flacActive(){long[] c=enabled.get();return c!=null&&c[12]==1;}
 static long flacCalls(){long[] c=enabled.get();return c==null?0:c[11];}
 static boolean enableFlacForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[12]=0;
  try{flacNative(new byte[34],new byte[1]);return false;}catch(IllegalArgumentException expected){c[12]=1;return true;}catch(LinkageError|RuntimeException e){return false;}
 }
 static OriginalFlac.Audio flac(byte[] privateData,byte[] frame){
  long[] c=enabled.get();if(c==null||c[12]!=1)throw new IllegalStateException("native FLAC not enabled");
  int[] result=flacNative(privateData,frame);
  if(result==null||result.length<5||result[0]<=0||result[1]<1||result[1]>8||result[2]<4||result[2]>32||result[3]<1||result.length!=4+(long)result[1]*result[3])throw new IllegalArgumentException("native FLAC shape");
  c[11]++;return new OriginalFlac.Audio(result[0],result[1],result[2],Arrays.copyOfRange(result,4,result.length));
 }
 private static native int[] flacNative(byte[] privateData,byte[] frame);
 static boolean tsActive(){long[] c=enabled.get();return c!=null&&c[14]==1;}
 static long tsCalls(){long[] c=enabled.get();return c==null?0:c[13];}
 static boolean enableTsForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[14]=0;
  try{tsNative(new byte[1]);return false;}catch(IllegalArgumentException expected){c[14]=1;return true;}catch(LinkageError|RuntimeException e){return false;}
 }
 static byte[] ts(byte[] media){long[] c=enabled.get();if(c==null||c[14]!=1)throw new IllegalStateException("native TS not enabled");byte[] result=tsNative(media);c[13]++;return result;}
 private static native byte[] tsNative(byte[] media);
 static boolean audioActive(){long[] c=enabled.get();return c!=null&&c[16]==1;}
 static long audioCalls(){long[] c=enabled.get();return c==null?0:c[15];}
 static boolean enableAudioForPrivateTest(){long[] c=enabled.get();if(c==null)return false;c[16]=0;
  try{short[] a=audioNative(new byte[]{0,(byte)128,(byte)255},0,8,0,null);
   short[] f=audioNative(new byte[]{0,0,0,63},4,32,1,null);
   if(!Arrays.equals(a,new short[]{-32768,0,32512})||!Arrays.equals(f,new short[]{16384}))return false;c[16]=1;return true;
  }catch(LinkageError|RuntimeException e){return false;}
 }
 static short[] audio(byte[] data,int op,int param,int extra,int[] coefficients){
  long[] c=enabled.get();if(c==null||c[16]!=1)throw new IllegalStateException("native audio not enabled");
  short[] result=audioNative(data,op,param,extra,coefficients);c[15]++;return result;
 }
 private static native short[] audioNative(byte[] data,int op,int param,int extra,int[] coefficients);
 private static native int[] colorNative(int[] y,int[] u,int[] v,int w,int h,int depth,boolean bt709);
 private static native int[] inverseNative(int[] input,int n,int depth,boolean dst);
}
