package com.freeview.tv;
public class LiveSegmentRetryR192Test {
 public static void main(String[] args){
  String root="https://example.test/live/master.m3u8?secret=synthetic",seg="https://example.test/live/segment123.ts";
  int checks=0;for(int status:new int[]{401,403,404,410,429,500})for(String failed:new String[]{seg,"https://cdn.example.test/live/part.m4s",root,"https://example.test/live/master.m3u8?changed=1","https://example.test/live/variant.m3u8","https://example.test/live/key.bin","file:///local.ts","invalid"}){
   boolean expected=status==404&&(failed.equals(seg)||failed.endsWith("part.m4s"));
   assert LiveSegmentRetryR192.missingSegment(status,root,failed,null)==expected;checks++;
  }
  assert !LiveSegmentRetryR192.missingSegment(404,"https://example.test/live/stream.ts",seg,null);checks++;
  assert LiveSegmentRetryR192.missingSegment(404,"https://example.test/live/channel",seg,"application/x-mpegURL");checks++;
  assert !LiveSegmentRetryR192.missingSegment(404,"https://example.test/live/channel",seg,"video/mp2t");checks++;
  assert !LiveSegmentRetryR192.missingSegment(404,"https://example.test/live/channel","https://example.test/live/channel?new=1","application/x-mpegURL");checks++;
  LiveSegmentRetryR192 session=new LiveSegmentRetryR192();
  assert !session.claim(404,root,seg,null,true);checks++;
  session.playing();assert !session.claim(404,root,seg,null,false);checks++;
  assert !session.claim(404,root,root,null,true);checks++;
  assert session.claim(404,root,seg,null,true);checks++;
  session.playing();assert !session.claim(404,root,seg,null,true);checks++;
  LiveSegmentRetryR192 other=new LiveSegmentRetryR192();other.playing();assert other.claim(404,root,seg,null,true);checks++;
  assert LiveUnavailable3620.missing(404)&&LiveUnavailable3620.missing(410);checks++;
  System.out.println(checks+" one-reload, segment/root separation, playback intent and terminal failure checks passed");
 }
}
