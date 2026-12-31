package com.freeview.tv;
public class ColdLiveHintsR192Test {
 public static void main(String[] args){
  int n=0;
  for(int blocked=0;blocked<=10;blocked++){
   ColdLiveHintsR192 hints=new ColdLiveHintsR192();int first=-1,posted=0;
   for(int row=0;row<500;row++){if(!hints.reserve(true))continue;posted++;if(hints.claim(true,row>=blocked))first=row;}
   assert posted==8;assert first==(blocked<8?blocked:-1);n+=2;
  }
  ColdLiveHintsR192 hint=new ColdLiveHintsR192();assert !hint.reserve(false);assert hint.reserve(true);assert !hint.claim(false,true);assert !hint.claim(true,false);assert hint.claim(true,true);assert !hint.claim(true,true);n+=6;
  // The first valid RTSP still claims the slot (without HTTP preparation), preventing later source substitution.
  ColdLiveHintsR192 rtsp=new ColdLiveHintsR192();assert rtsp.reserve(true);assert rtsp.claim(true,true);assert !rtsp.claim(true,true);n+=3;
  System.out.println(n+" bounded early-row, first-eligible, cancellation and first-source checks passed");
 }
}
