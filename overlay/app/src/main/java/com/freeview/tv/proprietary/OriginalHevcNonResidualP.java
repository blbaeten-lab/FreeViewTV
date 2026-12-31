package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Opt-in original P slice: square explicit inter, skip, restricted intra and residual; short-term P temporal MVP in monotonic reference sequences. */
public final class OriginalHevcNonResidualP {
    private OriginalHevcNonResidualP(){}
    public record Result(List<OriginalHevcDisplayQueue.Frame> frames,int explicitLeaves,int movingLeaves,int skipLeaves,int nonzeroMvdLeaves,int residualLeaves,int intraLeaves,int saoChanged,int deblockChanged,int intra8,int intra16,int intra32,int intraDirectional,int strongFiltered,int strongChanged,int intraTransformSplits,int interTransformSplits,int interFour,int interFourChroma,int intraFour,int intraFourChroma,int intraNxn,int intraNxnDiverse,int partitionH,int partitionV,int partitionDistinct,int ampHorizontal,int ampVertical,int ampSmallFirst,int ampLargeFirst,int secondaryReferences,int explicitSecondary,int scaledPredictors,int weightedLumaBlocks,int weightedChromaBlocks,int weightedResidualBlocks,int secondaryOnWeightedSlice,int temporalMerge,int temporalMvp,int deblockStrength1,int deblockStrength2,int deblockLumaChanged,int deblockChromaChanged,int transformSkips,int qpGroups,int qpChanges,int rect64,int amp64){
        public Result {frames=List.copyOf(frames);}
    }
    public static Result decode(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence)throws IOException{
        return decode(p,h,poc,sequence,false);
    }
    public static Result decodeWithResidual(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence)throws IOException{
        return decode(p,h,poc,sequence,true);
    }
    private static Result decode(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence,boolean allowResidual)throws IOException{
        if(p==null||h==null||sequence==null||h.sliceType()!=1||h.l0Count()<1||h.l0Count()>16||h.l1Count()!=0||!h.l1Modification().isEmpty()
                ||(p.profileIdc()!=1&&p.profileIdc()!=2)||(p.depth()!=8&&p.depth()!=10)||h.maxMergeCandidates()<1||h.maxMergeCandidates()>5
                ||(h.temporal()&&!h.collocatedL0())||h.cabacInit()||((h.saoLuma()||h.saoChroma())&&!allowResidual)||(!h.deblockDisabled()&&(!allowResidual||p.chromaOffsets()))||p.qpDelta()&&(!allowResidual||!OriginalHevcQuantGroup.supported(p.qpDeltaDepth(),p.ctuSize(),p.minCbSize()))||p.overrideDeblock()
                ||p.transquantBypass()||(h.nalType()!=0&&h.nalType()!=1)||p.pocBits()<4||p.pocBits()>16||Math.floorMod(poc,1<<p.pocBits())!=h.pocLsb())
            throw new IOException("unsupported explicit P configuration");
        int[] modification=h.l0Modification().isEmpty()?null:h.l0Modification().stream().mapToInt(Integer::intValue).toArray();
        int[] refs;try{refs=h.references().list(poc,sequence.references(),false,h.l0Count(),modification);}catch(IllegalArgumentException e){throw new IOException("invalid P active reference list",e);}
        int[][][] weights=new int[h.l0Count()][3][];
        if(h.weights()!=null){if(h.weights().l0().size()!=h.l0Count())throw new IOException("invalid P active weight count");for(int ref=0;ref<h.l0Count();ref++)for(int plane=0;plane<3;plane++)weights[ref][plane]=OriginalHevcSliceWeights.resolve(h.weights(),plane,false,ref);}
        var collocated=h.temporal()?sequence.collocated(refs[h.collocatedIndex()]):null;
        var grid=new OriginalHevcMotionGrid(p.width(),p.height(),p.minCbSize(),p.parallelMergeLog2(),true,poc,refs,p.ctuSize(),collocated);
        // P CABAC: split (3), skip (3), merge_idx, pred_mode, part_mode first, merge_flag, MVD0/1, MVP, root CBF.
        var bank=new OriginalHevcContextBank(new OriginalAvcCabacCore(h.rows().get(0)),OriginalHevcPResidual.init(new int[]{107,139,126,197,185,201,122,149,154,110,140,198,168,79,149,111}),h.qp());
        var wave=new OriginalHevcWavefrontControl(bank,h.rows(),p.width(),p.ctuSize());
        OriginalHevcSaoPicture sao=h.saoLuma()||h.saoChroma()?new OriginalHevcSaoPicture(p.width(),p.height(),p.ctuSize(),p.depth(),h.saoLuma(),h.saoChroma(),bank,OriginalHevcPResidual.SAO_MERGE,OriginalHevcPResidual.SAO_TYPE):null;
        var qg=new OriginalHevcQuantGroup(p.qpDelta(),h.qp(),p.depth(),OriginalHevcPResidual.BASE+141,p.qpDeltaDepth(),p.ctuSize(),p.minCbSize(),p.width(),p.height());
        var blocks=new ArrayList<OriginalHevcInterSequence.Block>();int[] stats=new int[36];
        int columns=p.width()/p.minCbSize(),modeCols=p.width()/4;int[] intraModes=new int[modeCols*(p.height()/4)];
        OriginalHevcDeblock.MotionMap deblock=h.deblockDisabled()?null:new OriginalHevcDeblock.MotionMap(p.width(),p.height(),h.qp());
        java.util.Arrays.fill(intraModes,1);
        OriginalHevcSkipTree.read(p.width(),p.height(),p.minCbSize(),p.ctuSize(),new OriginalHevcSkipTree.Bins(){
            public void beginCtu(int x,int y)throws IOException{wave.begin(x,y);if(p.wavefront()&&x==0&&y>0)qg.resetWavefrontRow();qg.begin();if(sao!=null)sao.ctu(x,y);}
            public int split(int context)throws IOException{return bank.decision(context);}
            public int skip(int context)throws IOException{return bank.decision(3+context);}
            void append(int x,int y,int n,OriginalHevcMotionGrid.Vector mv,int[][] residual)throws IOException{
                grid.store(x,y,n,mv);if(mv.temporal())stats[32]++;if(mv.ref()>0){stats[25]++;if(h.weights()!=null&&h.weights().l0().stream().anyMatch(w->w.lumaPresent()||w.chromaPresent()))stats[31]++;}if(deblock!=null){deblock.quantization(x,y,n,n,qg.qp());deblock.prediction(x,y,n,n,false,refs[mv.ref()],mv.x(),mv.y());if(residual==null)deblock.transform(x,y,n,false);}if(mv.x()!=0||mv.y()!=0)stats[1]++;
                for(int plane=0;plane<3;plane++){
                    int s=plane==0?1:2;countWeight(mv.ref(),plane,residual!=null&&residual[plane]!=null);blocks.add(OriginalHevcInterSequence.Block.decoded(plane,x/s,y/s,n/s,n/s,mv.ref(),mv.x(),mv.y(),-1,0,0,residual==null?null:residual[plane],weights[mv.ref()][plane]));
                }qg.endCu(x,y,n);
            }
            public void merge(int x,int y,int n)throws IOException{qg.beginCu(x,y,n);
                int index=OriginalHevcInterSyntax.mergeIndex(h.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){
                    public int first()throws IOException{return bank.decision(6);}
                    public int bypass()throws IOException{return bank.bypass();}
                });
                stats[2]++;append(x,y,n,grid.merge(x,y,n,h.maxMergeCandidates(),index),null);
            }
            public void nonSkip(int x,int y,int n)throws IOException{qg.beginCu(x,y,n);
                if(bank.decision(7)!=0){
                    if(!allowResidual||n<8||n>32||p.intraTransformDepth()>3)throw new IOException("unsupported P intra CU at "+x+","+y);
                    boolean nxn=n==p.minCbSize()&&bank.decision(8)!=1;
                    if(nxn&&n!=8)throw new IOException("unsupported P NxN geometry");
                    int min=p.minCbSize(),i=(y/min)*columns+x/min;
                    OriginalHevcPResidual.IntraResult decoded;
                    if(nxn){
                        int[] flags=new int[4],modes=new int[4];
                        for(int a=0;a<4;a++)flags[a]=bank.decision(OriginalHevcPResidual.INTRA_LUMA);
                        for(int a=0;a<4;a++){int px=x+(a&1)*4,py=y+(a>>1)*4;
                            modes[a]=OriginalHevcIntraModes.decode(left(px,py),above(px,py),flags[a]==1,bank::bypass);fill(px,py,4,modes[a]);}
                        decoded=OriginalHevcPResidual.decodeIntraNxn(bank,p,h,x,y,modes,chroma(modes[0]),qg);stats[16]++;if(modes[0]!=modes[1]||modes[0]!=modes[2]||modes[0]!=modes[3])stats[17]++;
                    }else{
                        int mode=bank.lumaMode(left(x,y),above(x,y),OriginalHevcPResidual.INTRA_LUMA);
                        fill(x,y,n,mode);decoded=OriginalHevcPResidual.decodeIntra(bank,p,h,x,y,n,mode,chroma(mode),qg);
                    }
                    stats[n==8?6:n==16?7:8]++;stats[9]+=decoded.directional();stats[10]+=decoded.splits();stats[14]+=decoded.four();stats[15]+=decoded.fourChroma();blocks.addAll(decoded.blocks());
                    grid.storeIntra(x,y,n);if(deblock!=null){deblock.quantization(x,y,n,n,qg.qp());deblock.prediction(x,y,n,n,true,0,0,0);for(var t:decoded.blocks())if(t.plane==0)deblock.transform(t.x,t.y,t.w,false);}stats[5]++;qg.endCu(x,y,n);return;
                }
                if(bank.decision(8)!=1){decodeRect(x,y,n);return;}
                boolean merged=bank.decision(9)!=0;
                OriginalHevcMotionGrid.Vector vector;
                boolean hasResidual;
                if(merged){
                    if(!allowResidual)throw new IOException("non-skip merge with residual unsupported");
                    int index=OriginalHevcInterSyntax.mergeIndex(h.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){
                        public int first()throws IOException{return bank.decision(6);}
                        public int bypass()throws IOException{return bank.bypass();}
                    });
                    vector=grid.merge(x,y,n,h.maxMergeCandidates(),index);hasResidual=true;
                }else{
                    int ref=reference();int[] diff=OriginalHevcMotionSyntax.difference(OriginalHevcMotionSyntax.cabac(bank,10,11));
                    if(diff[0]!=0||diff[1]!=0)stats[3]++;
                    var pred=grid.mvpRect(x,y,n,n,ref)[bank.decision(12)];if(pred.scaled())stats[27]++;if(pred.temporal())stats[33]++;
                    int[] mv=OriginalHevcMotionSyntax.resolve(pred.x(),pred.y(),diff);
                    vector=new OriginalHevcMotionGrid.Vector(ref,mv[0],mv[1]);if(ref>0)stats[26]++;hasResidual=bank.decision(13)!=0;
                    stats[0]++;
                }
                if(hasResidual&&!allowResidual)throw new IOException("inter residual unsupported");
                int[][] residual=null;
                if(hasResidual){var decoded=OriginalHevcPResidual.decode(bank,p,h,n,false,qg);residual=decoded.residual();if(deblock!=null)for(var t:decoded.tus())deblock.transform(x+t.x(),y+t.y(),t.size(),t.luma());stats[4]++;stats[11]+=decoded.splits();stats[12]+=decoded.four();stats[13]+=decoded.fourChroma();}
                append(x,y,n,vector,residual);
            }
            void decodeRect(int x,int y,int n)throws IOException{
                if(n==64)stats[34]++;
                if(!allowResidual||n<8||n>64||p.parallelMergeLog2()>2)throw new IOException("unsupported rectangular P configuration");
                boolean horizontal=bank.decision(OriginalHevcPResidual.BASE+129)==1;
                if(n==p.minCbSize()&&n>8&&!horizontal&&bank.decision(OriginalHevcPResidual.BASE+130)!=1)throw new IOException("unsupported P NxN inter partition");
                int first=n/2;
                boolean asymmetric=n>p.minCbSize()&&p.ampEnabled()&&bank.decision(OriginalHevcPResidual.BASE+131)==0;
                if(asymmetric){if(n==64)stats[35]++;first=bank.bypass()==0?n/4:3*n/4;stats[horizontal?21:22]++;stats[first==n/4?23:24]++;}
                int[] widths={horizontal?n:first,horizontal?n:n-first},heights={horizontal?first:n,horizontal?n-first:n};
                int[] xs={0,horizontal?0:first},ys={0,horizontal?first:0};
                OriginalHevcMotionGrid.Vector[] motion=new OriginalHevcMotionGrid.Vector[2];
                for(int i=0;i<2;i++){
                    int w=widths[i],height=heights[i],px=x+xs[i],py=y+ys[i];
                    if(bank.decision(9)!=0){
                        int index=OriginalHevcInterSyntax.mergeIndex(h.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){public int first()throws IOException{return bank.decision(6);}public int bypass()throws IOException{return bank.bypass();}});
                        motion[i]=grid.mergeRect(px,py,w,height,h.maxMergeCandidates(),index,!horizontal&&i==1,horizontal&&i==1);
                    }else{
                        int ref=reference();int[] diff=OriginalHevcMotionSyntax.difference(OriginalHevcMotionSyntax.cabac(bank,10,11));if(diff[0]!=0||diff[1]!=0)stats[3]++;
                        var pred=grid.mvpRect(px,py,w,height,ref)[bank.decision(12)];if(pred.scaled())stats[27]++;if(pred.temporal())stats[33]++;int[] mv=OriginalHevcMotionSyntax.resolve(pred.x(),pred.y(),diff);motion[i]=new OriginalHevcMotionGrid.Vector(ref,mv[0],mv[1]);if(ref>0)stats[26]++;stats[0]++;
                    }
                    grid.storeRect(px,py,w,height,motion[i]);if(deblock!=null)deblock.prediction(px,py,w,height,false,refs[motion[i].ref()],motion[i].x(),motion[i].y());if(motion[i].temporal())stats[32]++;if(motion[i].ref()>0){stats[25]++;if(h.weights()!=null&&h.weights().l0().stream().anyMatch(wt->wt.lumaPresent()||wt.chromaPresent()))stats[31]++;}
                    if(motion[i].x()!=0||motion[i].y()!=0)stats[1]++;
                }
                int[][] residual=null;
                if(bank.decision(13)!=0){var decoded=OriginalHevcPResidual.decode(bank,p,h,n,true,qg);residual=decoded.residual();if(deblock!=null)for(var t:decoded.tus())deblock.transform(x+t.x(),y+t.y(),t.size(),t.luma());stats[4]++;stats[11]+=decoded.splits();stats[12]+=decoded.four();stats[13]+=decoded.fourChroma();}
                if(deblock!=null){deblock.quantization(x,y,n,n,qg.qp());if(residual==null)deblock.transform(x,y,n,false);}
                for(int i=0;i<2;i++){
                    int w=widths[i],height=heights[i],ox=xs[i],oy=ys[i];
                    for(int plane=0;plane<3;plane++){
                        int s=plane==0?1:2,pw=w/s,ph=height/s,stride=n/s;int[] data=null;
                        if(residual!=null&&residual[plane]!=null){data=new int[pw*ph];for(int j=0;j<ph;j++)System.arraycopy(residual[plane],(oy/s+j)*stride+ox/s,data,j*pw,pw);}
                        countWeight(motion[i].ref(),plane,data!=null);blocks.add(OriginalHevcInterSequence.Block.decoded(plane,(x+ox)/s,(y+oy)/s,pw,ph,motion[i].ref(),motion[i].x(),motion[i].y(),-1,0,0,data,weights[motion[i].ref()][plane]));
                    }
                }
                stats[horizontal?18:19]++;if(!motion[0].equals(motion[1]))stats[20]++;qg.endCu(x,y,n);
            }
            void countWeight(int ref,int plane,boolean residual){int[] w=weights[ref][plane];if(w!=null&&(w[1]!=(1<<w[0])||w[2]!=0)){stats[plane==0?28:29]++;if(residual)stats[30]++;}}
            int reference()throws IOException{return OriginalHevcInterSyntax.referenceIndex(h.l0Count(),OriginalHevcInterSyntax.cabac(bank,OriginalHevcPResidual.BASE+132,OriginalHevcPResidual.BASE+133,12,10,11));}
            int left(int x,int y){return x==0?1:intraModes[(y/4)*modeCols+x/4-1];}
            int above(int x,int y){return y%p.ctuSize()==0?1:intraModes[(y/4-1)*modeCols+x/4];}
            void fill(int x,int y,int n,int mode){for(int j=y/4;j<(y+n)/4;j++)for(int i=x/4;i<(x+n)/4;i++)intraModes[j*modeCols+i]=mode;}
            int chroma(int mode)throws IOException{int c=mode;if(bank.decision(OriginalHevcPResidual.INTRA_CHROMA)!=0){int[] modes={0,26,10,1};c=modes[2*bank.bypass()+bank.bypass()];if(c==mode)c=34;}return c;}
            public int terminate()throws IOException{return bank.terminate();}
            public void endCtu(int x,int y,boolean last)throws IOException{wave.end(x,y,last);}
        });
        try{
         int[] changed={0,0,0};OriginalHevcInterSequence.PictureFilter filter=deblock==null&&sao==null?null:picture->{
           if(deblock!=null){
            int[][] filtered=deblock.filter(picture,p.depth(),h.betaOffset(),h.tcOffset(),p.cbOffset(),p.crOffset());
            for(int k=0;k<3;k++)for(int i=0;i<picture[k].length;i++)if(picture[k][i]!=filtered[k][i]){changed[0]++;changed[k==0?1:2]++;}
            picture=filtered;
           }
           return sao==null?picture:sao.filter(picture);
         };
         var frames=sequence.inter(poc,h.references(),h.nalType()==1,h.output(),h.l0Count(),modification,0,null,blocks,filter);
         if(p.temporal())sequence.recordMotion(poc,grid.snapshot());
         return new Result(frames,stats[0],stats[1],stats[2],stats[3],stats[4],stats[5],sao==null?0:sao.changed(),changed[0],stats[6],stats[7],stats[8],stats[9],sequence.strongFiltered(),sequence.strongChanged(),stats[10],stats[11],stats[12],stats[13],stats[14],stats[15],stats[16],stats[17],stats[18],stats[19],stats[20],stats[21],stats[22],stats[23],stats[24],stats[25],stats[26],stats[27],stats[28],stats[29],stats[30],stats[31],stats[32],stats[33],deblock==null?0:deblock.strengthOne,deblock==null?0:deblock.strengthTwo,changed[1],changed[2],bank.transformSkips(),qg.coded(),qg.changed(),stats[34],stats[35]);
        }
        catch(IllegalArgumentException|IllegalStateException e){throw new IOException("invalid explicit P reference state",e);}
    }
}
