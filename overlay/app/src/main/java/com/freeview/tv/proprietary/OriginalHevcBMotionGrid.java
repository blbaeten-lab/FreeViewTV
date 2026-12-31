package com.freeview.tv.proprietary;
import java.io.IOException;

/** Short-term active B reference lists; independent spatial bi/uni candidates. No temporal motion. */
final class OriginalHevcBMotionGrid{
 private final int w,h,cols,region,poc;private final int[] l0,l1;private final OriginalHevcInterSyntax.Prediction[] grid;private final boolean[] assigned;
 OriginalHevcBMotionGrid(int w,int h,int region,int poc,int[] l0,int[] l1){
  if(w<=0||h<=0||w%4!=0||h%4!=0||(long)w*h>2100000||l0.length<1||l0.length>16||l1.length<1||l1.length>16||region<2||region>6)throw new IllegalArgumentException("B grid geometry");
  this.w=w;this.h=h;cols=w/4;this.region=region;this.poc=poc;this.l0=l0.clone();this.l1=l1.clone();grid=new OriginalHevcInterSyntax.Prediction[cols*(h/4)];assigned=new boolean[grid.length];
 }
 private OriginalHevcInterSyntax.Prediction at(int x,int y){return x<0||y<0||x>=w||y>=h?null:grid[(y/4)*cols+x/4];}
 private OriginalHevcInterSyntax.Prediction mergeAt(int x,int y,int nx,int ny){return (x>>region)==(nx>>region)&&(y>>region)==(ny>>region)?null:at(nx,ny);}
 OriginalHevcInterSyntax.Prediction merge(int x,int y,int n,int max,int index){
  return mergeRect(x,y,n,n,max,index,false,false);
 }
 OriginalHevcInterSyntax.Prediction mergeRect(int x,int y,int width,int height,int max,int index,boolean excludeA1,boolean excludeB1){
  var result=OriginalHevcSpatialMerge.bWithoutTemporal(max,l0,l1,excludeA1?null:mergeAt(x,y,x-1,y+height-1),excludeB1?null:mergeAt(x,y,x+width-1,y-1),mergeAt(x,y,x+width,y-1),mergeAt(x,y,x-1,y+height),mergeAt(x,y,x-1,y-1)).get(index);
  return width+height==12&&result.l0!=null&&result.l1!=null?OriginalHevcInterSyntax.candidate(result.l0,null):result;
 }
 private OriginalHevcInterSyntax.Motion direct(OriginalHevcInterSyntax.Prediction[] set,boolean list1,int index){
  int[] sameList=list1?l1:l0,otherList=list1?l0:l1;int target=sameList[index];
  for(var p:set){if(p==null)continue;var first=list1?p.l1:p.l0;var other=list1?p.l0:p.l1;
   if(first!=null&&sameList[first.index]==target)return OriginalHevcInterSyntax.candidate(index,first.x,first.y);
   if(other!=null&&otherList[other.index]==target)return OriginalHevcInterSyntax.candidate(index,other.x,other.y);
  }return null;
 }
 private static boolean available(OriginalHevcInterSyntax.Prediction[] set){for(var p:set)if(p!=null)return true;return false;}
 private OriginalHevcInterSyntax.Motion scaled(OriginalHevcInterSyntax.Prediction[] set,boolean list1,int index){
  int[] sameList=list1?l1:l0,otherList=list1?l0:l1;int target=sameList[index];
  for(var p:set){if(p==null)continue;var first=list1?p.l1:p.l0;var other=list1?p.l0:p.l1;
   var v=first==null?other:first;int source=first==null?otherList[v.index]:sameList[v.index];
   var scaled=OriginalHevcTemporalMerge.project(poc,target,new OriginalHevcTemporalMerge.Collocated(poc,source,v.x,v.y));
   return OriginalHevcInterSyntax.candidate(index,scaled.x,scaled.y);
  }return null;
 }
 int[][] mvpRect(int x,int y,int width,int height,boolean list1,int ref){
  var aa=new OriginalHevcInterSyntax.Prediction[]{at(x-1,y+height),at(x-1,y+height-1)};
  var bb=new OriginalHevcInterSyntax.Prediction[]{at(x+width,y-1),at(x+width-1,y-1),at(x-1,y-1)};
  var a=direct(aa,list1,ref);var b=direct(bb,list1,ref);
  if(a==null)a=scaled(aa,list1,ref);
  if(!available(aa)){if(b!=null)a=b;b=scaled(bb,list1,ref);}
  if(a==null){a=b;b=null;}else if(b!=null&&a.x==b.x&&a.y==b.y)b=null;
  return new int[][]{a==null?new int[2]:new int[]{a.x,a.y},b==null?new int[2]:new int[]{b.x,b.y}};
 }
 void store(int x,int y,int n,OriginalHevcInterSyntax.Prediction p)throws IOException{
  storeRect(x,y,n,n,p);
 }
 void storeRect(int x,int y,int width,int height,OriginalHevcInterSyntax.Prediction p)throws IOException{
  if(x<0||y<0||width<4||height<4||width>64||height>64||(x|y|width|height)%4!=0||x>w-width||y>h-height)throw new IOException("B prediction geometry");
  for(int j=y/4;j<(y+height)/4;j++)for(int i=x/4;i<(x+width)/4;i++){int k=j*cols+i;if(assigned[k])throw new IOException("overlapping B prediction");assigned[k]=true;grid[k]=p;}
 }
}
