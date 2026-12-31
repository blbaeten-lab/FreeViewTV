package com.freeview.tv;
final class GuideStudio4003Test {
 public static void main(String[] args){int n=0;
 for(int w=320;w<=3840;w+=17){assert GuideStudio4003.channelWidth(w)>=108;assert GuideStudio4003.channelWidth(w)<=205;assert GuideStudio4003.railWidth(w)<=280;n+=3;for(int h=180;h<=2160;h+=13){int a=GuideStudio4003.stageHeight(h,w,42,40,240,120,8,6);assert a>0&&a<=Math.max(1,h*30/100);assert a<=PremiumStage3990.height(h,w,42,40,240,120,8,6);n+=2;}}
 for(int i=0;i<8;i++)for(boolean f:new boolean[]{false,true})for(boolean now:new boolean[]{false,true})for(boolean m:new boolean[]{false,true})for(int c:GuideStudio4003.tile(now,m,i,f)){assert GuideConcept3710Test.contrast(c,SeriesGuide3708.showText(now,m))>=4.5;n++;}
 for(int i=0;i<3;i++){assert GuideConcept3710Test.contrast(GuideStudio4003.channel(i),GuideStudio4003.channelText(i))>=4.5;n++;}
 assert GuideStudio4003.rowSurface(false)==0xff101b2a;assert GuideStudio4003.rowSurface(true)==0xff203a55;n+=2;
 for(boolean tuned:new boolean[]{false,true})for(boolean now:new boolean[]{false,true})for(boolean missing:new boolean[]{false,true})for(int i=0;i<8;i++){int[] tile=GuideStudio4003.tile(now,missing,i,tuned);assert tile[0]==(now&&!missing?(tuned?GuideStudio4003.ON_AIR_TUNED:GuideStudio4003.ON_AIR):GuideStudio4003.rowSurface(tuned))&&tile[1]==tile[0];n++;}
 System.out.println(n+" studio geometry and contrast assertions passed");}
}
