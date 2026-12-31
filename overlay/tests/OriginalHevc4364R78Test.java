package com.freeview.tv.proprietary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class OriginalHevc4364R78Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static byte[] bytes(String name,String ext)throws Exception{return Files.readAllBytes(Path.of("tests/fixtures/"+name+ext));}
    static int verify(String name,int depth,int framesExpected,int width,int height,int chunk)throws Exception{
        byte[] data=bytes(name,".hevc"),reference=bytes(name,".yuv");
        var stream=new OriginalHevcMovingStream(1<<20,1<<21);
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        for(int i=0;i<data.length;i+=chunk)stream.push(data,i,Math.min(chunk,data.length-i),frames::add);
        stream.finish(frames::add);
        check(frames.size()==framesExpected,"whole stream display count");
        int samples=0;
        for(int poc=0;poc<frames.size();poc++){
            var frame=frames.get(poc);check(frame.poc==poc,"POC order");
            var actual=frame.planes();var expected=OriginalHevc4364R74Test.planes(reference,width,height,depth,poc);
            for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(expected[k][i]==actual[k][i],"whole-stream pixel mismatch "+name+" "+poc+" "+k+" "+i);samples++;}
        }
        return samples;
    }
    static void failAndReset()throws Exception{
        String name="hevc-r76-vertical10";byte[] data=bytes(name,".hevc"),ref=bytes(name,".yuv");
        var stream=new OriginalHevcMovingStream(1<<20,1<<21);
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        try{stream.push(data,0,data.length-10,frames::add);stream.finish(frames::add);throw new AssertionError("truncated final P accepted");}
        catch(IOException expected){check(!frames.isEmpty(),"truncated suffix failed after verified prefix");}
        check(frames.size()==3,"only earlier complete pictures delivered");
        for(int poc=0;poc<frames.size();poc++){
            int[][] expected=OriginalHevc4364R74Test.planes(ref,32,32,10,poc),actual=frames.get(poc).planes();
            for(int k=0;k<3;k++)check(java.util.Arrays.equals(expected[k],actual[k]),"valid prefix mismatch");
        }
        try{stream.push(data,0,1,frames::add);throw new AssertionError("failed decoder accepted data");}catch(IOException expected){}
        stream.reset();frames.clear();byte[] good=bytes("hevc-r77-chroma10",".hevc");
        stream.push(good,0,good.length,frames::add);stream.finish(frames::add);check(frames.size()==2,"reset replay");
    }
    static void discontinuity()throws Exception{
        byte[] data=bytes("hevc-r76-motion",".hevc");
        var stream=new OriginalHevcMovingStream(1<<20,1<<21);
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        try{stream.push(data,0,2,frames::add);stream.finish(frames::add);throw new AssertionError("truncated stream accepted");}
        catch(IOException expected){check(frames.isEmpty(),"truncated stream output");}
        stream.reset();
        try{stream.push(data,0,data.length,frames::add);stream.push(data,0,data.length,frames::add);stream.finish(frames::add);throw new AssertionError("second IDR without reset accepted");}
        catch(IOException expected){check(expected.getMessage().contains("second IDR")&&frames.size()==4,"explicit discontinuity failure");}
    }
    public static void main(String[] args)throws Exception{
        int total=0;for(int chunk:new int[]{1,7,65536}){
            total+=verify("hevc-r76-motion",8,4,32,32,chunk);
            total+=verify("hevc-r77-chroma8",8,2,32,32,chunk);
            total+=verify("hevc-r77-chroma10",10,2,32,32,chunk);
            total+=verify("hevc-r78-weighted",8,5,64,64,chunk);
            total+=verify("hevc-r76-vertical10",10,4,32,32,chunk);
        }
        failAndReset();discontinuity();
        System.out.println("PASS R78: five complete compressed IDR+motion/residual/weighted and mixed Main10 P streams from original pixels only, 17 pictures per pass, three chunk sizes, "+total+" exact YUV samples; corrupt suffix, truncation, discontinuity and reset.");
    }
}
