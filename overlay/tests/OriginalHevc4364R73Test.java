package com.freeview.tv.proprietary;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class OriginalHevc4364R73Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void scripted()throws Exception{
        class B implements OriginalHevcSkipTree.Bins{
            int splitCalls,skipCalls,mergeCalls,terms;
            public int split(int context){splitCalls++;return 0;}
            public int skip(int context){skipCalls++;return 1;}
            public int terminate(){return ++terms==4?1:0;}
            public void merge(int x,int y,int n){mergeCalls++;check(x+n<=48&&y+n<=40,"merge outside picture");}
        }
        var b=new B();var t=OriginalHevcSkipTree.read(48,40,8,32,b);
        int area=0;
        for(var l:t.leaves()){check(l.x()+l.size()<=48&&l.y()+l.size()<=40,"edge leaf outside picture");area+=l.size()*l.size();}
        check(area==48*40&&t.boundarySplits()>0&&t.splitNodes()==0,"edge area and inferred split count");
        check(b.mergeCalls==t.leaves().size()&&b.skipCalls==b.mergeCalls&&b.terms==4,"syntax consumed only for existing leaves");
        // No minimum-sized block is partially outside the coded picture.
        try{OriginalHevcSkipTree.read(47,40,8,32,b);throw new AssertionError("unaligned minimum CU accepted");}catch(IllegalArgumentException expected){}
        try{OriginalHevcSkipTree.read(48,40,8,32,new OriginalHevcSkipTree.Bins(){
            public int split(int c){return 0;}public int skip(int c){return 1;}public int terminate(){return 1;}
        });throw new AssertionError("early termination accepted");}catch(java.io.IOException expected){}
    }
    static int real(String name,int width,int height,int ctu)throws Exception{
        byte[] data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        byte[] reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        int boundaries=0,leaves=0,ps=0,bs=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34){
                p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
                check(p.width()==width&&p.height()==height&&p.ctuSize()==ctu&&p.minCbSize()==8,"coded geometry");
                check(width%ctu!=0||height%ctu!=0,"partial edge fixture");
            }else if(nal.type==19||nal.type==20){
                sequence=new OriginalHevcInterSequence(width,height,8,8,1,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,OriginalHevc4364R72Test.planes(reference,width,height,0));
            }else if(nal.type==0||nal.type==1){
                var header=OriginalHevcInterHeader.parse(p,nal.bytes);
                if(header.sliceType()==1)ps++;else bs++;
                var result=OriginalHevcSkipP.decodeDetailed(p,header,header.pocLsb(),sequence);
                frames.addAll(result.frames());boundaries+=result.boundarySplits();leaves+=result.leaves();
            }
        }
        frames.addAll(sequence.finish());
        check(ps==2&&bs==2&&frames.size()==4&&boundaries>0,"real edge P/B fixtures");
        int samples=0,poc=0;
        for(var frame:frames){
            check(frame.poc==++poc,"display order");
            int[][] expected=OriginalHevc4364R72Test.planes(reference,width,height,poc),actual=frame.planes();
            for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){
                check(actual[k][i]==expected[k][i],"edge reconstruction mismatch");samples++;
            }
        }
        System.out.println(name+": "+ps+" P and "+bs+" B, "+samples+" exact samples, "+boundaries+" inferred boundary splits, "+leaves+" leaves.");
        return samples;
    }
    public static void main(String[] args)throws Exception{
        scripted();
        int total=real("hevc-r73-edge-96x48",96,48,32)+real("hevc-r73-edge-96x80",96,80,64);
        System.out.println("PASS R73: "+total+" independently verified samples from eight real partial-CTU edge P/B pictures, bounded inferred split and termination checks.");
    }
}
