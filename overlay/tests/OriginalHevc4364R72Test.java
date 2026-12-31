package com.freeview.tv.proprietary;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class OriginalHevc4364R72Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static int[][] planes(byte[] reference,int w,int h,int poc){
        int offset=poc*w*h*3/2;
        int[][] seed={new int[w*h],new int[w*h/4],new int[w*h/4]};
        for(var plane:seed)for(int i=0;i<plane.length;i++)plane[i]=reference[offset++]&255;
        return seed;
    }
    static int fade()throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/hevc-r72-fade-pb.hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/hevc-r72-fade-pb.yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,samples=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();
                sequence=new OriginalHevcInterSequence(w,h,8,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,planes(reference,w,h,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                if(hdr.sliceType()==1){
                    check(hdr.pocLsb()==2,"future anchor");
                    try { OriginalHevcSkipP.decodeDetailed(p,hdr,2,sequence);throw new AssertionError("non-skip anchor accepted"); }
                    catch(java.io.IOException expected){check(expected.getMessage().contains("non-skip"),"non-skip rejection");}
                    check(sequence.references().equals(java.util.Set.of(0)),"failed picture leaves reference state intact");
                    // Independently decoded anchor, not a claim of non-skip original decoding.
                    sequence.intra(2,hdr.references(),true,false,planes(reference,w,h,2));
                }else{
                    check(hdr.pocLsb()==1&&hdr.l0Count()==1&&hdr.l1Count()==1,"bidirectional B picture");
                    var result=OriginalHevcSkipP.decodeDetailed(p,hdr,1,sequence);
                    check(result.frames().size()==1,"B picture output");
                    var frame=result.frames().get(0);
                    int[][] before=planes(reference,w,h,0),after=planes(reference,w,h,2),actual=frame.planes(),expected=planes(reference,w,h,1);
                    for(int k=0;k<3;k++)for(int i=0;i<actual[k].length;i++){
                        check(before[k][i]!=after[k][i]&&actual[k][i]!=before[k][i]&&actual[k][i]!=after[k][i],"distinct anchors required");
                        check(actual[k][i]==expected[k][i],"nonidentical-reference B prediction mismatch");samples++;
                    }
                }
            }
        }
        check(samples==6144,"complete B picture with distinct anchor samples");
        return samples;
    }
    public static void main(String[] args)throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/hevc-r72-static-pb.hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/hevc-r72-static-pb.yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,ps=0,bs=0,leaves=0;
        var frames=new ArrayList<OriginalHevcDisplayQueue.Frame>();
        var order=new ArrayList<Integer>();
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();
                sequence=new OriginalHevcInterSequence(w,h,8,8,1,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,planes(reference,w,h,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);
                System.out.println("POC "+hdr.pocLsb()+" type "+hdr.sliceType()+" L0="+hdr.l0Count()+" L1="+hdr.l1Count()+" merges="+hdr.maxMergeCandidates());
                check(hdr.maxMergeCandidates()==5,"five merge candidates");
                if(hdr.sliceType()==1)ps++;else bs++;
                order.add(hdr.pocLsb());
                var result=OriginalHevcSkipP.decodeDetailed(p,hdr,hdr.pocLsb(),sequence);
                leaves+=result.leaves();frames.addAll(result.frames());
            }
        }
        frames.addAll(sequence.finish());
        check(ps==3&&bs==3&&frames.size()==6,"three real P and B pictures each");
        check(order.equals(List.of(2,1,4,3,6,5)),"decode order");
        int samples=0,expectedPoc=0;
        for(var frame:frames){
            check(frame.poc==++expectedPoc,"display order");
            int[][] expected=planes(reference,w,h,frame.poc),actual=frame.planes();
            for(int plane=0;plane<3;plane++)for(int i=0;i<expected[plane].length;i++){
                check(expected[plane][i]==actual[plane][i],"pixel mismatch POC="+frame.poc+" plane="+plane+" sample="+i);samples++;
            }
        }
        int fadeSamples=fade();
        System.out.println("PASS R72: "+ps+" P and "+bs+" B real compressed pictures, "+samples+" independently matched samples, "+leaves+" skipped leaves, reordered display; "+fadeSamples+" distinct-anchor B samples (supplied anchors), non-skip rejected atomically.");
    }
}
