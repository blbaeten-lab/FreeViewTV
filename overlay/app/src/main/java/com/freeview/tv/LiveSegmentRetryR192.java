package com.freeview.tv;
import java.net.URI;
import java.util.Locale;
/** One same-channel reload after demonstrated playback and a distinct missing HLS media segment.
 * An actual root/manifest, auth, 410, unknown resource or unsupported path remains terminal.
 * Each standard player listener owns a separate instance; no repeated or cross-channel reload. */
final class LiveSegmentRetryR192 {
 private boolean played,spent;
 void playing(){played=true;}
 boolean claim(int code,String root,String failed,String mime,boolean canReload){
  if(!played||spent||!canReload||!missingSegment(code,root,failed,mime))return false;
  spent=true;return true;
 }
 static boolean missingSegment(int code,String root,String failed,String mime){
  if(code!=404||root==null||failed==null)return false;
  try{
   URI a=new URI(root.trim()),b=new URI(failed.trim());
   if(!http(a)||!http(b)||a.getPath()==null||b.getPath()==null||a.getPath().equals(b.getPath()))return false;
   if(Stream518.kind(a.getPath())!=Stream518.Kind.HLS&&!FormatRecovery1209.HLS.equals(FormatRecovery1209.evidence(mime)))return false;
   String path=b.getPath().toLowerCase(Locale.ROOT);
   return path.endsWith(".ts")||path.endsWith(".m2ts")||path.endsWith(".m4s")||path.endsWith(".aac");
  }catch(Exception invalid){return false;}
 }
 private static boolean http(URI value){String scheme=value.getScheme();return value.getHost()!=null&&value.getUserInfo()==null&&("http".equalsIgnoreCase(scheme)||"https".equalsIgnoreCase(scheme));}
}
