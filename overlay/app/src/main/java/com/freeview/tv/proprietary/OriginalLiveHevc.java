package com.freeview.tv.proprietary;

import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** Opt-in experimental independent HLS MPEG-TS HEVC video segments.
 * Each segment must begin with supported IDR and contain exactly one picture per timestamped video PES.
 * Atomic validator commits the transport ticket only after all frames and timestamps pass.
 * Audio is intentionally not decoded here; no commercial playback integration.
 */
public final class OriginalLiveHevc implements Closeable {
    public record TimedFrame(long ptsNs,OriginalHevcDisplayQueue.Frame frame){}
    public record Batch(long sequence,boolean discontinuity,long durationUs,List<TimedFrame> video){
        public Batch {video=List.copyOf(video);}
    }
    private final OriginalLivePackets live;
    private final long[] last;
    private final int bytesLimit;
    private final boolean multiGop;
    public OriginalLiveHevc(int slots,int bytesLimit,long now){this(slots,bytesLimit,now,false);}
    /** Explicit independent multiple-GOP-per-segment opt-in; every new IDR must carry parameter sets. */
    public OriginalLiveHevc(int slots,int bytesLimit,long now,boolean multiGop){
        live=new OriginalLivePackets(slots,bytesLimit,now);last=new long[slots];java.util.Arrays.fill(last,-1);this.bytesLimit=bytesLimit;this.multiGop=multiGop;
    }
    public synchronized void source(int slot,URI uri,long now)throws IOException{live.source(slot,uri,now);last[slot]=-1;}
    public synchronized void refresh(int slot)throws IOException{live.refresh(slot);}
    public synchronized Batch next(int slot)throws IOException{
        Batch[] decoded={null};
        var raw=live.next(slot,batch->decoded[0]=decode(batch,last[slot],bytesLimit,multiGop));
        if(raw==null)return null;
        Batch result=decoded[0];last[slot]=result.video().get(result.video().size()-1).ptsNs();
        return result;
    }
    static Batch decode(OriginalLivePackets.Batch batch,long before,int bytesLimit)throws IOException{
        return decode(batch,before,bytesLimit,false);
    }
    /** One independent GOP and its coded-picture POC to timestamp map. Never
     * reuse a reference surface across an IDR, and never reset the segment PTS order. */
    private static final class Gop {
        final OriginalHevcMovingStream stream;
        final OriginalHevcInterHeader.Parameters parameters;
        final ArrayList<OriginalHevcDisplayQueue.Frame> frames=new ArrayList<>();
        final java.util.HashMap<Integer,Long> times=new java.util.HashMap<>();
        final OriginalHevcMovingStream.Sink sink;
        int lastAnchor;
        Gop(OriginalHevcInterHeader.Parameters parameters,int limit,long[] memory,int[] count){
            this.parameters=parameters;stream=new OriginalHevcMovingStream(limit,limit);
            sink=frame->{
                memory[0]+=6L*frame.width*frame.height;
                if(++count[0]>256||memory[0]>64L*1024*1024)throw new IOException("decoded segment exceeds bound");
                frames.add(frame);
            };
        }
        void push(OriginalLivePackets.Packet packet,OriginalHevcPackets.Nal vcl)throws IOException{
            int poc=0;
            if(vcl.type!=19&&vcl.type!=20){
                var h=OriginalHevcInterHeader.parse(parameters,vcl.bytes);boolean b=h.sliceType()==0;
                if(!h.output()||b&&parameters.maxReorder()==0)throw new IOException("unsupported segment picture order");
                poc=OriginalHevcPoc.resolve(h.pocLsb(),parameters.pocBits(),lastAnchor,b);
                if(!b)lastAnchor=poc;
            }
            if(times.putIfAbsent(poc,packet.ptsNs)!=null)throw new IOException("duplicate absolute segment POC");
            stream.push(packet.payload,0,packet.payload.length,sink);
        }
        long finish(List<TimedFrame> out,long prior)throws IOException{
            stream.finish(sink);if(frames.size()!=times.size())throw new IOException("picture/PTS count mismatch");
            for(int i=0;i<frames.size();i++){
                var frame=frames.get(i);Long pts=times.get(frame.poc);
                if(frame.poc!=i||pts==null||pts<=prior)throw new IOException("unsupported segment POC or timestamp discontinuity");
                out.add(new TimedFrame(pts,frame));prior=pts;
            }
            return prior;
        }
    }
    static Batch decode(OriginalLivePackets.Batch batch,long before,int bytesLimit,boolean multiGop)throws IOException{
        var out=new ArrayList<TimedFrame>();Gop gop=null;
        long[] memory={0};int[] count={0};int pid=-1,gops=0;
        long prior=batch.resetDecoder?-1:before;
        for(var packet:batch.packets)if(packet.type==0x24){
            if(pid==-1)pid=packet.pid;
            if(packet.pid!=pid||packet.ptsNs<0||packet.payload.length>bytesLimit)throw new IOException("unsupported HEVC PES stream or PTS");
            var parser=new OriginalHevcByteStream(bytesLimit);
            var units=new ArrayList<OriginalHevcPackets.Nal>();
            parser.push(packet.payload,0,packet.payload.length,units::add);parser.finish(units::add);
            OriginalHevcPackets.Nal vcl=null;byte[] sps=null,pps=null;
            for(var n:units){
                if(n.type==33){if(sps!=null&&!OriginalHevcPackets.sameParameterSet(sps,n.bytes))throw new IOException("conflicting duplicate SPS");if(sps==null)sps=n.bytes;}
                else if(n.type==34){if(pps!=null&&!OriginalHevcPackets.sameParameterSet(pps,n.bytes))throw new IOException("conflicting duplicate PPS");if(pps==null)pps=n.bytes;}
                else if(n.picture()){if(vcl!=null)throw new IOException("multiple pictures per PES");vcl=n;}
            }
            if(vcl==null)throw new IOException("missing picture in PES");
            boolean idr=vcl.type==19||vcl.type==20;
            if(idr){
                if(gop!=null){
                    if(!multiGop)throw new IOException("multiple GOPs in segment require explicit opt-in");
                    prior=gop.finish(out,prior);
                }
                if(++gops>32||sps==null||pps==null)throw new IOException("IDR parameter sets or GOP bound");
                gop=new Gop(OriginalHevcInterHeader.parameters(sps,pps),bytesLimit,memory,count);
            }else if(gop==null)throw new IOException("segment must start with IDR");
            gop.push(packet,vcl);
        }
        if(gop==null)throw new IOException("missing HEVC segment video");
        gop.finish(out,prior);
        return new Batch(batch.sequence,batch.resetDecoder,batch.durationUs,out);
    }
    @Override public synchronized void close(){live.close();}
}
