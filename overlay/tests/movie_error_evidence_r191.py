"""Execute exact current-player HTTP extraction/recovery predicate with synthetic exception types."""
from pathlib import Path
import subprocess,tempfile,sys
root=Path(sys.argv[1]) if len(sys.argv)>1 else Path(__file__).resolve().parents[1]
s=(root/'app/src/main/java/com/freeview/tv/MovieIsolation4259.java').read_text(encoding='utf-8')
start=s.index('Throwable t=error;int status=0;')
end=s.index('final int code=status;',start)+len('final int code=status;')
extract=s[start:end]
p=s.index('if(!recoveryUsed&&',end)
q=s.index('{',p)
predicate=s[p+3:q-1]
java='''package com.freeview.tv;
public class MovieErrorEvidenceHarness {
 static class androidx {static class media3 {static class datasource {
  static class DataSpec {java.net.URI uri=java.net.URI.create("https://example.test/movie/fixture");long position=0,length=-1;}
  static class HttpDataSource {static class InvalidResponseCodeException extends RuntimeException {final int responseCode;final DataSpec dataSpec=new DataSpec();InvalidResponseCodeException(int code){responseCode=code;}}}
 }}}
 static class PlaybackException extends RuntimeException {static final int ERROR_CODE_IO_BAD_HTTP_STATUS=2004,ERROR_CODE_IO_FILE_NOT_FOUND=2005;int errorCode;PlaybackException(int c,Throwable cause){super(cause);errorCode=c;}}
 static int lastHttpStatus=404;
 static androidx.media3.datasource.DataSpec lastRequest=new androidx.media3.datasource.DataSpec();
 static boolean recoveryUsed;
 static String classify(PlaybackException error){'''+extract+'''
  boolean repair='''+predicate+''';return code+":"+repair+":"+(spec!=null);
 }
 public static void main(String[] args){
  String stale=classify(new PlaybackException(4001,null));System.out.println("decoder error after old HTTP404 classified "+stale);
  if(!stale.equals("0:false:false"))throw new AssertionError("old analytics error overrides current decoder error");
  assert classify(new PlaybackException(2004,new androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(404))).equals("404:true:true");
  assert classify(new PlaybackException(2004,new androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(403))).equals("403:false:true");
  assert classify(new PlaybackException(2005,null)).equals("0:true:false");
  recoveryUsed=true;assert classify(new PlaybackException(2004,new androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(404))).equals("404:false:true");
  System.out.println("5 direct current-error evidence and one-shot repair route checks passed");
 }
}'''
with tempfile.TemporaryDirectory() as tmp:
 f=Path(tmp)/'MovieErrorEvidenceHarness.java';f.write_text(java)
 subprocess.run(['javac','-d',tmp,str(f)],check=True)
 subprocess.run(['java','-ea','-cp',tmp,'com.freeview.tv.MovieErrorEvidenceHarness'],check=True)
