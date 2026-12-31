package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.Arrays;

/** AAC-LC individual channel stream geometry and section_data parser.
 * Does not consume scalefactor or spectral Huffman data. */
public final class OriginalAacSections {
 private OriginalAacSections() {}
 public static final class Bits {
  private final byte[] bytes; private final int end; private int pos;
  public Bits(byte[] data,int bitLength) {
   if(data==null||data.length>8192||bitLength<0||bitLength>(long)data.length*8)throw new IllegalArgumentException("AAC bit bounds");
   bytes=data.clone();end=bitLength;
  }
  public int position(){return pos;}
  public int remaining(){return end-pos;}
  public int read(int n)throws IOException {
   if(n<0||n>24||n>remaining())throw new IOException("AAC truncated bits");
   int v=0;for(int i=0;i<n;i++,pos++)v=(v<<1)|((bytes[pos>>>3]>>>(7-(pos&7)))&1);return v;
  }
 }
 public static final class Geometry {
  public final OriginalAacSynthesis.Sequence sequence; public final OriginalAacSynthesis.Shape shape;
  public final int maxSfb; private final int[] groups;
  private Geometry(OriginalAacSynthesis.Sequence s,OriginalAacSynthesis.Shape w,int m,int[] g){sequence=s;shape=w;maxSfb=m;groups=g;}
  public int[] groupLengths(){return groups.clone();}
  public boolean shortWindows(){return sequence==OriginalAacSynthesis.Sequence.EIGHT_SHORT;}
 }
 /** Reads ics_info. Limits must come from the sample-rate-specific SWB table. */
 public static Geometry geometry(Bits b,int longBands,int shortBands)throws IOException {
  if(b==null||longBands<1||longBands>63||shortBands<1||shortBands>15)throw new IllegalArgumentException("AAC SWB bounds");
  if(b.read(1)!=0)throw new IOException("AAC reserved ICS bit");
  OriginalAacSynthesis.Sequence seq=OriginalAacSynthesis.Sequence.values()[b.read(2)];
  OriginalAacSynthesis.Shape shape=OriginalAacSynthesis.Shape.values()[b.read(1)];
  boolean sh=seq==OriginalAacSynthesis.Sequence.EIGHT_SHORT;
  int max=b.read(sh?4:6);if(max>(sh?shortBands:longBands))throw new IOException("AAC max_sfb exceeds SWB table");
  if(!sh){if(b.read(1)!=0)throw new IOException("AAC-LC prediction unsupported");return new Geometry(seq,shape,max,new int[]{1});}
  int mask=b.read(7),count=1;int[] g=new int[8];g[0]=1;
  for(int i=6;i>=0;i--){if((mask&(1<<i))!=0)g[count-1]++;else g[count++]=1;}
  return new Geometry(seq,shape,max,Arrays.copyOf(g,count));
 }
 /** Returns codebook index for each window group and scalefactor band. */
 public static int[][] sections(Bits b,Geometry g)throws IOException {
  if(b==null||g==null)throw new IllegalArgumentException("AAC section arguments");
  int[][] out=new int[g.groups.length][g.maxSfb];int width=g.shortWindows()?3:5,escape=(1<<width)-1;
  for(int[] row:out){int start=0;while(start<row.length){int cb=b.read(4);if(cb==12)throw new IOException("AAC reserved codebook");
   int length=0,part;do{part=b.read(width);length+=part;if(length>row.length-start)throw new IOException("AAC section exceeds max_sfb");}while(part==escape);
   if(length==0)throw new IOException("AAC empty section");Arrays.fill(row,start,start+length,cb);start+=length;
  }}return out;
 }
}
