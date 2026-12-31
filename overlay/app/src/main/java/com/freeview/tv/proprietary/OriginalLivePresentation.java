package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.PriorityQueue;

/** Explicit experimental selected-audio HLS presentation, fed validated HEVC/AAC batches.
 * Caller owns transport/refresh and output sinks. Bounded queue, monotonic normalized
 * timeline across discontinuities, no platform decoder, no commercial route.
 * Single worker owns state and clock; device audio draining remains sink responsibility. */
public final class OriginalLivePresentation {
    public interface Sink {
        void discontinuity(long ptsUs);
        void video(long ptsUs,OriginalMjpeg.Frame frame);
        void audio(long ptsUs,int rate,int channels,short[] samples);
    }
    private record Event(long pts,int type,long bytes,OriginalHevcDisplayQueue.Frame video,OriginalLiveHevcAv.Audio audio){}
    private static final Comparator<Event> ORDER=Comparator.comparingLong(Event::pts).thenComparingInt(Event::type);
    private final PriorityQueue<Event> queue=new PriorityQueue<>(ORDER);
    private final OriginalPlaybackClock clock;
    private final long limit;
    private final boolean bt709;
    private long bytes,end,lastSequence=-1,origin,epochStart,lastV=-1,lastA=-1,lastEmitted=-1;
    private int width,height,depth,rate,channels;
    private boolean requested,finished,failed;
    public OriginalLivePresentation(long now,long limit,boolean bt709){
        if(limit<1||limit>96L*1024*1024)throw new IllegalArgumentException("presentation limit");
        this.limit=limit;this.bt709=bt709;clock=new OriginalPlaybackClock(now);
    }
    private void check()throws IOException{if(failed)throw new IOException("presentation reset required after sink failure");}
    public void play(long now)throws IOException{check();long current=clock.position(now);requested=true;if(!queue.isEmpty()||end>current)clock.play(now);}
    public void pause(long now){requested=false;clock.pause(now);}
    public long positionUs(long now){return Math.min(end,clock.position(now));}
    /** Correct using measured presented audio time, not submitted sample count.
     * A bounded slew avoids sudden jumps; out-of-buffer positions are rejected. */
    public long synchronizeAudio(long presented,long now)throws IOException{
        check();if(presented<0||presented>end)throw new IOException("audio clock outside buffered timeline");
        long current=positionUs(now);if(!requested||!clock.running())return current;
        long error=presented-current;if(error>=-15000&&error<=15000)return current;
        long correction=Math.max(-10000,Math.min(10000,error/4));
        long next=Math.min(end,Math.max(0,current+correction));clock.audioAnchor(next,now);return next;
    }
    public long bufferedEndUs(){return end;}
    public long queuedBytes(){return bytes;}
    public int queuedEvents(){return queue.size();}
    public boolean ended(long now){return finished&&queue.isEmpty()&&positionUs(now)>=end;}
    public void finish(long now)throws IOException{check();finished=true;if(requested&&end>clock.position(now)&&!clock.running())clock.play(now);}
    public void reset(long now){clock.pause(now);clock.seek(0,now);queue.clear();bytes=end=origin=epochStart=0;lastSequence=lastV=lastA=lastEmitted=-1;width=height=depth=rate=channels=0;requested=finished=failed=false;}
    /** Validate and commit a batch atomically. A false result means bounded capacity;
     * caller may retain and retry that same batch after pumping. */
    public boolean offer(OriginalLiveHevcAv.Batch batch,long now)throws IOException{
        check();if(finished||batch==null||batch.video()==null||batch.video().video().isEmpty()||batch.audio().isEmpty())throw new IOException("complete selected A/V batch required");
        var v=batch.video();boolean reset=v.discontinuity();
        if(v.durationUs()<=0||lastSequence<0&&!reset||lastSequence>=0&&(v.sequence()<=lastSequence||!reset&&v.sequence()!=lastSequence+1))throw new IOException("invalid batch sequence");
        long firstV=v.video().get(0).ptsNs()/1000,firstA=batch.audio().get(0).ptsUs();
        if(firstV<0||firstA<0)throw new IOException("negative timestamp");
        long nextOrigin=reset?Math.min(firstV,firstA):origin,nextEpoch=reset?end:epochStart;
        long pv=reset?-1:lastV,pa=reset?-1:lastA,nextEnd=end,newBytes=0;
        int w=reset?0:width,h=reset?0:height,d=reset?0:depth,r=reset?0:rate,c=reset?0:channels;
        ArrayList<Event> list=new ArrayList<>();
        try{
            if(reset)list.add(new Event(nextEpoch,0,0,null,null));
            for(var timed:v.video()){
                var f=timed.frame();long raw=timed.ptsNs()/1000;
                if(f==null||timed.ptsNs()<0||raw<=pv||(f.depth!=8&&f.depth!=10))throw new IOException("unsupported video geometry, order or bit depth");
                if(w==0){w=f.width;h=f.height;d=f.depth;}
                if(w!=f.width||h!=f.height||d!=f.depth)throw new IOException("video format changed without discontinuity");
                long pts=Math.addExact(nextEpoch,Math.subtractExact(raw,nextOrigin));
                long size=6L*f.width*f.height;
                if(pts<0||pts<lastEmitted)throw new IOException("late video presentation");
                newBytes=Math.addExact(newBytes,size);
                list.add(new Event(pts,1,size,f,null));pv=raw;nextEnd=Math.max(nextEnd,Math.addExact(pts,1));
            }
            for(var a:batch.audio()){
                if(a==null||a.ptsUs()<0||a.ptsUs()<=pa||a.sampleRate()<8000||a.sampleRate()>96000||(a.channels()!=1&&a.channels()!=2)||a.sampleCount()!=1024*a.channels())throw new IOException("unsupported audio format/order");
                if(r==0){r=a.sampleRate();c=a.channels();}
                if(r!=a.sampleRate()||c!=a.channels())throw new IOException("audio format changed without discontinuity");
                long pts=Math.addExact(nextEpoch,Math.subtractExact(a.ptsUs(),nextOrigin)),size=2L*a.sampleCount();
                if(pts<0||pts<lastEmitted)throw new IOException("late audio presentation");
                newBytes=Math.addExact(newBytes,size);
                list.add(new Event(pts,2,size,null,a));pa=a.ptsUs();nextEnd=Math.max(nextEnd,Math.addExact(pts,1024000000L/r));
            }
            long first=Math.addExact(nextEpoch,Math.subtractExact(Math.min(firstV,firstA),nextOrigin));
            nextEnd=Math.max(nextEnd,Math.addExact(first,v.durationUs()));
        }catch(ArithmeticException e){throw new IOException("presentation timestamp overflow",e);}
        if(newBytes>limit||list.size()>8192)throw new IOException("batch exceeds presentation capacity");
        if(newBytes>limit-bytes||list.size()>8192-queue.size())return false;
        // Clamp a starved clock to its buffered end BEFORE committing the new events.
        long current=clock.position(now);
        if(current>end){clock.seek(end,now);clock.pause(now);}
        origin=nextOrigin;epochStart=nextEpoch;end=nextEnd;width=w;height=h;depth=d;rate=r;channels=c;lastV=pv;lastA=pa;lastSequence=v.sequence();
        bytes+=newBytes;queue.addAll(list);if(requested&&!clock.running())clock.play(now);return true;
    }
    /** Bounded timestamp-ordered delivery. Video conversion happens only for due events. */
    public int pump(long now,int budget,Sink sink)throws IOException{
        check();if(sink==null||budget<0||budget>64)throw new IllegalArgumentException("pump");
        long current=clock.position(now);if(!requested||!clock.running())return 0;
        int n=0;
        try{
            while(n<budget&&!queue.isEmpty()&&queue.peek().pts<=current){
                Event e=queue.peek();
                if(e.type==0)sink.discontinuity(e.pts);
                else if(e.type==1){
                    var f=e.video;int[][] planes=f.planes();
                    if(f.depth==10)sink.video(e.pts,new OriginalMjpeg.Frame(f.width,f.height,OriginalVideoDecoder.i420Planes10(planes,f.width,f.height,bt709)));
                    else{byte[][] data=new byte[3][];
                    for(int k=0;k<3;k++){data[k]=new byte[planes[k].length];for(int i=0;i<data[k].length;i++) data[k][i]=(byte)planes[k][i];}
                    sink.video(e.pts,new OriginalMjpeg.Frame(f.width,f.height,OriginalVideoDecoder.i420Planes(data[0],data[1],data[2],f.width,f.height,bt709)));}
                }else sink.audio(e.pts,e.audio.sampleRate(),e.audio.channels(),e.audio.pcm());
                queue.remove();bytes-=e.bytes;lastEmitted=e.pts;n++;
            }
            if(queue.isEmpty()&&current>=end){clock.seek(end,now);clock.pause(now);}
            return n;
        }catch(RuntimeException e){failed=true;clock.pause(now);throw new IOException("presentation sink failed",e);}
    }
}
