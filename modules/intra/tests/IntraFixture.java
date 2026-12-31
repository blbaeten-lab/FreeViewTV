package com.freeview.tv.proprietary;
import java.io.*;
import java.nio.file.*;
/** ELM4 integer-only original intra oracle records. */
public final class IntraFixture implements AutoCloseable{
 final RandomAccessFile out;int records;long samples;
 public IntraFixture(Path p)throws IOException{out=new RandomAccessFile(p.toFile(),"rw");out.setLength(0);out.writeBytes("ELM4");out.writeInt(0);}
 public synchronized void emit(int type,int n,int depth,int mode,boolean luma,boolean strong,int w,int h,int x,int y,
 int[] ring,int[] top,int[] left,int[] pred,int sf,int sc)throws IOException{
  if(top.length!=2*n+1||left.length!=top.length||pred.length!=n*n||ring.length!=(type==2?4*n+1:0))throw new AssertionError("geometry");
  out.writeByte(type);out.writeByte(n);out.writeByte(depth);out.writeByte(mode);out.writeByte(luma?1:0);out.writeByte(strong?1:0);out.writeByte(0);out.writeByte(0);
  out.writeInt(w);out.writeInt(h);out.writeInt(x);out.writeInt(y);out.writeInt(sf);out.writeInt(sc);out.writeInt(ring.length);
  int max=(1<<depth)-1;
  for(int q:ring){if(q< -1||q>max)throw new AssertionError("ring range");out.writeShort(q);}
  for(int q:top){if(q<0||q>max)throw new AssertionError("top range");out.writeShort(q);}
  for(int q:left){if(q<0||q>max)throw new AssertionError("left range");out.writeShort(q);}
  for(int q:pred){if(q<0||q>max)throw new AssertionError("prediction range");out.writeShort(q);}
  records++;samples+=pred.length;
 }
 public synchronized void close()throws IOException{out.seek(4);out.writeInt(records);out.close();System.out.println("ELM4 records="+records+" prediction samples="+samples);}
}
