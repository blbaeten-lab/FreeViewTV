package com.freeview.tv;
public final class LivePopupPolicyR192Test {
 public static void main(String[] args){
  int n=0;
  for(boolean tv:new boolean[]{false,true})for(int count:new int[]{-1,0,1,4,128,129,10000}){assert LivePopupPolicyR192.styled(tv,count)==(tv&&count>=0&&count<=128);n++;}
  for(boolean single:new boolean[]{false,true}){assert LivePopupPolicyR192.closeOnPick(single)==!single;n++;}
  for(int count=0;count<=5;count++)for(int index=-1;index<=6;index++){assert LivePopupPolicyR192.validPick(index,count)==(index>=0&&index<count);n++;}
  String[] names={"Cancel","Back","Close","Done","OK","Keep","delete","Reconnect","record",null};
  for(String label:names){assert LivePopupPolicyR192.passive(label)==(label!=null&&java.util.Arrays.asList("Cancel","Back","Close","Done","OK","Keep").contains(label));n++;}
  assert LivePopupPolicyR192.initialFooter("Cancel",null,"Delete")==-2;n++;
  assert LivePopupPolicyR192.initialFooter("Find channel","Full screen","Done")==-1;n++;
  assert LivePopupPolicyR192.initialFooter("Schedule","Record programme","Watch live channel")==-2;n++;
  assert LivePopupPolicyR192.initialFooter(null,"Refresh","Close")==-1;n++;
  assert LivePopupPolicyR192.initialFooter("Return","Close","Retry")==-3;n++;
  assert LivePopupPolicyR192.initialFooter(null,null,"OK")==-1;n++;
  assert LivePopupPolicyR192.POSITIVE==-1&&LivePopupPolicyR192.NEGATIVE==-2&&LivePopupPolicyR192.NEUTRAL==-3;n++;
  System.out.println(n+" TV popup routing, choice persistence, safe focus and callback-ID assertions passed");
 }
}
