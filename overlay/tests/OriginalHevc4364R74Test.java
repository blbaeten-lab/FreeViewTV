package com.freeview.tv.proprietary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class OriginalHevc4364R74Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void weights()throws Exception{
        var a=new OriginalHevcInterHeader.Weight(true,2,-7,true,1,20,-2,-40);
        var b=new OriginalHevcInterHeader.Weight(false,0,0,true,127,511,-128,-512);
        var t=new OriginalHevcInterHeader.WeightTable(2,3,List.of(a),List.of(b));
        check(Arrays.equals(OriginalHevcSliceWeights.resolve(t,0,true),new int[]{2,6,-7,4,0}),"luma weights");
        check(Arrays.equals(OriginalHevcSliceWeights.resolve(t,1,true),new int[]{3,9,4,135,-128}),"Cb resolved offset");
        check(Arrays.equals(OriginalHevcSliceWeights.resolve(t,2,true),new int[]{3,6,-8,-120,127}),"Cr resolved offset");
    }
    static int[][] planes(byte[] ref,int w,int h,int depth,int poc){
        if(depth==8)return OriginalHevc4364R72Test.planes(ref,w,h,poc);
        int offset=poc*w*h*3;
        int[][] out={new int[w*h],new int[w*h/4],new int[w*h/4]};
        for(var plane:out)for(int i=0;i<plane.length;i++){plane[i]=(ref[offset]&255)|((ref[offset+1]&255)<<8);offset+=2;}
        return out;
    }
    static int real(String name,int offset,boolean chroma,int depth)throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,count=0,samples=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();check(p.depth()==depth,"weighted depth");sequence=new OriginalHevcInterSequence(w,h,depth,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,planes(reference,w,h,depth,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                check(hdr.sliceType()==1&&hdr.weights()!=null&&hdr.weights().l0().get(0).lumaPresent()&&hdr.weights().l0().get(0).lumaOffset()==offset&&hdr.weights().l0().get(0).chromaPresent()==chroma,"real non-default weighted P picture");
                var result=OriginalHevcSkipP.decodeDetailed(p,hdr,hdr.pocLsb(),sequence);
                check(result.frames().size()==1,"one output");
                var frame=result.frames().get(0);check(frame.poc==++count,"POC");
                int[][] expected=planes(reference,w,h,depth,count),actual=frame.planes();
                for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(actual[k][i]==expected[k][i],"weighted P mismatch");samples++;}
            }
        }
        check(count==4&&samples==24576,"four real weighted P frames");
        System.out.println(name+": "+count+" real weighted P pictures, "+samples+" matched samples");
        return samples;
    }
    static int bi()throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/hevc-r74-weighted-b.hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/hevc-r74-weighted-b.yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        int w=0,h=0,ps=0,bs=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();sequence=new OriginalHevcInterSequence(w,h,8,8,1,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,OriginalHevc4364R72Test.planes(reference,w,h,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                check(hdr.weights()!=null&&hdr.weights().l0().get(0).chromaPresent(),"weighted chroma list 0");
                if(hdr.sliceType()==1){ps++;check(hdr.weights().l0().get(0).lumaOffset()==24,"P offset");}
                else{bs++;check(hdr.weights().l0().get(0).lumaOffset()==12&&hdr.weights().l1().get(0).lumaOffset()==-12&&hdr.weights().l1().get(0).chromaPresent(),"non-default weights in both B lists");}
                frames.addAll(OriginalHevcSkipP.decodeDetailed(p,hdr,hdr.pocLsb(),sequence).frames());
            }
        }
        frames.addAll(sequence.finish());
        check(ps==2&&bs==2&&frames.size()==4,"two P/B pictures each");
        int samples=0,poc=0;
        for(var frame:frames){
            check(frame.poc==++poc,"display POC");
            int[][] expected=OriginalHevc4364R72Test.planes(reference,w,h,poc),actual=frame.planes();
            for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(actual[k][i]==expected[k][i],"weighted B scene mismatch POC "+poc+" plane "+k+" sample "+i);samples++;}
        }
        check(samples==24576,"weighted P/B samples");return samples;
    }
    public static void main(String[] args)throws Exception{
        weights();
        int samples=real("hevc-r74-weighted-p",16,false,8)+real("hevc-r74-chroma-p",12,true,8)+real("hevc-r74-luma10-p",16,false,10);
        samples+=bi();
        System.out.println("PASS R74: 14 real weighted P and 2 B pictures, "+samples+" independently matched YUV samples; default and clipped chroma offsets.");
    }
}
