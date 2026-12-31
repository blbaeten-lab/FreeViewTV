package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Experimental restricted real compressed P-slice decoding.
 * Supports one fully covered slice of unsplit 16x16 skip-only CTUs, one active
 * short-term reference, one merge candidate, no SAO/deblocking/temporal/weights.
 * General inter blocks and B slices deliberately reject rather than conceal.
 */
public final class OriginalHevcSkipP {
    private OriginalHevcSkipP() {}
    public static List<OriginalHevcDisplayQueue.Frame> decode(OriginalHevcInterHeader.Parameters p,
            OriginalHevcInterHeader.Header header, int poc, OriginalHevcInterSequence sequence) throws IOException {
        if (p == null || header == null || sequence == null || p.minCbSize()!=16 || p.ctuSize()!=16
                || p.width()<16 || p.height()<16 || p.width()%16!=0 || p.height()%16!=0 || (long)p.width()*p.height()>1048576
                || (p.depth()!=8&&p.depth()!=10) || p.pocBits()<4 || p.pocBits()>16 || (header.nalType()!=0&&header.nalType()!=1)
                || p.transquantBypass() || !p.deblockDisabled() || p.overrideDeblock()
                || header.sliceType()!=1 || header.l0Count()!=1 || header.l1Count()!=0
                || !header.l0Modification().isEmpty() || header.temporal() || header.saoLuma()
                || header.saoChroma() || header.weights()!=null || header.maxMergeCandidates()!=1
                || Math.floorMod(poc,1<<p.pocBits())!=header.pocLsb())
            throw new IOException("unsupported skip-only HEVC P slice configuration");

        // ITU-T H.265 cu_skip_flag initialization for P/B; neighboring skipped
        // blocks select one of the three adaptive contexts.
        var bank = new OriginalHevcContextBank(new OriginalAvcCabacCore(header.payload()),
                new int[]{197,185,201},header.qp());
        int columns=p.width()/16, rows=p.height()/16;
        var blocks = new ArrayList<OriginalHevcInterSequence.Block>(columns*rows*3);
        for (int y=0;y<rows;y++) for(int x=0;x<columns;x++) {
            int context=(x>0?1:0)+(y>0?1:0);
            if (bank.decision(context)!=1) throw new IOException("non-skip CU is not supported");
            // With one merge candidate, either an already decoded zero-motion
            // spatial neighbor or the inferred zero-motion reference-zero candidate wins.
            for (int plane=0;plane<3;plane++) {
                int n=plane==0?16:8;
                blocks.add(new OriginalHevcInterSequence.Block(plane,x*n,y*n,n,n,0,0,0,-1,0,0,null,null));
            }
            int end=(x==columns-1&&y==rows-1)?1:0;
            if (bank.terminate()!=end) throw new IOException("unexpected inter slice termination");
        }
        try {
            return sequence.inter(poc,header.references(),header.nalType()==1,header.output(),1,null,0,null,blocks);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new IOException("invalid short-term reference state",e);
        }
    }
}
