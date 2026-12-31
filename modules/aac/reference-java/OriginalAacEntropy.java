package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.Arrays;
/** Bounded prefix decoding and AAC-LC scalefactor accumulation. Normative
 * codebook tables must be supplied separately; not a complete AAC decoder. */
public final class OriginalAacEntropy {
 private OriginalAacEntropy() {}
 public static final class Book {
  private final int[][] next; private final int[] values; private final boolean[] leaf;
  public Book(int[] codes,int[] lengths,int[] symbols){
   if(codes==null||lengths==null||symbols==null||codes.length==0||codes.length>4096||codes.length!=lengths.length||codes.length!=symbols.length)throw new IllegalArgumentException("codebook geometry");
   int capacity=1;for(int n:lengths){if(n<1||n>24)throw new IllegalArgumentException("code length");capacity+=n;}
   next=new int[capacity][2];values=new int[capacity];leaf=new boolean[capacity];for(int[] row:next)Arrays.fill(row,-1);int count=1;
   for(int i=0;i<codes.length;i++){int n=lengths[i],code=codes[i],p=0;if(code<0||code>=(1<<n))throw new IllegalArgumentException("code bits");for(int k=n-1;k>=0;k--){if(leaf[p])throw new IllegalArgumentException("prefix collision");int bit=(code>>>k)&1;if(next[p][bit]<0)next[p][bit]=count++;p=next[p][bit];}if(leaf[p]||next[p][0]>=0||next[p][1]>=0)throw new IllegalArgumentException("prefix collision");leaf[p]=true;values[p]=symbols[i];}
  }
  public int decode(OriginalAacSections.Bits bits)throws IOException{if(bits==null)throw new IllegalArgumentException("bits");int p=0;while(!leaf[p]){p=next[p][bits.read(1)];if(p<0)throw new IOException("invalid Huffman prefix");}return values[p];}
 }
 /** Zero bands consume no bits. Noise and intensity maintain independent predictors.
  * The supplied book maps Huffman words to signed differences (-60..60). */
 public static int[][] scales(OriginalAacSections.Bits bits,int[][] sections,int gain,Book book)throws IOException{
  if(bits==null||sections==null||book==null||gain<0||gain>255||sections.length<1||sections.length>8)throw new IllegalArgumentException("scalefactor geometry");
  int bands=sections[0]==null?-1:sections[0].length;if(bands<0||bands>63)throw new IllegalArgumentException("bands");
  for(int[] row:sections){if(row==null||row.length!=bands)throw new IllegalArgumentException("bands");for(int cb:row)if(cb<0||cb>15||cb==12)throw new IllegalArgumentException("codebook");}
  int spectral=gain,noise=gain-90,intensity=0;boolean firstNoise=true;int[][] result=new int[sections.length][bands];
  for(int g=0;g<sections.length;g++)for(int b=0;b<bands;b++){int cb=sections[g][b];if(cb==0)continue;int delta;if(cb==13&&firstNoise){delta=bits.read(9)-256;firstNoise=false;}else{delta=book.decode(bits);if(delta< -60||delta>60)throw new IOException("scalefactor delta");}if(cb==13){noise+=delta;result[g][b]=noise;}else if(cb>=14){intensity+=delta;result[g][b]=intensity;}else{spectral+=delta;if(spectral<0||spectral>255)throw new IOException("spectral scalefactor range");result[g][b]=spectral;}}
  return result;
 }
}
