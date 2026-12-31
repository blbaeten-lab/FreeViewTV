package com.freeview.tv.proprietary;
import java.io.IOException;

/** Short-term active B reference lists; independent spatial bi/uni candidates. No temporal motion. */
final class OriginalHevcBMotionGrid{
 private final int w,h,cols,region,poc;private final int[] l0,l1;private final int ctu;private final OriginalHevcMotionGrid.Snapshot colocated;private final boolean noFuture,collocatedL0;int temporalMergePicks;private final OriginalHevcInterSyntax.Prediction[] grid;private final boolean[] assigned;
 OriginalHevcBMotionGrid(int w,int h,int region,int poc,int[] l0,int[] l1){
  this(w,h,region,poc,l0,l1,16,null,true);
 }
 OriginalHevcBMotionGrid(int w,int h,int region,int poc,int[] l0,int[] l1,int ctu,OriginalHevcMotionGrid.Snapshot colocated,boolean collocatedL0){
  if(w<=0||h<=0||w%4!=0||h%4!=0||(long)w*h>2100000||l0.length<1||l0.length>16||l1.length<1||l1.length>16||region<2||region>6)throw new IllegalArgumentException("B grid geometry");
  this.w=w;this.h=h;cols=w/4;this.region=region;this.poc=poc;this.ctu=ctu;this.colocated=colocated;this.collocatedL0=collocatedL0;boolean low=true;for(int r:l0)if(r>poc)low=false;for(int r:l1)if(r>poc)low=false;noFuture=low;this.l0=l0.clone();this.l1=l1.clone();grid=new OriginalHevcInterSyntax.Prediction[cols*(h/4)];assigned=new boolean[grid.length];
 }
 private OriginalHevcInterSyntax.Prediction at(int x,int y){return x<0||y<0||x>=w||y>=h?null:grid[(y/4)*cols+x/4];}
 private OriginalHevcInterSyntax.Prediction mergeAt(int x,int y,int nx,int ny){return (x>>region)==(nx>>region)&&(y>>region)==(ny>>region)?null:at(nx,ny);}
 OriginalHevcInterSyntax.Prediction merge(int x,int y,int n,int max,int index){
  return mergeRect(x,y,n,n,max,index,false,false);
 }
 OriginalHevcInterSyntax.Prediction mergeRect(int x,int y,int width,int height,int max,int index,boolean excludeA1,boolean excludeB1){
  var a1=excludeA1?null:mergeAt(x,y,x-1,y+height-1);var b1=excludeB1?null:mergeAt(x,y,x+width-1,y-1);
  var b0=mergeAt(x,y,x+width,y-1);var a0=mergeAt(x,y,x-1,y+height);var b2=mergeAt(x,y,x-1,y-1);
  var t0=temporal(x,y,width,height,false,0);var t1=temporal(x,y,width,height,true,0);
  var tmp=t0==null&&t1==null?null:OriginalHevcInterSyntax.candidate(t0,t1);
  var result=OriginalHevcSpatialMerge.bWithTemporal(max,l0,l1,tmp,a1,b1,b0,a0,b2).get(index);
  if(tmp!=null&&index==OriginalHevcSpatialMerge.prefix(max,l0.length,l1.length,a1,b1,b0,a0,b2).size())temporalMergePicks++;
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
 record Mvp(int x,int y,boolean temporal){}
 Mvp[] mvpRect(int x,int y,int width,int height,boolean list1,int ref){
  var aa=new OriginalHevcInterSyntax.Prediction[]{at(x-1,y+height),at(x-1,y+height-1)};
  var bb=new OriginalHevcInterSyntax.Prediction[]{at(x+width,y-1),at(x+width-1,y-1),at(x-1,y-1)};
  var a=direct(aa,list1,ref);var b=direct(bb,list1,ref);
  if(a==null)a=scaled(aa,list1,ref);
  if(!available(aa)){if(b!=null)a=b;b=scaled(bb,list1,ref);}
  if(a==null){a=b;b=null;}else if(b!=null&&a.x==b.x&&a.y==b.y)b=null;
  boolean ta=false,tb=false;
  if(b==null){var t=temporal(x,y,width,height,list1,ref);if(t!=null){if(a==null){a=t;ta=true;}else{b=t;tb=true;}}}
  return new Mvp[]{a==null?new Mvp(0,0,false):new Mvp(a.x,a.y,ta),b==null?new Mvp(0,0,false):new Mvp(b.x,b.y,tb)};
 }
 private OriginalHevcInterSyntax.Motion temporal(int x,int y,int width,int height,boolean list1,int index){
  if(colocated==null)return null;int bx=x+width,by=y+height;
  var v=bx<w&&by<h&&by/ctu==y/ctu?colocated.at(bx,by,list1,noFuture,collocatedL0):null;
  if(v==null)v=colocated.at(x+width/2,y+height/2,list1,noFuture,collocatedL0);
  if(v==null)return null;var m=OriginalHevcTemporalMerge.project(poc,(list1?l1:l0)[index],v);return OriginalHevcInterSyntax.candidate(index,m.x,m.y);
 }
 OriginalHevcMotionGrid.Snapshot snapshot(){
  int columns=(w+15)/16,rows=(h+15)/16;
  var one=new OriginalHevcTemporalMerge.Collocated[columns*rows];var two=new OriginalHevcTemporalMerge.Collocated[columns*rows];
  for(int y=0;y<rows;y++)for(int x=0;x<columns;x++){
   var p=at(x*16,y*16);if(p==null)continue;int k=y*columns+x;
   if(p.l0!=null)one[k]=new OriginalHevcTemporalMerge.Collocated(poc,l0[p.l0.index],p.l0.x,p.l0.y);
   if(p.l1!=null)two[k]=new OriginalHevcTemporalMerge.Collocated(poc,l1[p.l1.index],p.l1.x,p.l1.y);
  }
  return new OriginalHevcMotionGrid.Snapshot(w,h,poc,one,two);
 }
 void store(int x,int y,int n,OriginalHevcInterSyntax.Prediction p)throws IOException{
  storeRect(x,y,n,n,p);
 }
 void storeRect(int x,int y,int width,int height,OriginalHevcInterSyntax.Prediction p)throws IOException{
  if(x<0||y<0||width<4||height<4||width>64||height>64||(x|y|width|height)%4!=0||x>w-width||y>h-height)throw new IOException("B prediction geometry");
  for(int j=y/4;j<(y+height)/4;j++)for(int i=x/4;i<(x+width)/4;i++){int k=j*cols+i;if(assigned[k])throw new IOException("overlapping B prediction");assigned[k]=true;grid[k]=p;}
 }
}
