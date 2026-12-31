package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental diagonal grouped residual reader. Caller supplies normative context selection.
 * Optional sign hiding; no transform skip, persistent Rice adaptation or range extensions. */
public final class OriginalHevcGroupedResidual {
 private OriginalHevcGroupedResidual(){}
 public interface Syntax {
  int group(int gx,int gy,boolean right,boolean below)throws IOException;
  int significant(int rasterIndex,boolean right,boolean below)throws IOException;
  int greaterOne(int groupIndex,int contextSet,int c1)throws IOException;
  int greaterTwo(int groupIndex,int contextSet)throws IOException;
  int bypass()throws IOException;
 }
 private static int bit(int v)throws IOException{if(v!=0&&v!=1)throw new IOException("invalid bin");return v;}
 public static int[] decode(int size,int x,int y,boolean luma,Syntax s)throws IOException{return decode(size,x,y,luma,s,false);}
 public static int[] decode(int size,int x,int y,boolean luma,Syntax s,boolean signHiding)throws IOException{return decode(size,x,y,luma,s,signHiding,0);}
 public static int[] decode(int size,int x,int y,boolean luma,Syntax s,boolean signHiding,int scanIndex)throws IOException{
  int[] scan=OriginalHevcCoefficientSyntax.scan(size,scanIndex);if(s==null||x<0||y<0||x>=size||y>=size)throw new IllegalArgumentException("residual input");
  int last=0;while(scan[last]!=y*size+x)last++;
  int[] out=new int[size*size];int g=size/4;boolean[] groups=new boolean[g*g];int c1=1;
  for(int k=last/16;k>=0;k--){
   int p=scan[k*16],gx=(p%size)/4,gy=(p/size)/4;boolean right=gx+1<g&&groups[gy*g+gx+1],below=gy+1<g&&groups[(gy+1)*g+gx];
   boolean coded=k==last/16||k==0||bit(s.group(gx,gy,right,below))==1;groups[gy*g+gx]=coded;if(!coded)continue;
   int[] pos=new int[16],levels=new int[16],sign=new int[16];int n=0,high=-1,low=-1;
   for(int j=Math.min(last,k*16+15);j>=k*16;j--){boolean inferred=j==last||(j==k*16&&k!=0&&n==0);if(inferred||bit(s.significant(scan[j],right,below))==1){if(high<0)high=j;low=j;pos[n++]=scan[j];}}
   if(n==0)continue;
   int set=(luma&&k>0?2:0)+(c1==0?1:0);c1=1;int first=-1;
   for(int i=0;i<n;i++){levels[i]=1;if(i<8){int b=bit(s.greaterOne(k,set,c1));levels[i]+=b;if(b==1){if(first<0)first=i;c1=0;}else if(c1>0)c1=Math.min(3,c1+1);}}
   if(first>=0)levels[first]+=bit(s.greaterTwo(k,set));
   boolean hidden=signHiding&&high-low>=4;
   for(int i=0;i<n-(hidden?1:0);i++)sign[i]=bit(s.bypass());
   int rice=0,sum=0;for(int i=0;i<n;i++){int base=i>=8?1:i==first?3:2;if(levels[i]==base){levels[i]+=OriginalHevcCoefficientSyntax.remaining(s::bypass,rice);if(levels[i]>32768)throw new IOException("coefficient overflow");rice=OriginalHevcCoefficientSyntax.nextRice(rice,levels[i]);}sum+=levels[i];if(hidden&&i==n-1)sign[i]=sum&1;out[pos[i]]=sign[i]==0?levels[i]:-levels[i];}
  }return out;
 }
 public static void reconstruct(OriginalHevcIntraPicture picture,int x,int y,int size,int lastX,int lastY,boolean luma,int qp,int mode,Syntax s)throws IOException{picture.reconstruct(x,y,size,decode(size,lastX,lastY,luma,s),qp,mode,luma,false);}
}
