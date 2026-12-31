package com.freeview.tv.proprietary;

import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** Explicit experimental HEVC + AAC-LC independent/discontinuous HLS batches.
 * Only an explicit caller-supplied AAC book set may be used. Default selected audio
 * is accepted at a decoder reset/discontinuity. An explicit bounded history option
 * permits exact replay from the last reset, including muted slots, without partial state commits.
 * Nonzero AAC reference acceptance and indefinite live history are not claimed.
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
    private final int bytesLimit,replayLimit;
    private final History[] history;
    private record Encoded(long pts,byte[] payload){Encoded{payload=payload.clone();}}
    private record History(OriginalAacTransport.Config config,long start,List<Encoded> units,long bytes){
        History{units=List.copyOf(units);}
    }
    private record AudioResult(List<Audio> audio,History history){}
    public OriginalLiveHevcAv(int slots,int bytesLimit,long now,OriginalAacBookSet books){this(slots,bytesLimit,now,books,0);}
    /** replayLimit is a strict count of retained AAC units since last reset, max 4096. */
    public OriginalLiveHevcAv(int slots,int bytesLimit,long now,OriginalAacBookSet books,int replayLimit){
        if(books==null)throw new IllegalArgumentException("explicit reviewed AAC books required");
        if(replayLimit<0||replayLimit>4096)throw new IllegalArgumentException("AAC replay limit");
        live=new OriginalLivePackets(slots,bytesLimit,now);last=new long[slots];java.util.Arrays.fill(last,-1);
        this.bytesLimit=bytesLimit;this.books=books;this.replayLimit=replayLimit;history=new History[slots];
    }
    public synchronized void source(int slot,URI uri,long now)throws IOException{live.source(slot,uri,now);last[slot]=-1;history[slot]=null;}
    public synchronized void refresh(int slot)throws IOException{live.refresh(slot);}
    public synchronized void selectAudio(int slot)throws IOException{live.selectAudio(slot);}
    public synchronized Batch next(int slot)throws IOException{
        Batch[] decoded={null};History[] candidate={history[slot]};
        var raw=live.next(slot,batch->{
            var video=OriginalLiveHevc.decode(batch,last[slot],bytesLimit);
            AudioResult result=batch.audioSelected||replayLimit>0?audio(batch,history[slot]):new AudioResult(List.of(),null);
            candidate[0]=result.history();
            decoded[0]=new Batch(video,result.audio());
        });
        if(raw==null)return null;
        Batch result=decoded[0];last[slot]=result.video().video().get(result.video().video().size()-1).ptsNs();
        history[slot]=candidate[0];return result;
    }
    private AudioResult audio(OriginalLivePackets.Batch batch,History prior)throws IOException{
        if(!batch.resetDecoder&&(replayLimit==0||prior==null))throw new IOException("continuous AAC history not yet supported");
        if(batch.resetDecoder)prior=null;
        var out=new ArrayList<Audio>();var retained=new ArrayList<Encoded>();
        OriginalAacPacketSession session=null;
        OriginalAacTransport.Config config=prior==null?null:prior.config();
        long start=prior==null?-1:prior.start(),frames=prior==null?0:prior.units().size();
        long retainedBytes=prior==null?0:prior.bytes(),emitted=0;
        if(prior!=null)retained.addAll(prior.units());
        if(batch.audioSelected&&prior!=null){
            session=new OriginalAacPacketSession(books,config.audioSpecificConfig());
            // Exact replay preserves spectral noise/window/overlap history without mutating a live decoder.
            for(var encoded:prior.units())session.decode(encoded.payload(),encoded.pts());
        }
        int pid=-1,newUnits=0;
        for(var packet:batch.packets)if(packet.type==0x0f){
            if(pid<0)pid=packet.pid;
            if(pid!=packet.pid||packet.ptsNs<0)throw new IOException("unsupported AAC PES PID/PTS");
            long anchor=packet.ptsNs/1000;
            if(start<0)start=anchor;
            var units=OriginalAacTransport.parseAdts(packet.payload,anchor);
            for(var u:units){
                if(config==null){config=u.config;if(batch.audioSelected)session=new OriginalAacPacketSession(books,config.audioSpecificConfig());}
                if(u.config.sampleRate!=config.sampleRate||u.config.channelConfig!=config.channelConfig)
                    throw new IOException("AAC format changed within segment");
                long expected=Math.addExact(start,Math.multiplyExact(frames,1024000000L)/config.sampleRate);
                long difference=u.ptsUs-expected;
                if(difference< -25||difference>25)throw new IOException("AAC PES timestamp does not match sample clock");
                byte[] encoded=u.payload();
                if(replayLimit>0){
                    if(retained.size()>=replayLimit||encoded.length>8L*1024*1024-retainedBytes)throw new IOException("AAC bounded replay history exhausted; reset required");
                    retained.add(new Encoded(expected,encoded));retainedBytes+=encoded.length;
                }
                if(batch.audioSelected){
                    var pcm=session.decode(encoded,expected);
                    var converted=OriginalAacPacketSession.pcm16(pcm.samples());
                    emitted+=converted.length*2L;
                    if(out.size()>=4096||emitted>32L*1024*1024)throw new IOException("decoded audio bound");
                    out.add(new Audio(expected,pcm.sampleRate(),pcm.channels(),converted));
                }
                frames++;newUnits++;
            }
        }
        if(newUnits==0)throw new IOException("selected AAC audio missing");
        return new AudioResult(out,replayLimit>0?new History(config,start,retained,retainedBytes):null);
    }
    @Override public synchronized void close(){live.close();}
}
