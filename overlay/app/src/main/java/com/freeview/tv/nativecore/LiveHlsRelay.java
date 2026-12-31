package com.freeview.tv.nativecore;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

/** Session-local HLS relay for clear, whole MPEG-TS segments. No external URL input
 * is accepted by the listener. The platform extractor still demultiplexes and decodes. */
public final class LiveHlsRelay implements Closeable {
    private final URI original;
    private final boolean allowMaster;
    private final List<LiveHlsRelay> children=new ArrayList<>();
    private byte[] masterPlaylist;
    private URI upstream;
    private final HlsSegmentSource.Fetcher fetcher;
    private final LongSupplier monotonicClock;
    private final String token=UUID.randomUUID().toString();
    private final LinkedHashMap<Long,URI> allowed=new LinkedHashMap<>();
    private final LinkedHashMap<Long,byte[]> cache=new LinkedHashMap<>(16,.75f,true);
    private long cachedBytes, refreshAt;
    private byte[] playlist;
    private volatile boolean closed;
    private volatile ServerSocket server;
    private final Set<Socket> sockets=Collections.synchronizedSet(new HashSet<>());
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(4,4,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(8));
    public LiveHlsRelay(URI url,HlsSegmentSource.Fetcher fetcher){this(url,fetcher,true,System::nanoTime);}
    /** Monotonic time injection for deterministic cache-timing tests; default uses the same platform clock. */
    public LiveHlsRelay(URI url,HlsSegmentSource.Fetcher fetcher,LongSupplier monotonicClock){this(url,fetcher,true,monotonicClock);}
    private LiveHlsRelay(URI url,HlsSegmentSource.Fetcher fetcher,boolean allowMaster,LongSupplier monotonicClock){original=url;upstream=url;this.fetcher=fetcher;this.allowMaster=allowMaster;this.monotonicClock=Objects.requireNonNull(monotonicClock);}
    private HlsSegmentSource.Resource fetch(URI uri,int max)throws IOException{
        if(closed)throw new IOException("Relay closed");
        if("https".equalsIgnoreCase(original.getScheme())&&!"https".equalsIgnoreCase(uri.getScheme()))throw new IOException("Unsafe downgrade");
        HlsSegmentSource.Resource r=fetcher.fetch(uri,max);
        if(closed||r.bytes.length>max)throw new IOException("Relay unavailable");
        if("https".equalsIgnoreCase(original.getScheme())&&!"https".equalsIgnoreCase(r.uri.getScheme()))throw new IOException("Unsafe redirect");
        return r;
    }
    public synchronized String start()throws IOException{
        if(closed)throw new IOException("Relay closed");
        if(server==null){
            refresh();
            ServerSocket opened=new ServerSocket();
            try{opened.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),8);server=opened;if(closed)throw new IOException("Relay closed");}catch(IOException e){opened.close();throw e;}
            Thread t=new Thread(this::accept,"elite-live-relay");t.setDaemon(true);t.start();
        }
        return "http://127.0.0.1:"+server.getLocalPort()+"/"+token+"/live.m3u8";
    }
    private synchronized byte[] refresh()throws IOException{
        if(closed)throw new IOException("Relay closed");
        if(masterPlaylist!=null)return masterPlaylist;
        long now=monotonicClock.getAsLong();if(playlist!=null&&now-refreshAt<0)return playlist;
        HlsSegmentSource.Resource r=fetch(upstream,2*1024*1024);
        HlsManifest m=HlsManifest.parse(r.uri,new String(r.bytes,StandardCharsets.UTF_8));
        if(m.master){
            if(!allowMaster||playlist!=null)throw new IOException("Unexpected master");
            return prepareMaster(m);
        }
        if(m.master||m.ended||m.entries.size()>256)throw new IOException("Not a supported live playlist");
        StringBuilder b=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:").append(m.targetSeconds).append("\n#EXT-X-MEDIA-SEQUENCE:").append(m.entries.get(0).sequence).append('\n');
        for(HlsManifest.Entry e:m.entries){
            if(e.discontinuity)throw new IOException("Discontinuous live playlist unsupported");
            URI prior=allowed.get(e.sequence);if(prior!=null&&!prior.equals(e.uri))throw new IOException("Live sequence changed identity");
        }
        for(HlsManifest.Entry e:m.entries){allowed.put(e.sequence,e.uri);b.append("#EXTINF:").append(e.seconds).append(",\nseg/").append(e.sequence).append(".ts\n");}
        long first=m.entries.get(0).sequence;
        Iterator<Map.Entry<Long,URI>> it=allowed.entrySet().iterator();while(it.hasNext()){long n=it.next().getKey();if(n<Math.max(0,first-4)||allowed.size()>260){it.remove();byte[] old=cache.remove(n);if(old!=null)cachedBytes-=old.length;}}
        upstream=r.uri;playlist=b.toString().getBytes(StandardCharsets.UTF_8);refreshAt=monotonicClock.getAsLong()+TimeUnit.MILLISECONDS.toNanos(Math.max(500,Math.min(15000,Math.min(30,m.targetSeconds)*500)));return playlist;
    }
    /** Keep a bounded ladder, preserving declared codec and resolution metadata.
     * Each rendition has its own stable sequence namespace and bounded cache.
     * Android's HLS implementation, not this relay, selects the active rendition. */
    private byte[] prepareMaster(HlsManifest m)throws IOException {
        List<HlsManifest.Entry> sorted=new ArrayList<>();
        for(HlsManifest.Entry e:m.entries)if(e.bandwidth>0)sorted.add(e);
        sorted.sort(Comparator.comparingLong(e->e.bandwidth));
        if(sorted.isEmpty())throw new IOException("No usable variants");
        LinkedHashSet<HlsManifest.Entry> selected=new LinkedHashSet<>();
        selected.add(sorted.get(0));selected.add(m.selectVariant(3_000_000));selected.add(sorted.get(sorted.size()-1));
        StringBuilder out=new StringBuilder("#EXTM3U\n#EXT-X-VERSION:3\n");
        for(HlsManifest.Entry e:selected){
            if(closed)throw new IOException("Relay closed");
            // Reject rendition groups: the relay does not implement external audio or subtitles.
            if(e.variantAttributes.matches("(?i).*(?:^|,)\\s*(?:AUDIO|VIDEO|SUBTITLES|CLOSED-CAPTIONS)\\s*=.*"))continue;
            LiveHlsRelay child=new LiveHlsRelay(e.uri,this::fetch,false,monotonicClock);
            try{
                String local=child.start();
                if(closed){child.close();throw new IOException("Relay closed");}
                synchronized(children){if(closed){child.close();throw new IOException("Relay closed");}children.add(child);}
                out.append("#EXT-X-STREAM-INF:").append(e.variantAttributes).append('\n').append(local).append('\n');
            }catch(IOException|RuntimeException unavailable){child.close();}
        }
        if(closed||children.isEmpty())throw new IOException("No supported live variants");
        masterPlaylist=out.toString().getBytes(StandardCharsets.UTF_8);return masterPlaylist;
    }
    private synchronized byte[] segment(long id)throws IOException{
        if(closed)throw new IOException("Relay closed");
        URI uri=allowed.get(id);if(uri==null)throw new FileNotFoundException("Segment expired");
        byte[] b=cache.get(id);if(b!=null)return b;
        b=fetch(uri,MediaTransport.MAX_READ).bytes;
        if(b.length<188||b.length%188!=0)throw new IOException("Not MPEG-TS");
        for(int i=0;i<b.length;i+=188)if((b[i]&255)!=0x47)throw new IOException("Invalid TS sync");
        while(!cache.isEmpty()&&(cache.size()>=4||cachedBytes+b.length>32L*1024*1024)){Iterator<byte[]> it=cache.values().iterator();cachedBytes-=it.next().length;it.remove();}
        if(b.length<=32L*1024*1024){cache.put(id,b);cachedBytes+=b.length;}return b;
    }
    private void accept(){while(!closed){try{Socket s=server.accept();s.setSoTimeout(3000);sockets.add(s);if(closed){sockets.remove(s);s.close();return;}try{workers.execute(()->serve(s));}catch(RejectedExecutionException e){sockets.remove(s);s.close();}}catch(IOException e){if(!closed)close();return;}}}
    private static String line(InputStream in)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(int c;(c=in.read())!=-1;){if(c=='\n')return b.toString("US-ASCII").trim();if(b.size()>=4096)throw new IOException("Header too long");b.write(c);}throw new EOFException();}
    private void serve(Socket socket){try(Socket s=socket){InputStream in=s.getInputStream();OutputStream out=s.getOutputStream();String[] req=line(in).split(" ");if(req.length!=3||!(req[0].equals("GET")||req[0].equals("HEAD"))){reply(out,400,"text/plain",new byte[0],false);return;}String range=null;boolean end=false;for(int i=0;i<32;i++){String h=line(in);if(h.isEmpty()){end=true;break;}if(h.toLowerCase(Locale.ROOT).startsWith("range:"))range=h.substring(6).trim();}if(!end)throw new IOException("Too many headers");boolean head=req[0].equals("HEAD");String path=req[1];byte[] b;String type;
        try{if(path.equals("/"+token+"/live.m3u8")){b=refresh();type="application/vnd.apple.mpegurl";}else if(path.matches("/"+token+"/seg/[0-9]+\\.ts")){b=segment(Long.parseLong(path.substring(token.length()+6,path.length()-3)));type="video/mp2t";}else{reply(out,404,"text/plain",new byte[0],head);return;}}catch(FileNotFoundException e){reply(out,404,"text/plain",new byte[0],head);return;}catch(IOException|RuntimeException e){reply(out,502,"text/plain",new byte[0],head);return;}
        // Serve bounded single byte ranges for native extractors that seek within a segment.
        if(!head&&range!=null&&type.equals("video/mp2t")){
            RelayByteRange r=RelayByteRange.parse(range,b.length);
            if(r==null){out.write(("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */"+b.length+"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.flush();return;}
            out.write(("HTTP/1.1 206 Partial Content\r\nContent-Type: "+type+"\r\nAccept-Ranges: bytes\r\nContent-Range: bytes "+r.start+"-"+r.end+"/"+b.length+"\r\nContent-Length: "+r.length()+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(b,r.start,r.length());out.flush();return;
        }
        reply(out,200,type,b,head);
    }catch(IOException ignored){}finally{sockets.remove(socket);}}
    private static void reply(OutputStream out,int code,String type,byte[] b,boolean head)throws IOException{String reason=code==200?"OK":code==404?"Not Found":code==502?"Bad Gateway":"Bad Request";out.write(("HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: "+type+"\r\nContent-Length: "+b.length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));if(!head)out.write(b);out.flush();}
    @Override public void close(){closed=true;ServerSocket ss=server;if(ss!=null)try{ss.close();}catch(IOException ignored){}synchronized(sockets){for(Socket s:sockets)try{s.close();}catch(IOException ignored){}sockets.clear();}workers.shutdownNow();synchronized(children){for(LiveHlsRelay child:children)child.close();children.clear();}}
}
