package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Experimental restricted real compressed P-slice decoding.
 * Supports one fully covered slice, including partial edge CTUs, of skip-only 16/32/64 CTUs with bounded splits, one active
 * short-term reference per B list, up to 16 P references, 1–5 merge candidates, no SAO/deblocking/temporal. Supports Main/Main10 slice weighting.
 * P and B skip-only pictures use zero motion; general inter blocks reject rather than conceal.
 */
public final class OriginalHevcSkipP {
    private OriginalHevcSkipP() {}
    public record Result(List<OriginalHevcDisplayQueue.Frame> frames,int leaves,int splitNodes,int boundarySplits,int secondaryReferenceLeaves,int nonzeroMergeIndices) {
        public Result { frames=List.copyOf(frames); }
    }
    public static List<OriginalHevcDisplayQueue.Frame> decode(OriginalHevcInterHeader.Parameters p,
            OriginalHevcInterHeader.Header header, int poc, OriginalHevcInterSequence sequence) throws IOException {
        return decodeDetailed(p,header,poc,sequence).frames();
    }
    public static Result decodeDetailed(OriginalHevcInterHeader.Parameters p,
            OriginalHevcInterHeader.Header header, int poc, OriginalHevcInterSequence sequence) throws IOException {
        boolean b=header!=null&&header.sliceType()==0;
        if (p == null || header == null || sequence == null || (p.minCbSize()!=8&&p.minCbSize()!=16&&p.minCbSize()!=32)
                || (p.ctuSize()!=16&&p.ctuSize()!=32&&p.ctuSize()!=64)||p.ctuSize()<p.minCbSize()
                || p.width()<p.minCbSize() || p.height()<p.minCbSize() || p.width()%p.minCbSize()!=0 || p.height()%p.minCbSize()!=0 || (long)p.width()*p.height()>1048576
                || (p.depth()!=8&&p.depth()!=10) || p.pocBits()<4 || p.pocBits()>16 || (header.nalType()!=0&&header.nalType()!=1)
                || p.transquantBypass() || !p.deblockDisabled() || p.overrideDeblock()
                || (header.sliceType()!=1&&!b) || header.l0Count()<1 || header.l0Count()>16 || (b&&header.l0Count()!=1) || header.l1Count()!=(b?1:0)
                || header.cabacInit() || !header.l1Modification().isEmpty()
                || !header.l0Modification().isEmpty() || header.temporal() || header.saoLuma()
                || header.saoChroma() || (header.weights()!=null&&(header.l0Count()!=1||(p.profileIdc()!=1&&p.profileIdc()!=2))) || (header.maxMergeCandidates()<1||header.maxMergeCandidates()>5)
                || Math.floorMod(poc,1<<p.pocBits())!=header.pocLsb())
            throw new IOException("unsupported skip-only HEVC inter slice configuration");

        // ITU-T H.265 initialization values for split_cu_flag and cu_skip_flag in P slices.
        var bank = new OriginalHevcContextBank(new OriginalAvcCabacCore(header.payload()),
                new int[]{107,139,126,197,185,201,b?137:122},header.qp());
        var mergeRefs=new ArrayList<Integer>();
        int[] stats={0,0};
        var spatial=new OriginalHevcSkipMerge(p.width(),p.height(),p.minCbSize(),p.parallelMergeLog2(),header.l0Count(),header.maxMergeCandidates());
        var tree=OriginalHevcSkipTree.read(p.width(),p.height(),p.minCbSize(),p.ctuSize(),new OriginalHevcSkipTree.Bins(){
            public int split(int context)throws IOException{return bank.decision(context);}
            public int skip(int context)throws IOException{return bank.decision(3+context);}
            public void merge(int x,int y,int size)throws IOException{
                int index=OriginalHevcInterSyntax.mergeIndex(header.maxMergeCandidates(),new OriginalHevcInterSyntax.MergeBins(){
                    public int first()throws IOException{return bank.decision(6);}
                    public int bypass()throws IOException{return bank.bypass();}
                });
                // P skip leaves have zero vectors by induction; selected spatial/padded
                // candidate still determines the reference index. B remains single-ref/list.
                int reference=b?0:spatial.select(x,y,size,index);
                if(reference>0)stats[0]++;if(index>0)stats[1]++;
                mergeRefs.add(reference);
            }
            public int terminate()throws IOException{return bank.terminate();}
        });
        int[][] weights=new int[3][];
        if(header.weights()!=null)for(int plane=0;plane<3;plane++)weights[plane]=OriginalHevcSliceWeights.resolve(header.weights(),plane,b);
        var blocks = new ArrayList<OriginalHevcInterSequence.Block>(tree.leaves().size()*3);
        int blockIndex=0;
        for(var leaf:tree.leaves()) {
            int reference=mergeRefs.get(blockIndex++);
            for (int plane=0;plane<3;plane++) {
                int scale=plane==0?1:2,n=leaf.size()/scale;
                blocks.add(new OriginalHevcInterSequence.Block(plane,leaf.x()/scale,leaf.y()/scale,n,n,reference,0,0,b?0:-1,0,0,null,weights[plane]));
            }
        }
        try {
            return new Result(sequence.inter(poc,header.references(),header.nalType()==1,header.output(),header.l0Count(),null,b?1:0,null,blocks),tree.leaves().size(),tree.splitNodes(),tree.boundarySplits(),stats[0],stats[1]);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("invalid short-term reference state",e);
        }
    }
}
