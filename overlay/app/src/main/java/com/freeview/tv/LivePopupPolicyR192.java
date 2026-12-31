package com.freeview.tv;
import java.util.Locale;
/** Pure policy for the shared TV popup. Explicit negative/neutral/positive callback IDs match Android. */
final class LivePopupPolicyR192 {
 static final int POSITIVE=-1,NEGATIVE=-2,NEUTRAL=-3;
 static final int MAX_CHOICES=128;
 static boolean styled(boolean television,int choices){return television&&choices>=0&&choices<=MAX_CHOICES;}
 static boolean closeOnPick(boolean singleChoice){return !singleChoice;}
 static boolean validPick(int choice,int count){return choice>=0&&choice<count;}
 static boolean passive(CharSequence caption){
  if(caption==null)return false;
  switch(caption.toString().trim().toLowerCase(Locale.ROOT)){case "cancel":case "back":case "close":case "done":case "ok":case "keep":return true;default:return false;}
 }
 static int initialFooter(CharSequence negative,CharSequence neutral,CharSequence positive){
  if(passive(negative))return NEGATIVE;if(passive(neutral))return NEUTRAL;if(passive(positive))return POSITIVE;
  if(negative!=null)return NEGATIVE;if(neutral!=null)return NEUTRAL;return POSITIVE;
 }
 private LivePopupPolicyR192(){}
}
