package com.freeview.tv;
/** Written guidance is separately available; recorded videos still require the existing approval gate. */
final class LearningAccess4193 {
 static boolean hasLesson(int chapter){return chapter>0&&chapter<Learning3794.CHAPTERS.length;}
 static String rowLabel(int chapter,boolean recorded,boolean done,int saved){
  String title=Learning3794.CHAPTERS[chapter][0];
  return recorded?Interface4022.tutorialLabel(title,done,saved)+" • Video":title+" • Written guide";
 }
 static String actionLabel(boolean recorded,boolean done,int saved){
  return recorded?LearningPlayback3947.playLabel(done,saved):"Read guide";
 }
}
