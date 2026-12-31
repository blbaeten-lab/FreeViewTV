package com.freeview.tv.proprietary;
import java.io.IOException;
import java.util.*;
/** Restricted real explicit square B inter residual and skip, single short-term reference per list, no temporal/deblock/SAO. */
final class OriginalHevcBExplicit {
 record Result(List<OriginalHevcDisplayQueue.Frame> frames,int skips,int explicit,int uni0,int uni1,int bi,int residual,int intra,int mvd,int rectangularHorizontal,int rectangularVertical,int ampHorizontal,int ampVertical,int weightedLuma,int weightedChroma,int weightedBi,int weightedUniL1,int deblockChanged,int saoChanged,int strength1,int strength2,int secondaryL0,int secondaryL1,int explicitSecondaryL0,int explicitSecondaryL1,int weightedSecondaryL0,int weightedSecondaryL1,int temporalMerge,int temporalMvp,int transformSkips,int qpGroups,int qpChanges,int rect64){}
 static Result decode(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence seq)throws IOException{
  if(p==null||h==null||seq==null||h.sliceType()!=0||h.l0Count()<1||h.l0Count()>16||h.l1Count()<1||h.l1Count()>16||h.cabacInit()||p.overrideDeblock()||p.transquantBypass()||p.qpDelta()&&!OriginalHevcQuantGroup.supported(p.qpDeltaDepth(),p.ctuSize(),p.minCbSize())||p.chromaOffsets()||(p.profileIdc()!=1&&p.profileIdc()!=2)||(p.depth()!=8&&p.depth()!=10)||Math.floorMod(poc,1<<p.pocBits())!=h.pocLsb())throw new IOException("unsupported original B explicit configuration");
  int[] mod0=h.l0Modification().isEmpty()?null:h.l0Modification().stream().mapToInt(Integer::intValue).toArray(),mod1=h.l1Modification().isEmpty()?null:h.l1Modification().stream().mapToInt(Integer::intValue).toArray();
  int[] l0,l1;try{l0=h.references().list(poc,seq.references(),false,h.l0Count(),mod0);l1=h.references().list(poc,seq.references(),true,h.l1Count(),mod1);}catch(IllegalArgumentException e){throw new IOException("invalid B reference lists",e);}
  var colocated=h.temporal()?seq.collocated((h.collocatedL0()?l0:l1)[h.collocatedIndex()]):null;
  var grid=new OriginalHevcBMotionGrid(p.width(),p.height(),p.parallelMergeLog2(),poc,l0,l1,p.ctuSize(),colocated,h.collocatedL0());
  var bank=new OriginalHevcContextBank(new OriginalAvcCabacCore(h.rows().get(0)),OriginalHevcPResidual.initB(),h.qp());
  var wave=new OriginalHevcWavefrontControl(bank,h.rows(),p.width(),p.ctuSize());
        OriginalHevcSaoPicture sao=h.saoLuma()||h.saoChroma()?new OriginalHevcSaoPicture(p.width(),p.height(),p.ctuSize(),p.depth(),h.saoLuma(),h.saoChroma(),bank,OriginalHevcPResidual.SAO_MERGE,OriginalHevcPResidual.SAO_TYPE):null;
  OriginalHevcDeblock.MotionMap deblock=h.deblockDisabled()?null:new OriginalHevcDeblock.MotionMap(p.width(),p.height(),h.qp());
  if(h.weights()!=null&&(h.weights().l0().size()!=h.l0Count()||h.weights().l1().size()!=h.l1Count()))throw new IOException("invalid B weight list count");
  var qg=new OriginalHevcQuantGroup(p.qpDelta(),h.qp(),p.depth(),OriginalHevcPResidual.BASE+141,p.qpDeltaDepth(),p.ctuSize(),p.minCbSize(),p.width(),p.height());
  var blocks=new ArrayList<OriginalHevcInterSequence.Block>();int[] stat=new int[24];int modeCols=p.width()/4;int[] modes=new int[modeCols*(p.height()/4)];Arrays.fill(modes,1);
  OriginalHevcSkipTree.read(p.width(),p.height(),p.minCbSize(),p.ctuSize(),new OriginalHevcSkipTree.Bins(){
   public void beginCtu(int x,int y)throws IOException{wave.begin(x,y);if(p.wavefront()&&x==0&&y>0)qg.resetWavefrontRow();qg.begin();if(sao!=null)sao.ctu(x,y);}
   public int split(int c)throws IOException{return bank.decision(c);}
   public int skip(int c)throws IOException{return bank.decision(3+c);}
   int mergeIndex()throws IOException{return OriginalHevcInterSyntax.mergeIndex(h.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){public int first()throws IOException{return bank.decision(6);}public int bypass()throws IOException{return bank.bypass();}});}
   void append(int x,int y,int n,OriginalHevcInterSyntax.Prediction v,int[][] residual)throws IOException{
    grid.store(x,y,n,v);countSecondary(v);if(deblock!=null){deblock.quantization(x,y,n,n,qg.qp());markPrediction(x,y,n,n,v);if(residual==null)deblock.transform(x,y,n,false);}
    for(int k=0;k<3;k++){int s=k==0?1:2;int[] weight=weight(v,k);countWeight(v,k,weight);blocks.add(v.decodedBlock(k,x/s,y/s,n/s,n/s,residual==null?null:residual[k],weight));}qg.endCu(x,y,n);
   }
   public void merge(int x,int y,int n)throws IOException{qg.beginCu(x,y,n);stat[0]++;append(x,y,n,grid.merge(x,y,n,h.maxMergeCandidates(),mergeIndex()),null);}
   int left(int x,int y){return x==0?1:modes[(y/4)*modeCols+x/4-1];}
   int above(int x,int y){return y%p.ctuSize()==0?1:modes[(y/4-1)*modeCols+x/4];}
   void fill(int x,int y,int n,int m){for(int j=y/4;j<(y+n)/4;j++)for(int i=x/4;i<(x+n)/4;i++)modes[j*modeCols+i]=m;}
   int chroma(int m)throws IOException{int c=m;if(bank.decision(OriginalHevcPResidual.INTRA_CHROMA)!=0){int[] a={0,26,10,1};c=a[2*bank.bypass()+bank.bypass()];if(c==m)c=34;}return c;}
   public void nonSkip(int x,int y,int n)throws IOException{qg.beginCu(x,y,n);
    if(bank.decision(7)!=0){
     if(n<8||n>32)throw new IOException("unsupported B intra geometry");
     boolean nxn=n==p.minCbSize()&&bank.decision(8)!=1;
     OriginalHevcPResidual.IntraResult result;
     if(nxn){if(n!=8)throw new IOException("unsupported B NxN intra geometry");int[] flags=new int[4],mv=new int[4];for(int i=0;i<4;i++)flags[i]=bank.decision(OriginalHevcPResidual.INTRA_LUMA);for(int i=0;i<4;i++){int px=x+(i&1)*4,py=y+(i>>1)*4;mv[i]=OriginalHevcIntraModes.decode(left(px,py),above(px,py),flags[i]==1,bank::bypass);fill(px,py,4,mv[i]);}result=OriginalHevcPResidual.decodeIntraNxn(bank,p,h,x,y,mv,chroma(mv[0]),qg);}
     else{int m=bank.lumaMode(left(x,y),above(x,y),OriginalHevcPResidual.INTRA_LUMA);fill(x,y,n,m);result=OriginalHevcPResidual.decodeIntra(bank,p,h,x,y,n,m,chroma(m),qg);}
     blocks.addAll(result.blocks());grid.store(x,y,n,null);if(deblock!=null){deblock.quantization(x,y,n,n,qg.qp());deblock.prediction(x,y,n,n,true,0,0,0);for(var t:result.blocks())if(t.plane==0)deblock.transform(t.x,t.y,t.w,false);}stat[6]++;qg.endCu(x,y,n);return;
    }
    if(bank.decision(8)!=1){decodeRect(x,y,n);return;}
    OriginalHevcInterSyntax.Prediction v;boolean coded;
    if(bank.decision(9)!=0){v=grid.merge(x,y,n,h.maxMergeCandidates(),mergeIndex());coded=true;}
    else{
     int depth=Integer.numberOfTrailingZeros(p.ctuSize())-Integer.numberOfTrailingZeros(n);
     var dir=OriginalHevcInterSyntax.direction(true,n,n,depth,new OriginalHevcInterSyntax.DirectionBins(){public int bi(int d)throws IOException{return bank.decision(OriginalHevcPResidual.BASE+134+d);}public int list()throws IOException{return bank.decision(OriginalHevcPResidual.BASE+138);}});
     var a=dir==OriginalHevcInterSyntax.Direction.L1?null:motion(x,y,n,false,false);
     var b=dir==OriginalHevcInterSyntax.Direction.L0?null:motion(x,y,n,true,dir==OriginalHevcInterSyntax.Direction.BI&&h.mvdL1Zero());
     v=OriginalHevcInterSyntax.candidate(a,b);stat[1]++;stat[dir==OriginalHevcInterSyntax.Direction.L0?2:dir==OriginalHevcInterSyntax.Direction.L1?3:4]++;coded=bank.decision(13)!=0;
    }
    int[][] residual=null;if(coded){var t=OriginalHevcPResidual.decode(bank,p,h,n,false,qg);residual=t.residual();if(deblock!=null)for(var leaf:t.tus())deblock.transform(x+leaf.x(),y+leaf.y(),leaf.size(),leaf.luma());stat[5]++;}
    append(x,y,n,v,residual);
   }
   void decodeRect(int x,int y,int n)throws IOException{
    if(n==64)stat[23]++;
    if(n<8||n>64||p.parallelMergeLog2()>2)throw new IOException("unsupported rectangular B configuration");
    boolean horizontal=bank.decision(OriginalHevcPResidual.BASE+129)==1;
    if(n==p.minCbSize()&&n>8&&!horizontal&&bank.decision(OriginalHevcPResidual.BASE+130)!=1)throw new IOException("unsupported B NxN inter partition");
    int first=n/2;boolean asymmetric=n>p.minCbSize()&&p.ampEnabled()&&bank.decision(OriginalHevcPResidual.BASE+131)==0;
    if(asymmetric){if(n==64)throw new IOException("unsupported 64x64 B AMP partition");first=bank.bypass()==0?n/4:3*n/4;stat[horizontal?10:11]++;}
    int[] ws={horizontal?n:first,horizontal?n:n-first},hs={horizontal?first:n,horizontal?n-first:n};
    int[] xs={0,horizontal?0:first},ys={0,horizontal?first:0};
    OriginalHevcInterSyntax.Prediction[] pred=new OriginalHevcInterSyntax.Prediction[2];
    int depth=Integer.numberOfTrailingZeros(p.ctuSize())-Integer.numberOfTrailingZeros(n);
    for(int i=0;i<2;i++){int px=x+xs[i],py=y+ys[i],w=ws[i],height=hs[i];
     if(bank.decision(9)!=0)pred[i]=grid.mergeRect(px,py,w,height,h.maxMergeCandidates(),mergeIndex(),!horizontal&&i==1,horizontal&&i==1);
     else{var dir=OriginalHevcInterSyntax.direction(true,w,height,depth,new OriginalHevcInterSyntax.DirectionBins(){public int bi(int d)throws IOException{return bank.decision(OriginalHevcPResidual.BASE+134+d);}public int list()throws IOException{return bank.decision(OriginalHevcPResidual.BASE+138);}});
      var a=dir==OriginalHevcInterSyntax.Direction.L1?null:motionRect(px,py,w,height,false,false);var b=dir==OriginalHevcInterSyntax.Direction.L0?null:motionRect(px,py,w,height,true,dir==OriginalHevcInterSyntax.Direction.BI&&h.mvdL1Zero());pred[i]=OriginalHevcInterSyntax.candidate(a,b);stat[1]++;stat[dir==OriginalHevcInterSyntax.Direction.L0?2:dir==OriginalHevcInterSyntax.Direction.L1?3:4]++;}
     grid.storeRect(px,py,w,height,pred[i]);countSecondary(pred[i]);if(deblock!=null)markPrediction(px,py,w,height,pred[i]);
    }
    int[][] residual=null;if(bank.decision(13)!=0){var t=OriginalHevcPResidual.decode(bank,p,h,n,true,qg);residual=t.residual();if(deblock!=null)for(var leaf:t.tus())deblock.transform(x+leaf.x(),y+leaf.y(),leaf.size(),leaf.luma());stat[5]++;}else if(deblock!=null)deblock.transform(x,y,n,false);if(deblock!=null)deblock.quantization(x,y,n,n,qg.qp());
    for(int i=0;i<2;i++)for(int k=0;k<3;k++){int s=k==0?1:2,w=ws[i]/s,height=hs[i]/s,ox=xs[i]/s,oy=ys[i]/s,stride=n/s;int[] r=null;
     if(residual!=null&&residual[k]!=null){r=new int[w*height];for(int j=0;j<height;j++)System.arraycopy(residual[k],(oy+j)*stride+ox,r,j*w,w);}
     int[] weight=weight(pred[i],k);countWeight(pred[i],k,weight);blocks.add(pred[i].decodedBlock(k,x/s+ox,y/s+oy,w,height,r,weight));
    }
    stat[horizontal?8:9]++;qg.endCu(x,y,n);
   }
   void markPrediction(int x,int y,int w,int h,OriginalHevcInterSyntax.Prediction v){
    boolean a=v.l0!=null,b=v.l1!=null;int ref=a?l0[v.l0.index]:l1[v.l1.index];var first=a?v.l0:v.l1;
    deblock.predictionBi(x,y,w,h,false,ref,first.x,first.y,a&&b,a&&b?l1[v.l1.index]:0,a&&b?v.l1.x:0,a&&b?v.l1.y:0);
   }
   void countSecondary(OriginalHevcInterSyntax.Prediction v){if(v.l0!=null&&v.l0.index>0)stat[16]++;if(v.l1!=null&&v.l1.index>0)stat[17]++;}
   int[] weight(OriginalHevcInterSyntax.Prediction v,int plane)throws IOException{return h.weights()==null?null:OriginalHevcSliceWeights.resolvePair(h.weights(),plane,v.l0==null?-1:v.l0.index,v.l1==null?-1:v.l1.index);}
   void countWeight(OriginalHevcInterSyntax.Prediction v,int plane,int[] wt){
    if(wt==null)return;int unity=1<<wt[0];
    boolean a=v.l0!=null&&(wt[1]!=unity||wt[2]!=0),b=v.l1!=null&&(wt[3]!=unity||wt[4]!=0);
    if(a&&v.l0.index>0)stat[20]++;if(b&&v.l1.index>0)stat[21]++;
    if(a||b){stat[plane==0?12:13]++;if(v.l0!=null&&v.l1!=null)stat[14]++;else if(b)stat[15]++;}
   }
   OriginalHevcInterSyntax.Motion motionRect(int x,int y,int w,int height,boolean list1,boolean zero)throws IOException{
    int count=list1?h.l1Count():h.l0Count(),ctx=OriginalHevcPResidual.BASE+132;
    int ref=OriginalHevcInterSyntax.referenceIndex(count,OriginalHevcInterSyntax.cabac(bank,ctx,ctx+1,12,10,11));
    if(ref>0)stat[list1?19:18]++;
    int[] diff=zero?new int[2]:OriginalHevcMotionSyntax.difference(OriginalHevcMotionSyntax.cabac(bank,10,11));if(diff[0]!=0||diff[1]!=0)stat[7]++;
    var pred=grid.mvpRect(x,y,w,height,list1,ref)[bank.decision(12)];if(pred.temporal())stat[22]++;int[] mv=OriginalHevcMotionSyntax.resolve(pred.x(),pred.y(),diff);return OriginalHevcInterSyntax.candidate(ref,mv[0],mv[1]);
   }
   OriginalHevcInterSyntax.Motion motion(int x,int y,int n,boolean list1,boolean zero)throws IOException{return motionRect(x,y,n,n,list1,zero);}
   public int terminate()throws IOException{return bank.terminate();}
            public void endCtu(int x,int y,boolean last)throws IOException{wave.end(x,y,last);}
  });
  try{int[] changed={0};OriginalHevcInterSequence.PictureFilter filter=deblock==null&&sao==null?null:picture->{
     if(deblock!=null){int[][] out=deblock.filter(picture,p.depth(),h.betaOffset(),h.tcOffset(),p.cbOffset(),p.crOffset());for(int k=0;k<3;k++)for(int j=0;j<picture[k].length;j++)if(picture[k][j]!=out[k][j])changed[0]++;picture=out;}
     return sao==null?picture:sao.filter(picture);
   };
   var frames=seq.inter(poc,h.references(),(h.nalType()==1||h.nalType()==3),h.output(),h.l0Count(),mod0,h.l1Count(),mod1,blocks,filter);if(p.temporal())seq.recordMotion(poc,grid.snapshot());
   return new Result(frames,stat[0],stat[1],stat[2],stat[3],stat[4],stat[5],stat[6],stat[7],stat[8],stat[9],stat[10],stat[11],stat[12],stat[13],stat[14],stat[15],changed[0],sao==null?0:sao.changed(),deblock==null?0:deblock.strengthOne,deblock==null?0:deblock.strengthTwo,stat[16],stat[17],stat[18],stat[19],stat[20],stat[21],grid.temporalMergePicks,stat[22],bank.transformSkips(),qg.coded(),qg.changed(),stat[23]);}
  catch(IllegalArgumentException|IllegalStateException e){throw new IOException("invalid B prediction state",e);}
 }
}
