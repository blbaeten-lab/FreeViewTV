package com.freeview.tv.proprietary;

import java.io.IOException;

/** Resolve Main/Main10 short-term pred_weight_table values for the existing motion-compensation engine. */
public final class OriginalHevcSliceWeights {
    private OriginalHevcSliceWeights(){}
    private static int clip(int n){return Math.max(-128,Math.min(127,n));}
    private static int[] component(OriginalHevcInterHeader.Weight w,int plane,int denom)throws IOException{
        int unity=1<<denom;
        if(w==null)throw new IOException("missing slice weight");
        if(plane==0){
            if(!w.lumaPresent())return new int[]{unity,0};
            if(w.lumaDelta() < -128||w.lumaDelta()>127||w.lumaOffset() < -128||w.lumaOffset()>127)throw new IOException("invalid luma weight");
            return new int[]{unity+w.lumaDelta(),w.lumaOffset()};
        }
        if(!w.chromaPresent())return new int[]{unity,0};
        int delta=plane==1?w.cbDelta():w.crDelta(),offset=plane==1?w.cbOffset():w.crOffset();
        if(delta< -128||delta>127||offset< -512||offset>511)throw new IOException("invalid chroma weight");
        int weight=unity+delta;
        return new int[]{weight,clip(128+offset-((128*weight)>>denom))};
    }
    /** Input is the parsed table with exactly one active ref per applicable list. */
    public static int[] resolve(OriginalHevcInterHeader.WeightTable t,int plane,boolean b)throws IOException{
        if(t==null||t.l0().size()!=1)throw new IOException("unsupported slice weight table");
        return resolve(t,plane,b,0);
    }
    public static int[] resolve(OriginalHevcInterHeader.WeightTable t,int plane,boolean b,int reference)throws IOException{
        if(t==null||plane<0||plane>2||t.lumaDenom()<0||t.lumaDenom()>7||t.chromaDenom()<0||t.chromaDenom()>7
                ||t.l0().isEmpty()||t.l0().size()>16||reference<0||reference>=t.l0().size()||(b&&(reference!=0||t.l0().size()!=1))||t.l1().size()!=(b?1:0))throw new IOException("unsupported slice weight table");
        int denom=plane==0?t.lumaDenom():t.chromaDenom();
        int[] a=component(t.l0().get(reference),plane,denom),other=b?component(t.l1().get(0),plane,denom):new int[]{1<<denom,0};
        return new int[]{denom,a[0],a[1],other[0],other[1]};
    }
    /** Resolve a weighted B prediction's actual list entries; -1 means that list is inactive. */
    public static int[] resolvePair(OriginalHevcInterHeader.WeightTable t,int plane,int ref0,int ref1)throws IOException{
        if(t==null||plane<0||plane>2||t.lumaDenom()<0||t.lumaDenom()>7||t.chromaDenom()<0||t.chromaDenom()>7||t.l0().isEmpty()||t.l1().isEmpty()||t.l0().size()>16||t.l1().size()>16||ref0< -1||ref0>=t.l0().size()||ref1< -1||ref1>=t.l1().size()||(ref0==-1&&ref1==-1))throw new IOException("invalid B weight references");
        int denom=plane==0?t.lumaDenom():t.chromaDenom();
        int[] a=ref0<0?new int[]{1<<denom,0}:component(t.l0().get(ref0),plane,denom);
        int[] b=ref1<0?new int[]{1<<denom,0}:component(t.l1().get(ref1),plane,denom);
        return new int[]{denom,a[0],a[1],b[0],b[1]};
    }
}
