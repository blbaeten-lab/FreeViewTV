package com.freeview.tv.proprietary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class OriginalHevc4364R71Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static final class Script implements OriginalHevcSkipTree.Bins {
        final List<Integer> splitContexts=new ArrayList<>(),skipContexts=new ArrayList<>();
        final int[] split; int pos,terms;final int finalCtu;
        Script(int finalCtu,int... split){this.finalCtu=finalCtu;this.split=split;}
        public int split(int c){splitContexts.add(c);if(pos>=split.length)throw new AssertionError("extra split bin");return split[pos++];}
        public int skip(int c){skipContexts.add(c);return 1;}
        public int terminate(){return ++terms==finalCtu?1:0;}
    }
    static void scripted()throws Exception{
        var b=new Script(1,1);
        var t=OriginalHevcSkipTree.read(32,32,16,32,b);
        check(t.splitNodes()==1&&t.leaves().equals(List.of(new OriginalHevcSkipTree.Leaf(0,0,16),
                new OriginalHevcSkipTree.Leaf(16,0,16),new OriginalHevcSkipTree.Leaf(0,16,16),new OriginalHevcSkipTree.Leaf(16,16,16))),"Z order");
        check(b.splitContexts.equals(List.of(0))&&b.skipContexts.equals(List.of(0,1,1,2)),"leaf contexts");
        var mixed=new Script(2,1,1,0,0,0,0);
        var m=OriginalHevcSkipTree.read(64,32,8,32,mixed);
        check(m.splitNodes()==2&&m.leaves().size()==8,"mixed-depth tree");
        check(mixed.splitContexts.get(mixed.splitContexts.size()-1)==1,"neighbor depth across CTU");
        try{OriginalHevcSkipTree.read(32,32,16,32,new OriginalHevcSkipTree.Bins(){
            public int split(int c){return 0;}public int skip(int c){return 0;}public int terminate(){return 1;}
        });throw new AssertionError("non-skip accepted");}catch(IOException expected){}
    }
    static int real(String name,int ctu,int min)throws Exception{
        byte[] data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        byte[] reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,frames=0,samples=0,branches=0,leaves=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34){p=OriginalHevcInterHeader.parameters(sps,nal.bytes);check(p.ctuSize()==ctu&&p.minCbSize()==min,"CTU geometry");}
            else if(nal.type==19||nal.type==20){
                // Supply an independent reference seed; this test isolates compressed P picture decoding.
                w=p.width();h=p.height();int offset=0;
                int[][] seed={new int[w*h],new int[w*h/4],new int[w*h/4]};
                for(var plane:seed)for(int i=0;i<plane.length;i++)plane[i]=reference[offset++]&255;
                sequence=new OriginalHevcInterSequence(w,h,8,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,seed);
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                var result=OriginalHevcSkipP.decodeDetailed(p,hdr,hdr.pocLsb(),sequence);
                check(result.frames().size()==1,"one display picture");
                var frame=result.frames().get(0);check(frame.poc==++frames,"display order");
                int offset=frames*w*h*3/2;
                for(var plane:frame.planes())for(int v:plane){check(v==(reference[offset++]&255),"pixel mismatch "+offset);samples++;}
                branches+=result.splitNodes();leaves+=result.leaves();
            }
        }
        check(frames==3,"three real P pictures");
        System.out.println(name+": "+frames+" real compressed P pictures, "+samples+" exact samples, "+leaves+" leaves, "+branches+" compressed split nodes.");
        return samples;
    }
    public static void main(String[] args)throws Exception{
        scripted();
        int total=real("hevc-r71-static32",32,8)+real("hevc-r71-flat64",64,16);
        System.out.println("PASS R71: "+total+" independently verified P samples using supplied reference seeds; mixed-depth context and termination checks.");
    }
}
