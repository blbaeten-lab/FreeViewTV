package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.Arrays;

/** Restricted unsplit square inter transform decoding. Normative P initialization values from H.265 9.3. */
final class OriginalHevcPResidual {
    static final int BASE=16;
    static int[] init(int[] base){
        int[] table={154,154,154,154,154,
            125,110,94,110,95,79,125,111,110,78,110,111,111,95,94,108,123,108,
            125,110,94,110,95,79,125,111,110,78,110,111,111,95,94,108,123,108,
            121,140,61,154,
            155,154,139,153,139,123,123,63,153,166,183,140,136,153,154,166,183,140,136,153,154,166,183,140,136,153,154,170,153,123,123,107,121,107,121,167,151,183,140,151,183,140,154,154,
            154,196,196,167,154,152,167,182,182,134,149,136,153,121,136,137,169,194,166,167,154,167,137,182,
            107,167,91,122,107,167};
        if(base.length!=BASE||table.length!=119)throw new IllegalArgumentException("context layout");
        int[] out=Arrays.copyOf(base,base.length+table.length+4);System.arraycopy(table,0,out,base.length,table.length);
        // P slice prev_intra_luma_pred_flag and intra_chroma_pred_mode (H.265 Tables 9-12/13).
        out[base.length+table.length]=154;out[base.length+table.length+1]=152;out[base.length+table.length+2]=153;out[base.length+table.length+3]=185;return out;
    }
    static final int INTRA_LUMA=BASE+119,INTRA_CHROMA=BASE+120,SAO_MERGE=BASE+121,SAO_TYPE=BASE+122;
    static int[][] decodeIntra(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int n,int mode,int chroma)throws IOException{
        if(n<8||n>32||(n==32&&p.strongSmoothing())||p.intraTransformDepth()!=0||n<p.minTransformSize()||n>p.maxTransformSize()||p.scalingEnabled()||p.transformSkip()||p.qpDelta()||p.chromaOffsets())throw new IOException("unsupported P intra transform configuration");
        // Chroma root CBF and luma depth-0 CBF share already adapted P contexts.
        boolean cb=bank.decision(14)==1,cr=bank.decision(14)==1,luma=bank.decision(15)==1;
        int[][] levels=new int[3][];boolean[] coded={luma,cb,cr};
        for(int plane=0;plane<3;plane++){int size=plane==0?n:n/2;levels[plane]=coded[plane]?OriginalHevcIdrResidual.decode(bank,size,plane==0,p.signHiding(),BASE,OriginalHevcCoefficientSyntax.intraScan(size,plane==0,plane==0?mode:chroma)):new int[size*size];}
        return levels;
    }
    static int[][] decode(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int n)throws IOException{
        if(n<8||n>32||n<p.minTransformSize()||n>p.maxTransformSize()||p.interTransformDepth()!=0
                ||p.scalingEnabled()||p.transformSkip()||p.qpDelta()||p.chromaOffsets())
            throw new IOException("unsupported inter transform configuration");
        boolean cb=bank.decision(14)==1,cr=bank.decision(14)==1;
        boolean luma=!cb&&!cr||bank.decision(15)==1;
        int[][] residual=new int[3][];
        boolean[] coded={luma,cb,cr};
        for(int plane=0;plane<3;plane++)if(coded[plane]){
            int size=plane==0?n:n/2;
            int qp=plane==0?h.qp()+6*(p.depth()-8):OriginalHevcIdrResidual.chromaQp(h.qp(),plane==1?p.cbOffset():p.crOffset(),p.depth());
            int[] levels=OriginalHevcIdrResidual.decode(bank,size,plane==0,p.signHiding(),BASE);
            residual[plane]=OriginalHevcReconstruction.inverse(OriginalHevcReconstruction.dequantize(levels,size,p.depth(),qp),size,p.depth(),false);
        }
        return residual;
    }
}
