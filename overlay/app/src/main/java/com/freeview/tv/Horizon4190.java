package com.freeview.tv;
/** Compact guide sizing policy, in pixels, independent of Android. */
final class Horizon4190 {
 static final int BASE=0xff101b2a;
 static int role(int role,int fallback){switch(role){case 0:return 0xff1a2a3e;case 1:return 0xff315b86;case 2:return 0xff284664;case 3:return 0xff142438;case 4:return 0xffe4efff;case 5:return BASE;case 6:return 0xff244a70;default:return fallback;}}
 static int selected(boolean now){return now?0xffe4efff:0xffcadcf2;}
 static int stageHeight(int available,int width,int row,int overhead,int minInfo,int minimum){int budget=Math.max(1,available-overhead-8*Math.max(1,row));int cap=Math.max(1,Math.min(available*42/100,(int)(Math.max(1,width-minInfo)*9L/16)));return Math.max(1,Math.min(cap,Math.max(Math.min(minimum,cap),budget)));}
 static int programEdge(boolean selected){return selected?0xffd5e8ff:0xff6985a2;}
 static int programInset(int width,int oneDp){return width>=Math.max(1,oneDp)*12?Math.max(1,oneDp):0;}
 private Horizon4190(){}
}
