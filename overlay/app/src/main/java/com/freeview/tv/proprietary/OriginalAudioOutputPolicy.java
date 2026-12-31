package com.freeview.tv.proprietary;
/** Explicit layout-aware experimental output selection. Unknown layouts fail closed. */
final class OriginalAudioOutputPolicy{
 enum Mode{MONO,STEREO,FLAC_51,FLAC_DOWNMIX}
 private OriginalAudioOutputPolicy(){}
 static Mode select(String codec,int channels,boolean surround,boolean downmix){
  return select("A_FLAC".equals(codec),channels,surround,downmix);
 }
 static Mode select(boolean known51,int channels,boolean surround,boolean downmix){
  if(channels==1)return Mode.MONO;if(channels==2)return Mode.STEREO;
  if(channels==6&&known51){
   if(surround)return Mode.FLAC_51;if(downmix)return Mode.FLAC_DOWNMIX;
  }
  throw new IllegalArgumentException("Unsupported output channel layout");
 }
 static Mode fallback(Mode mode,boolean downmix){if(mode==Mode.FLAC_51&&downmix)return Mode.FLAC_DOWNMIX;throw new IllegalArgumentException("Requested output unavailable");}
 static int channels(Mode mode){return mode==Mode.MONO?1:mode==Mode.FLAC_51?6:2;}
}
