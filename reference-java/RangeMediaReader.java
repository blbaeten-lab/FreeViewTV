package com.freeview.tv.nativecore;
import java.io.*;
import java.net.*;
import java.util.regex.*;

/** Seekable bounded progressive HTTP reader. Requires a stable, range-capable resource. */
public final class RangeMediaReader implements Closeable {
 private static final int BLOCK=256*1024;
 private final URI uri; private long size=-1, base=-1; private byte[] block=new byte[0]; private volatile boolean closed;
 private volatile HttpURLConnection active;
 private final java.util.LinkedHashMap<Long,byte[]> cache=new java.util.LinkedHashMap<>(16,0.75f,true);
 private final int maxBlocks; private String strongEtag;
 public RangeMediaReader(URI uri){this(uri,2);}
 public RangeMediaReader(URI uri,int maxBlocks){if(maxBlocks<1||maxBlocks>16)throw new IllegalArgumentException("cache blocks");this.uri=uri;this.maxBlocks=maxBlocks;}
 public synchronized long size() throws IOException {check(); if(size<0)fetch(0); return size;}
 public synchronized int read(long pos,byte[] dst,int off,int count)throws IOException {
  check(); if(pos<0||off<0||count<0||off>dst.length-count)throw new IndexOutOfBoundsException();
  if(count==0)return 0; if(pos>=size())return -1;
  if(base<0||pos<base||pos-base>=block.length){
   long aligned=pos-pos%BLOCK;byte[] hit=cache.get(aligned);
   if(hit!=null){base=aligned;block=hit;}else fetch(aligned);
  }
  int at=(int)(pos-base), n=Math.min(count,block.length-at);System.arraycopy(block,at,dst,off,n);return n;
 }
 private void check()throws IOException{if(closed)throw new IOException("Reader closed");}
 private static final class TransientStatus extends IOException {
  TransientStatus(int status){super("Temporary HTTP status "+status);}
 }
 private void fetch(long start)throws IOException{
  for(int attempt=0;;attempt++){
   check();
   try{fetchOnce(start);return;}
   catch(TransientStatus|SocketTimeoutException|ConnectException|EOFException ex){
    check();if(attempt>=2)throw ex;
    long until=System.nanoTime()+((100L<<attempt)*1000000L);
    while(System.nanoTime()<until){check();try{Thread.sleep(20);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new InterruptedIOException("Media retry interrupted");}}
   }
  }
 }
 private void fetchOnce(long start)throws IOException{
  URI target=uri;
  for(int redirects=0;redirects<=5;redirects++){
   if(target.getHost()==null||target.getUserInfo()!=null||!("http".equalsIgnoreCase(target.getScheme())||"https".equalsIgnoreCase(target.getScheme())))throw new IOException("Invalid media URI");
   check(); HttpURLConnection c=(HttpURLConnection)target.toURL().openConnection();
   active=c;
   try{check();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("Accept-Encoding","identity");
    long end=start+Math.min(BLOCK-1L,Long.MAX_VALUE-start);c.setRequestProperty("Range","bytes="+start+"-"+end);
    if(strongEtag!=null)c.setRequestProperty("If-Range",strongEtag);
    int code=c.getResponseCode();if(code==301||code==302||code==303||code==307||code==308){String loc=c.getHeaderField("Location");if(loc==null)throw new IOException("Missing redirect");URI next=resolveRedirect(target,loc);if("https".equalsIgnoreCase(target.getScheme())&&!"https".equalsIgnoreCase(next.getScheme()))throw new IOException("Unsafe redirect");target=next;continue;}
    if(code==408||code==500||code==502||code==503||code==504)throw new TransientStatus(code);
    if(code!=206)throw new IOException("Seekable HTTP source requires 206; got "+code);
    String enc=c.getHeaderField("Content-Encoding");if(enc!=null&&!enc.equalsIgnoreCase("identity"))throw new IOException("Unexpected encoding");
    String range=c.getHeaderField("Content-Range");Matcher m=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)").matcher(range==null?"":range);
    if(!m.matches())throw new IOException("Invalid content range");long a,b,total;try{a=Long.parseLong(m.group(1));b=Long.parseLong(m.group(2));total=Long.parseLong(m.group(3));}catch(NumberFormatException e){throw new IOException("Invalid range",e);}
    if(a!=start||b!=Math.min(end,total-1)||total<=0||b<a||(size>=0&&size!=total))throw new IOException("Inconsistent content range");
    String tag=c.getHeaderField("ETag");
    if(strongEtag!=null&&!strongEtag.equals(tag))throw new IOException("Media validator changed");
    byte[] next=new byte[(int)(b-a+1)];try(InputStream in=c.getInputStream()){int offset=0;while(offset<next.length){check();int n=in.read(next,offset,Math.min(16384,next.length-offset));if(n<0)throw new EOFException("Incomplete media range");if(n>0)offset+=n;}}
    check();
    if(size<0&&tag!=null&&tag.startsWith("\"")&&tag.endsWith("\""))strongEtag=tag;
    size=total;cache.put(start,next);while(cache.size()>maxBlocks)cache.remove(cache.keySet().iterator().next());base=start;block=next;return;
   }finally{active=null;c.disconnect();}
  }throw new IOException("Too many redirects");
 }
 static URI resolveRedirect(URI base,String location)throws IOException{
  try{if(location.startsWith("?")){String raw=base.toASCIIString();int cut=raw.indexOf('#');if(cut>=0)raw=raw.substring(0,cut);cut=raw.indexOf('?');if(cut>=0)raw=raw.substring(0,cut);return URI.create(raw+location);}return base.resolve(location);}catch(IllegalArgumentException ex){throw new IOException("Invalid media redirect");}
 }
 /** Signal cancellation without taking the network reader's monitor on the UI thread. */
 public void cancel(){closed=true;HttpURLConnection c=active;if(c!=null){Thread t=new Thread(()->{try{c.disconnect();}catch(RuntimeException ignored){}},"EliteRangeCancel");t.setDaemon(true);t.start();}}
 public synchronized void close(){closed=true;block=new byte[0];cache.clear();base=-1;}
}
