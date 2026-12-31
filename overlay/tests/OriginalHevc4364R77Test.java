package com.freeview.tv.proprietary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

public final class OriginalHevc4364R77Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static int real(String name,int depth,boolean chroma)throws Exception{
        byte[] data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc")),reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,samples=0,leaves=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();check(p.depth()==depth,"residual fixture depth");sequence=new OriginalHevcInterSequence(w,h,depth,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,OriginalHevc4364R74Test.planes(reference,w,h,depth,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                var result=OriginalHevcNonResidualP.decodeWithResidual(p,hdr,hdr.pocLsb(),sequence);
                check(result.frames().size()==1&&result.residualLeaves()>0,"actual residual leaf");
                var frame=result.frames().get(0);int[][] expected=OriginalHevc4364R74Test.planes(reference,w,h,depth,frame.poc),actual=frame.planes();
                for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(expected[k][i]==actual[k][i],"residual mismatch plane "+k+" sample "+i+" expected "+expected[k][i]+" actual "+actual[k][i]);samples++;}
                leaves+=result.residualLeaves();
            }
        }
        check(samples==1536&&leaves>0,"one complete actual residual P frame");
        if(chroma){
            int[][] first=OriginalHevc4364R74Test.planes(reference,w,h,depth,0),last=OriginalHevc4364R74Test.planes(reference,w,h,depth,1);
            check(!java.util.Arrays.equals(first[1],last[1])&&!java.util.Arrays.equals(first[2],last[2]),"actual both chroma changes");
        }
        System.out.println(name+": actual compressed nonzero inter residual; "+samples+" exact YUV samples, "+leaves+" residual CUs.");
        return samples;
    }
    public static void main(String[] args)throws Exception{
        int samples=real("hevc-r76-residual",8,false)+real("hevc-r77-chroma8",8,true)+real("hevc-r77-chroma10",10,true);
        System.out.println("PASS R77: three real residual P pictures, "+samples+" independent exact samples, luma and chroma, 8/10-bit.");
    }
}
