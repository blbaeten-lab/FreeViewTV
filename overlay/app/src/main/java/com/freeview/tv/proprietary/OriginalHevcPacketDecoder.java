package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.*;

/** Restricted original Main/Main10 HEVC IDR/P/B packet decoding for finite Matroska; no platform codec. */
final class OriginalHevcPacketDecoder {
    private final OriginalHevcConfig config;
    private final byte[] sps,pps;
    private final OriginalHevcInterHeader.Parameters parameters;
    private final boolean bt709;
    private OriginalHevcInterSequence sequence;
    private boolean failed;
    private int lastPoc;private long lastOutputNs=-1;private final Map<Integer,Long> pendingPts=new HashMap<>();
    record Timed(long ptsNs,OriginalMjpeg.Frame frame){}
    OriginalHevcPacketDecoder(byte[] codecPrivate,boolean bt709)throws IOException{
        try{
            config=OriginalHevcConfig.parse(codecPrivate);this.bt709=bt709;
            byte[] a=null,b=null;
            for(byte[] raw:config.parameterSets()){
                var n=OriginalHevcPackets.singleNal(raw);
                if(n.layer!=0||n.temporalId!=0)throw new IOException("unsupported parameter layer");
                if(n.type==33){if(a!=null)throw new IOException("multiple SPS");a=n.bytes;}
                else if(n.type==34){if(b!=null)throw new IOException("multiple PPS");b=n.bytes;}
            }
            if(a==null||b==null)throw new IOException("missing SPS/PPS");
            sps=a;pps=b;parameters=OriginalHevcInterHeader.parameters(sps,pps);
            if((parameters.depth()!=8&&parameters.depth()!=10)||parameters.maxReorder()>3||(long)parameters.width()*parameters.height()>2100000
                    ||config.info.width!=parameters.displayWidth()||config.info.height!=parameters.displayHeight())throw new IOException("unsupported HEVC packet configuration");
        }catch(IllegalArgumentException e){throw new IOException("malformed HEVC configuration",e);}
    }
    boolean reordered(){return parameters.maxReorder()!=0;}
    void reset(){sequence=null;failed=false;lastPoc=0;lastOutputNs=-1;pendingPts.clear();}
    OriginalMjpeg.Frame decode(byte[] packet,long ptsUs)throws IOException{
        if(reordered())throw new IOException("reordered HEVC requires bounded presentation queue");
        if(ptsUs<0||ptsUs>Long.MAX_VALUE/1000)throw new IOException("invalid HEVC presentation timestamp");
        var result=decodeOrdered(packet,ptsUs*1000);if(result.size()!=1)throw new IOException("exactly one HEVC presentation picture required");return result.get(0).frame();
    }
    List<Timed> decodeOrdered(byte[] packet,long ptsNs)throws IOException{
        if(failed)throw new IOException("HEVC seek required after decode failure");
        if(ptsNs<0)throw new IOException("invalid HEVC presentation time");
        try{
            OriginalHevcPackets.Nal vcl=null;
            for(var raw:config.sample(packet)){
                var n=OriginalHevcPackets.singleNal(raw);
                if(n.layer!=0||n.temporalId!=0)throw new IOException("unsupported packet layer");
                if(n.picture()){
                    if(vcl!=null)throw new IOException("multiple HEVC slices in packet");
                    vcl=n;
                }else if(n.type==33&&!sameParameterSet(sps,n.bytes)||n.type==34&&!sameParameterSet(pps,n.bytes)){
                    throw new IOException("changed parameter set within track");
                }else if(n.type!=32&&n.type!=33&&n.type!=34&&n.type!=35&&n.type!=38&&n.type!=39&&n.type!=40){
                    throw new IOException("unsupported non-picture NAL");
                }
            }
            if(vcl==null)throw new IOException("missing picture in packet");
            List<OriginalHevcDisplayQueue.Frame> output;
            var ready=new ArrayList<Timed>();
            if(vcl.type==19||vcl.type==20){
                if(sequence!=null){append(sequence.finish(),ready);if(!pendingPts.isEmpty())throw new IOException("undisplayed prior GOP timestamp");}
                var seed=OriginalHevcFlatIdr.decode(sps,pps,vcl.bytes);
                long bytes=6L*parameters.width()*parameters.height()*(parameters.maxReorder()+1L);
                sequence=new OriginalHevcInterSequence(parameters.width(),parameters.height(),parameters.depth(),reordered()?8:(long)parameters.width()*parameters.height()>1048576?2:8,parameters.maxReorder(),bytes);
                remember(0,ptsNs);
                output=sequence.intra(0,OriginalHevcShortTermRps.empty(),true,true,seed);
                lastPoc=0;
            }else if(vcl.type==0||vcl.type==1){
                if(sequence==null)throw new IOException("initial HEVC keyframe required");
                var h=OriginalHevcInterHeader.parse(parameters,vcl.bytes);
                boolean b=h.sliceType()==0;
                if(!h.output()||b&&!reordered())throw new IOException("unsupported HEVC packet presentation order");
                int poc=OriginalHevcPoc.resolve(h.pocLsb(),parameters.pocBits(),lastPoc,b);
                remember(poc,ptsNs);
                output=b?OriginalHevcBExplicit.decode(parameters,h,poc,sequence).frames():OriginalHevcNonResidualP.decodeWithResidual(parameters,h,poc,sequence).frames();
                if(!b)lastPoc=poc;
            }else throw new IOException("unsupported HEVC picture type");
            append(output,ready);
            if(pendingPts.size()>parameters.maxReorder())throw new IOException("HEVC pending picture bound");
            return List.copyOf(ready);
        }catch(IOException|IllegalArgumentException|IllegalStateException e){failed=true;sequence=null;pendingPts.clear();throw new IOException("original HEVC packet failed",e);}
    }
    List<Timed> finishOrdered()throws IOException{
        if(failed)throw new IOException("HEVC seek required after decode failure");if(sequence==null)return List.of();
        try{var ready=new ArrayList<Timed>();append(sequence.finish(),ready);if(!pendingPts.isEmpty())throw new IOException("incomplete HEVC timestamp queue");sequence=null;return List.copyOf(ready);}
        catch(IOException|IllegalArgumentException|IllegalStateException e){failed=true;sequence=null;pendingPts.clear();throw new IOException("original HEVC flush failed",e);}
    }
    // Matroska codec private may retain Annex B trailing_zero_8bits
    // discarded from its in-band copy. Permit only zero padding differences;
    // never silently accept changed parameter-set syntax.
    static boolean sameParameterSet(byte[] a,byte[] b){
        int x=a.length,y=b.length;while(x>2&&a[x-1]==0)x--;while(y>2&&b[y-1]==0)y--;
        if(x!=y||x<=2)return false;for(int i=0;i<x;i++)if(a[i]!=b[i])return false;return true;
    }
    private void remember(int poc,long pts)throws IOException{if(pendingPts.putIfAbsent(poc,pts)!=null||pts<=lastOutputNs)throw new IOException("duplicate or stale HEVC presentation timestamp");}
    private void append(List<OriginalHevcDisplayQueue.Frame> decoded,List<Timed> ready)throws IOException{
        for(var f:decoded){Long pts=pendingPts.remove(f.poc);if(pts==null||pts<=lastOutputNs)throw new IOException("HEVC POC/PTS order mismatch");lastOutputNs=pts;ready.add(new Timed(pts,convert(f)));}
    }
    private OriginalMjpeg.Frame convert(OriginalHevcDisplayQueue.Frame output)throws IOException{
            int[][] planes=output.cropped(parameters.cropLeft(),parameters.cropTop(),parameters.displayWidth(),parameters.displayHeight()).planes();
            int w=parameters.displayWidth(),h=parameters.displayHeight();
            if(parameters.depth()==10)return new OriginalMjpeg.Frame(w,h,OriginalVideoDecoder.i420Planes10(planes,w,h,bt709));
            byte[][] pixels=new byte[3][];
            for(int k=0;k<3;k++){pixels[k]=new byte[planes[k].length];for(int i=0;i<pixels[k].length;i++)pixels[k][i]=(byte)planes[k][i];}
            return new OriginalMjpeg.Frame(w,h,OriginalVideoDecoder.i420Planes(pixels[0],pixels[1],pixels[2],w,h,bt709));
    }
}
