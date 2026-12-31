package com.freeview.tv.proprietary;
import java.io.IOException;
/** Main/Main10 residual syntax primitives; not a complete residual reader. */
public final class OriginalHevcCoefficientSyntax {
 private OriginalHevcCoefficientSyntax(){}
 @FunctionalInterface public interface Bin { int read() throws IOException; }
 private static int bit(Bin b)throws IOException{int v=b.read();if(v!=0&&v!=1)throw new IOException("invalid bin");return v;}
 private static int bits(Bin b,int n)throws IOException{int v=0;while(n-->0)v=(v<<1)|bit(b);return v;}
 /** Decode coeff_abs_level_remaining, with bounded prefix and coefficient magnitude. */
 public static int remaining(Bin b,int rice)throws IOException{
  if(b==null||rice<0||rice>4)throw new IllegalArgumentException("rice");
  int p=0;while(bit(b)==1){if(++p>18)throw new IOException("coefficient prefix overflow");}
  int n=p<3?rice:p-3+rice;
  long base=p<3?(long)p<<rice:((1L<<(p-3))+2)<<rice;
  long value=base+bits(b,n);if(value>32768)throw new IOException("coefficient magnitude overflow");return (int)value;
 }
 public static int remaining(OriginalAvcCabacCore core,int rice)throws IOException{return remaining(core::bypass,rice);}
 public static int nextRice(int rice,int magnitude){if(rice<0||rice>4||magnitude<0||magnitude>32768)throw new IllegalArgumentException("coefficient state");return magnitude>(3<<rice)?Math.min(4,rice+1):rice;}
 /** Decode last-significant coordinate from context-decoded prefix and bypass suffix. */
 public static int lastCoordinate(int size,int prefix,Bin bypass)throws IOException{
  check(size);int max=2*Integer.numberOfTrailingZeros(size)-1;if(prefix<0||prefix>max)throw new IOException("last coefficient prefix");if(prefix<4)return prefix;int n=(prefix>>1)-1;return ((2+(prefix&1))<<n)+bits(bypass,n);
 }
 private static void check(int n){if(n!=4&&n!=8&&n!=16&&n!=32)throw new IllegalArgumentException("transform size");}
 /** Intra scan selection under H.265 7.4.9.11: small luma/chroma transforms only. */
 public static int intraScan(int size,boolean luma,int mode){check(size);if(mode<0||mode>34)throw new IllegalArgumentException("mode");if(size!=4&&!(size==8&&luma))return 0;if(mode>=6&&mode<=14)return 2;if(mode>=22&&mode<=30)return 1;return 0;}
 /** Group and within-group raster ordering for the two directional scans. */
 public static int[] scan(int size,int index){check(size);if(index==0)return diagonalScan(size);if((index!=1&&index!=2)||size>8)throw new IllegalArgumentException("directional transform scan");int[] out=new int[size*size];int n=0,g=size/4;
  for(int gi=0;gi<g*g;gi++){int gx=index==1?gi%g:gi/g,gy=index==1?gi/g:gi%g;
   for(int j=0;j<16;j++){int x=index==1?j%4:j/4,y=index==1?j/4:j%4;out[n++]=(gy*4+y)*size+gx*4+x;}}
  return out;
 }
 /** Raster indices in forward HEVC diagonal coefficient-group scan order. */
 public static int[] diagonalScan(int size){check(size);int[] out=new int[size*size];int k=0,g=size/4;for(int sum=0;sum<2*g-1;sum++)for(int gx=Math.max(0,sum-g+1);gx<=Math.min(g-1,sum);gx++){int gy=sum-gx;for(int s=0;s<7;s++)for(int x=Math.max(0,s-3);x<=Math.min(3,s);x++){int y=s-x;out[k++]=(gy*4+y)*size+gx*4+x;}}return out;}
}
