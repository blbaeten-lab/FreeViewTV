package com.freeview.tv.proprietary;
/** Context increments for selected Main/Main10 diagonal residual syntax elements.
 * Indices are relative to each syntax element's context table, not a complete slice context bank.
 * Transform skip and range extensions are outside this class. */
public final class OriginalHevcResidualContexts {
 private OriginalHevcResidualContexts(){}
 private static int log(int n){if(n!=4&&n!=8&&n!=16&&n!=32)throw new IllegalArgumentException("transform size");return Integer.numberOfTrailingZeros(n);}
 public static int lastPrefix(int size,boolean luma,int prefix){int l=log(size);if(prefix<0||prefix>=2*l-1)throw new IllegalArgumentException("prefix bin");int offset=luma?3*(l-2)+((l-1)>>2):15;int shift=luma?(l+1)>>2:l-2;return offset+(prefix>>shift);}
 public static int group(boolean luma,boolean right,boolean below){return (luma?0:2)+(right||below?1:0);}
 public static int greaterOne(boolean luma,int set,int c1){if(set<0||set>(luma?3:1)||c1<0||c1>3)throw new IllegalArgumentException("level context");return (luma?0:16)+4*set+c1;}
 public static int greaterTwo(boolean luma,int set){if(set<0||set>(luma?3:1))throw new IllegalArgumentException("level context");return (luma?0:4)+set;}
 /** 4x4 significance lookup; larger blocks require separate derivation. */
 public static int significant4(boolean luma,int raster){if(raster<0||raster>=16)throw new IllegalArgumentException("position");int[] map={0,1,4,5,2,3,4,5,6,6,8,8,7,7,8,8};return (luma?0:27)+map[raster];}
 /** Experimental diagonal scan significance derivation for grouped transforms. */
 public static int significant(int size,boolean luma,int raster,boolean right,boolean below){return significant(size,luma,raster,right,below,0);}
 public static int significant(int size,boolean luma,int raster,boolean right,boolean below,int scanIndex){
  log(size);if(raster<0||raster>=size*size)throw new IllegalArgumentException("position");
  if(size==4)return significant4(luma,raster);
  if(raster==0)return luma?0:27;
  int x=raster%size,y=raster/size,px=x&3,py=y&3;
  int pattern=(right?1:0)+(below?2:0),v;
  switch(pattern){case 0:v=px+py==0?2:px+py<3?1:0;break;case 1:v=py==0?2:py==1?1:0;break;case 2:v=px==0?2:px==1?1:0;break;default:v=2;}
  int offset=luma?(size==8?(scanIndex==0?9:15):21):(size==8?36:39);
  if(luma&&(x>=4||y>=4))offset+=3;
  return offset+v;
 }
}
