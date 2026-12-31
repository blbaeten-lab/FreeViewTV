package com.freeview.tv.proprietary;
import java.io.IOException;
/** Restricted original Main/Main10 IDR, CTU16/32/64 with bounded split intra coding and transform trees down to 4x4 luma. */
public final class OriginalHevcFlatIdr {
 private OriginalHevcFlatIdr(){}
 public record Result(int[][] planes,int saoChanged,int deblockChanged,int splitNodes,int smallCu,int largeCu,int tinyCu,int directionalTransforms,int horizontalTransforms,int verticalTransforms,int strongFiltered,int strongChanged,int transformSplits,int forcedTransforms,int optionalTransforms,int fourTransforms,int fourCoded,int fourChromaCoded,int nxnPartitions,int deblockLumaChanged,int deblockChromaChanged,int transformSkips,int qpGroups,int qpChanges){}
 public static int[][] decode(byte[] sps,byte[] pps,byte[] nal)throws IOException{return decodeWithStats(sps,pps,nal).planes();}
 public static Result decodeWithStats(byte[] sps,byte[] pps,byte[] nal)throws IOException {
  var s=OriginalHevcIdrSlice.parse(sps,pps,nal);
  if(!s.singleFlatCu&&!s.variableCuAllowed)throw new IOException("unsupported flat IDR format");
  var parameters=OriginalHevcInterHeader.parameters(sps,pps);if(parameters.qpDelta()&&!OriginalHevcQuantGroup.supported(parameters.qpDeltaDepth(),parameters.ctuSize(),parameters.minCbSize()))throw new IOException("unsupported intra QG depth");
  boolean strong=parameters.strongSmoothing();if(parameters.wavefront()&&parameters.qpDelta())throw new IOException("WPP adaptive QP not supported");
  int[] init=OriginalHevcIdrResidual.init();int merge=init.length,type=merge+1,split=merge+2,transformCtx=split+3,cbDepth1=transformCtx+3,lumaDepth1=cbDepth1+3;int skipCtx=init.length+12;init=java.util.Arrays.copyOf(init,init.length+14);init[skipCtx]=init[skipCtx+1]=139;init[merge]=153;init[type]=200;init[split]=139;init[split+1]=141;init[split+2]=157;init[transformCtx]=153;init[transformCtx+1]=138;init[transformCtx+2]=138;init[cbDepth1]=138;init[cbDepth1+1]=182;init[cbDepth1+2]=154;init[lumaDepth1]=111;
  var b=new OriginalHevcContextBank(s.arithmetic(),init,s.qp);var wave=new OriginalHevcWavefrontControl(b,s.rows(),s.width,s.ctuSize);
  OriginalHevcSaoPicture sao=s.saoLuma||s.saoChroma?new OriginalHevcSaoPicture(s.width,s.height,s.ctuSize,s.depth,s.saoLuma,s.saoChroma,b,merge,type):null;
  int min=s.minCuSize,cols=s.width/min,rows=s.height/min;int modeCols=s.width/4;boolean[] verticalEdges=new boolean[modeCols*(s.height/4)],horizontalEdges=new boolean[verticalEdges.length];int[] modes=new int[modeCols*(s.height/4)],qps=new int[cols*rows],depths=new int[cols*rows];java.util.Arrays.fill(depths,-1);java.util.Arrays.fill(modes,1);
  var planes=new OriginalHevcIntraPicture[]{new OriginalHevcIntraPicture(s.width,s.height,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth),new OriginalHevcIntraPicture(s.width/2,s.height/2,s.depth)};
  final int splitCtx=split;var qg=new OriginalHevcQuantGroup(s.cuQpDelta,s.qp,s.depth,119,parameters.qpDeltaDepth(),s.ctuSize,s.minCuSize,s.width,s.height);
  class Reader{
   int qp=s.qp,splits,small,large,tiny,directional,horizontal,vertical,transformSplits,forcedTransforms,optionalTransforms,fourTransforms,fourCoded,fourChromaCoded,nxnPartitions;
   int depth(int x,int y){return x<0||y<0||x>=cols||y>=rows?-1:depths[y*cols+x];}
   void node(int x,int y,int n,int d)throws IOException{
    if(x>=s.width||y>=s.height)return;
    boolean edge=x+n>s.width||y+n>s.height;int cx=x/min,cy=y/min,at=cy*cols+cx;
    if(n>min&&(edge||b.decision(splitCtx+(depth(cx-1,cy)>d?1:0)+(depth(cx,cy-1)>d?1:0))==1)){
     splits++;int half=n/2;node(x,y,half,d+1);node(x+half,y,half,d+1);node(x,y+half,half,d+1);node(x+half,y+half,half,d+1);return;
    }
    if(edge)throw new IOException("partial minimum IDR CU");qg.beginCu(x,y,n);qp=qg.qp();
    if(n==64)throw new IOException("unsplit 64x64 intra CU requires unsupported transform tree");
    boolean nxn=n==min&&b.decision(0)!=1;if(nxn&&n!=8)throw new IOException("unsupported minimum NxN intra partition");
    if(n==8)tiny++;else if(n==16)small++;else large++;
    if(nxn){
     nxnPartitions++;
     int[] flags=new int[4],puModes=new int[4];
     for(int i=0;i<4;i++)flags[i]=b.decision(1);
     for(int i=0;i<4;i++){int px=x+(i&1)*4,py=y+(i>>1)*4;
      puModes[i]=OriginalHevcIntraModes.decode(modeLeft(px,py),modeAbove(px,py),flags[i]==1,b::bypass);fillMode(px,py,4,puModes[i]);}
     int chroma=chromaMode(puModes[0]);
     boolean cb=b.decision(3)!=0,cr=b.decision(3)!=0;
     transformSplits++;forcedTransforms++;
     for(int i=0;i<4;i++){
      boolean luma=b.decision(lumaDepth1)!=0;qg.resolve(b,luma||cb||cr);qp=qg.qp();fourTransforms++;if(luma)fourCoded++;
      component(0,x+(i&1)*4,y+(i>>1)*4,4,puModes[i],luma);
      if(i==3){fourChromaCoded+=(cb?1:0)+(cr?1:0);component(1,x/2,y/2,4,chroma,cb);component(2,x/2,y/2,4,chroma,cr);}
     }
    }else{
     int mode=b.lumaMode(modeLeft(x,y),modeAbove(x,y),1),chroma=chromaMode(mode);
     fillMode(x,y,n,mode);transformTree(x,y,n,mode,chroma,0,true,true);
    }
    for(int j=cy;j<cy+n/min;j++)for(int i=cx;i<cx+n/min;i++){int z=j*cols+i;if(depths[z]>=0)throw new IOException("overlapping IDR CU");depths[z]=d;qps[z]=qp;}qg.endCu(x,y,n);
   }
   int modeLeft(int x,int y){return x==0?1:modes[(y/4)*modeCols+x/4-1];}
   int modeAbove(int x,int y){return y%s.ctuSize==0?1:modes[(y/4-1)*modeCols+x/4];}
   void fillMode(int x,int y,int n,int mode){for(int j=y/4;j<(y+n)/4;j++)for(int i=x/4;i<(x+n)/4;i++)modes[j*modeCols+i]=mode;}
   int chromaMode(int mode)throws IOException{int chroma=mode;if(b.decision(2)!=0){int[] cm={0,26,10,1};chroma=cm[2*b.bypass()+b.bypass()];if(chroma==mode)chroma=34;}return chroma;}
   void transformTree(int x,int y,int n,int mode,int chroma,int d,boolean parentCb,boolean parentCr)throws IOException{
    if(n<8||d>3)throw new IOException("unsupported intra transform tree geometry");
    boolean forced=n>s.maxTuSize,subdivide=forced;
    if(!subdivide&&n>s.minTuSize&&d<s.intraDepth)subdivide=b.decision(transformCtx+5-Integer.numberOfTrailingZeros(n))!=0;
    
    int cbCtx=d==0?3:cbDepth1+d-1;
    boolean cb=parentCb&&b.decision(cbCtx)!=0,cr=parentCr&&b.decision(cbCtx)!=0;
    if(subdivide){
     transformSplits++;if(forced)forcedTransforms++;else optionalTransforms++;
     if(n==8){
      // Four 4x4 luma transforms share the parent's single 4x4 chroma pair.
      for(int j=0;j<2;j++)for(int i=0;i<2;i++){
       boolean luma=b.decision(lumaDepth1)!=0;qg.resolve(b,luma||cb||cr);qp=qg.qp();fourTransforms++;if(luma)fourCoded++;
       component(0,x+i*4,y+j*4,4,mode,luma);
       if(i==1&&j==1){fourChromaCoded+=(cb?1:0)+(cr?1:0);component(1,x/2,y/2,4,chroma,cb);component(2,x/2,y/2,4,chroma,cr);}
      }
     }else{
      int half=n/2;for(int j=0;j<2;j++)for(int i=0;i<2;i++)transformTree(x+i*half,y+j*half,half,mode,chroma,d+1,cb,cr);
     }
    }
    else{
     boolean luma=b.decision(d==0?4:lumaDepth1)!=0;qg.resolve(b,luma||cb||cr);qp=qg.qp();
     if((cb||cr||luma)&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
     transformLeaf(x,y,n,mode,chroma,luma,cb,cr);
    }
   }
   void transformLeaf(int x,int y,int n,int mode,int chroma,boolean luma,boolean cb,boolean cr)throws IOException{
    if((cb||cr||luma)&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
    boolean[] coded={luma,cb,cr};
    for(int i=0;i<3;i++){int scale=i==0?1:2;component(i,x/scale,y/scale,n/scale,i==0?mode:chroma,coded[i]);}
   }
   void component(int i,int x,int y,int size,int mode,boolean coded)throws IOException{
    if(coded&&!s.residualAllowed)throw new IOException("unsupported residual configuration");
    if(i==0&&!s.deblockDisabled){for(int off=0;off<size;off+=4){if(x>0)verticalEdges[((y+off)/4)*modeCols+x/4]=true;if(y>0)horizontalEdges[(y/4)*modeCols+(x+off)/4]=true;}}
    int scan=OriginalHevcCoefficientSyntax.intraScan(size,i==0,mode);
    if(coded&&scan!=0){directional++;if(scan==1)horizontal++;else vertical++;}
    qg.resolve(b,coded);qp=qg.qp();
    boolean skipped=coded&&s.transformSkip&&size==4&&b.transformSkip(skipCtx+(i==0?0:1));
    int[] coeff=coded?OriginalHevcIdrResidual.decode(b,size,i==0,s.signHiding,0,scan):new int[size*size];
    planes[i].reconstruct(x,y,size,coeff,i==0?Math.max(0,qp+6*(s.depth-8)):OriginalHevcIdrResidual.chromaQp(qp,i==1?s.cbOffset:s.crOffset,s.depth),mode,i==0,i==0&&size==4,strong,skipped);

   }
  }
  Reader reader=new Reader();
  for(int y=0;y<s.height;y+=s.ctuSize)for(int x=0;x<s.width;x+=s.ctuSize){
   wave.begin(x,y);qg.begin();reader.qp=qg.qp();if(sao!=null)sao.ctu(x,y);
   reader.node(x,y,s.ctuSize,0);
   boolean last=x+s.ctuSize>=s.width&&y+s.ctuSize>=s.height;if(b.terminate()!=(last?1:0))throw new IOException("unexpected end of slice");wave.end(x,y,last);
  }
  for(int d:depths)if(d<0)throw new IOException("incomplete IDR CU grid");
  int[][] picture={planes[0].picture(),planes[1].picture(),planes[2].picture()};
  int deblockChanged=0,deblockLumaChanged=0,deblockChromaChanged=0;
  if(!s.deblockDisabled){
   int[][] filtered;
   if(s.singleFlatCu)filtered=OriginalHevcDeblock.intra16(picture,s.width,s.height,s.depth,qps,s.betaOffset,s.tcOffset,s.ppsCbOffset,s.ppsCrOffset);
   else{int[] q4=new int[modeCols*(s.height/4)];for(int y=0;y<s.height/4;y++)for(int x=0;x<modeCols;x++)q4[y*modeCols+x]=qps[(y*4/min)*cols+x*4/min];filtered=OriginalHevcDeblock.intraMapped(picture,s.width,s.height,s.depth,q4,s.betaOffset,s.tcOffset,s.ppsCbOffset,s.ppsCrOffset,verticalEdges,horizontalEdges);}
   for(int p=0;p<3;p++)for(int i=0;i<picture[p].length;i++)if(picture[p][i]!=filtered[p][i]){deblockChanged++;if(p==0)deblockLumaChanged++;else deblockChromaChanged++;}
   picture=filtered;
  }
  return new Result(sao==null?picture:sao.filter(picture),sao==null?0:sao.changed(),deblockChanged,reader.splits,reader.small,reader.large,reader.tiny,reader.directional,reader.horizontal,reader.vertical,planes[0].strongFiltered(),planes[0].strongChanged(),reader.transformSplits,reader.forcedTransforms,reader.optionalTransforms,reader.fourTransforms,reader.fourCoded,reader.fourChromaCoded,reader.nxnPartitions,deblockLumaChanged,deblockChromaChanged,b.transformSkips(),qg.coded(),qg.changed());
 }
}
