package com.freeview.tv;
final class GuideStyleR192Test{
 public static void main(String[] args){
  int dark=Horizon4190.BASE,channel=Horizon4190.role(0,0),tuned=Horizon4190.role(1,0),now=Horizon4190.role(2,0),future=Horizon4190.role(3,0),selected=Horizon4190.role(4,0),rail=Horizon4190.role(5,0),category=Horizon4190.role(6,0);
  int n=0;
  for(int color:new int[]{dark,channel,tuned,now,future,selected,rail,category,Horizon4194.HEADER,Horizon4194.ACTIVE_HEADER}){
   if(GuideVisual4082.contrast(GuideColors4064.text(color),color)<4.5)throw new AssertionError("Text contrast");
   int b=color&255,r=(color>>16)&255;if(b<=r)throw new AssertionError("Default navy blue hue");n+=2;
  }
  if(GuideVisual4082.lum(future)>=GuideVisual4082.lum(now)||GuideVisual4082.lum(tuned)<=GuideVisual4082.lum(channel)||GuideColors4064.text(selected)!=0xff000000)throw new AssertionError("Current/upcoming/active hierarchy");n+=3;
  if(GuideStudio4003.BASE!=dark||GuideVisual4082.BASE!=dark||GuidePalette3287.color(4,0)!=dark||GuideStudio4003.HEADER!=Horizon4194.HEADER)throw new AssertionError("Consistent guide palette");n+=4;
  if(GuideVisual4082.contrast(Horizon4194.edge(false),future)<2||GuideVisual4082.contrast(Horizon4194.edge(true),now)<4.5)throw new AssertionError("Tile border contrast");n+=2;
  if(Horizon4190.selected(true)==Horizon4190.selected(false)||Horizon4194.edge(true)==Horizon4194.edge(false))throw new AssertionError("Visible selected state");n+=2;
  System.out.println(n+" coherent blue guide palette, text/border contrast and state hierarchy checks passed");
 }
}
