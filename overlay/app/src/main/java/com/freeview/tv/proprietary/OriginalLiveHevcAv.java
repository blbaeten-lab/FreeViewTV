package com.freeview.tv.proprietary;

import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** Explicit experimental HEVC + AAC-LC independent/discontinuous HLS batches.
 * Only an explicit caller-supplied AAC book set may be used. Selected audio is accepted
 * at a decoder reset/discontinuity; continuity state for arbitrary nonzero AAC across
 * segments is deliberately not claimed. Transactional decode: no failed batch committed.
 */
public final class OriginalLiveHevcAv implements Closeable {
    public record Audio(long ptsUs,int sampleRate,int channels,short[] pcm){
        public Audio{pcm=pcm.clone();}
        @Override public short[] pcm(){return pcm.clone();}
    }
    public record Batch(OriginalLiveHevc.Batch video,List<Audio> audio){
        public Batch{audio=List.copyOf(audio);}
    }
    private final OriginalLivePackets live;
    private final OriginalAacBookSet books;
    private final long[] last;
    private final int bytesLimit;
    public OriginalLiveHevcAv(int slots,int bytesLimit,long now,OriginalAacBookSet books){
        if(books==null)throw new IllegalArgumentException("explicit reviewed AAC books required");
        live=new OriginalLivePackets(slots,bytesLimit,now);last=new long[slots];java.util.Arrays.fill(last,-1);
        this.bytesLimit=bytesLimit;this.books=books;
    }
    public synchronized void source(int slot,URI uri,long now)throws IOException{live.source(slot,uri,now);last[slot]=-1;}
    public synchronized void refresh(int slot)throws IOException{live.refresh(slot);}
    public synchronized void selectAudio(int slot)throws IOException{live.selectAudio(slot);}
    public synchronized Batch next(int slot)throws IOException{
        Batch[] decoded={null};
        var raw=live.next(slot,batch->{
            var video=OriginalLiveHevc.decode(batch,last[slot],bytesLimit);
            List<Audio> audio=batch.audioSelected?audio(batch):List.of();
            decoded[0]=new Batch(video,audio);
        });
        if(raw==null)return null;
        Batch result=decoded[0];last[slot]=result.video().video().get(result.video().video().size()-1).ptsNs();
        return result;
    }
    private List<Audio> audio(OriginalLivePackets.Batch batch)throws IOException{
        if(!batch.resetDecoder)throw new IOException("continuous AAC history not yet supported");
        var out=new ArrayList<Audio>();
        OriginalAacPacketSession session=null;OriginalAacTransport.Config config=null;
        long start=-1,frames=0;int pid=-1;long emitted=0;
        for(var packet:batch.packets)if(packet.type==0x0f){
            if(pid<0)pid=packet.pid;
            if(pid!=packet.pid||packet.ptsNs<0)throw new IOException("unsupported AAC PES PID/PTS");
            long anchor=packet.ptsNs/1000;
            if(start<0)start=anchor;
            var units=OriginalAacTransport.parseAdts(packet.payload,anchor);
            for(var u:units){
                if(config==null){config=u.config;session=new OriginalAacPacketSession(books,config.audioSpecificConfig());}
                if(u.config.sampleRate!=config.sampleRate||u.config.channelConfig!=config.channelConfig)
                    throw new IOException("AAC format changed within segment");
                long expected=Math.addExact(start,Math.multiplyExact(frames,1024000000L)/config.sampleRate);
                long difference=u.ptsUs-expected;
                if(difference< -25||difference>25)throw new IOException("AAC PES timestamp does not match sample clock");
                var pcm=session.decode(u.payload(),expected);
                var converted=OriginalAacPacketSession.pcm16(pcm.samples());
                emitted+=converted.length*2L;
                if(out.size()>=4096||emitted>32L*1024*1024)throw new IOException("decoded audio bound");
                out.add(new Audio(expected,pcm.sampleRate(),pcm.channels(),converted));frames++;
            }
        }
        if(out.isEmpty())throw new IOException("selected AAC audio missing");
        return out;
    }
    @Override public synchronized void close(){live.close();}
}
