package com.freeview.tv;
/** Current-row ownership for in-place live Spotlight gallery logo publication. */
final class LiveGalleryLogo4192 {
 static int position(int first,int child,int count){
  if(first<0||child<0||count<0)return -1;
  long at=(long)first+child;return at<count?(int)at:-1;
 }
 static boolean current(String bound,String expected){return bound!=null&&!bound.isEmpty()&&bound.equals(expected);}
 private LiveGalleryLogo4192(){}
}
