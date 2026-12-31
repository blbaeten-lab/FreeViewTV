package com.freeview.tv;
/** Studio guide design: compact left video, right editorial panel, dense schedule. */
final class GuideStudio4003 {
 static final int BASE=Horizon4190.BASE, CHANNEL=Horizon4190.BASE, HEADER=Horizon4194.HEADER, ACTIVE=0xff203a55, ON_AIR=0xff284664, ON_AIR_TUNED=0xff315b86, CLOCK=0xffa9d5ff, EDGE=0xffe4efff;
 static int channelWidth(int screen){return Math.max(120,Math.min(205,screen*16/100));}
 static int railWidth(int screen){return Math.max(155,Math.min(280,screen*19/100));}
 static int stageHeight(int available,int width,int row,int overhead,int minInfo,int minPreview,int chrome,int margin){
  int old=PremiumStage3990.height(available,width,row,overhead,minInfo,minPreview,chrome,margin);
  return Math.max(1,Math.min(old,Math.max(1,available*30/100)));
 }
 static int channel(int state){return CHANNEL;}
 static int channelText(int state){return 0xffedf5ff;}
 static int rowSurface(boolean tuned){return tuned?ACTIVE:BASE;}
 static int[] tile(boolean now,boolean missing,int index,boolean tuned){int surface=now&&!missing?(tuned?ON_AIR_TUNED:ON_AIR):rowSurface(tuned);return new int[]{surface,surface};}
 static int border(boolean now,boolean missing,boolean focus){return Horizon4194.edge(focus);}
 private GuideStudio4003(){}
}
