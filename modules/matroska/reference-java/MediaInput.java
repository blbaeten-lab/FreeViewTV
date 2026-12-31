package com.freeview.tv.proprietary;
import java.io.*;
import java.net.URI;
import com.freeview.tv.nativecore.RangeMediaReader;
/** Random-access byte source, independent of Android extraction and codec APIs. */
public interface MediaInput extends Closeable {
 default void cancel() {}
 long length() throws IOException;
 int read(long position, byte[] out, int offset, int count) throws IOException;
 default byte[] exact(long pos,int count) throws IOException {
  if(pos<0||count<0)throw new EOFException("Outside media");
  long size=length();
  if(pos>size||count>size-pos) throw new EOFException("Outside media");
  byte[] out=new byte[count]; int n=0;
  while(n<count){int r=read(pos+n,out,n,count-n);if(r<=0||r>count-n)throw new EOFException("Incomplete media");n+=r;}return out;
 }
 static MediaInput file(File file) throws IOException {
  final RandomAccessFile f=new RandomAccessFile(file,"r");
  return new MediaInput(){public long length()throws IOException{return f.length();}public synchronized int read(long p,byte[] b,int o,int n)throws IOException{f.seek(p);return f.read(b,o,n);}public void close()throws IOException{f.close();}};
 }
 static MediaInput http(URI uri){final RangeMediaReader r=new RangeMediaReader(uri,8);return new MediaInput(){public long length()throws IOException{return r.size();}public int read(long p,byte[] b,int o,int n)throws IOException{return r.read(p,b,o,n);}public void cancel(){r.cancel();}public void close(){r.cancel();r.close();}};}
}
