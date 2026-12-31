package com.freeview.tv.proprietary;
import java.io.IOException;
/** Restricted original Main/Main10 IDR, CTU16/32/64 with bounded split intra coding and unsplit transforms. */
public final class OriginalHevcFlatIdr {
 private OriginalHevcFlatIdr(){}
 public record Result(int[][] planes,int saoChanged,int deblockChanged,int splitNodes,int smallCu,int largeCu,int tinyCu,int directionalTransforms,int horizontalTransforms,int verticalTransforms,int strongFiltered,int strongChanged){}
 public static int[][] decode(byte[] sps,byte[] pps,byte[] nal)throws IOException{return decodeWithStats(sps,pps,nal).planes();}
 public static Result decodeWithStats(byte[] sps,byte[] pps,byte[] nal)throws IOException {
  var s=OriginalHevcIdrSlice.parse(sps,pps,nal);
  if(!s.singleFlatCu&&!s.variableCuAllowed)throw new IOException("unsupported flat IDR format");
  boolean strong=OriginalHevcInterHeader.parameters(sps,pps).strongSmoothing();
  int[] init=OriginalHevcIdrResidual.init();int merge=init.length,type=merge+1,split=merge+2;init=java.util.Arrays.copyOf(init,init.length+5);init[merge]=153;init[type]=200;init[split]=139;init[split+1]=141;init[split+2]=157;
  var b=new OriginalHevcContextBank(s.arithmetic(),init,s.qp);
  OriginalHevcSaoPicture sao=s.saoLuma||s.saoChroma?new OriginalHevcSaoPicture(s.width,s.height,s.ctuSize,s.depth,s.saoLuma,s.saoChroma,b,merge,type):null;
  int min=s.minCuSize,cols=s.width/min,rows=s.height/min;int[] modes=new int[cols*rows],qps=new int[cols*rows],depths=new int[cols*rows];java.util.Arrays.fill(depths,-1);java.util.Arrays.fill(modes,1);
  var planes=new OriginalHevcIntraPicture[]{new OriginalHevcIntraPicture(s.width,s.height,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth)};
  final int splitCtx=split;
  class Reader{
   int qp=s.qp,splits,small,large,tiny,directional,horizontal,vertical;
   int depth(int x,int y){return x<0||y<0||x>=cols||y>=rows?-1:depths[y*cols+x];}
   void node(int x,int y,int n,int d)throws IOException{
    if(x>=s.width||y>=s.height)return;
    boolean edge=x+n>s.width||y+n>s.height;int cx=x/min,cy=y/min,at=cy*cols+cx;
    if(n>min&&(edge||b.decision(splitCtx+(depth(cx-1,cy)>d?1:0)+(depth(cx,cy-1)>d?1:0))==1)){
     splits++;int half=n/2;node(x,y,half,d+1);node(x+half,y,half,d+1);node(x,y+half,half,d+1);node(x+half,y+half,half,d+1);return;
    }
    if(edge)throw new IOException("partial minimum IDR CU");
    if(n==64)throw new IOException("unsplit 64x64 intra CU requires unsupported transform tree");
    if(n==min&&b.decision(0)!=1)throw new IOException("unsupported minimum intra partition");
    if(n==8)tiny++;else if(n==16)small++;else large++;
    int above=y%s.ctuSize==0?1:modes[at-cols];
    int mode=b.lumaMode(x==0?1:modes[at-1],above,1);
    int chroma=mode;if(b.decision(2)!=0){int[] cm={0,26,10,1};chroma=cm[2*b.bypass()+b.bypass()];if(chroma==mode)chroma=34;}
    boolean cb=b.decision(3)!=0,cr=b.decision(3)!=0;
    boolean luma=b.decision(4)!=0;
    if((cb||cr||luma)&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
    if((cb||cr||luma)&&s.cuQpDelta)qp=OriginalHevcIdrResidual.deltaQp(b,qp,s.depth);
    transformLeaf(x,y,n,mode,chroma,luma,cb,cr);
    for(int j=cy;j<cy+n/min;j++)for(int i=cx;i<cx+n/min;i++){int z=j*cols+i;if(depths[z]>=0)throw new IOException("overlapping IDR CU");depths[z]=d;modes[z]=mode;qps[z]=qp;}
   }
   void transformLeaf(int x,int y,int n,int mode,int chroma,boolean luma,boolean cb,boolean cr)throws IOException{
    if((cb||cr||luma)&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
    int[][] coeff=new int[3][];boolean[] coded={luma,cb,cr};
    for(int i=0;i<3;i++){int size=i==0?n:n/2,scan=OriginalHevcCoefficientSyntax.intraScan(size,i==0,i==0?mode:chroma);if(coded[i]&&scan!=0){directional++;if(scan==1)horizontal++;else vertical++;}coeff[i]=coded[i]?OriginalHevcIdrResidual.decode(b,size,i==0,s.signHiding,0,scan):new int[size*size];}
    for(int i=0;i<3;i++){int scale=i==0?1:2,size=n/scale;planes[i].reconstruct(x/scale,y/scale,size,coeff[i],i==0?Math.max(0,qp+6*(s.depth-8)):OriginalHevcIdrResidual.chromaQp(qp,i==1?s.cbOffset:s.crOffset,s.depth),i==0?mode:chroma,i==0,false,strong);}
   }
  }
  Reader reader=new Reader();
  for(int y=0;y<s.height;y+=s.ctuSize)for(int x=0;x<s.width;x+=s.ctuSize){
   if(sao!=null)sao.ctu(x,y);
   reader.node(x,y,s.ctuSize,0);
   if(b.terminate()!=((x+s.ctuSize>=s.width&&y+s.ctuSize>=s.height)?1:0))throw new IOException("unexpected end of slice");
  }
  for(int d:depths)if(d<0)throw new IOException("incomplete IDR CU grid");
  int[][] picture={planes[0].picture(),planes[1].picture(),planes[2].picture()};
  int deblockChanged=0;
  if(!s.deblockDisabled){
   int[][] filtered=OriginalHevcDeblock.intra16(picture,s.width,s.height,s.depth,qps,s.betaOffset,s.tcOffset,s.ppsCbOffset,s.ppsCrOffset);
   for(int p=0;p<3;p++)for(int i=0;i<picture[p].length;i++)if(picture[p][i]!=filtered[p][i])deblockChanged++;
   picture=filtered;
  }
  return new Result(sao==null?picture:sao.filter(picture),sao==null?0:sao.changed(),deblockChanged,reader.splits,reader.small,reader.large,reader.tiny,reader.directional,reader.horizontal,reader.vertical,planes[0].strongFiltered(),planes[0].strongChanged());
 }
}
