package com.freeview.tv.proprietary;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/** Local demonstration only. Pinned synthetic zero-spectrum AAC and moving HEVC test
 * assets; does not accept provider URLs or expose synthetic books to general playback. */
final class OriginalSyntheticHlsDemo implements Closeable {
    private static final String A="9cf3198b715914ef074295c2fa37c08b0a1e397f2e988ca4c78f135e01ee226e";
    private static final String B="9ef88119b9b6a62004eaa99984c5429caace77f9d38a31028b7cb7e2c96ce6fa";
    private static final String HD_A="02aca40479e5600ddd6ffa1d473c604508aa7174837bc8a64d6414839c0d670d",HD_B="a38e2522550f0f0452926483d45f2143863dc58e46fef63b4c9c7784387e8ccd";
    private static final String HD_MULTI="2fc56c83c2eb18d3edf0c3458ae55b2b94dde9d9cf0d962550c05cd22f706ac8";
    private static final String COMPLEX8="bfe026cc4ca23c4d4df803929450f3060693c4fbb6d354aacf7e6ebc5bb245cb",COMPLEX10="4e9ebcdd909e8ba6bf61698674b5bf35ba0d783e0befab3ed25edbbe4701c3a8";
    private static final String MOVING8="7dc2c06d53ca9a0a53e6e91edc1df5666d0dd1120129f13ee8125682c499481b",MOVING10="5d61f73a60f3c36824c4ef96bae58d2e32d49de04c150a18cc63905db509586a";
    private static final String MULTIREF8="b5be923761838f8cad20ff86504f49fd8712400a41614c04a7f12cbd196bf29f",MULTIREF10="a9d250a8ab38f49abad047f34a224a6a44a7365301a7237977f392045905353a";
    private static final String WEIGHTED8="eb6a8e17e8281c61cf858875076ab5412dd4d03556194fdbc420474bb63eba1f",WEIGHTED10="fc1bc22da8fe8c67cadecdccdd8837e5a1c40264e291d2e2a6604bc9fbfbcaca";
    private static final String TEMPORAL8="ae35f36c149a589361afcda36aada5e69e1500eadc119191122abd0ca22d029d",TEMPORAL10="e24e5addf6f5e6e29d3c1780d38d36fde91cb1da5206c6b64b4f4d8003d0496c";
    private static final String COMBINED8="df8e141f81b2587216ce13b8c853e7708ab3321580a8484d9f124af5427b0188",COMBINED10="2ead1501f50ac3f510fa0893224ba77625b1c5c49427a581c621a40e36a60a91";
    private static final String B_REORDER8="a5881aa1636ead3ad950398202ee4837fcccd78497929201dc1eb3856922e56a",B_REORDER10="d28a3cc59f11a27000d0bfc6447d16e1c556e094210007e8dc964cab1abbc7e3";
    private static final String POC_WRAP8="2797fa8ace1441876a9c5afc08f72c9eb06a3ea626b3db1454b7cd01ad6d7c7a",POC_WRAP10="957c6a28f446ce49167e6c340c0ffe1ddfab7968694bc3fb1ffc392df12b92a5";
    private static final String WIDE_B8="de830cdf7c91610c58eebd4a30f638dfafc971795211f3e9961d18d94de116e9",WIDE_B10="c73809523916b404fdf5b992498771f7413ff0eab798873d9712eccd5d1b71c1";
    private static final String WAVE8="9f20ad338c75cf9139da92d6899a3e271eb8e0f1dc934d925337d63cafa74094",WAVE10="6517ced3832ceca237c6eeca1edc1b8b852748db7f7ddc80a5f1011b5a80375f";
    private static final String LAYERS8="6d71c62a83fe7980c548ba58b86f998c4373d019b4d9432113a5a659ae933a3f",LAYERS10="6e9cf662078cb25dc5f02a1bf3a507f063a53e14a0ae03301440d628e866d67f";
    private static final String BOOK="5517035d29cc2b88ecd94e3483049cf21896a3dfe32c56dfb3b153295e276c64";
    private static final byte[] PLAYLIST=("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:20\n#EXTINF:0.8,\na.ts\n#EXTINF:0.8,\nb.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII);
    private final byte[] a,b,playlist;
    private final boolean fullHD,multiGop,pocWrap; private final int complexDepth,wideDepth,waveDepth; private final int complexFrames;
    private final ServerSocket server;
    private final Thread thread;
    private volatile boolean closed;
    private volatile Socket active;
    OriginalSyntheticHlsDemo(InputStream first,InputStream second)throws IOException{this(first,second,false);}
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD)throws IOException{this(first,second,fullHD,false);}
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop)throws IOException{
        this(first,second,fullHD,multiGop,0);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,combined,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined,boolean bReorder)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,combined,bReorder,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined,boolean bReorder,boolean pocWrap)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,combined,bReorder,pocWrap,0);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined,boolean bReorder,boolean pocWrap,int wideDepth)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,combined,bReorder,pocWrap,wideDepth,0);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined,boolean bReorder,boolean pocWrap,int wideDepth,int waveDepth)throws IOException{
        this(first,second,fullHD,multiGop,complexDepth,moving,multiRef,weighted,temporal,combined,bReorder,pocWrap,wideDepth,waveDepth,false);
    }
    OriginalSyntheticHlsDemo(InputStream first,InputStream second,boolean fullHD,boolean multiGop,int complexDepth,boolean moving,boolean multiRef,boolean weighted,boolean temporal,boolean combined,boolean bReorder,boolean pocWrap,int wideDepth,int waveDepth,boolean temporalLayers)throws IOException{
        if(temporalLayers&&(!bReorder||pocWrap||complexDepth==0||wideDepth!=0||waveDepth!=0))throw new IOException("invalid temporal-sublayer demo profile");
        if(waveDepth!=0&&((waveDepth!=8&&waveDepth!=10)||fullHD||multiGop||complexDepth!=0||moving||multiRef||weighted||temporal||combined||bReorder||pocWrap||wideDepth!=0||second!=null))throw new IOException("invalid wavefront demo profile");
        this.waveDepth=waveDepth;
        if(wideDepth!=0&&((wideDepth!=8&&wideDepth!=10)||!fullHD||multiGop||complexDepth!=0||moving||multiRef||weighted||temporal||combined||bReorder||pocWrap||second!=null))throw new IOException("invalid wide B demo profile");
        this.wideDepth=wideDepth;
        if(pocWrap&&!bReorder)throw new IOException("invalid POC wrap demo profile");
        this.pocWrap=pocWrap;
        if(bReorder&&(!multiRef||weighted||temporal||combined))throw new IOException("invalid B reorder demo profile");
        if(combined&&(!multiRef||weighted||temporal))throw new IOException("invalid combined demo profile");
        if(temporal&&(!multiRef||weighted))throw new IOException("invalid temporal demo profile");
        if(weighted&&!multiRef)throw new IOException("invalid weighted demo profile");
        if(multiRef&&!moving)throw new IOException("invalid multi-reference demo profile");
        complexFrames=pocWrap?23:bReorder?9:multiRef?6:3;
        if(moving&&complexDepth==0)throw new IOException("invalid moving demo profile");
        if(complexDepth!=0&&(complexDepth!=8&&complexDepth!=10||fullHD||multiGop||second!=null))throw new IOException("invalid complex demo profile");
        this.complexDepth=complexDepth;
        if(multiGop&&(!fullHD||second!=null))throw new IOException("invalid multi-GOP demo profile");
        this.fullHD=fullHD;this.multiGop=multiGop;a=verified(first,waveDepth!=0?(waveDepth==8?WAVE8:WAVE10):wideDepth!=0?(wideDepth==8?WIDE_B8:WIDE_B10):complexDepth==8?(temporalLayers?LAYERS8:pocWrap?POC_WRAP8:bReorder?B_REORDER8:combined?COMBINED8:temporal?TEMPORAL8:weighted?WEIGHTED8:multiRef?MULTIREF8:moving?MOVING8:COMPLEX8):complexDepth==10?(temporalLayers?LAYERS10:pocWrap?POC_WRAP10:bReorder?B_REORDER10:combined?COMBINED10:temporal?TEMPORAL10:weighted?WEIGHTED10:multiRef?MULTIREF10:moving?MOVING10:COMPLEX10):multiGop?HD_MULTI:fullHD?HD_A:A,wideDepth!=0?262144:pocWrap?98304:65536);b=multiGop||complexDepth!=0||wideDepth!=0||waveDepth!=0?null:verified(second,fullHD?HD_B:B);
        playlist=waveDepth!=0?("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:1.0,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):wideDepth!=0?("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:0.8,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):pocWrap?("#EXTM3U\n#EXT-X-TARGETDURATION:5\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:4.6,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):bReorder?("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:1.8,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):multiRef?("#EXTM3U\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:1.2,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):complexDepth!=0?("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:0.6,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):multiGop?("#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-MEDIA-SEQUENCE:90\n#EXTINF:0.8,\na.ts\n#EXT-X-ENDLIST\n").getBytes(StandardCharsets.US_ASCII):fullHD?new String(PLAYLIST,StandardCharsets.US_ASCII).replace("0.8","0.4").getBytes(StandardCharsets.US_ASCII):PLAYLIST;
        server=new ServerSocket();server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),4);
        thread=new Thread(this::serve,"EliteOriginalDemoLoopback");thread.setDaemon(true);thread.start();
    }
    private static byte[] hex(String s){byte[] b=new byte[s.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return b;}
    private static byte[] verified(InputStream in,String digest)throws IOException{return verified(in,digest,65536);}
    private static byte[] verified(InputStream in,String digest,int limit)throws IOException{
        try(InputStream input=in;ByteArrayOutputStream output=new ByteArrayOutputStream()){
            if(input==null)throw new IOException("Missing demo");
            byte[] buf=new byte[4096];for(int n;(n=input.read(buf))!=-1;){if(n>limit-output.size())throw new IOException("Demo size");output.write(buf,0,n);}
            byte[] data=output.toByteArray();if(!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(data),hex(digest)))throw new IOException("Synthetic demo SHA mismatch");
            return data;
        }catch(java.security.GeneralSecurityException e){throw new IOException("Demo digest unavailable",e);}
    }
    private static OriginalAacBookSet zeroSpectrumBooks()throws IOException{
        // These arbitrary prefix codes are a synthetic test fixture, not AAC standard books.
        int[] counts={121,81,81,81,81,81,81,64,64,169,169,289};
        StringBuilder s=new StringBuilder("ELITE-AAC-BOOKS-1\n");
        for(int i=0;i<counts.length;i++){
            int n=counts[i],d=31-Integer.numberOfLeadingZeros(n),k=(1<<(d+1))-n;
            for(int j=0;j<n;j++)s.append(i).append(' ').append(i==0?j-60:j).append(' ').append(j<k?d:d+1).append(' ').append(Integer.toHexString(j<k?j:j+k)).append('\n');
        }
        return OriginalAacBookSet.load(s.toString().getBytes(StandardCharsets.US_ASCII),hex(BOOK));
    }
    List<OriginalLiveHevcAv.Batch> decode(long now)throws IOException{
        if(closed)throw new IOException("Demo closed");
        try(var source=multiGop?OriginalLiveHevcAv.checkpointedMultiGop(1,65536,now,zeroSpectrumBooks()):OriginalLiveHevcAv.checkpointed(1,wideDepth!=0?262144:pocWrap?98304:65536,now,zeroSpectrumBooks())){
            source.source(0,URI.create("http://127.0.0.1:"+server.getLocalPort()+"/playlist"),now);source.refresh(0);
            var x=source.next(0);
            if(waveDepth!=0){
                if(x==null||x.video().video().size()!=5||source.next(0)!=null)throw new IOException("Unexpected wavefront demo");
                for(var f:x.video().video())if(f.frame().width!=256||f.frame().height!=192||f.frame().depth!=waveDepth)throw new IOException("Unexpected wavefront demo geometry");
                return List.of(x);
            }
            if(wideDepth!=0){
                if(x==null||x.video().video().size()!=4||source.next(0)!=null)throw new IOException("Unexpected wide B demo");
                for(var f:x.video().video())if(f.frame().width!=1920||f.frame().height!=1080||f.frame().depth!=wideDepth)throw new IOException("Unexpected wide B demo format");
                return List.of(x);
            }
            if(complexDepth!=0){
                if(x==null||x.video().video().size()!=complexFrames||source.next(0)!=null)throw new IOException("Unexpected synthetic complex demo");
                for(var frame:x.video().video())if(frame.frame().width!=64||frame.frame().height!=64||frame.frame().depth!=complexDepth)throw new IOException("Unexpected complex demo format");
                return List.of(x);
            }
            if(multiGop){
                if(x==null||x.video().video().size()!=4||source.next(0)!=null)throw new IOException("Unexpected synthetic multi-GOP demo");
                for(var frame:x.video().video())if(frame.frame().width!=1920||frame.frame().height!=1080)throw new IOException("Unexpected demo geometry");
                return List.of(x);
            }
            var y=source.next(0);
            int frames=fullHD?2:4,w=fullHD?1920:32,h=fullHD?1080:32;
            if(x==null||y==null||source.next(0)!=null||x.video().video().size()!=frames||y.video().video().size()!=frames)throw new IOException("Unexpected synthetic demo stream");
            for(var batch:List.of(x,y))for(var frame:batch.video().video())if(frame.frame().width!=w||frame.frame().height!=h)throw new IOException("Unexpected demo geometry");
            return List.of(x,y);
        }
    }
    private static String line(InputStream in,int[] budget)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();while(true){if(--budget[0]<0)throw new IOException("Request header bound");int c=in.read();if(c<0)throw new EOFException();if(c=='\n')break;if(c!='\r')out.write(c);}
        return out.toString("US-ASCII");
    }
    private void serve(){
        while(!closed){
            try(Socket client=server.accept()){
                active=client;client.setSoTimeout(3000);
                var in=new BufferedInputStream(client.getInputStream());int[] budget={8192};String req=line(in,budget);
                while(!line(in,budget).isEmpty()){}
                String[] fields=req.split(" ");byte[] data=null;String type="application/octet-stream";
                if(fields.length==3&&fields[0].equals("GET")){
                    switch(fields[1]){case "/playlist":data=playlist;type="application/vnd.apple.mpegurl";break;case "/a.ts":data=a;type="video/mp2t";break;case "/b.ts":data=b;type="video/mp2t";break;default:break;}
                }
                if(data==null)data=new byte[0];String code=data.length==0?"404 Not Found":"200 OK";
                OutputStream out=client.getOutputStream();out.write(("HTTP/1.1 "+code+"\r\nContent-Type: "+type+"\r\nContent-Length: "+data.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(data);out.flush();
            }catch(IOException ignored){/* isolated invalid local request or close */}finally{active=null;}
        }
    }
    @Override public void close(){closed=true;try{server.close();}catch(IOException ignored){}Socket c=active;if(c!=null)try{c.close();}catch(IOException ignored){}try{thread.join(1000);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
}
