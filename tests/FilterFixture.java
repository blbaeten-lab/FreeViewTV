package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;

/** Integer-only ELM3 fixture; record count backpatched after all records. */
public final class FilterFixture implements AutoCloseable {
 final RandomAccessFile out;int records;long samples;
 public FilterFixture(Path path)throws IOException{out=new RandomAccessFile(path.toFile(),"rw");out.setLength(0);out.writeBytes("ELM3");out.writeInt(0);}
 public synchronized void sao(int op,int w,int h,int depth,int block,OriginalHevcSao.Params[] params,int[] input,int[] expected)throws IOException{
  emit(op,depth,block,w,h,0,0,params,input,expected);
 }
 public synchronized void edge(int op,int depth,int beta,int tc,int[] input,int[] expected)throws IOException{
  emit(op,depth,0,8,4,beta,tc,new OriginalHevcSao.Params[0],input,expected);
 }
 private void emit(int op,int depth,int block,int w,int h,int beta,int tc,OriginalHevcSao.Params[] params,int[] input,int[] expected)throws IOException{
  if(input.length!=expected.length||input.length!=w*h)throw new AssertionError("geometry");
  int changed=0;for(int i=0;i<input.length;i++)if(input[i]!=expected[i])changed++;
  out.writeByte(op);out.writeByte(depth);out.writeByte(block);out.writeByte(0);
  out.writeInt(w);out.writeInt(h);out.writeInt(beta);out.writeInt(tc);out.writeInt(changed);out.writeInt(params.length);
  for(var p:params){out.writeInt(p.type.ordinal());out.writeInt(p.position);for(int v:p.offsets())out.writeInt(v);}
  out.writeInt(input.length);
  int max=(1<<depth)-1;
  for(int v:input){if(v<0||v>max)throw new AssertionError("input range");out.writeShort(v);}
  for(int v:expected){if(v<0||v>max)throw new AssertionError("output range");out.writeShort(v);}
  records++;samples+=input.length;
 }
 public synchronized void close()throws IOException{out.seek(4);out.writeInt(records);out.close();System.out.println("ELM3 records="+records+" samples="+samples);}
}
