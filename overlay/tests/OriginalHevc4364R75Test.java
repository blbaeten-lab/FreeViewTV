package com.freeview.tv.proprietary;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

public final class OriginalHevc4364R75Test {
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static void spatial()throws Exception{
        var m=new OriginalHevcSkipMerge(32,32,8,2,2,5);
        check(m.select(0,0,8,1)==1,"second zero candidate");
        check(m.select(8,0,8,0)==1,"left spatial candidate");
        check(m.select(0,8,8,0)==1,"above spatial candidate");
        var excluded=new OriginalHevcSkipMerge(32,32,8,4,2,5);
        check(excluded.select(0,0,8,1)==1,"nonzero initial candidate");
        check(excluded.select(8,0,8,0)==0,"same parallel merge region excluded");
        try{excluded.select(8,0,8,0);throw new AssertionError("overlap accepted");}catch(IOException expected){}
    }
    static int real(String name,boolean stopAtNonSkip)throws Exception{
        var data=Files.readAllBytes(Path.of("tests/fixtures/"+name+".hevc"));
        var reference=Files.readAllBytes(Path.of("tests/fixtures/"+name+".yuv"));
        var units=new ArrayList<OriginalHevcPackets.Nal>();
        var stream=new OriginalHevcByteStream(1<<20);stream.push(data,0,data.length,units::add);stream.finish(units::add);
        byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;OriginalHevcInterSequence sequence=null;
        int w=0,h=0,frames=0,samples=0,secondary=0,nonzero=0;
        for(var nal:units){
            if(nal.type==33)sps=nal.bytes;
            else if(nal.type==34)p=OriginalHevcInterHeader.parameters(sps,nal.bytes);
            else if(nal.type==19||nal.type==20){
                w=p.width();h=p.height();sequence=new OriginalHevcInterSequence(w,h,8,8,0,1024*1024);
                sequence.intra(0,OriginalHevc4364R56Test.r("11"),true,false,OriginalHevc4364R72Test.planes(reference,w,h,0));
            }else if(nal.type==0||nal.type==1){
                var hdr=OriginalHevcInterHeader.parse(p,nal.bytes);int poc=hdr.pocLsb();
                if(poc==1){
                    try{OriginalHevcSkipP.decodeDetailed(p,hdr,poc,sequence);throw new AssertionError("non-skip first P accepted");}
                    catch(IOException expected){check(expected.getMessage().contains("non-skip"),"expected non-skip rejection");}
                    sequence.intra(poc,hdr.references(),true,false,OriginalHevc4364R72Test.planes(reference,w,h,poc));
                    continue;
                }
                check(hdr.l0Count()==2,"two active P references");
                if(stopAtNonSkip&&poc==3){
                    var before=sequence.references();
                    try{OriginalHevcSkipP.decodeDetailed(p,hdr,poc,sequence);throw new AssertionError("pattern non-skip accepted");}
                    catch(IOException expected){check(expected.getMessage().contains("non-skip"),"pattern rejection reason");}
                    check(sequence.references().equals(before),"failed picture did not mutate reference state");
                    break;
                }
                var result=OriginalHevcSkipP.decodeDetailed(p,hdr,poc,sequence);
                check(result.frames().size()==1,"one output");
                var frame=result.frames().get(0);check(frame.poc==poc,"POC");
                int[][] expected=OriginalHevc4364R72Test.planes(reference,w,h,poc),actual=frame.planes();
                for(int k=0;k<3;k++)for(int i=0;i<expected[k].length;i++){check(actual[k][i]==expected[k][i],"multi-reference mismatch at POC "+poc);samples++;}
                secondary+=result.secondaryReferenceLeaves();nonzero+=result.nonzeroMergeIndices();frames++;
                System.out.println("POC "+poc+" secondary leaves="+result.secondaryReferenceLeaves()+" nonzero merge indices="+result.nonzeroMergeIndices());
            }
        }
        check(frames==(stopAtNonSkip?1:4)&&samples==frames*6144&&secondary>0&&nonzero>0,"real multiple references exercised");
        System.out.println(name+": "+frames+" real two-reference P pictures, "+samples+" exact independent samples, "+secondary+" secondary-reference leaves, "+nonzero+" nonzero compressed merge indices.");
        return samples;
    }
    public static void main(String[] args)throws Exception{
        spatial();
        int samples=real("hevc-r75-refs",false)+real("hevc-r75-pattern-refs",true);
        System.out.println("PASS R75: five real multiple-reference P pictures, "+samples+" matched samples; spatial/parallel region and non-skip atomic rejection.");
    }
}
