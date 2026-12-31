package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Opt-in original P slice: square explicit inter, skip, restricted intra and residual; no temporal MVP. */
public final class OriginalHevcNonResidualP {
    private OriginalHevcNonResidualP(){}
    public record Result(List<OriginalHevcDisplayQueue.Frame> frames,int explicitLeaves,int movingLeaves,int skipLeaves,int nonzeroMvdLeaves,int residualLeaves,int intraLeaves,int saoChanged,int deblockChanged,int intra8,int intra16,int intra32,int intraDirectional,int strongFiltered,int strongChanged){
        public Result {frames=List.copyOf(frames);}
    }
    public static Result decode(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence)throws IOException{
        return decode(p,h,poc,sequence,false);
    }
    public static Result decodeWithResidual(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence)throws IOException{
        return decode(p,h,poc,sequence,true);
    }
    private static Result decode(OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int poc,OriginalHevcInterSequence sequence,boolean allowResidual)throws IOException{
        if(p==null||h==null||sequence==null||h.sliceType()!=1||h.l0Count()!=1||h.l1Count()!=0||!h.l0Modification().isEmpty()||!h.l1Modification().isEmpty()
                ||(p.profileIdc()!=1&&p.profileIdc()!=2)||(p.depth()!=8&&p.depth()!=10)||h.maxMergeCandidates()<1||h.maxMergeCandidates()>5
                ||h.temporal()||h.cabacInit()||h.weights()!=null||((h.saoLuma()||h.saoChroma())&&!allowResidual)||(!h.deblockDisabled()&&(!allowResidual||p.ctuSize()!=16||p.minCbSize()!=16||p.qpDelta()||p.chromaOffsets()))||p.overrideDeblock()
                ||p.transquantBypass()||(h.nalType()!=0&&h.nalType()!=1)||p.pocBits()<4||p.pocBits()>16||Math.floorMod(poc,1<<p.pocBits())!=h.pocLsb())
            throw new IOException("unsupported explicit P configuration");
        var grid=new OriginalHevcMotionGrid(p.width(),p.height(),p.minCbSize(),p.parallelMergeLog2());
        // P CABAC: split (3), skip (3), merge_idx, pred_mode, part_mode first, merge_flag, MVD0/1, MVP, root CBF.
        var bank=new OriginalHevcContextBank(new OriginalAvcCabacCore(h.payload()),OriginalHevcPResidual.init(new int[]{107,139,126,197,185,201,122,149,154,110,140,198,168,79,149,111}),h.qp());
        OriginalHevcSaoPicture sao=h.saoLuma()||h.saoChroma()?new OriginalHevcSaoPicture(p.width(),p.height(),p.ctuSize(),p.depth(),h.saoLuma(),h.saoChroma(),bank,OriginalHevcPResidual.SAO_MERGE,OriginalHevcPResidual.SAO_TYPE):null;
        var blocks=new ArrayList<OriginalHevcInterSequence.Block>();int[] stats=new int[10];
        int columns=p.width()/p.minCbSize();int[] intraModes=new int[columns*(p.height()/p.minCbSize())];
        OriginalHevcDeblock.Cell[] deblock=h.deblockDisabled()?null:new OriginalHevcDeblock.Cell[intraModes.length];
        java.util.Arrays.fill(intraModes,1);
        OriginalHevcSkipTree.read(p.width(),p.height(),p.minCbSize(),p.ctuSize(),new OriginalHevcSkipTree.Bins(){
            public void beginCtu(int x,int y)throws IOException{if(sao!=null)sao.ctu(x,y);}
            public int split(int context)throws IOException{return bank.decision(context);}
            public int skip(int context)throws IOException{return bank.decision(3+context);}
            void append(int x,int y,int n,OriginalHevcMotionGrid.Vector mv,int[][] residual)throws IOException{
                grid.store(x,y,n,mv);if(deblock!=null){if(n!=16)throw new IOException("deblock P nonflat CU");deblock[(y/16)*columns+x/16]=new OriginalHevcDeblock.Cell(false,residual!=null&&residual[0]!=null,mv.x(),mv.y());}if(mv.x()!=0||mv.y()!=0)stats[1]++;
                for(int plane=0;plane<3;plane++){
                    int s=plane==0?1:2;blocks.add(new OriginalHevcInterSequence.Block(plane,x/s,y/s,n/s,n/s,0,mv.x(),mv.y(),-1,0,0,residual==null?null:residual[plane],null));
                }
            }
            public void merge(int x,int y,int n)throws IOException{
                int index=OriginalHevcInterSyntax.mergeIndex(h.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){
                    public int first()throws IOException{return bank.decision(6);}
                    public int bypass()throws IOException{return bank.bypass();}
                });
                stats[2]++;append(x,y,n,grid.merge(x,y,n,h.maxMergeCandidates(),index),null);
            }
            public void nonSkip(int x,int y,int n)throws IOException{
                if(bank.decision(7)!=0){
                    if(!allowResidual||n<8||n>32||p.intraTransformDepth()!=0)throw new IOException("unsupported P intra CU at "+x+","+y);
                    if(n==p.minCbSize()&&bank.decision(8)!=1)throw new IOException("unsupported P intra partition");
                    int min=p.minCbSize(),i=(y/min)*columns+x/min;
                    int mode=bank.lumaMode(x==0?1:intraModes[i-1],y%p.ctuSize()==0?1:intraModes[i-columns],OriginalHevcPResidual.INTRA_LUMA);
                    int chroma=mode;
                    if(bank.decision(OriginalHevcPResidual.INTRA_CHROMA)!=0){int[] modes={0,26,10,1};chroma=modes[2*bank.bypass()+bank.bypass()];if(chroma==mode)chroma=34;}
                    int[][] levels=OriginalHevcPResidual.decodeIntra(bank,p,h,n,mode,chroma);
                    stats[n==8?6:n==16?7:8]++;
                    for(int plane=0;plane<3;plane++){
                        int scale=plane==0?1:2,qp=plane==0?h.qp()+6*(p.depth()-8):OriginalHevcIdrResidual.chromaQp(h.qp(),plane==1?p.cbOffset():p.crOffset(),p.depth());
                        if(OriginalHevcCoefficientSyntax.intraScan(n/scale,plane==0,plane==0?mode:chroma)!=0){for(int level:levels[plane])if(level!=0){stats[9]++;break;}}
                        blocks.add(OriginalHevcInterSequence.Block.intra(plane,x/scale,y/scale,n/scale,levels[plane],qp,plane==0?mode:chroma,p.strongSmoothing()));
                    }
                    grid.storeIntra(x,y,n);for(int j=y/min;j<(y+n)/min;j++)for(int k=x/min;k<(x+n)/min;k++)intraModes[j*columns+k]=mode;if(deblock!=null)deblock[i]=new OriginalHevcDeblock.Cell(true,true,0,0);stats[5]++;return;
                }
                if(bank.decision(8)!=1)throw new IOException("non-square partition unsupported in explicit P");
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
                    int[] diff=OriginalHevcMotionSyntax.difference(OriginalHevcMotionSyntax.cabac(bank,10,11));
                    if(diff[0]!=0||diff[1]!=0)stats[3]++;
                    var pred=grid.mvp(x,y,n)[bank.decision(12)];
                    int[] mv=OriginalHevcMotionSyntax.resolve(pred.x(),pred.y(),diff);
                    vector=new OriginalHevcMotionGrid.Vector(mv[0],mv[1]);hasResidual=bank.decision(13)!=0;
                    stats[0]++;
                }
                if(hasResidual&&!allowResidual)throw new IOException("inter residual unsupported");
                int[][] residual=hasResidual?OriginalHevcPResidual.decode(bank,p,h,n):null;
                if(hasResidual)stats[4]++;
                append(x,y,n,vector,residual);
            }
            public int terminate()throws IOException{return bank.terminate();}
        });
        try{
         int[] changed={0};OriginalHevcInterSequence.PictureFilter filter=deblock==null&&sao==null?null:picture->{
           if(deblock!=null){
            int[] qps=new int[deblock.length];java.util.Arrays.fill(qps,h.qp());
            int[][] filtered=OriginalHevcDeblock.flat16(picture,p.width(),p.height(),p.depth(),qps,h.betaOffset(),h.tcOffset(),p.cbOffset(),p.crOffset(),deblock);
            for(int k=0;k<3;k++)for(int i=0;i<picture[k].length;i++)if(picture[k][i]!=filtered[k][i])changed[0]++;
            picture=filtered;
           }
           return sao==null?picture:sao.filter(picture);
         };
         var frames=sequence.inter(poc,h.references(),h.nalType()==1,h.output(),1,null,0,null,blocks,filter);
         return new Result(frames,stats[0],stats[1],stats[2],stats[3],stats[4],stats[5],sao==null?0:sao.changed(),changed[0],stats[6],stats[7],stats[8],stats[9],sequence.strongFiltered(),sequence.strongChanged());
        }
        catch(IllegalArgumentException|IllegalStateException e){throw new IOException("invalid explicit P reference state",e);}
    }
}
