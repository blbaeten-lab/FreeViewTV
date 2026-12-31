package com.freeview.tv.proprietary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class OriginalHevc4364R70Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static int verify(String name,int depth)throws Exception {
        byte[] raw=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        byte[] reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);
        for(int i=0;i<raw.length;i+=7)stream.push(raw,i,Math.min(7,raw.length-i),units::add);
        stream.finish(units::add);
        byte[] sps=null,pps=null;
        OriginalHevcInterHeader.Parameters params=null;
        OriginalHevcInterSequence sequence=null;
        var display=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        int frames=0, realP=0;
        for(var nal:units){
            if(nal.type==33){sps=nal.bytes;}
            else if(nal.type==34){pps=nal.bytes;params=OriginalHevcInterHeader.parameters(sps,pps);}
            else if(nal.type==19||nal.type==20){
                check(params!=null&&params.depth()==depth,"missing or wrong parameter sets");
                sequence=new OriginalHevcInterSequence(params.width(),params.height(),params.depth(),4,0,1024*1024);
                var pixels=OriginalHevcFlatIdr.decode(sps,pps,nal.bytes);
                display.addAll(sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,true,pixels));
            }else if(nal.type==0||nal.type==1){
                check(params!=null&&sequence!=null,"missing IDR");
                var h=OriginalHevcInterHeader.parse(params,nal.bytes);
                display.addAll(OriginalHevcSkipP.decode(params,h,h.pocLsb(),sequence));
                realP++;
            }
        }
        if(sequence!=null)display.addAll(sequence.finish());
        int offset=0,samples=0;
        for(var frame:display){
            check(frame.poc==frames,"display order");
            for(var plane:frame.planes())for(int value:plane){
                check(offset+(depth==8?1:2)<=reference.length,"extra sample");
                int expected=reference[offset++]&255;
                if(depth==10)expected|=(reference[offset++]&255)<<8;
                check(value==expected,"pixel mismatch at "+samples+" actual="+value+" expected="+expected);
                samples++;
            }
            frames++;
        }
        check(realP==3&&frames==4&&offset==reference.length,"full real sequence");
        System.out.println(name+": "+realP+" real compressed skip P pictures plus IDR; "+samples+" exact independent FFmpeg YUV samples.");
        return samples;
    }
    static int rejectNonSkip()throws Exception {
        byte[] raw=Files.readAllBytes(Path.of("tests/fixtures/hevc-r70-moving-p.hevc"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();var stream=new OriginalHevcByteStream(1<<20);
        stream.push(raw,0,raw.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;int rejected=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            if(nal.type!=0&&nal.type!=1)continue;
            var h=OriginalHevcInterHeader.parse(p,nal.bytes);
            var sequence=new OriginalHevcInterSequence(32,32,8,4,0,1024*1024);
            try{OriginalHevcSkipP.decode(p,h,h.pocLsb(),sequence);}
            catch(IOException e){if(e.getMessage().contains("non-skip CU"))rejected++;check(sequence.references().isEmpty(),"rejection modified state");}
        }
        check(rejected>0,"moving stream did not exercise non-skip rejection");
        return rejected;
    }
    public static void main(String[] args)throws Exception {
        int samples=verify("hevc-r70-flat-p",8)+verify("hevc-r70-flat-p10",10);
        int rejected=rejectNonSkip();
        System.out.println("PASS R70: 6 real compressed P pictures, 2 IDRs, "+samples+" exact independent YUV samples, "+rejected+" non-skip slices rejected.");
    }
}
