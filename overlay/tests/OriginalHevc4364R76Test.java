package com.freeview.tv.proprietary;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

public final class OriginalHevc4364R76Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static int real(String name,int depth,int expectedPictures,String rejection)throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,pictures=0,samples=0,explicit=0,moving=0,skip=0,nonzeroMvd=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();check(p.depth()==depth,"motion fixture depth");sequence=new OriginalHevcInterSequence(w,h,depth,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,OriginalHevc4364R74Test.planes(reference,w,h,depth,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);int poc=hdr.pocLsb();
                if(pictures==expectedPictures){
                    var before=sequence.references();
                    try{OriginalHevcNonResidualP.decode(p,hdr,poc,sequence);throw new AssertionError("unsupported intra accepted");}
                    catch(java.io.IOException expected){check(expected.getMessage().contains(rejection),"unsupported CU rejection reason: "+expected.getMessage());}
                    check(before.equals(sequence.references()),"failed picture did not mutate references");break;
                }
                var result=OriginalHevcNonResidualP.decode(p,hdr,poc,sequence);
                check(result.frames().size()==1,"one output");
                var frame=result.frames().get(0);check(frame.poc==poc,"display POC");
                int[][] expected=OriginalHevc4364R74Test.planes(reference,w,h,depth,poc),actual=frame.planes();
                for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(expected[k][i]==actual[k][i],"motion mismatch "+poc+" plane "+k+" sample "+i+" expected "+expected[k][i]+" actual "+actual[k][i]);samples++;}
                pictures++;explicit+=result.explicitLeaves();moving+=result.movingLeaves();skip+=result.skipLeaves();nonzeroMvd+=result.nonzeroMvdLeaves();
                System.out.println("POC "+poc+" explicit "+result.explicitLeaves()+" moving "+result.movingLeaves()+" skip "+result.skipLeaves());
            }
        }
        check(pictures==expectedPictures&&(expectedPictures==0||explicit>0&&moving>0&&nonzeroMvd>0),"actual explicit moving inter CU required");
        System.out.println(name+": "+pictures+" real motion P pictures, "+samples+" exact samples, "+explicit+" explicit CUs, "+moving+" moving leaves, "+skip+" skip leaves, "+nonzeroMvd+" nonzero MVD leaves.");
        return samples;
    }
    static void spatial()throws Exception{
        var g=new OriginalHevcMotionGrid(32,32,8,2);
        var a=new OriginalHevcMotionGrid.Vector(-16,0);
        var b=new OriginalHevcMotionGrid.Vector(0,-16);
        var z=new OriginalHevcMotionGrid.Vector(0,0);
        g.store(0,0,8,a);g.store(8,0,8,b);g.store(0,8,8,a);
        var pred=g.mvp(8,8,8);
        check(pred[0].equals(a)&&pred[1].equals(b),"two distinct AMVPs");
        check(g.merge(8,8,8,5,0).equals(a)&&g.merge(8,8,8,5,1).equals(b),"spatial merge vectors");
        var h=new OriginalHevcMotionGrid(32,32,8,4);h.store(0,0,8,a);
        check(h.merge(8,0,8,5,0).equals(z)&&h.mvp(8,0,8)[0].equals(a),"merge region does not restrict AMVP");
    }
    public static void main(String[] args)throws Exception{
        spatial();
        int samples=real("hevc-r76-motion",8,3,"intra CU")+real("hevc-r76-vertical10",10,2,"intra CU")+real("hevc-r76-residual",8,0,"residual");
        System.out.println("PASS R76: five actual compressed moving P pictures with explicit nonzero MVD and skip merge; "+samples+" exact independent samples.");
    }
}
