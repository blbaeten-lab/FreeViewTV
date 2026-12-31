package com.freeview.tv;
/** A recycled GridView child still attached during a changed data layout is not
 * evidence of current visible artwork demand. Match its tag to current item. */
final class PosterBinding4191 {
 static int position(int first,int child,int count){
  if(first<0||child<0||count<0)return -1;
  long at=(long)first+child;return at<count?(int)at:-1;
 }
 static boolean current(String bound,String expected){return bound!=null&&!bound.isEmpty()&&bound.equals(expected);}
 private PosterBinding4191(){}
}
