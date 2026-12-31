package com.freeview.tv;
/** Restore the guide presentation independently from the live playback session. */
final class GuideReturnR192 {
 static boolean owned(int token,int currentToken,int opening,int currentOpening,boolean full,boolean home,boolean live,boolean leaving,boolean covered){
  return token==currentToken&&opening==currentOpening&&!full&&!home&&live&&!leaving&&!covered;
 }
 static boolean rowsNeedRepair(boolean attempted,boolean inFlight,boolean globalLoading,int shownCount,int retainedDisk,int retainedLocal,boolean hasSaved){
  return !attempted&&!inFlight&&!globalLoading&&shownCount==0&&(retainedDisk>0||retainedLocal>0||hasSaved);
 }
 static int selected(int currentIndex,int remembered,int count){
  if(count<1)return -1;
  return currentIndex>=0&&currentIndex<count?currentIndex:Math.max(0,Math.min(remembered,count-1));
 }
 static boolean showTimeline(boolean gallery,boolean cinema){return !gallery&&!cinema;}
}
