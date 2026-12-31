package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Opt-in Annex B IDR + P/B experimental reconstruction, no external reference pixels.
 * Restricted progressive single-layer single-slice streams only, fail closed until caller resets.
 * Not connected to commercial Android playback.
 */
public final class OriginalHevcMovingStream {
    @FunctionalInterface public interface Sink {void frame(OriginalHevcDisplayQueue.Frame frame)throws IOException;}
    private final OriginalHevcAccessStream access;
    private final int nalLimit;
    private byte[] sps,pps;
    private OriginalHevcInterHeader.Parameters parameters;
    private OriginalHevcInterSequence sequence;
    private int previousPoc;
    private boolean failed,closed;
    public OriginalHevcMovingStream(int nalLimit,int accessLimit){
        if(nalLimit<16||nalLimit>8*1024*1024)throw new IllegalArgumentException("NAL limit");
        this.nalLimit=nalLimit;access=new OriginalHevcAccessStream(nalLimit,accessLimit);
    }
    public void reset(){access.reset();sps=pps=null;parameters=null;sequence=null;previousPoc=0;failed=closed=false;}
    private void check(Sink sink)throws IOException{
        if(sink==null)throw new IllegalArgumentException("sink");
        if(failed||closed)throw new IOException("stream closed or failed; reset required");
    }
    public void push(byte[] data,int off,int len,Sink sink)throws IOException{
        check(sink);
        try{access.push(data,off,len,picture->picture(picture,sink));}
        catch(IOException|RuntimeException e){failed=true;throw e;}
    }
    public void finish(Sink sink)throws IOException{
        check(sink);
        try{
            access.finish(picture->picture(picture,sink));
            if(sequence==null)throw new IOException("missing IDR");
            for(var frame:sequence.finish())sink.frame(visible(frame));
            closed=true;
        }catch(IOException|RuntimeException e){failed=true;throw e;}
    }
    private OriginalHevcDisplayQueue.Frame visible(OriginalHevcDisplayQueue.Frame frame){
        return frame.cropped(parameters.cropLeft(),parameters.cropTop(),parameters.displayWidth(),parameters.displayHeight());
    }
    private void picture(OriginalHevcAccessStream.Picture p,Sink sink)throws IOException{
        if(p.slices!=1||p.temporalId!=0||(p.type!=19&&p.type!=20&&p.type!=0&&p.type!=1))throw new IOException("unsupported moving-stream access unit");
        byte[] nextSps=sps,nextPps=pps,slice=null;
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var parser=new OriginalHevcByteStream(nalLimit);
        byte[] annex=p.annexB();parser.push(annex,0,annex.length,units::add);parser.finish(units::add);
        for(var n:units){
            if(n.type==33)nextSps=n.bytes.clone();
            else if(n.type==34)nextPps=n.bytes.clone();
            else if(n.type<32){if(slice!=null||n.type!=p.type)throw new IOException("unexpected slice");slice=n.bytes;}
        }
        if(nextSps==null||nextPps==null||slice==null)throw new IOException("missing parameter sets or slice");
        boolean idr=p.type==19||p.type==20;
        if(idr){
            if(sequence!=null)throw new IOException("explicit reset required at second IDR");
            var q=OriginalHevcInterHeader.parameters(nextSps,nextPps);
            long codedPixels=(long)q.width()*q.height();
            if(q.ppsId()!=p.ppsId||q.spsId()!=p.spsId||codedPixels>2100000||codedPixels>1048576&&q.maxReorder()!=0)throw new IOException("parameter linkage or bounds");
            int referenceCapacity=codedPixels>1048576?2:8;
            var pixels=OriginalHevcFlatIdr.decode(nextSps,nextPps,slice);
            var nextSequence=new OriginalHevcInterSequence(q.width(),q.height(),q.depth(),referenceCapacity,q.maxReorder(),6L*q.width()*q.height()*(q.maxReorder()+1));
            List<OriginalHevcDisplayQueue.Frame> output=nextSequence.intra(0,OriginalHevcShortTermRps.empty(),true,true,pixels);
            sps=nextSps;pps=nextPps;parameters=q;sequence=nextSequence;previousPoc=0;
            for(var frame:output)sink.frame(visible(frame));
            return;
        }
        if(sequence==null||!Arrays.equals(sps,nextSps)||!Arrays.equals(pps,nextPps))throw new IOException("P picture before IDR or changed parameter sets");
        var h=OriginalHevcInterHeader.parse(parameters,slice);
        boolean b=h.sliceType()==0;
        int modulus=1<<parameters.pocBits(),poc;
        if(parameters.maxReorder()>0){
            // Restricted reordered GOP: LSB equals absolute POC before wrap.
            // Require P anchors in ascending decode order and B pictures behind their decoded future anchor.
            poc=h.pocLsb();
            if(poc<=0||(!b&&poc<=previousPoc)||(b&&poc>=previousPoc))throw new IOException("unsupported reordered GOP POC or wrap");
        }else{
            if(b)throw new IOException("B picture without reorder capacity");
            int oldLsb=Math.floorMod(previousPoc,modulus),base=previousPoc-oldLsb;
            if(h.pocLsb()<oldLsb&&oldLsb-h.pocLsb()>=modulus/2)base=Math.addExact(base,modulus);
            else if(h.pocLsb()>oldLsb&&h.pocLsb()-oldLsb>modulus/2)base=Math.subtractExact(base,modulus);
            poc=Math.addExact(base,h.pocLsb());
            if(poc<=previousPoc||poc>1000000000)throw new IOException("unsupported P display order");
        }
        List<OriginalHevcDisplayQueue.Frame> output=(b||h.weights()!=null||h.l0Count()!=1)
                ?OriginalHevcSkipP.decode(parameters,h,poc,sequence)
                :OriginalHevcNonResidualP.decodeWithResidual(parameters,h,poc,sequence).frames();
        if(!b)previousPoc=poc;
        for(var frame:output)sink.frame(visible(frame));
    }
}
