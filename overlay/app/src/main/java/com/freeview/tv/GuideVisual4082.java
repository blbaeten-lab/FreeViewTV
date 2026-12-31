package com.freeview.tv;
/** Contrast-safe accents for the borderless TV guide. */
final class GuideVisual4082 {
 static final int BASE=Horizon4190.BASE,TIME_ACTIVE=Horizon4194.ACTIVE_HEADER;
 static double lum(int c){return .2126*GuideColors4064.linear((c>>>16)&255)+.7152*GuideColors4064.linear((c>>>8)&255)+.0722*GuideColors4064.linear(c&255);}
 static double contrast(int a,int b){double x=lum(a),y=lum(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
 static int readable(int preferred,int background){return contrast(preferred,background)>=4.5?preferred:GuideColors4064.text(background);}
 static int accent(int background){return readable(0xffa6d2dd,background);}
 static int track(int background){return contrast(0xff101923,background)>=2?0xff101923:0xff77899b;}
 private GuideVisual4082(){}
}
