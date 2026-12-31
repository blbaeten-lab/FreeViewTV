package com.freeview.tv;
final class LearningAccess4193Test {
 public static void main(String[] args){
  boolean[] available=new boolean[Learning3794.CHAPTERS.length];int guides=0,videos=0;
  for(int i=-1;i<=13;i++){
   boolean visible=LearningAccess4193.hasLesson(i);assert visible==(i>0&&i<13);
   if(!visible)continue;available[i]=true;
   boolean recorded=Interface4022.showTutorial(i,i==11);
   String label=LearningAccess4193.rowLabel(i,recorded,false,0);
   if(recorded){assert label.endsWith(" • Video");assert LearningAccess4193.actionLabel(true,false,1000).equals("Resume");videos++;}
   else{assert label.endsWith(" • Written guide");assert LearningAccess4193.actionLabel(false,true,1000).equals("Read guide");guides++;}
  }
  assert videos==1&&guides==11;
  for(int category=0;category<LearningCatalog3830.NAMES.length;category++)assert LearningPlayback3947.selected(category,0,available)>0;
  assert LearningPlayback3947.selected(2,11,available)==11;
  assert LearningPlayback3947.selected(3,11,available)==3;
  System.out.println("12 visible Firestick lessons: 1 approved video, 11 written guides; intro excluded; all 7 categories selectable");
 }
}
