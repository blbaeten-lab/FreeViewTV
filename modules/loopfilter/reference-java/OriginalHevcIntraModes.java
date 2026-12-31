package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
/** HEVC luma most-probable-mode derivation and bypass-coded mode syntax.
 * Caller determines normative neighbor availability and prev_intra_luma_pred_flag context. */
public final class OriginalHevcIntraModes {
 private OriginalHevcIntraModes(){}
 public interface Bins {int read() throws IOException;}
 private static int mode(int m){if(m<0||m>34)throw new IllegalArgumentException("intra mode");return m;}
 public static int[] candidates(int left,int above){
  mode(left);mode(above);
  if(left==above){if(left<2)return new int[]{0,1,26};return new int[]{left,2+((left+29)%32),2+((left-1)%32)};}
  return new int[]{left,above,left!=0&&above!=0?0:left!=1&&above!=1?1:26};
 }
 private static int bit(Bins b)throws IOException{int v=b.read();if(v!=0&&v!=1)throw new IOException("invalid bypass bin");return v;}
 public static int decode(int left,int above,boolean probable,Bins b)throws IOException{
  if(b==null)throw new IllegalArgumentException("bins");int[] m=candidates(left,above);
  if(probable){int i=bit(b)==0?0:1+bit(b);return m[i];}
  int v=0;for(int i=0;i<5;i++)v=(v<<1)|bit(b);Arrays.sort(m);for(int k:m)if(v>=k)v++;return mode(v);
 }
}
