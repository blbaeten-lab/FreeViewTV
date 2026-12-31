package com.freeview.tv.proprietary;
import java.io.*;
import java.net.URI;
import java.util.*;
/** Independent HLS MPEG-TS segment ingestion. One bounded, atomic batch per slot; not a decoder. */
public final class OriginalLivePackets implements Closeable {
 public static final class Packet {public final int pid,type;public final long ptsNs;public final byte[] payload;private Packet(int p,int t,long n,byte[] b){pid=p;type=t;ptsNs=n;payload=b;}}
 public static final class Batch {public final long sequence,durationUs;public final boolean resetDecoder,audioSelected;public final List<Packet> packets;private Batch(OriginalLiveSession.Ticket t,boolean a,List<Packet> p){sequence=t.segment.sequence;durationUs=t.segment.durationUs;resetDecoder=t.resetDecoder;audioSelected=a;packets=Collections.unmodifiableList(p);}}
 private final OriginalLiveGroup group; private final OriginalHlsTransport[] transports;private final URI[] sources;private final int limit;private boolean closed;
 public OriginalLivePackets(int slots,int maxSegment,long now){if(maxSegment<1||maxSegment>8*1024*1024)throw new IllegalArgumentException("limit");limit=maxSegment;group=new OriginalLiveGroup(slots,now,500000,1000000,10000000);transports=new OriginalHlsTransport[slots];sources=new URI[slots];for(int i=0;i<slots;i++)transports[i]=new OriginalHlsTransport(maxSegment);}
 private void check()throws IOException{if(closed)throw new IOException("Closed");}
 public synchronized void source(int slot,URI uri,long now)throws IOException{check();Objects.requireNonNull(uri);group.slot(slot).switchSource(now);transports[slot].resetCache();sources[slot]=uri;}
 public synchronized void selectAudio(int slot)throws IOException{check();group.selectAudio(slot);}
 public synchronized void refresh(int slot)throws IOException{check();if(sources[slot]==null)throw new IOException("No source");group.slot(slot).update(transports[slot].playlist(sources[slot]));}
 @FunctionalInterface public interface Validator {void validate(Batch batch)throws IOException;}
 public synchronized Batch next(int slot)throws IOException{return next(slot,null);}
 public synchronized Batch next(int slot,Validator validator)throws IOException{check();OriginalLiveSession session=group.slot(slot);OriginalLiveSession.Ticket ticket=session.next();if(ticket==null)return null;boolean success=false;try{byte[] bytes=transports[slot].segment(ticket.segment);List<Packet> packets=new ArrayList<>();long[] size={0};try(MediaInput input=new MediaInput(){public long length(){return bytes.length;}public int read(long p,byte[] b,int o,int n){if(p>=bytes.length)return -1;int k=(int)Math.min(n,bytes.length-p);System.arraycopy(bytes,(int)p,b,o,k);return k;}public void close(){}}){OriginalContainerInput.extractTs(input,(pid,type,pts,payload)->{size[0]+=payload.length;if(size[0]>limit||packets.size()>=4096)throw new IOException("Packet batch exceeds limit");packets.add(new Packet(pid,type,pts,payload));});}if(packets.isEmpty())throw new IOException("Empty segment");Batch result=new Batch(ticket,group.audioEnabled(slot),packets);if(validator!=null)validator.validate(result);success=true;return result;}finally{session.complete(ticket,success);if(!success)transports[slot].resetCache();}}
 public synchronized void close(){if(closed)return;closed=true;for(OriginalHlsTransport t:transports)t.close();}
}
