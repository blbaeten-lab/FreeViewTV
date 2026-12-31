package com.freeview.tv.proprietary;
public final class OriginalPacket4364R172Test{
 static void check(boolean b){if(!b)throw new AssertionError("layout policy");}
 public static void main(String[] args){
  var a=OriginalAudioOutputPolicy.select("A_FLAC",6,true,true);
  check(a==OriginalAudioOutputPolicy.Mode.FLAC_51&&OriginalAudioOutputPolicy.channels(a)==6);
  check(OriginalAudioOutputPolicy.fallback(a,true)==OriginalAudioOutputPolicy.Mode.FLAC_DOWNMIX);
  check(OriginalAudioOutputPolicy.select("A_FLAC",6,false,true)==OriginalAudioOutputPolicy.Mode.FLAC_DOWNMIX);
  check(OriginalAudioOutputPolicy.select("A_AAC",2,true,true)==OriginalAudioOutputPolicy.Mode.STEREO);
  check(OriginalAudioOutputPolicy.select("A_FLAC",1,false,false)==OriginalAudioOutputPolicy.Mode.MONO);
  for(String codec:new String[]{"A_AAC","A_PCM/INT/LIT","A_FLAC"})try{OriginalAudioOutputPolicy.select(codec,4,true,true);throw new AssertionError("unknown layout");}catch(IllegalArgumentException expected){}
  try{OriginalAudioOutputPolicy.select("A_AAC",6,true,true);throw new AssertionError("ambiguous codec");}catch(IllegalArgumentException expected){}
  try{OriginalAudioOutputPolicy.fallback(a,false);throw new AssertionError("unapproved downmix");}catch(IllegalArgumentException expected){}
  System.out.println("PASS R172: explicit known FLAC 5.1 channel sink and authorized stereo fallback policy; unknown layouts and unapproved downmix reject. Native sink acceptance pending.");
 }
}
