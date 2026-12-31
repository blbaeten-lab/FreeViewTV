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
        if(p.slices!=1||p.temporalId>2||(p.type!=19&&p.type!=20&&p.type!=0&&p.type!=1&&p.type!=2&&p.type!=3)||p.type==2&&p.temporalId==0||p.type==3&&p.temporalId!=1||p.type!=2&&p.type!=3&&p.temporalId!=0)throw new IOException("unsupported moving-stream access unit");
        byte[] nextSps=sps,nextPps=pps,slice=null;boolean gotSps=false,gotPps=false;
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var parser=new OriginalHevcByteStream(nalLimit);
        byte[] annex=p.annexB();parser.push(annex,0,annex.length,units::add);parser.finish(units::add);
        for(var n:units){
            if(n.type==33){if(gotSps&&!OriginalHevcPackets.sameParameterSet(nextSps,n.bytes))throw new IOException("conflicting duplicate SPS");nextSps=n.bytes.clone();gotSps=true;}
            else if(n.type==34){if(gotPps&&!OriginalHevcPackets.sameParameterSet(nextPps,n.bytes))throw new IOException("conflicting duplicate PPS");nextPps=n.bytes.clone();gotPps=true;}
            else if(n.type<32){if(slice!=null||n.type!=p.type)throw new IOException("unexpected slice");slice=n.bytes;}
        }
        if(nextSps==null||nextPps==null||slice==null)throw new IOException("missing parameter sets or slice");
        boolean idr=p.type==19||p.type==20;
        if(idr){
            if(sequence!=null)throw new IOException("explicit reset required at second IDR");
            var q=OriginalHevcInterHeader.parameters(nextSps,nextPps);
            if(q.ppsId()!=p.ppsId||q.spsId()!=p.spsId)throw new IOException("parameter linkage");
            int referenceCapacity=OriginalHevcPlaybackBounds.references(q.width(),q.height(),q.maxReorder(),q.maxDpbPictures());
            var pixels=OriginalHevcFlatIdr.decode(nextSps,nextPps,slice);
            var nextSequence=new OriginalHevcInterSequence(q.width(),q.height(),q.depth(),referenceCapacity,q.maxReorder(),6L*q.width()*q.height()*(q.maxReorder()+1));
            List<OriginalHevcDisplayQueue.Frame> output=nextSequence.intra(0,OriginalHevcShortTermRps.empty(),true,true,pixels);
            sps=nextSps;pps=nextPps;parameters=q;sequence=nextSequence;previousPoc=0;
            for(var frame:output)sink.frame(visible(frame));
            return;
        }
        if(sequence==null||!OriginalHevcPackets.sameParameterSet(sps,nextSps)||!OriginalHevcPackets.sameParameterSet(pps,nextPps))throw new IOException("P picture before IDR or changed parameter sets");
        var h=OriginalHevcInterHeader.parse(parameters,slice);
        boolean b=h.sliceType()==0;
        if(b&&parameters.maxReorder()==0)throw new IOException("B picture without reorder capacity");
        int poc=OriginalHevcPoc.resolve(h.pocLsb(),parameters.pocBits(),previousPoc,b);
        List<OriginalHevcDisplayQueue.Frame> output=b
                ?OriginalHevcBExplicit.decode(parameters,h,poc,sequence).frames()
                :OriginalHevcNonResidualP.decodeWithResidual(parameters,h,poc,sequence).frames();
        if(!b)previousPoc=poc;
        for(var frame:output)sink.frame(visible(frame));
    }
}
