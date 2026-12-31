package com.freeview.tv.proprietary;
public final class OriginalHevc4364R79Test {
 public static void main(String[] args)throws Exception {
  var bytes=OriginalHevc4364R78Test.bytes("hevc-r79-weighted-b",".hevc");
  var units=new java.util.ArrayList<OriginalHevcPackets.Nal>();
  var parser=new OriginalHevcByteStream(1<<20);parser.push(bytes,0,bytes.length,units::add);parser.finish(units::add);
  byte[] sps=null;OriginalHevcInterHeader.Parameters p=null;
  var order=new java.util.ArrayList<Integer>();int b=0;
  for(var n:units){if(n.type==33)sps=n.bytes;else if(n.type==34)p=OriginalHevcInterHeader.parameters(sps,n.bytes);
   else if(n.type==0||n.type==1){var h=OriginalHevcInterHeader.parse(p,n.bytes);order.add(h.pocLsb());if(h.sliceType()==0){b++;OriginalHevc4364R78Test.check(h.weights()!=null&&h.weights().l0().get(0).lumaPresent()&&h.weights().l1().get(0).lumaPresent(),"actual weighted B lists");}}
  }
  OriginalHevc4364R78Test.check(b==2&&p.maxReorder()>0&&order.equals(java.util.List.of(2,1,4,3)),"actual reordered B stream");
  int samples=0;for(int chunk:new int[]{1,13,65536})samples+=OriginalHevc4364R78Test.verify("hevc-r79-weighted-b",8,5,64,64,chunk);
  System.out.println("PASS R79: complete original IDR and reordered P/B weighted sequence, five unique pictures, "+samples+" exact samples over three chunk sizes.");
 }
}
