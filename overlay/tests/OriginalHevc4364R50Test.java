package com.freeview.tv.proprietary;
import java.io.*;import java.nio.file.*;import java.util.*;
public final class OriginalHevc4364R50Test {
 static int[][] decode(String name,boolean truncated)throws Exception{
 byte[] a=Files.readAllBytes(Path.of((name.equals("unsupported")?"tests/fixtures/hevc-r49-unsupported.hevc":"tests/fixtures/hevc-r50-"+name+".hevc")));var parser=new OriginalHevcByteStream(65536);List<OriginalHevcPackets.Nal> ns=new ArrayList<>();parser.push(a,0,a.length,ns::add);parser.finish(ns::add);byte[] sp=null,pp=null;for(var n:ns){if(n.type==33)sp=n.bytes;if(n.type==34)pp=n.bytes;if(n.type==19||n.type==20)return OriginalHevcFlatIdr.decode(sp,pp,truncated?Arrays.copyOf(n.bytes,3):n.bytes);}throw new AssertionError("no IDR");}
 public static void main(String[] args)throws Exception{
 int total=0;for(String name:new String[]{"32x32-8","32x32-10","64x48-8","64x48-10"}){boolean ten=name.endsWith("10");byte[] ref=Files.readAllBytes(Path.of("tests/fixtures/hevc-r50-"+name+".yuv"));int pos=0;for(int[] plane:decode(name,false))for(int v:plane){int exp=ref[pos++]&255;if(ten)exp|=(ref[pos++]&255)<<8;if(v!=exp)throw new AssertionError(v+" != "+exp);total++;}if(pos!=ref.length)throw new AssertionError("size");}
 byte[] formerlyUnsupported=Files.readAllBytes(Path.of("tests/fixtures/hevc-r49-formerly-unsupported.yuv"));int independent=0;for(int[] plane:decode("unsupported",false))for(int v:plane){if(v!=(formerlyUnsupported[independent++]&255))throw new AssertionError("former unsupported NxN reference");}if(independent!=formerlyUnsupported.length)throw new AssertionError("former unsupported reference size");
 for(String name:new String[]{"32x32-8","32x32-10","64x48-8","64x48-10","unsupported"}){try{decode(name,true);throw new AssertionError("accepted unsupported/truncated picture");}catch(NoSuchFileException missing){throw new AssertionError("missing fixture",missing);}catch(IOException expected){}}
 System.out.println("R50: "+total+" pixel samples matched independently decoded FFmpeg reference across four real 8/10-bit zero-residual IDRs; five truncated inputs rejected; former unsupported split-CU fixture now exact.");}
}
