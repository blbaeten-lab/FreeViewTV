package com.freeview.tv.proprietary;
import java.io.IOException;
/** AAC-LC spectral tuple unpacking with caller-supplied normative codebooks.
 * Book symbols are radix-packed tuple indices in lexicographic order. */
public final class OriginalAacTuples {
 private OriginalAacTuples() {}
 public static int[] decode(OriginalAacSections.Bits bits,int cb,OriginalAacEntropy.Book book)throws IOException {
  if(bits==null||book==null||cb<1||cb>11)throw new IllegalArgumentException("spectral codebook");
  int dim=cb<=4?4:2;
  boolean signed=cb<=2||cb==5||cb==6;
  int radix=cb<=4?3:cb<=6?9:cb<=8?8:cb<=10?13:17;
  int limit=1;for(int i=0;i<dim;i++)limit*=radix;
  int index=book.decode(bits);if(index<0||index>=limit)throw new IOException("spectral tuple index");
  int[] out=new int[dim];for(int i=dim-1;i>=0;i--){out[i]=index%radix-(signed?radix/2:0);index/=radix;}
  if(!signed){boolean[] negative=new boolean[dim];for(int i=0;i<dim;i++)if(out[i]!=0)negative[i]=bits.read(1)!=0;
   for(int i=0;i<dim;i++){if(cb==11&&out[i]==16)out[i]=escape(bits);if(negative[i])out[i]=-out[i];}}
  return out;
 }
 private static int escape(OriginalAacSections.Bits bits)throws IOException {
  int n=4;while(bits.read(1)!=0){if(++n>12)throw new IOException("AAC escape magnitude exceeds 8191");}
  return (1<<n)+bits.read(n);
 }
 /** Decodes one band, rejecting partial tuples and excessive coefficient counts. */
 public static int[] band(OriginalAacSections.Bits bits,int cb,OriginalAacEntropy.Book book,int count)throws IOException {
  if(bits==null||cb<0||cb>15||cb==12||count<0||count>1024)throw new IllegalArgumentException("spectral band");
  if(cb==0||cb>=13)return new int[count];
  int dim=cb<=4?4:2;if(count%dim!=0||book==null)throw new IllegalArgumentException("partial spectral tuple");
  int[] out=new int[count];for(int i=0;i<count;i+=dim)System.arraycopy(decode(bits,cb,book),0,out,i,dim);return out;
 }
}
