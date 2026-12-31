package com.freeview.tv.proprietary;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** Restricted original Main/Main10 HEVC IDR/P packet decoding for finite monotonic Matroska; no platform codec. */
final class OriginalHevcPacketDecoder {
    private final OriginalHevcConfig config;
    private final byte[] sps,pps;
    private final OriginalHevcInterHeader.Parameters parameters;
    private final boolean bt709;
    private OriginalHevcInterSequence sequence;
    private boolean failed;
    private int lastPoc;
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
            if((parameters.depth()!=8&&parameters.depth()!=10)||parameters.maxReorder()!=0||(long)parameters.width()*parameters.height()>2100000
                    ||config.info.width!=parameters.displayWidth()||config.info.height!=parameters.displayHeight())throw new IOException("unsupported HEVC packet configuration");
        }catch(IllegalArgumentException e){throw new IOException("malformed HEVC configuration",e);}
    }
    void reset(){sequence=null;failed=false;lastPoc=0;}
    OriginalMjpeg.Frame decode(byte[] packet,long ptsUs)throws IOException{
        if(failed)throw new IOException("HEVC seek required after decode failure");
        if(ptsUs<0)throw new IOException("invalid HEVC presentation time");
        try{
            OriginalHevcPackets.Nal vcl=null;
            for(var raw:config.sample(packet)){
                var n=OriginalHevcPackets.singleNal(raw);
                if(n.layer!=0||n.temporalId!=0)throw new IOException("unsupported packet layer");
                if(n.picture()){
                    if(vcl!=null)throw new IOException("multiple HEVC slices in packet");
                    vcl=n;
                }else if(n.type==33&&!Arrays.equals(sps,n.bytes)||n.type==34&&!Arrays.equals(pps,n.bytes)){
                    throw new IOException("changed parameter set within track");
                }else if(n.type!=32&&n.type!=33&&n.type!=34&&n.type!=35&&n.type!=38&&n.type!=39&&n.type!=40){
                    throw new IOException("unsupported non-picture NAL");
                }
            }
            if(vcl==null)throw new IOException("missing picture in packet");
            List<OriginalHevcDisplayQueue.Frame> output;
            if(vcl.type==19||vcl.type==20){
                var seed=OriginalHevcFlatIdr.decode(sps,pps,vcl.bytes);
                sequence=new OriginalHevcInterSequence(parameters.width(),parameters.height(),parameters.depth(),(long)parameters.width()*parameters.height()>1048576?2:8,0,8L*parameters.width()*parameters.height());
                output=sequence.intra(0,OriginalHevcShortTermRps.empty(),true,true,seed);
                lastPoc=0;
            }else if(vcl.type==0||vcl.type==1){
                if(sequence==null)throw new IOException("initial HEVC keyframe required");
                var h=OriginalHevcInterHeader.parse(parameters,vcl.bytes);
                if(h.sliceType()!=1||h.pocLsb()<=lastPoc)throw new IOException("reordered HEVC or POC wrap unsupported");
                int poc=h.pocLsb();
                output=(h.weights()!=null||h.l0Count()!=1)?OriginalHevcSkipP.decode(parameters,h,poc,sequence):OriginalHevcNonResidualP.decodeWithResidual(parameters,h,poc,sequence).frames();
                lastPoc=poc;
            }else throw new IOException("unsupported HEVC picture type");
            if(output.size()!=1)throw new IOException("exactly one HEVC presentation picture required");
            int[][] planes=output.get(0).cropped(parameters.cropLeft(),parameters.cropTop(),parameters.displayWidth(),parameters.displayHeight()).planes();
            int w=parameters.displayWidth(),h=parameters.displayHeight();
            if(parameters.depth()==10)return new OriginalMjpeg.Frame(w,h,OriginalVideoDecoder.i420Planes10(planes,w,h,bt709));
            byte[][] pixels=new byte[3][];
            for(int k=0;k<3;k++){pixels[k]=new byte[planes[k].length];for(int i=0;i<pixels[k].length;i++)pixels[k][i]=(byte)planes[k][i];}
            return new OriginalMjpeg.Frame(w,h,OriginalVideoDecoder.i420Planes(pixels[0],pixels[1],pixels[2],w,h,bt709));
        }catch(IOException|IllegalArgumentException|IllegalStateException e){failed=true;sequence=null;throw new IOException("original HEVC packet failed",e);}
    }
}
