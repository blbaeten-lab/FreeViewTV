package com.freeview.tv.proprietary;
import java.io.IOException;
/** Experimental 16x16 CTU raster, unsplit, restricted residual IDR subset. Never used as general decoder. */
public final class OriginalHevcFlatIdr {
 private OriginalHevcFlatIdr(){}
 public record Result(int[][] planes,int saoChanged,int deblockChanged){}
 public static int[][] decode(byte[] sps,byte[] pps,byte[] nal)throws IOException{return decodeWithStats(sps,pps,nal).planes();}
 public static Result decodeWithStats(byte[] sps,byte[] pps,byte[] nal)throws IOException {
  var s=OriginalHevcIdrSlice.parse(sps,pps,nal);
  if(!s.singleFlatCu)throw new IOException("unsupported flat IDR format");
  int[] init=OriginalHevcIdrResidual.init();int merge=init.length,type=merge+1;init=java.util.Arrays.copyOf(init,init.length+2);init[merge]=153;init[type]=200;
  var b=new OriginalHevcContextBank(s.arithmetic(),init,s.qp);
  OriginalHevcSaoPicture sao=s.saoLuma||s.saoChroma?new OriginalHevcSaoPicture(s.width,s.height,16,s.depth,s.saoLuma,s.saoChroma,b,merge,type):null;
  int cols=s.width/16,rows=s.height/16;int[] modes=new int[cols*rows],qps=new int[cols*rows];
  var planes=new OriginalHevcIntraPicture[]{new OriginalHevcIntraPicture(s.width,s.height,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth)};
  int qp=s.qp;
  for(int y=0;y<rows;y++)for(int x=0;x<cols;x++){
   if(sao!=null)sao.ctu(x*16,y*16);
   if(b.decision(0)!=1)throw new IOException("unsupported partition");
   int mode=b.lumaMode(x==0?1:modes[y*cols+x-1],1,1);modes[y*cols+x]=mode;
   int chroma=mode;if(b.decision(2)!=0){int[] cm={0,26,10,1};chroma=cm[2*b.bypass()+b.bypass()];if(chroma==mode)chroma=34;}
   boolean cb=b.decision(3)!=0,cr=b.decision(3)!=0,luma=b.decision(4)!=0;
   if((cb||cr||luma)&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
   if((cb||cr||luma)&&s.cuQpDelta)qp=OriginalHevcIdrResidual.deltaQp(b,qp,s.depth);
   qps[y*cols+x]=qp;int[][] coeff=new int[3][];boolean[] coded={luma,cb,cr};
   for(int i=0;i<3;i++){int n=i==0?16:8;coeff[i]=coded[i]?OriginalHevcIdrResidual.decode(b,n,i==0,s.signHiding):new int[n*n];}
   if(b.terminate()!=((x==cols-1&&y==rows-1)?1:0))throw new IOException("unexpected end of slice");
   for(int i=0;i<3;i++){int n=i==0?16:8;planes[i].reconstruct(x*n,y*n,n,coeff[i],i==0?Math.max(0,qp+6*(s.depth-8)):OriginalHevcIdrResidual.chromaQp(qp,i==1?s.cbOffset:s.crOffset,s.depth),i==0?mode:chroma,i==0,false);}
  }
  int[][] picture={planes[0].picture(),planes[1].picture(),planes[2].picture()};
  int deblockChanged=0;
  if(!s.deblockDisabled){
   int[][] filtered=OriginalHevcDeblock.intra16(picture,s.width,s.height,s.depth,qps,s.betaOffset,s.tcOffset,s.ppsCbOffset,s.ppsCrOffset);
   for(int p=0;p<3;p++)for(int i=0;i<picture[p].length;i++)if(picture[p][i]!=filtered[p][i])deblockChanged++;
   picture=filtered;
  }
  return new Result(sao==null?picture:sao.filter(picture),sao==null?0:sao.changed(),deblockChanged);
 }
}
