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
    public OriginalLiveHevc(int slots,int bytesLimit,long now){
        live=new OriginalLivePackets(slots,bytesLimit,now);last=new long[slots];java.util.Arrays.fill(last,-1);this.bytesLimit=bytesLimit;
    }
    public synchronized void source(int slot,URI uri,long now)throws IOException{live.source(slot,uri,now);last[slot]=-1;}
    public synchronized void refresh(int slot)throws IOException{live.refresh(slot);}
    public synchronized Batch next(int slot)throws IOException{
        Batch[] decoded={null};
        var raw=live.next(slot,batch->decoded[0]=decode(batch,last[slot],bytesLimit));
        if(raw==null)return null;
        Batch result=decoded[0];last[slot]=result.video().get(result.video().size()-1).ptsNs();
        return result;
    }
    static Batch decode(OriginalLivePackets.Batch batch,long before,int bytesLimit)throws IOException{
        var stream=new OriginalHevcMovingStream(bytesLimit,bytesLimit);
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();var times=new java.util.HashMap<Integer,Long>();
        byte[] sps=null,pps=null;OriginalHevcInterHeader.Parameters parameters=null;
        long[] memory={0};int pid=-1;
        OriginalHevcMovingStream.Sink sink=frame->{
            int[][] planes=frame.planes();for(int[] plane:planes)memory[0]+=4L*plane.length;
            if(frames.size()>=256||memory[0]>64L*1024*1024)throw new IOException("decoded segment exceeds bound");
            frames.add(frame);
        };
        for(var packet:batch.packets)if(packet.type==0x24){
            if(pid==-1)pid=packet.pid;
            if(packet.pid!=pid||packet.ptsNs<0||packet.payload.length>bytesLimit)throw new IOException("unsupported HEVC PES stream or PTS");
            // Validate one complete single-slice access picture per PES; no timestamp guessing.
            var parser=new OriginalHevcByteStream(bytesLimit);
            var units=new ArrayList<OriginalHevcPackets.Nal>();
            parser.push(packet.payload,0,packet.payload.length,units::add);parser.finish(units::add);
            OriginalHevcPackets.Nal vcl=null;
            for(var n:units){
                if(n.type==33)sps=n.bytes;
                else if(n.type==34)pps=n.bytes;
                else if(n.picture()){if(vcl!=null)throw new IOException("multiple pictures per PES");vcl=n;}
            }
            if(vcl==null||sps==null||pps==null)throw new IOException("missing picture or parameter sets in PES");
            int poc;
            if(vcl.type==19||vcl.type==20){parameters=OriginalHevcInterHeader.parameters(sps,pps);poc=0;}
            else {
                if(parameters==null)throw new IOException("segment must start with IDR");
                var h=OriginalHevcInterHeader.parse(parameters,vcl.bytes);poc=h.pocLsb();
            }
            if(times.putIfAbsent(poc,packet.ptsNs)!=null)throw new IOException("duplicate POC or segment wrap");
            stream.push(packet.payload,0,packet.payload.length,sink);
        }
        if(times.isEmpty())throw new IOException("missing HEVC segment video");
        stream.finish(sink);
        if(frames.size()!=times.size())throw new IOException("picture/PTS count mismatch");
        var out=new ArrayList<TimedFrame>();
        long prior=batch.resetDecoder?-1:before;
        for(int i=0;i<frames.size();i++){
            var frame=frames.get(i);Long pts=times.get(frame.poc);
            if(frame.poc!=i||pts==null||pts<=prior)throw new IOException("unsupported segment POC or timestamp discontinuity");
            out.add(new TimedFrame(pts,frame));prior=pts;
        }
        return new Batch(batch.sequence,batch.resetDecoder,batch.durationUs,out);
    }
    @Override public synchronized void close(){live.close();}
}
