package com.freeview.tv;
/** Signature guide refinement; scoped to Horizon, independent of Android. */
final class Horizon4194 {
 static final int HEADER=0xff213b58, ACTIVE_HEADER=0xff28527c;
 static int edge(boolean selected){return selected?0xffd5e8ff:0xff6985a2;}
 static int channelWidth(int screen){return Math.max(120,Math.min(238,screen*19/100));}
 static int titleLines(int height,int bottom,int line){return GuideReadability4085.lines(height,bottom,line);}
 private Horizon4194(){}
}
