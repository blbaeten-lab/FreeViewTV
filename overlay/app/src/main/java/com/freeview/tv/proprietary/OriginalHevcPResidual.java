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
        int[] out=Arrays.copyOf(base,base.length+table.length+15);System.arraycopy(table,0,out,base.length,table.length);
        // P slice prev_intra_luma_pred_flag and intra_chroma_pred_mode (H.265 Tables 9-12/13).
        out[base.length+table.length]=154;out[base.length+table.length+1]=152;out[base.length+table.length+2]=153;out[base.length+table.length+3]=185;
        out[BASE+123]=124;out[BASE+124]=138;out[BASE+125]=94;out[BASE+126]=107;out[BASE+127]=167;out[BASE+128]=153;out[BASE+129]=139;out[BASE+130]=154;out[BASE+131]=154;out[BASE+132]=153;out[BASE+133]=153;out=Arrays.copyOf(out,BASE+144);out[BASE+139]=out[BASE+140]=139;out[BASE+141]=out[BASE+142]=out[BASE+143]=154;return out;
    }
    // B initialization: H.265 Table 9-12 through 9-29 values, arranged in the
    // same restricted syntax context layout as P. No transform skip or range extensions.
    static int[] initB(){
        int[] out=init(new int[]{107,139,126,197,185,201,137,134,154,154,169,198,168,79,149,111});
        int[] residual={154,154,154,154,154,
            125,110,124,110,95,94,125,111,111,79,125,126,111,111,79,108,123,93,
            125,110,124,110,95,94,125,111,111,79,125,126,111,111,79,108,123,93,
            121,140,61,154,
            170,154,139,153,139,123,123,63,124,166,183,140,136,153,154,166,183,140,136,153,154,166,183,140,136,153,154,170,153,138,138,122,121,122,121,167,151,183,140,151,183,140,154,154,
            154,196,167,167,154,152,167,182,182,134,149,136,153,121,136,122,169,208,166,167,154,152,167,182,
            107,167,91,107,107,167};
        if(residual.length!=119)throw new IllegalArgumentException("B context layout");
        System.arraycopy(residual,0,out,BASE,residual.length);
        out[BASE+119]=183;out[BASE+120]=152;out[BASE+121]=153;out[BASE+122]=160;
        out[BASE+123]=224;out[BASE+124]=167;out[BASE+125]=122;out[BASE+126]=92;out[BASE+127]=167;out[BASE+128]=153;
        out=Arrays.copyOf(out,BASE+144);out[BASE+139]=out[BASE+140]=139;out[BASE+141]=out[BASE+142]=out[BASE+143]=154;int[] dir={95,79,63,31,31};System.arraycopy(dir,0,out,BASE+134,dir.length);return out;
    }
    static final int INTRA_LUMA=BASE+119,INTRA_CHROMA=BASE+120,SAO_MERGE=BASE+121,SAO_TYPE=BASE+122;
    record IntraResult(java.util.List<OriginalHevcInterSequence.Block> blocks,int directional,int splits,int four,int fourChroma){}
    static IntraResult decodeIntra(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int n,int mode,int chroma)throws IOException{return decodeIntra(bank,p,h,x,y,n,mode,chroma,new OriginalHevcQuantGroup(false,h.qp(),p.depth(),BASE+141));}
    static IntraResult decodeIntra(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int n,int mode,int chroma,OriginalHevcQuantGroup qg)throws IOException{
        if(n<8||n>32||p.intraTransformDepth()>3||n<p.minTransformSize()||p.maxTransformSize()<4||p.scalingEnabled()||p.qpDelta()&&!qg.enabled()||p.chromaOffsets())throw new IOException("unsupported P intra transform configuration");
        var blocks=new java.util.ArrayList<OriginalHevcInterSequence.Block>();int[] counts={0,0,0,0};
        intraTree(bank,p,h,x,y,n,mode,chroma,0,true,true,blocks,counts,qg);
        return new IntraResult(java.util.List.copyOf(blocks),counts[0],counts[1],counts[2],counts[3]);
    }
    static IntraResult decodeIntraNxn(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int[] modes,int chroma)throws IOException{return decodeIntraNxn(bank,p,h,x,y,modes,chroma,new OriginalHevcQuantGroup(false,h.qp(),p.depth(),BASE+141));}
    static IntraResult decodeIntraNxn(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int[] modes,int chroma,OriginalHevcQuantGroup qg)throws IOException{
        if(p.minCbSize()!=8||modes.length!=4||p.scalingEnabled()||p.qpDelta()&&!qg.enabled()||p.chromaOffsets())throw new IOException("unsupported P NxN configuration");
        var blocks=new java.util.ArrayList<OriginalHevcInterSequence.Block>();int[] counts={0,1,0,0};
        boolean cb=bank.decision(14)==1,cr=bank.decision(14)==1;
        for(int i=0;i<4;i++){
            boolean luma=bank.decision(BASE+128)==1;qg.resolve(bank,luma||cb||cr);
            appendIntra(bank,p,h,x+(i&1)*4,y+(i>>1)*4,4,0,modes[i],luma,blocks,counts,qg);
            if(luma)counts[2]++;
            if(i==3){appendIntra(bank,p,h,x,y,4,1,chroma,cb,blocks,counts,qg);appendIntra(bank,p,h,x,y,4,2,chroma,cr,blocks,counts,qg);counts[3]+=(cb?1:0)+(cr?1:0);}
        }
        return new IntraResult(java.util.List.copyOf(blocks),counts[0],counts[1],counts[2],counts[3]);
    }
    private static void intraTree(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int n,int mode,int chroma,int d,boolean parentCb,boolean parentCr,java.util.List<OriginalHevcInterSequence.Block> blocks,int[] counts,OriginalHevcQuantGroup qg)throws IOException{
        if(n<8||d>2)throw new IOException("unsupported P 4x4 transform");
        boolean split=n>p.maxTransformSize();
        if(!split&&n>p.minTransformSize()&&d<p.intraTransformDepth())split=bank.decision(BASE+123+5-Integer.numberOfTrailingZeros(n))!=0;
        
        int ctx=d==0?14:BASE+125+d;
        boolean cb=parentCb&&bank.decision(ctx)==1,cr=parentCr&&bank.decision(ctx)==1;
        if(split){counts[1]++;
            if(n==8){
                for(int i=0;i<4;i++){
                    boolean luma=bank.decision(BASE+128)==1;qg.resolve(bank,luma||cb||cr);
                    appendIntra(bank,p,h,x+(i&1)*4,y+(i>>1)*4,4,0,mode,luma,blocks,counts,qg);
                    if(luma)counts[2]++;
                    if(i==3){appendIntra(bank,p,h,x,y,4,1,chroma,cb,blocks,counts,qg);appendIntra(bank,p,h,x,y,4,2,chroma,cr,blocks,counts,qg);counts[3]+=(cb?1:0)+(cr?1:0);}
                }
            }else{int size=n/2;for(int j=0;j<2;j++)for(int i=0;i<2;i++)intraTree(bank,p,h,x+i*size,y+j*size,size,mode,chroma,d+1,cb,cr,blocks,counts,qg);}
            return;
        }
        boolean luma=bank.decision(d==0?15:BASE+128)==1;qg.resolve(bank,luma||cb||cr);
        boolean[] coded={luma,cb,cr};
        for(int plane=0;plane<3;plane++)appendIntra(bank,p,h,x,y,plane==0?n:n/2,plane,plane==0?mode:chroma,coded[plane],blocks,counts,qg);
    }
    private static void appendIntra(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int x,int y,int size,int plane,int mode,boolean coded,java.util.List<OriginalHevcInterSequence.Block> blocks,int[] counts,OriginalHevcQuantGroup qg)throws IOException{
        int scale=plane==0?1:2;
        qg.resolve(bank,coded);
        int qp=plane==0?qg.qp()+6*(p.depth()-8):OriginalHevcIdrResidual.chromaQp(qg.qp(),plane==1?p.cbOffset():p.crOffset(),p.depth());
        int scan=OriginalHevcCoefficientSyntax.intraScan(size,plane==0,mode);
        boolean skipped=coded&&p.transformSkip()&&size==4&&bank.transformSkip(BASE+139+(plane==0?0:1));
        int[] levels=coded?OriginalHevcIdrResidual.decode(bank,size,plane==0,p.signHiding(),BASE,scan):new int[size*size];
        if(coded&&scan!=0)counts[0]++;
        blocks.add(OriginalHevcInterSequence.Block.intra(plane,x/scale,y/scale,size,levels,qp,mode,p.strongSmoothing(),skipped));
    }
    record Tu(int x,int y,int size,boolean luma){}
    record ResidualResult(int[][] residual,int splits,int four,int fourChroma,java.util.List<Tu> tus){}
    static ResidualResult decode(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int n)throws IOException{return decode(bank,p,h,n,false);}
    static ResidualResult decode(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int n,boolean partitioned)throws IOException{return decode(bank,p,h,n,partitioned,new OriginalHevcQuantGroup(false,h.qp(),p.depth(),BASE+141));}
    static ResidualResult decode(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int n,boolean partitioned,OriginalHevcQuantGroup qg)throws IOException{
        if(n<8||n>64||n<p.minTransformSize()||p.maxTransformSize()<4||p.interTransformDepth()>3
                ||p.scalingEnabled()||p.qpDelta()&&!qg.enabled()||p.chromaOffsets())throw new IOException("unsupported inter transform configuration");
        int[][] residual=new int[3][];int[] splits={0,0,0};var tus=new java.util.ArrayList<Tu>();
        interTree(bank,p,h,n,0,0,n,0,true,true,residual,splits,partitioned,tus,qg);
        return new ResidualResult(residual,splits[0],splits[1],splits[2],java.util.List.copyOf(tus));
    }
    private static void interTree(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int root,int x,int y,int n,int d,boolean parentCb,boolean parentCr,int[][] residual,int[] splits,boolean partitioned,java.util.List<Tu> tus,OriginalHevcQuantGroup qg)throws IOException{
        if(n<8||d>3)throw new IOException("unsupported inter 4x4 transform");
        boolean split=n>p.maxTransformSize()||partitioned&&d==0&&p.interTransformDepth()==0;
        if(!split&&n>p.minTransformSize()&&d<p.interTransformDepth())split=bank.decision(BASE+123+5-Integer.numberOfTrailingZeros(n))!=0;
        
        int ctx=d==0?14:d==3?BASE+143:BASE+125+d;
        boolean cb=parentCb&&bank.decision(ctx)==1,cr=parentCr&&bank.decision(ctx)==1;
        if(split){splits[0]++;
            if(n==8){
                for(int i=0;i<4;i++){
                    boolean luma=bank.decision(BASE+128)==1;qg.resolve(bank,luma||cb||cr);
                    tus.add(new Tu(x+(i&1)*4,y+(i>>1)*4,4,luma));
                    if(luma){writeResidual(bank,p,h,root,x+(i&1)*4,y+(i>>1)*4,4,0,residual,qg);splits[1]++;}
                    if(i==3){if(cb){writeResidual(bank,p,h,root,x,y,4,1,residual,qg);splits[2]++;}if(cr){writeResidual(bank,p,h,root,x,y,4,2,residual,qg);splits[2]++;}}
                }
            }else{int half=n/2;for(int j=0;j<2;j++)for(int i=0;i<2;i++)interTree(bank,p,h,root,x+i*half,y+j*half,half,d+1,cb,cr,residual,splits,partitioned,tus,qg);}
            return;
        }
        boolean luma=d==0&&!cb&&!cr||bank.decision(d==0?15:BASE+128)==1;qg.resolve(bank,luma||cb||cr);
        tus.add(new Tu(x,y,n,luma));
        boolean[] coded={luma,cb,cr};
        for(int plane=0;plane<3;plane++)if(coded[plane])writeResidual(bank,p,h,root,x,y,plane==0?n:n/2,plane,residual,qg);
    }
    private static void writeResidual(OriginalHevcContextBank bank,OriginalHevcInterHeader.Parameters p,OriginalHevcInterHeader.Header h,int root,int x,int y,int size,int plane,int[][] residual,OriginalHevcQuantGroup qg)throws IOException{
        int scale=plane==0?1:2,stride=root/scale;
        qg.resolve(bank,true);
        int qp=plane==0?qg.qp()+6*(p.depth()-8):OriginalHevcIdrResidual.chromaQp(qg.qp(),plane==1?p.cbOffset():p.crOffset(),p.depth());
        boolean skipped=p.transformSkip()&&size==4&&bank.transformSkip(BASE+139+(plane==0?0:1));
        int[] levels=OriginalHevcIdrResidual.decode(bank,size,plane==0,p.signHiding(),BASE);
        int[] scaled=OriginalHevcReconstruction.dequantize(levels,size,p.depth(),qp);
        int[] block=skipped?OriginalHevcReconstruction.inverseSkip4(scaled,p.depth()):OriginalHevcReconstruction.inverse(scaled,size,p.depth(),false);
        if(residual[plane]==null)residual[plane]=new int[stride*stride];
        for(int j=0;j<size;j++)System.arraycopy(block,j*size,residual[plane],(y/scale+j)*stride+x/scale,size);
    }
}
