package com.freeview.tv;
final class GuideReturnR192Test{
 public static void main(String[] args){int n=0;
  for(boolean sameToken:new boolean[]{false,true})for(boolean sameOpening:new boolean[]{false,true})for(boolean full:new boolean[]{false,true})for(boolean home:new boolean[]{false,true})for(boolean live:new boolean[]{false,true})for(boolean leaving:new boolean[]{false,true})for(boolean covered:new boolean[]{false,true}){
   boolean result=GuideReturnR192.owned(1,sameToken?1:2,3,sameOpening?3:4,full,home,live,leaving,covered);
   if(result!=(sameToken&&sameOpening&&!full&&!home&&live&&!leaving&&!covered))throw new AssertionError("stale return owner");n++;
  }
  for(boolean tried:new boolean[]{false,true})for(boolean running:new boolean[]{false,true})for(boolean loading:new boolean[]{false,true})for(int visible:new int[]{0,2})for(int disk:new int[]{0,9})for(int local:new int[]{0,8})for(boolean saved:new boolean[]{false,true}){
   if(GuideReturnR192.rowsNeedRepair(tried,running,loading,visible,disk,local,saved)!=(!tried&&!running&&!loading&&visible==0&&(disk>0||local>0||saved)))throw new AssertionError("page repair");n++;
  }
  if(GuideReturnR192.selected(4,0,7)!=4||GuideReturnR192.selected(-1,8,3)!=2||GuideReturnR192.selected(-1,0,0)!=-1||GuideReturnR192.selected(7,-1,3)!=0)throw new AssertionError("focus");n+=4;
  for(boolean gallery:new boolean[]{false,true})for(boolean cinema:new boolean[]{false,true}){if(GuideReturnR192.showTimeline(gallery,cinema)!=(!gallery&&!cinema))throw new AssertionError("mode");n++;}
  System.out.println(n+" fullscreen guide ownership, bounded rebind, selection and mode checks passed");
 }
}
