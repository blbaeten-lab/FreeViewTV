package com.freeview.tv.proprietary;
import java.io.IOException;import java.util.*;
/** Split full-slice wavefront row substreams using signaled EBSP byte counts.
 * The original two-byte NAL header is not part of arithmetic data. */
final class OriginalHevcWavefrontRows{
 private OriginalHevcWavefrontRows(){}
 static List<byte[]> split(byte[] nal,byte[] rbsp,int header,List<Integer> offsets,int expectedRows)throws IOException{
  if(offsets.isEmpty()){if(expectedRows!=1)throw new IOException("missing WPP entry points");return List.of(Arrays.copyOfRange(rbsp,header,rbsp.length));}
  if(expectedRows!=offsets.size()+1||expectedRows>4096||header<0||header>=rbsp.length)throw new IOException("invalid WPP row count");
  int[] rawAt=new int[rbsp.length+1];int seen=0,zeros=0;
  for(int raw=2;raw<nal.length;raw++){int v=nal[raw]&255;if(zeros>=2&&v==3){if(raw+1==nal.length||(nal[raw+1]&255)>3)throw new IOException("WPP emulation prevention");zeros=0;continue;}
   if(seen>=rbsp.length||rbsp[seen]!=(byte)v)throw new IOException("WPP RBSP mapping");rawAt[seen++]=raw;zeros=v==0?zeros+1:0;
  }
  if(seen!=rbsp.length)throw new IOException("WPP RBSP size");rawAt[seen]=nal.length;
  int start=header,rawStart=rawAt[start];List<byte[]> rows=new ArrayList<>();
  for(int count:offsets){if(count<=0||count>nal.length-rawStart)throw new IOException("WPP offset range");rawStart+=count;
   int end=Arrays.binarySearch(rawAt,rawStart);if(end<0||end-start<2||end>=rbsp.length)throw new IOException("WPP row boundary");
   rows.add(Arrays.copyOfRange(rbsp,start,end));start=end;
  }
  if(rbsp.length-start<2)throw new IOException("truncated final WPP row");rows.add(Arrays.copyOfRange(rbsp,start,rbsp.length));return List.copyOf(rows);
 }
}
